/*
 * Spondon ESP32-S3 Analog Microphone Wi-Fi Stethoscope Firmware
 * Hardware: ESP32-S3 + Analog Microphone Module (MAX9814 / MAX4466 / Electret on GPIO 4)
 *
 * ZERO external Arduino libraries required! Uses only built-in ESP32 Arduino Core 3.x APIs:
 *   - WiFi.h, WebServer.h, SHA1Builder.h, base64.h, esp_adc/adc_continuous.h
 *
 * Endpoints:
 *   - SoftAP Wi-Fi : SSID "Spondon-ESP32S3", Pass "12345678", IP 192.168.4.1
 *   - HTTP Status  : http://192.168.4.1:80/status & /ping
 *   - WebSocket    : ws://192.168.4.1:81/ws (accepts "START" / "STOP", streams 16kHz 16-bit PCM)
 */

#include <WiFi.h>
#include <WebServer.h>
#include <SHA1Builder.h>
#include <base64.h>
#include "esp_adc/adc_continuous.h"

// SoftAP Wi-Fi Credentials (matches Spondon Android default config)
const char* AP_SSID = "Spondon-ESP32S3";
const char* AP_PASS = "12345678";

// Analog Microphone Pin on ESP32-S3: GPIO 4 = ADC1_CHANNEL_3
#define MIC_ADC_CHANNEL   ADC_CHANNEL_3
#define SAMPLE_RATE_HZ    16000
#define DMA_SAMPLE_HZ     (SAMPLE_RATE_HZ * 2) // 32,000 Hz DMA (>= 20 kHz HW min), 2x oversampled -> 16 kHz
#define FRAME_SAMPLES     256                  // 16 ms audio packet (512 bytes PCM16)
#define DMA_READ_BYTES    (FRAME_SAMPLES * 2 * SOC_ADC_DIGI_RESULT_BYTES)

WebServer httpServer(80);
WiFiServer wsTcpServer(81);
WiFiClient wsClient;
bool wsHandshakeDone = false;

adc_continuous_handle_t adcHandle = nullptr;
volatile bool isStreaming = false;
int32_t dcAccumulator = 2048 << 4;

static String computeWebSocketAccept(const String& key) {
    String concat = key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    SHA1Builder sha1;
    sha1.begin();
    sha1.add((const uint8_t*)concat.c_str(), concat.length());
    sha1.calculate();
    uint8_t digest[20];
    sha1.getBytes(digest);
    return base64::encode(digest, 20);
}

static bool performWebSocketHandshake(WiFiClient& client) {
    String req = "";
    unsigned long t0 = millis();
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
    client.print(
        "HTTP/1.1 101 Switching Protocols\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        "Sec-WebSocket-Accept: " + acceptKey + "\r\n\r\n"
    );
    return true;
}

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

static void pollIncomingWebSocketCommands() {
    if (!wsClient.connected()) {
        if (wsHandshakeDone) {
            isStreaming = false;
            wsHandshakeDone = false;
        }
        return;
    }
    if (wsClient.available() < 2) return;

    uint8_t b0 = (uint8_t)wsClient.read();
    uint8_t b1 = (uint8_t)wsClient.read();
    uint8_t opcode = b0 & 0x0F;
    bool masked = (b1 & 0x80) != 0;
    size_t payloadLen = b1 & 0x7F;

    if (payloadLen == 126) {
        while (wsClient.available() < 2) delay(1);
        payloadLen = ((size_t)wsClient.read() << 8) | (size_t)wsClient.read();
    } else if (payloadLen == 127) {
        // Ignore oversized control frames
        wsClient.stop();
        isStreaming = false;
        return;
    }

    uint8_t maskKey[4] = {0, 0, 0, 0};
    if (masked) {
        while (wsClient.available() < 4) delay(1);
        wsClient.readBytes(maskKey, 4);
    }

    String msg = "";
    for (size_t i = 0; i < payloadLen; i++) {
        while (!wsClient.available() && wsClient.connected()) delay(1);
        uint8_t ch = (uint8_t)wsClient.read();
        if (masked) ch ^= maskKey[i & 3];
        if (i < 64) msg += (char)ch;
    }

    if (opcode == 0x8) { // Close frame
        sendWebSocketFrame(wsClient, 0x8, nullptr, 0);
        wsClient.stop();
        isStreaming = false;
        wsHandshakeDone = false;
    } else if (opcode == 0x9) { // Ping -> Pong
        sendWebSocketFrame(wsClient, 0xA, (const uint8_t*)msg.c_str(), msg.length());
    } else if (opcode == 0x1) { // Text command
        msg.trim();
        if (msg == "START") {
            isStreaming = true;
            Serial.println("Streaming started");
        } else if (msg == "STOP") {
            isStreaming = false;
            Serial.println("Streaming stopped");
        }
    }
}

