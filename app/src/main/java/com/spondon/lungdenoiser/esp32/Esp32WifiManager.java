package com.spondon.lungdenoiser.esp32;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.RouteInfo;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.spondon.lungdenoiser.audio.AudioDSP;
import com.spondon.lungdenoiser.audio.WavIO;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.SocketFactory;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Manages built-in Android Wi-Fi binding and live PCM audio streaming from an ESP32-S3 module.
 * Supports WebSocket (ws://ip:81/ws), HTTP stream (/start, /stream, /audio.wav), and Raw TCP PCM.
 */
public class Esp32WifiManager {

    public interface ConnectionCallback {
        void onConnected(String deviceInfo, String resolvedIp, int detectedProtocol);
        void onConnectionFailed(String reason);
        void onDisconnected();
    }

    public interface RecordingStreamCallback {
        void onSamplesReceived(float[] newSamples, double totalDurationSec, float liveDb);
        void onRecordingFinished(float[] fullAudio, boolean error, String message);
    }

    private final Context appContext;
    private final ConnectivityManager connMgr;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Network boundWifiNetwork;
    private ConnectivityManager.NetworkCallback softApCallback;
    private Esp32Config activeConfig = new Esp32Config();
    private int activeProtocol = Esp32Config.PROTOCOL_WEBSOCKET;
    private String activeIp = "192.168.4.1";
    private boolean connected = false;

    private final AtomicBoolean recording = new AtomicBoolean(false);
    // Guards against reporting the same recording twice (stopRecording and onClosed both finish it)
    private final AtomicBoolean finishReported = new AtomicBoolean(true);
    private WebSocket liveWebSocket;
    private Socket liveTcpSocket;
    private Thread streamThread;
    private final List<Float> recordedSamples = new ArrayList<>();

    public Esp32WifiManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.connMgr = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    public boolean isConnected() {
        return connected;
    }

    public boolean isRecording() {
        return recording.get();
    }

    public String getActiveIp() {
        return activeIp;
    }

    // Connects to the ESP32-S3 over the active Wi-Fi or requests its SoftAP hotspot directly
    public void connect(Esp32Config config, ConnectionCallback callback) {
        this.activeConfig = config;
        new Thread(() -> {
            try {
                Network wifiNet = findActiveWifiNetwork();
                if (wifiNet != null) {
                    boundWifiNetwork = wifiNet; // bind sockets to Wi-Fi so cellular data doesn't interfere
                    probeAndConnect(wifiNet, config, callback);
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        && config.apSsid != null && !config.apSsid.trim().isEmpty()) {
                    // Request SoftAP Wi-Fi network directly via WifiNetworkSpecifier
                    requestSoftApAndConnect(config, callback);
                } else {
                    probeAndConnect(null, config, callback);
                }
            } catch (Exception e) {
                postFail(callback, "Wi-Fi connection error: " + e.getMessage());
            }
        }, "esp32-connect").start();
    }

    private Network findActiveWifiNetwork() {
        if (connMgr == null) return null;
        for (Network net : connMgr.getAllNetworks()) {
            NetworkCapabilities caps = connMgr.getNetworkCapabilities(net);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return net;
            }
        }
        return null;
    }

    private String getWifiGatewayIp(Network net) {
        if (connMgr == null || net == null) return null;
        LinkProperties lp = connMgr.getLinkProperties(net);
        if (lp == null) return null;
        for (RouteInfo route : lp.getRoutes()) {
            if (route.isDefaultRoute() && route.getGateway() instanceof Inet4Address) {
                return route.getGateway().getHostAddress();
            }
        }
        return null;
    }

    private void requestSoftApAndConnect(Esp32Config config, ConnectionCallback callback) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || connMgr == null) {
            postFail(callback, "Please connect Android Wi-Fi to your ESP32-S3 access point first.");
            return;
        }
        WifiNetworkSpecifier.Builder spec = new WifiNetworkSpecifier.Builder()
                .setSsid(config.apSsid.trim());
        if (config.apPassword != null && !config.apPassword.isEmpty()) {
            spec.setWpa2Passphrase(config.apPassword);
        }
        NetworkRequest req = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(spec.build())
                .build();

        releaseSoftApCallback();
        softApCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                boundWifiNetwork = network;
                new Thread(() -> probeAndConnect(network, config, callback), "esp32-ap-probe").start();
            }

            @Override
            public void onUnavailable() {
                postFail(callback, "Could not join ESP32-S3 Wi-Fi AP \"" + config.apSsid
                        + "\". Connect in Android Wi-Fi settings or verify IP/port.");
            }
        };
        try {
            connMgr.requestNetwork(req, softApCallback, 12000);
        } catch (SecurityException se) {
            postFail(callback, "Wi-Fi permission denied. Connect manually in Android Wi-Fi settings.");
        }
    }

    private void probeAndConnect(Network wifiNet, Esp32Config cfg, ConnectionCallback callback) {
        List<String> candidateIps = new ArrayList<>();
        if (cfg.hostIp != null && !cfg.hostIp.trim().isEmpty()) {
            candidateIps.add(cfg.hostIp.trim());
        }
        String gw = getWifiGatewayIp(wifiNet);
        if (gw != null && !candidateIps.contains(gw)) {
            candidateIps.add(gw);
        }
        if (!candidateIps.contains("192.168.4.1")) {
            candidateIps.add("192.168.4.1");
        }

        SocketFactory sf = wifiNet != null ? wifiNet.getSocketFactory() : SocketFactory.getDefault();
        OkHttpClient client = buildClient(sf, 2500);

        for (String ip : candidateIps) {
            // 1. Try HTTP status check (port 80 or configured port) if Auto or HTTP
            if (cfg.protocol == Esp32Config.PROTOCOL_AUTO || cfg.protocol == Esp32Config.PROTOCOL_HTTP_STREAM) {
                int[] httpPorts = cfg.port == 80 ? new int[]{80} : new int[]{80, cfg.port};
                for (int hp : httpPorts) {
                    if (tryHttpPing(client, ip, hp)) {
                        activeIp = ip;
                        if (cfg.protocol == Esp32Config.PROTOCOL_HTTP_STREAM || !canOpenTcp(sf, ip, cfg.port)) {
                            activeProtocol = Esp32Config.PROTOCOL_HTTP_STREAM;
                            connected = true;
                            postConnected(callback, "ESP32-S3 HTTP (" + ip + ":" + hp + ")", ip, activeProtocol);
                            return;
                        }
                    }
                }
            }

            // 2. Try WebSocket handshake on configured port
            if (cfg.protocol == Esp32Config.PROTOCOL_AUTO || cfg.protocol == Esp32Config.PROTOCOL_WEBSOCKET) {
                if (tryWebSocketHandshake(client, ip, cfg.port)) {
                    activeIp = ip;
                    activeProtocol = Esp32Config.PROTOCOL_WEBSOCKET;
                    connected = true;
                    postConnected(callback, "ESP32-S3 WebSocket (" + ip + ":" + cfg.port + ")", ip, activeProtocol);
                    return;
                }
            }

            // 3. Try Raw TCP PCM port
            if (cfg.protocol == Esp32Config.PROTOCOL_AUTO || cfg.protocol == Esp32Config.PROTOCOL_RAW_TCP) {
                if (canOpenTcp(sf, ip, cfg.port)) {
                    activeIp = ip;
                    activeProtocol = Esp32Config.PROTOCOL_RAW_TCP;
                    connected = true;
                    postConnected(callback, "ESP32-S3 TCP Stream (" + ip + ":" + cfg.port + ")", ip, activeProtocol);
                    return;
                }
            }
        }

        postFail(callback, "ESP32-S3 unreachable at " + cfg.hostIp + ":" + cfg.port
                + ". Ensure phone is on ESP32-S3 Wi-Fi and firmware is running.");
    }

    private OkHttpClient buildClient(SocketFactory sf, int timeoutMs) {
        return new OkHttpClient.Builder()
                .socketFactory(sf)
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build();
    }

    private boolean tryHttpPing(OkHttpClient client, String ip, int port) {
        String[] paths = {"/status", "/ping", "/"};
        for (String p : paths) {
            Request req = new Request.Builder().url("http://" + ip + ":" + port + p).build();
            try (Response resp = client.newCall(req).execute()) {
                if (resp.isSuccessful()) return true;
            } catch (IOException ignored) {}
        }
        return false;
    }

    private boolean tryWebSocketHandshake(OkHttpClient client, String ip, int port) {
        final boolean[] ok = {false};
        final Object lock = new Object();
        Request req = new Request.Builder().url("ws://" + ip + ":" + port + "/ws").build();
        WebSocket ws = client.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                synchronized (lock) {
                    ok[0] = true;
                    lock.notifyAll();
                }
                webSocket.close(1000, "probe");
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                synchronized (lock) {
                    lock.notifyAll();
                }
            }
        });
        synchronized (lock) {
            try {
                lock.wait(2200);
            } catch (InterruptedException ignored) {}
        }
        if (!ok[0]) {
            ws.cancel();
        }
        return ok[0];
    }

    private boolean canOpenTcp(SocketFactory sf, String ip, int port) {
        try (Socket sock = sf.createSocket()) {
            sock.connect(new InetSocketAddress(InetAddress.getByName(ip), port), 2000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public void startRecording(float gainDb, RecordingStreamCallback callback) {
        if (!connected || recording.get()) return;
        recording.set(true);
        finishReported.set(false);
        synchronized (recordedSamples) {
            recordedSamples.clear();
        }
        float gainLinear = (float) Math.pow(10.0, gainDb / 20.0);

        if (activeProtocol == Esp32Config.PROTOCOL_WEBSOCKET) {
            startWebSocketRecording(gainLinear, callback);
        } else if (activeProtocol == Esp32Config.PROTOCOL_HTTP_STREAM) {
            startHttpRecording(gainLinear, callback);
        } else {
            startTcpRecording(gainLinear, callback);
        }
    }

    private void startWebSocketRecording(float gainLinear, RecordingStreamCallback callback) {
        SocketFactory sf = boundWifiNetwork != null ? boundWifiNetwork.getSocketFactory() : SocketFactory.getDefault();
        OkHttpClient client = buildClient(sf, 4000);
        Request req = new Request.Builder().url("ws://" + activeIp + ":" + activeConfig.port + "/ws").build();
        liveWebSocket = client.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                webSocket.send("START");
            }

            @Override
            public void onMessage(WebSocket webSocket, ByteString bytes) {
                if (!recording.get()) return;
                byte[] raw = bytes.toByteArray();
                appendAndNotify(raw, raw.length, gainLinear, callback);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                finishRecording(false, null, callback);
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                if (recording.get()) {
                    finishRecording(true, "ESP32-S3 stream closed: " + t.getMessage(), callback);
                }
            }
        });
    }

    private void startHttpRecording(float gainLinear, RecordingStreamCallback callback) {
        streamThread = new Thread(() -> {
            SocketFactory sf = boundWifiNetwork != null ? boundWifiNetwork.getSocketFactory() : SocketFactory.getDefault();
            OkHttpClient client = buildClient(sf, 4000);
            int httpPort = activeConfig.port == 81 ? 80 : activeConfig.port;

            try {
                // Tell ESP32-S3 to begin capturing
                try (Response ignored = client.newCall(new Request.Builder()
                        .url("http://" + activeIp + ":" + httpPort + "/start").build()).execute()) {}

                // Prefer live /stream endpoint
                Request streamReq = new Request.Builder()
                        .url("http://" + activeIp + ":" + httpPort + "/stream").build();
                try (Response resp = client.newCall(streamReq).execute()) {
                    if (resp.isSuccessful() && resp.body() != null) {
                        InputStream is = resp.body().byteStream();
                        byte[] buf = new byte[1024];
                        int n;
                        while (recording.get() && (n = is.read(buf)) != -1) {
                            if (n > 0) appendAndNotify(buf, n, gainLinear, callback);
                        }
                        finishRecording(false, null, callback);
                        return;
                    }
                }

                // Fallback: buffered record on ESP32 until stop, then fetch /audio.wav
                while (recording.get()) {
                    Thread.sleep(100);
                }
                try (Response stopResp = client.newCall(new Request.Builder()
                        .url("http://" + activeIp + ":" + httpPort + "/stop").build()).execute()) {}
                try (Response wavResp = client.newCall(new Request.Builder()
                        .url("http://" + activeIp + ":" + httpPort + "/audio.wav").build()).execute()) {
                    if (wavResp.isSuccessful() && wavResp.body() != null) {
                        float[] wav = WavIO.readWavStreamAs16kMono(wavResp.body().byteStream());
                        for (int i = 0; i < wav.length; i++) {
                            wav[i] = Math.max(-1f, Math.min(1f, wav[i] * gainLinear));
                        }
                        synchronized (recordedSamples) {
                            for (float v : wav) recordedSamples.add(v);
                        }
                        finishRecording(false, null, callback);
                    } else {
                        finishRecording(true, "Failed to download WAV from ESP32-S3", callback);
                    }
                }
            } catch (Exception e) {
                finishRecording(true, "ESP32-S3 HTTP error: " + e.getMessage(), callback);
            }
        }, "esp32-http-rec");
        streamThread.start();
    }

    private void startTcpRecording(float gainLinear, RecordingStreamCallback callback) {
        streamThread = new Thread(() -> {
            SocketFactory sf = boundWifiNetwork != null ? boundWifiNetwork.getSocketFactory() : SocketFactory.getDefault();
            try (Socket sock = sf.createSocket()) {
                liveTcpSocket = sock;
                sock.connect(new InetSocketAddress(InetAddress.getByName(activeIp), activeConfig.port), 3000);
                OutputStream os = sock.getOutputStream();
                os.write("START\n".getBytes());
                os.flush();

                InputStream is = sock.getInputStream();
                byte[] buf = new byte[1024];
                int n;
                while (recording.get() && (n = is.read(buf)) != -1) {
                    if (n > 0) appendAndNotify(buf, n, gainLinear, callback);
                }
                try {
                    os.write("STOP\n".getBytes());
                    os.flush();
                } catch (IOException ignored) {}
                finishRecording(false, null, callback);
            } catch (Exception e) {
                if (recording.get()) {
                    finishRecording(true, "ESP32-S3 TCP error: " + e.getMessage(), callback);
                } else {
                    finishRecording(false, null, callback);
                }
            } finally {
                liveTcpSocket = null;
            }
        }, "esp32-tcp-rec");
        streamThread.start();
    }

    private void appendAndNotify(byte[] buf, int len, float gainLinear, RecordingStreamCallback callback) {
        boolean use8Bit;
        if (activeConfig.sampleFormat == Esp32Config.FORMAT_PCM_8BIT_ADC) {
            use8Bit = true;
        } else if (activeConfig.sampleFormat == Esp32Config.FORMAT_PCM_16BIT) {
            use8Bit = false;
        } else {
            // Auto-detect: 8-bit unsigned ADC chunks are odd or mostly centered near 128 without 0x00 high-byte pairing
            use8Bit = false;
        }

        float[] chunk = WavIO.decodePcmBytes(buf, len, use8Bit);
        double sq = 0;
        for (int i = 0; i < chunk.length; i++) {
            float s = Math.max(-1f, Math.min(1f, chunk[i] * gainLinear));
            chunk[i] = s;
            sq += s * s;
        }
        double totalSec;
        synchronized (recordedSamples) {
            for (float v : chunk) recordedSamples.add(v);
            totalSec = recordedSamples.size() / (double) AudioDSP.SR;
        }
        float rms = (float) Math.sqrt(sq / Math.max(1, chunk.length));
        float db = (float) Math.max(-60.0, 20.0 * Math.log10(rms + 1e-6) + 60.0);
        mainHandler.post(() -> callback.onSamplesReceived(chunk, totalSec, db));
    }

    public void stopRecording(RecordingStreamCallback callback) {
        if (!recording.getAndSet(false)) return;
        if (liveWebSocket != null) {
            try {
                liveWebSocket.send("STOP");
                liveWebSocket.close(1000, "done");
            } catch (Exception ignored) {}
            liveWebSocket = null;
            finishRecording(false, null, callback);
        }
        if (liveTcpSocket != null) {
            try {
                liveTcpSocket.close();
            } catch (Exception ignored) {}
        }
    }

    private void finishRecording(boolean isErr, String msg, RecordingStreamCallback callback) {
        recording.set(false);
        if (finishReported.getAndSet(true)) return;
        float[] out;
        synchronized (recordedSamples) {
            out = new float[recordedSamples.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = recordedSamples.get(i);
            }
        }
        mainHandler.post(() -> callback.onRecordingFinished(out, isErr && out.length == 0, msg));
    }

    public void disconnect(ConnectionCallback callback) {
        recording.set(false);
        connected = false;
        if (liveWebSocket != null) {
            liveWebSocket.cancel();
            liveWebSocket = null;
        }
        if (liveTcpSocket != null) {
            try { liveTcpSocket.close(); } catch (Exception ignored) {}
            liveTcpSocket = null;
        }
        releaseSoftApCallback();
        boundWifiNetwork = null;
        if (callback != null) {
            mainHandler.post(callback::onDisconnected);
        }
    }

    private void releaseSoftApCallback() {
        if (softApCallback != null && connMgr != null) {
            try {
                connMgr.unregisterNetworkCallback(softApCallback);
            } catch (Exception ignored) {}
            softApCallback = null;
        }
    }

    private void postConnected(ConnectionCallback cb, String info, String ip, int proto) {
        mainHandler.post(() -> cb.onConnected(info, ip, proto));
    }

    private void postFail(ConnectionCallback cb, String reason) {
        connected = false;
        mainHandler.post(() -> cb.onConnectionFailed(reason));
    }
}
