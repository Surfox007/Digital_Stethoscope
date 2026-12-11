package com.spondon.lungdenoiser.esp32;

public class Esp32Config {
    public static final int PROTOCOL_AUTO = 0;
    public static final int PROTOCOL_WEBSOCKET = 1;
    public static final int PROTOCOL_HTTP_STREAM = 2;
    public static final int PROTOCOL_RAW_TCP = 3;

    public static final int FORMAT_AUTO = 0;
    public static final int FORMAT_PCM_16BIT = 1;
    public static final int FORMAT_PCM_8BIT_ADC = 2;

    public String hostIp = "192.168.4.1";
    public int port = 81;
    public String apSsid = "Stethoscope-ESP32S3";
    public String apPassword = "12345678";
    public int protocol = PROTOCOL_AUTO;
    public int sampleFormat = FORMAT_AUTO;
}
