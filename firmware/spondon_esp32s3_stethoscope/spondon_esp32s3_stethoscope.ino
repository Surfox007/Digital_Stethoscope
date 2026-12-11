/*
 * Spondon ESP32-S3 Digital Stethoscope Firmware (INMP441 I2S Microphone)
 *
 * Hardware: ESP32-S3 + INMP441 I2S MEMS microphone
 *   - I2S_SD  (DOUT) -> GPIO 4
 *   - I2S_SCK (BCLK) -> GPIO 5
 *   - I2S_WS  (LRCLK)-> GPIO 6
 *   - L/R            -> GND (Left channel)
 *   - VDD            -> 3.3V, GND -> GND
 *
 * No external Arduino libraries required. Uses ESP32 Arduino Core 3.x built-ins:
 *   WiFi.h, WebServer.h, ESP_I2S.h, SHA1Builder.h, base64.h
 *
 * Endpoints (matches Spondon Android App default config):
 *   - SoftAP Wi-Fi : SSID "Spondon-ESP32S3", Pass "12345678", IP 192.168.4.1
 *   - HTTP Status  : http://192.168.4.1:80/status and /ping
 *   - WebSocket    : ws://192.168.4.1:81/ws
 *       App sends "START" -> ESP32 streams 20 s of 16 kHz 16-bit mono PCM binary frames
 *       App sends "STOP"  -> ESP32 stops streaming immediately
 */

#include <WiFi.h>
#include <WebServer.h>
#include <ESP_I2S.h>
#include <SHA1Builder.h>
#include <base64.h>

// SoftAP Wi-Fi credentials (match the Spondon Android app default config)
const char* AP_SSID = "Spondon-ESP32S3";
const char* AP_PASS = "12345678";

// INMP441 I2S pins (matching tested esp32_code_file.ino)
#define I2S_SD   4
#define I2S_SCK  5
#define I2S_WS   6

#define SAMPLE_RATE_HZ   16000
#define RECORD_SECONDS   20
#define TARGET_SAMPLES   ((uint32_t)SAMPLE_RATE_HZ * RECORD_SECONDS)
#define BUFFER_LEN       512  // 32 ms per WebSocket binary frame (1024 bytes)

// DC blocker: one-pole high-pass (~1.2 Hz cutoff) to remove any residual digital DC offset
#define DC_ALPHA         (1.0f / 2048.0f)

I2SClass i2s;
WebServer httpServer(80);
WiFiServer wsTcpServer(81);
WiFiClient wsClient;
bool wsHandshakeDone = false;

volatile bool isStreaming = false;
uint32_t samplesSent = 0;
float dcEstimate = 0.0f;

int32_t rawBuffer[BUFFER_LEN];
int16_t pcmBuffer[BUFFER_LEN];

// WebSocket handshake helper: builds the accept key required by RFC 6455
static String computeWebSocketAccept(const String& key) {
    String concat = key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"; // standard WebSocket GUID
    SHA1Builder sha1;
    sha1.begin();
    sha1.add((const uint8_t*)concat.c_str(), concat.length());
    sha1.calculate();
    uint8_t digest[20];
    sha1.getBytes(digest);
    return base64::encode(digest, 20);
}

// Reads the HTTP upgrade request from the phone and switches the TCP socket to WebSocket
static bool performWebSocketHandshake(WiFiClient& client) {
    String req = "";
    unsigned long t0 = millis();
    // Wait up to 1.5s for the full HTTP header (ends with blank line)
    while (client.connected() && millis() - t0 < 1500) {
        while (client.available()) {
            char c = (char)client.read();
            req += c;
            if (req.endsWith("\r\n\r\n")) break;
        }
        if (req.endsWith("\r\n\r\n")) break;
        delay(2);
    }

    int keyIdx = req.indexOf("Sec-WebSocket-Key:");
    if (keyIdx < 0) keyIdx = req.indexOf("sec-websocket-key:");
    if (keyIdx < 0) return false;

    int lineEnd = req.indexOf("\r\n", keyIdx);
    String clientKey = req.substring(keyIdx + 18, lineEnd);
    clientKey.trim();

    String acceptKey = computeWebSocketAccept(clientKey);
    // Tell the Android app we accept the WebSocket upgrade
    client.print(
        "HTTP/1.1 101 Switching Protocols\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        "Sec-WebSocket-Accept: " + acceptKey + "\r\n\r\n"
    );
    return true;
}

