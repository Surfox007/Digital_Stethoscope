package com.spondon.lungdenoiser.audio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Reads & writes mono 16kHz PCM WAV files and decodes raw 8-bit/16-bit ESP32 PCM streams.
 */
public final class WavIO {

    public static final int TARGET_SAMPLE_RATE = 16000;

    private WavIO() {}

    public static float[] readWavAs16kMono(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            return readWavStreamAs16kMono(fis);
        }
    }

    public static float[] readWavStreamAs16kMono(InputStream is) throws IOException {
        BufferedInputStream bis = new BufferedInputStream(is);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = bis.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        byte[] all = baos.toByteArray();
        if (all.length < 44) {
            throw new IOException("Invalid WAV file: too short");
        }
        ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (all[0] != 'R' || all[1] != 'I' || all[2] != 'F' || all[3] != 'F') {
            throw new IOException("Not a RIFF/WAV file");
        }

        int channels = 1;
        int sampleRate = TARGET_SAMPLE_RATE;
        int bitsPerSample = 16;
        int audioFormat = 1;
        int dataOffset = -1;
        int dataSize = 0;

        int pos = 12;
        while (pos + 8 <= all.length) {
            String chunkId = new String(all, pos, 4);
            int chunkSize = bb.getInt(pos + 4);
            int payloadPos = pos + 8;
            if (chunkSize < 0 || payloadPos + chunkSize > all.length) {
                chunkSize = Math.max(0, all.length - payloadPos);
            }
            if ("fmt ".equals(chunkId) && chunkSize >= 16) {
                audioFormat = bb.getShort(payloadPos) & 0xFFFF;
                channels = bb.getShort(payloadPos + 2) & 0xFFFF;
                sampleRate = bb.getInt(payloadPos + 4);
                bitsPerSample = bb.getShort(payloadPos + 14) & 0xFFFF;
            } else if ("data".equals(chunkId)) {
                dataOffset = payloadPos;
                dataSize = chunkSize;
                break;
            }
            pos = payloadPos + chunkSize + (chunkSize & 1);
        }

        if (dataOffset < 0 || dataSize <= 0) {
            throw new IOException("Missing data chunk in WAV");
        }

        int bytesPerSample = Math.max(1, bitsPerSample / 8);
        int frameBytes = bytesPerSample * Math.max(1, channels);
        int totalFrames = dataSize / frameBytes;
        float[] mono = new float[totalFrames];

        for (int i = 0; i < totalFrames; i++) {
            float sum = 0f;
            for (int c = 0; c < channels; c++) {
                int off = dataOffset + i * frameBytes + c * bytesPerSample;
                float val = 0f;
                if (audioFormat == 3 && bitsPerSample == 32 && off + 4 <= all.length) {
                    val = bb.getFloat(off);
                } else if (bitsPerSample == 16 && off + 2 <= all.length) {
                    val = bb.getShort(off) / 32768f;
                } else if (bitsPerSample == 24 && off + 3 <= all.length) {
                    int b0 = all[off] & 0xFF;
                    int b1 = all[off + 1] & 0xFF;
                    int b2 = all[off + 2];
                    int s24 = (b2 << 16) | (b1 << 8) | b0;
                    val = s24 / 8388608f;
                } else if (bitsPerSample == 8 && off < all.length) {
                    val = ((all[off] & 0xFF) - 128) / 128f;
                } else if (bitsPerSample == 32 && off + 4 <= all.length) {
                    val = bb.getInt(off) / 2147483648f;
                }
                sum += val;
            }
            mono[i] = sum / channels;
        }

        if (sampleRate != TARGET_SAMPLE_RATE && sampleRate > 0) {
            mono = resampleLinear(mono, sampleRate, TARGET_SAMPLE_RATE);
        }
        return mono;
    }

    public static float[] resampleLinear(float[] in, int srcRate, int dstRate) {
        if (srcRate == dstRate || in.length == 0) return in;
        double ratio = (double) dstRate / srcRate;
        int outLen = Math.max(1, (int) Math.round(in.length * ratio));
        float[] out = new float[outLen];
        for (int i = 0; i < outLen; i++) {
            double srcPos = i / ratio;
            int idx = (int) Math.floor(srcPos);
            double frac = srcPos - idx;
            float s0 = in[Math.min(idx, in.length - 1)];
            float s1 = in[Math.min(idx + 1, in.length - 1)];
            out[i] = (float) (s0 + frac * (s1 - s0));
        }
        return out;
    }

    public static void writeWav16kMono(File outFile, float[] samples) throws IOException {
        File parent = outFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        int dataLen = samples.length * 2;
        byte[] header = new byte[44];
        ByteBuffer hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        hb.put((byte) 'R').put((byte) 'I').put((byte) 'F').put((byte) 'F');
        hb.putInt(36 + dataLen);
        hb.put((byte) 'W').put((byte) 'A').put((byte) 'V').put((byte) 'E');
        hb.put((byte) 'f').put((byte) 'm').put((byte) 't').put((byte) ' ');
        hb.putInt(16); // PCM
        hb.putShort((short) 1); // linear PCM
        hb.putShort((short) 1); // mono
        hb.putInt(TARGET_SAMPLE_RATE);
        hb.putInt(TARGET_SAMPLE_RATE * 2);
        hb.putShort((short) 2);
        hb.putShort((short) 16);
        hb.put((byte) 'd').put((byte) 'a').put((byte) 't').put((byte) 'a');
        hb.putInt(dataLen);

        byte[] pcm = new byte[dataLen];
        ByteBuffer pb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN);
        for (float s : samples) {
            float clamped = Math.max(-1f, Math.min(1f, s));
            pb.putShort((short) Math.round(clamped * 32767f));
        }

        try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
            bos.write(header);
            bos.write(pcm);
        }
    }

    public static float[] decodePcmBytes(byte[] bytes, int len, boolean is8BitUnsigned) {
        if (is8BitUnsigned) {
            float[] out = new float[len];
            for (int i = 0; i < len; i++) {
                out[i] = ((bytes[i] & 0xFF) - 128) / 128f;
            }
            return out;
        } else {
            int n = len / 2;
            float[] out = new float[n];
            ByteBuffer bb = ByteBuffer.wrap(bytes, 0, n * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < n; i++) {
                out[i] = bb.getShort() / 32768f;
            }
            return out;
        }
    }
}