static void initAdcContinuous() {
    adc_continuous_handle_cfg_t adcConfig = {};
    adcConfig.max_store_buf_size = DMA_READ_BYTES * 4;
    adcConfig.conv_frame_size = DMA_READ_BYTES;
    ESP_ERROR_CHECK(adc_continuous_new_handle(&adcConfig, &adcHandle));

    adc_digi_pattern_config_t adcPattern = {};
    adcPattern.atten = ADC_ATTEN_DB_12;
    adcPattern.channel = MIC_ADC_CHANNEL;
    adcPattern.unit = ADC_UNIT_1;
    adcPattern.bit_width = ADC_BITWIDTH_12;

    adc_continuous_config_t digCfg = {};
    digCfg.pattern_num = 1;
    digCfg.adc_pattern = &adcPattern;
    digCfg.sample_freq_hz = DMA_SAMPLE_HZ;
    digCfg.conv_mode = ADC_CONV_SINGLE_UNIT_1;
    digCfg.format = ADC_DIGI_OUTPUT_FORMAT_TYPE2;
    ESP_ERROR_CHECK(adc_continuous_config(adcHandle, &digCfg));
    ESP_ERROR_CHECK(adc_continuous_start(adcHandle));
}

void setup() {
    Serial.begin(115200);
    initAdcContinuous();

    WiFi.mode(WIFI_AP);
    WiFi.softAP(AP_SSID, AP_PASS);
    Serial.print("ESP32-S3 AP IP: ");
    Serial.println(WiFi.softAPIP()); // 192.168.4.1

    httpServer.on("/status", []() {
        httpServer.send(200, "application/json",
                        "{\"device\":\"Spondon-ESP32S3\",\"sampleRate\":16000,\"bits\":16}");
    });
    httpServer.on("/ping", []() {
        httpServer.send(200, "text/plain", "OK");
    });
    httpServer.begin();

    wsTcpServer.begin();
    wsTcpServer.setNoDelay(true);
    Serial.println("WebSocket audio server listening on port 81 (/ws)");
}

void loop() {
    httpServer.handleClient();

    if (!wsClient || !wsClient.connected()) {
        WiFiClient next = wsTcpServer.available();
        if (next) {
            wsClient = next;
            wsClient.setNoDelay(true);
            wsHandshakeDone = performWebSocketHandshake(wsClient);
            if (!wsHandshakeDone) {
                wsClient.stop();
            } else {
                Serial.println("WebSocket client connected");
            }
        }
    } else {
        pollIncomingWebSocketCommands();
    }

    static uint8_t dmaBuf[DMA_READ_BYTES];
    uint32_t outLen = 0;
    esp_err_t ret = adc_continuous_read(adcHandle, dmaBuf, sizeof(dmaBuf), &outLen, 20);
    if (ret == ESP_OK && outLen > 0 && isStreaming && wsClient.connected() && wsHandshakeDone) {
        int16_t pcmOut[FRAME_SAMPLES];
        int outCount = 0;
        uint32_t numResults = outLen / SOC_ADC_DIGI_RESULT_BYTES;

        // Average pairs of 32 kHz DMA conversions -> exact 16,000 Hz oversampled PCM16
        for (uint32_t i = 0; i + 1 < numResults && outCount < FRAME_SAMPLES; i += 2) {
            const adc_digi_output_data_t* p0 = (const adc_digi_output_data_t*)&dmaBuf[i * SOC_ADC_DIGI_RESULT_BYTES];
            const adc_digi_output_data_t* p1 = (const adc_digi_output_data_t*)&dmaBuf[(i + 1) * SOC_ADC_DIGI_RESULT_BYTES];
            int32_t raw12 = ((int32_t)p0->type2.data + (int32_t)p1->type2.data) >> 1;

            dcAccumulator += (raw12 - (dcAccumulator >> 4));
            int32_t ac = raw12 - (dcAccumulator >> 4);
            int32_t s16 = ac << 4;
            if (s16 > 32767) s16 = 32767;
            if (s16 < -32768) s16 = -32768;
            pcmOut[outCount++] = (int16_t)s16;
        }

        if (outCount > 0) {
            sendWebSocketFrame(wsClient, 0x2, (const uint8_t*)pcmOut, outCount * sizeof(int16_t));
        }
    }
}
