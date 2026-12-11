#include <WiFi.h>
#include <ESP_I2S.h>

const char *ssid = "Stethoscope";
const char *password = "password";

#define I2S_SD 4
#define I2S_SCK 5
#define I2S_WS 6

#define SAMPLE_RATE 16000
#define DURATION_SEC 15
#define BUFFER_LEN 256

I2SClass i2s;
WiFiServer server(80);

int32_t rawBuffer[BUFFER_LEN];
int16_t pcmBuffer[BUFFER_LEN];

const char INDEX_HTML[] PROGMEM = R"rawliteral(
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Stethoscope Recorder</title>
  <style>
    body { font-family: sans-serif; text-align: center; background: #111; color: #fff; margin: 20px; }
    canvas { width: 100%; max-width: 500px; height: 180px; background: #000; border: 1px solid #2e7d32; border-radius: 8px; }
    button { font-size: 18px; padding: 12px 28px; margin: 16px 0; background: #1b5e20; color: #fff; border: none; border-radius: 6px; cursor: pointer; }
    button:disabled { background: #555; }
    #status { font-size: 16px; color: #81c784; margin-bottom: 10px; }
    audio { width: 100%; max-width: 500px; margin-top: 12px; display: none; }
  </style>
</head>
<body>
  <h2>Stethoscope Recorder</h2>
  <div id="status">Ready</div>
  <canvas id="wave" width="500" height="180"></canvas><br>
  <button id="btn" onclick="startRecord()">Record 15s WAV</button><br>
  <audio id="player" controls></audio>

<script>
const canvas = document.getElementById('wave');
const ctx = canvas.getContext('2d');
const statusEl = document.getElementById('status');
const btn = document.getElementById('btn');
const player = document.getElementById('player');

const TOTAL_BYTES = 16000 * 2 * 15;
let points = new Array(250).fill(0);

function drawWave() {
  ctx.fillStyle = '#000';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.strokeStyle = '#00e676';
  ctx.lineWidth = 2;
  ctx.beginPath();
  const mid = canvas.height / 2;
  const step = canvas.width / points.length;
  for (let i = 0; i < points.length; i++) {
    const y = mid - (points[i] / 32768) * (mid - 8);
    if (i === 0) ctx.moveTo(0, y);
    else ctx.lineTo(i * step, y);
  }
  ctx.stroke();
}
drawWave();

async function startRecord() {
  btn.disabled = true;
  player.style.display = 'none';
  statusEl.textContent = 'Recording... 0.0 / 15.0s';
  points.fill(0);

  const wavChunks = [];
  let headerLeft = 44;
  let audioBytes = 0;
  let leftover = null;

  try {
    const res = await fetch('/record.wav');
    const reader = res.body.getReader();

    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      wavChunks.push(value);

      let offset = 0;
      if (headerLeft > 0) {
        const skip = Math.min(headerLeft, value.length);
        headerLeft -= skip;
        offset = skip;
      }

      if (offset < value.length) {
        let data = value.subarray(offset);
        audioBytes += data.length;

        if (leftover !== null) {
          const merged = new Uint8Array(data.length + 1);
          merged[0] = leftover;
          merged.set(data, 1);
          data = merged;
          leftover = null;
        }
        if (data.length % 2 !== 0) {
          leftover = data[data.length - 1];
          data = data.subarray(0, data.length - 1);
        }

        const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
        for (let i = 0; i < data.length; i += 64) { // Downsample for smooth drawing
          points.push(view.getInt16(i, true));
          if (points.length > 250) points.shift();
        }
        drawWave();

        const sec = Math.min(15, audioBytes / 32000).toFixed(1);
        statusEl.textContent = `Recording... ${sec} / 15.0s`;
      }
    }

    const blob = new Blob(wavChunks, { type: 'audio/wav' });
    const url = URL.createObjectURL(blob);

    player.src = url;
    player.style.display = 'inline-block';

    const a = document.createElement('a');
    a.href = url;
    a.download = 'recording_15s.wav';
    a.click();

    statusEl.textContent = 'Done! Saved recording_15s.wav';
  } catch (e) {
    statusEl.textContent = 'Error: Connection lost';
  }
  btn.disabled = false;
}
</script>
</body>
</html>
)rawliteral";

// wave header creation
void writeWavHeader(WiFiClient &client, uint32_t dataSize)
{
  uint32_t chunkSize = 36 + dataSize;
  uint32_t byteRate = SAMPLE_RATE * 2;
  uint8_t header[44] = {
      'R', 'I', 'F', 'F',
      (uint8_t)(chunkSize), (uint8_t)(chunkSize >> 8), (uint8_t)(chunkSize >> 16), (uint8_t)(chunkSize >> 24),
      'W', 'A', 'V', 'E',
      'f', 'm', 't', ' ', 16, 0, 0, 0, 1, 0, 1, 0,
      (uint8_t)(SAMPLE_RATE), (uint8_t)(SAMPLE_RATE >> 8), (uint8_t)(SAMPLE_RATE >> 16), (uint8_t)(SAMPLE_RATE >> 24),
      (uint8_t)(byteRate), (uint8_t)(byteRate >> 8), (uint8_t)(byteRate >> 16), (uint8_t)(byteRate >> 24),
      2, 0, 16, 0,
      'd', 'a', 't', 'a',
      (uint8_t)(dataSize), (uint8_t)(dataSize >> 8), (uint8_t)(dataSize >> 16), (uint8_t)(dataSize >> 24)};
  client.write(header, 44);
}
// hotspot and the http server
void setup()
{
  Serial.begin(115200);
  delay(1000);
  // set pin
  i2s.setPins(I2S_SCK, I2S_WS, -1, I2S_SD);
  if (!i2s.begin(I2S_MODE_STD, SAMPLE_RATE, I2S_DATA_BIT_WIDTH_32BIT, I2S_SLOT_MODE_MONO, I2S_STD_SLOT_LEFT))
  {
    Serial.println("I2S init failed!");
    while (1)
      ;
  }

  WiFi.softAP(ssid, password);
  Serial.print("Hotspot ready! Open: http://");
  Serial.println(WiFi.softAPIP());
  server.begin();
}

void loop()
{
  // http server accepts the request
  WiFiClient client = server.accept();
  if (!client)
    return;

  String req = client.readStringUntil('\r');
  client.flush();

  if (req.startsWith("GET /record.wav"))
  {
    uint32_t totalBytes = SAMPLE_RATE * 2 * DURATION_SEC;

    client.println("HTTP/1.1 200 OK");
    client.println("Content-Type: audio/wav");
    client.print("Content-Length: ");
    client.println(44 + totalBytes);
    client.println("Connection: close");
    client.println();

    writeWavHeader(client, totalBytes);

    uint32_t bytesSent = 0;
    while (bytesSent < totalBytes && client.connected())
    {
      // taking the sound
      size_t bytesRead = i2s.readBytes((char *)rawBuffer, sizeof(rawBuffer));
      int samples = bytesRead / sizeof(int32_t);

      for (int i = 0; i < samples; i++)
      {
        // conversion of i2s to wav
        int32_t val = rawBuffer[i] >> 14;
        if (val > 32767)
          val = 32767;
        if (val < -32768)
          val = -32768;
        pcmBuffer[i] = (int16_t)val;
      }

      uint32_t chunkBytes = samples * sizeof(int16_t);
      if (bytesSent + chunkBytes > totalBytes)
        chunkBytes = totalBytes - bytesSent;
      client.write((uint8_t *)pcmBuffer, chunkBytes);
      bytesSent += chunkBytes;
    }
  }
  else
  {
    client.println("HTTP/1.1 200 OK");
    client.println("Content-Type: text/html");
    client.println("Connection: close");
    client.println();
    client.print(INDEX_HTML);
  }

  client.stop();
}