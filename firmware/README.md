# ESP32-S3 firmware

| Folder | Status |
|---|---|
| `spondon_esp32s3_stethoscope/` | Current firmware: 64 kHz sampling with 4x averaging, slow DC blocker, lower Wi-Fi power, live streaming and quiet recording. **Written but not yet tested on the device.** |
| `spondon_esp32s3_stethoscope_original/` | First firmware that the prototype ran. Kept as a fallback. |

**Flash:** Arduino IDE, ESP32 core 3.x, board "ESP32S3 Dev Module". Enable PSRAM if the chip has it (marked N8R2, N16R8, ...) so quiet recording can hold 20 s or more.

**Connect:** Wi-Fi `Spondon-ESP32S3`, password `12345678`, address `192.168.4.1`. WebSocket on port 81: `START` / `STOP` for live audio, `CAPTURE 20` for a 20 s quiet recording.

**Check after flashing:** a 20 s recording timed with a stopwatch reads 20 s in the app, and `http://192.168.4.1/status` shows `"dmaOverflows":0`.

Hardware noise fixes: see `../hardware/HARDWARE_NOISE_FIX.md`.