// Wraps raw bytes in a WebSocket frame (opcode 0x2 = binary audio, 0x8 = close)
static void sendWebSocketFrame(WiFiClient& client, uint8_t opcode, const uint8_t* data, size_t len) {
    if (!client.connected()) return;
    uint8_t header[4];
    size_t hdrLen = 0;
    header[0] = 0x80 | (opcode & 0x0F); // FIN=1
    if (len < 126) {
        header[1] = (uint8_t)len;
        hdrLen = 2;
    } else {
        header[1] = 126;
        header[2] = (uint8_t)((len >> 8) & 0xFF);
        header[3] = (uint8_t)(len & 0xFF);
        hdrLen = 4;
    }
    client.write(header, hdrLen);
    if (len > 0) client.write(data, len);
}

static bool waitForBytes(WiFiClient& client, int count) {
    unsigned long t0 = millis();
    while (client.connected() && client.available() < count) {
        if (millis() - t0 > 500) return false;
        delay(1);
    }
    return client.available() >= count;
}

// Checks for incoming START / STOP / Ping / Close commands from the phone
static void pollIncomingWebSocketCommands() {
    if (!wsClient.connected()) {
        if (wsHandshakeDone) {
            isStreaming = false;
            wsHandshakeDone = false;
        }
        return;
    }
    if (wsClient.available() < 2) return;

    // Parse 2-byte WebSocket header (opcode + mask flag + payload length)
    uint8_t b0 = (uint8_t)wsClient.read();
    uint8_t b1 = (uint8_t)wsClient.read();
    uint8_t opcode = b0 & 0x0F;
    bool masked = (b1 & 0x80) != 0;
    size_t payloadLen = b1 & 0x7F;

    if (payloadLen == 126) {
        if (!waitForBytes(wsClient, 2)) return;
        payloadLen = ((size_t)wsClient.read() << 8) | (size_t)wsClient.read();
    } else if (payloadLen == 127) {
        wsClient.stop();
        isStreaming = false;
        return;
    }

    // Client-to-server frames are always masked with 4 bytes; read key to unmask
    uint8_t maskKey[4] = {0, 0, 0, 0};
    if (masked) {
        if (!waitForBytes(wsClient, 4)) return;
        wsClient.readBytes(maskKey, 4);
    }

    String msg = "";
    for (size_t i = 0; i < payloadLen; i++) {
        if (!waitForBytes(wsClient, 1)) break;
        uint8_t ch = (uint8_t)wsClient.read();
        if (masked) ch ^= maskKey[i & 3]; // XOR to unmask each byte
        if (i < 64) msg += (char)ch;
    }

    if (opcode == 0x8) { // Close frame
        sendWebSocketFrame(wsClient, 0x8, nullptr, 0);
        wsClient.stop();
        isStreaming = false;
        wsHandshakeDone = false;
    } else if (opcode == 0x9) { // Ping -> reply with Pong
        sendWebSocketFrame(wsClient, 0xA, (const uint8_t*)msg.c_str(), msg.length());
    } else if (opcode == 0x1) { // Text command from app
        msg.trim();
        if (msg == "START") {
            samplesSent = 0;
            isStreaming = true;
            Serial.println("INMP441 streaming started (20s target)");
        } else if (msg == "STOP") {
            isStreaming = false;
            Serial.printf("INMP441 streaming stopped (%u samples sent)\n", (unsigned)samplesSent);
        }
    }
}

void setup() {
    Serial.begin(115200);
    delay(500);

    // Initialize INMP441 I2S microphone (16 kHz, 32-bit mono, left channel)
    i2s.setPins(I2S_SCK, I2S_WS, -1, I2S_SD);
    if (!i2s.begin(I2S_MODE_STD, SAMPLE_RATE_HZ, I2S_DATA_BIT_WIDTH_32BIT,
                   I2S_SLOT_MODE_MONO, I2S_STD_SLOT_LEFT)) {
        Serial.println("I2S init failed!");
        while (1) delay(1000);
    }
    Serial.println("INMP441 I2S initialized at 16 kHz");

    // Start local Wi-Fi hotspot so the phone connects directly without a router
    WiFi.mode(WIFI_AP);
    WiFi.softAP(AP_SSID, AP_PASS);
    Serial.print("ESP32-S3 AP IP: ");
    Serial.println(WiFi.softAPIP()); // 192.168.4.1

    // HTTP endpoints for checking device status and connection health
    httpServer.on("/status", []() {
        String json = String("{\"device\":\"Spondon-ESP32S3\",\"mic\":\"INMP441\",")
                      + "\"sampleRate\":16000,\"bits\":16,\"recordSec\":" + RECORD_SECONDS + "}";
        httpServer.send(200, "application/json", json);
    });
    httpServer.on("/ping", []() {
        httpServer.send(200, "text/plain", "OK");
    });
    httpServer.begin();

    // Start WebSocket server on port 81 with Nagle disabled for low-latency audio
    wsTcpServer.begin();
    wsTcpServer.setNoDelay(true);
    Serial.println("WebSocket audio server listening on port 81 (/ws)");
}

void loop() {
    // 1. Handle any incoming HTTP /status or /ping requests
    httpServer.handleClient();

    // 2. Accept a new WebSocket client or read START/STOP commands from the current one
    if (!wsClient || !wsClient.connected()) {
        WiFiClient next = wsTcpServer.available();
        if (next) {
            wsClient = next;
            wsClient.setNoDelay(true);
            wsHandshakeDone = performWebSocketHandshake(wsClient);
            if (!wsHandshakeDone) {
                wsClient.stop();
            } else {
                isStreaming = false;
                samplesSent = 0;
                Serial.println("WebSocket client connected");
            }
        }
    } else {
        pollIncomingWebSocketCommands();
    }

    // 3. Read 512 samples from INMP441 (even when idle so DMA buffer never overflows)
    size_t bytesRead = i2s.readBytes((char*)rawBuffer, sizeof(rawBuffer));
    int samples = bytesRead / (int)sizeof(int32_t);
    if (samples <= 0) return;

    // 4. Convert 24-bit I2S audio to 16-bit PCM and remove slow DC offset
    for (int i = 0; i < samples; i++) {
        float s = (float)(rawBuffer[i] >> 14);         // shift 24-bit word down to 16-bit range
        dcEstimate += (s - dcEstimate) * DC_ALPHA;     // track slow DC baseline
        int32_t val = (int32_t)lroundf(s - dcEstimate); // subtract DC offset
        if (val > 32767) val = 32767;
        if (val < -32768) val = -32768;
        pcmBuffer[i] = (int16_t)val;
    }

    // 5. If streaming is active, send 16-bit PCM chunk over WebSocket and stop at 20 s
    if (isStreaming && wsClient.connected() && wsHandshakeDone) {
        uint32_t remaining = TARGET_SAMPLES - samplesSent;
        int toSend = samples;
        if ((uint32_t)toSend > remaining) {
            toSend = (int)remaining;
        }
        if (toSend > 0) {
            sendWebSocketFrame(wsClient, 0x2, (const uint8_t*)pcmBuffer, (size_t)toSend * sizeof(int16_t));
            samplesSent += (uint32_t)toSend;
        }
        if (samplesSent >= TARGET_SAMPLES) {
            isStreaming = false;
            sendWebSocketFrame(wsClient, 0x8, nullptr, 0); // clean WebSocket close after 20 s
            wsClient.stop();
            wsHandshakeDone = false;
            Serial.println("20s recording complete, stream closed");
        }
    }
}
