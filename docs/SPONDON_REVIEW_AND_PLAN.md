# Spondon: how it works, what is wrong, and the plan

Written 4 Dec 2026 after reading the firmware, the Android code, the report and its figure script.
No code was changed at that time.

**Update, 5 Dec 2026:** superseded. The app now runs a retrained U-Net first, then the band limit, and combines a saved noise profile with it; see the README and the report. Kept as the original review.

**Update, 4 Dec 2026 (later):** Phase 1 firmware fixes and the Phase 3 hiss removal are now in the code (not yet built or tested on the device). The pipeline in section 4 is the old one; the new one is: high-pass, hiss remover (noise profile or automatic), then the U-Net, then a gentle 70 Hz to 2.5 kHz band. See the README.

---

## 1. The whole system in one picture

```
Chest -> chestpiece -> tube -> MAX4466 mic + amplifier -> ESP32-S3 ADC (GPIO 4)
      -> ESP32 Wi-Fi hotspot "Spondon-ESP32S3" -> WebSocket ws://192.168.4.1:81/ws
      -> Android app -> record 20 s -> classifier + U-Net cleaner -> Library / Patients
```

Power: LiPo cells -> slide switch -> LM2596 buck -> ESP32 5 V pin. The mic gets 3.3 V from the ESP32 board.
Charging: CA-033-T USB-C module.

---

## 2. How the ESP32 code works

File: `firmware/spondon_esp32s3_stethoscope/spondon_esp32s3_stethoscope.ino`

1. **Start-up.** It starts the ADC in continuous (DMA) mode on GPIO 4, 32,000 samples per second, 12-bit, 12 dB attenuation (0 to about 3.1 V input range).
2. **Wi-Fi.** It makes its own hotspot, `Spondon-ESP32S3`, password `12345678`, IP `192.168.4.1`.
3. **Two servers.** Port 80 answers `/status` and `/ping`, so the app can check it is alive. Port 81 is a hand-written WebSocket server.
4. **Commands.** The app sends the text `START` or `STOP` over the WebSocket. That flips `isStreaming`.
5. **The main loop** runs forever:
   - Reads up to 512 ADC results from DMA.
   - Averages each pair of samples. 32 kHz becomes 16 kHz.
   - Removes the DC offset (the mic output sits at about half the supply voltage) with a running average.
   - Multiplies by 16 to turn 12-bit numbers into 16-bit audio.
   - Sends 256 samples (16 ms of sound) as one binary WebSocket frame.

### Problems in the firmware

| # | Problem | Why it matters |
|---|---------|----------------|
| F1 | The DC remover uses `dcAccumulator >> 4`. At 16 kHz that is a high-pass filter with a cutoff near **160 Hz**. | Normal breath sounds have most of their energy between 100 and 400 Hz. The firmware throws much of that away before the phone sees it. What is left is thin and hiss-heavy, so you turn the gain up, and the hiss comes up with it. |
| F2 | Only 2 samples are averaged, and there is no analog anti-alias filter on the mic output. | The MAX4466 output has noise far above 8 kHz. Without a filter, that noise folds down into the audio band and sounds like hiss. |
| F3 | `client.write()` can block while Wi-Fi is busy. The DMA buffer only holds 4 frames. | If the loop stalls, samples are lost. Lost samples sound like clicks or crackles. Nothing checks for this. |
| F4 | Wi-Fi transmits at full power, 60 times a second, from the same board that powers the mic. | Wi-Fi bursts pull current spikes on the 3.3 V rail. The mic amplifier hears them as buzz and noise. |
| F5 | Password and SSID are fixed in code. Only one phone can connect. | Fine for a demo. Weak for real use. |

---

## 3. How the Android app works

Package `com.spondon.lungdenoiser`, Java, 4 tabs.

| Tab | What it does | Main file |
|-----|--------------|-----------|
| Tutorial | Front camera with a lung-zone overlay to show where to place the chestpiece. | `ui/TutorialFragment.java`, `ui/AnatomicalGuideOverlayView.java` |
| Live Audio | Connect to ESP32, record 20 s, show waveform and spectrum, run "Remove Noise", play raw or clean. | `ui/LiveAudioFragment.java` (941 lines) |
| Library | List of saved recordings. Play, rename, delete, report with spectrogram, add to patient, import WAV. | `ui/LibraryFragment.java` |
| Patients | Simple patient charts with recordings attached. | `ui/PatientsFragment.java`, `data/AppRepository.java` |

### Connecting (`esp32/Esp32WifiManager.java`)
- It looks for a Wi-Fi network on the phone. If none, it asks Android to join `Spondon-ESP32S3` directly.
- It tries the configured IP, the Wi-Fi gateway, then `192.168.4.1`.
- It tries HTTP, then WebSocket, then raw TCP. With the current firmware, WebSocket is the one that works.
- Each binary frame is turned into numbers from -1 to 1. Your **gain slider** multiplies them here (0 to +20 dB).

### Important: the app gain slider does not help with hiss
The slider is digital. It multiplies the signal **and** the hiss by the same amount. It can only make things louder or clip them. The only gain that improves the signal against ADC noise is the small screw (trimmer pot) on the MAX4466 board.

---

## 4. How the AI model works

There are two small ONNX models in `app/src/main/assets/`:
- `lung_noise_classifier.onnx` (about 100 KB)
- `lung_denoiser_unet.onnx` (about 300 KB)

Both are tiny. That is why they run fast on a phone. They are also limited in what they can learn.

### Step by step (`audio/LungDenoiserEngine.java`, `audio/AudioDSP.java`)
1. **Clean-up.** Remove the average (DC) and apply a 45 Hz high-pass filter to remove handling rumble.
2. **Spectrogram.** Cut the sound into overlapping 32 ms slices (512 samples, step 128). Each slice becomes 257 frequency bins with an FFT. You get a picture: time across, frequency up.
3. **Patches.** Take 256 x 256 squares from that picture (about 2 seconds each, half-overlapping). Each square is log-scaled and normalised, so loudness does not matter.
4. **Classifier.** Each patch goes into the classifier. It returns 3 scores: Normal lung, Noise, Mixed. The app averages them over all patches.
5. **U-Net cleaner.** Each patch also goes into the U-Net. It returns a **mask**: a number from 0 to 1 for every pixel. 1 means "keep this, it is lung sound". 0 means "remove this, it is noise".
6. **Blend.** Overlapping masks are blended smoothly, then multiplied with the original spectrogram.
7. **Back to sound.** An inverse FFT turns the cleaned picture back into audio.
8. **Extra cleaning (`purifyLungSound`).** This is plain DSP, not AI:
   - Estimate a noise floor for each frequency and subtract it.
   - Keep 62 to 625 Hz fully, fade out 656 to 1218 Hz, and **set everything above 1250 Hz to zero**.
   - Apply a 900 Hz low-pass filter.
   - Fade in and out to avoid clicks.
9. **Loudness.** `normalizeSafeForPlayback` boosts the clean track by up to **8 times**.
10. The classifier runs again on the clean track for the "after" score.

### What this means for your hiss
- Hiss you hear on the **raw** track is real hardware noise. The model cannot fix hardware.
- Hiss you hear on the **clean** track cannot be high-frequency hiss, because everything above 1250 Hz is deleted. It is noise inside the lung band that was left behind. The minimum gain of 0.18 in step 8 keeps 18% of the noise in 62 to 590 Hz. Then step 9 can boost it 8 times.
- Cutting above 1250 Hz also removes part of crackles and wheezes. Those are the sounds doctors care about.

### What we do not know
- The training script `../ml_training/train_and_export.py` is **not in this folder**. We cannot see the dataset, the training, or retrain the models.
- The bundled test files are from a dataset, not from your hardware. If the model never saw your hardware's hiss, it may not remove it well.
- Library scores after cleaning are 43 to 52% "Pure lung" on your own recordings. That is weak.

---

## 5. Things you must fix before you submit the report

I am saying this plainly because it can hurt you in a viva or review.

1. **The PPG graph is not measured.** `AudioDSP.generatePpgFromAudio` draws a perfect pulse shape from a formula. There is no PPG sensor in the hardware.
2. **The BPM number is not measured.** `estimateHeartRateBpm` is `66 + loudness x 120`, limited to 60 to 98. It reads loudness, not heartbeats.
3. **The BrPM number is forced between 12 and 26.** Your screenshot shows 26, the upper limit. That usually means the real count was higher or wrong.
4. **The report's result figures are typed in, not measured.** In `report/generate_diagrams.py`, the confusion matrix `[[186, 14], [20, 180]]`, the ROC points, AUC 0.942, the training curves and the 91.5% bars are all fixed numbers. The hiss and spectrogram figures use made-up sine waves and random noise.
5. **The report says "Normal vs Critical".** The app's classifier says "Normal / Noise / Mixed". These are different tasks.
6. **"Positive feedback from registered physicians"** needs real evidence: names or roles, date, what they said.

Fix: either measure the real numbers, or label figures as "illustration" and remove claims you cannot back. Rename "Generated PPG" to "Breathing envelope" and show only what is really computed from the sound.

---

## 6. Why you hear hissing: ranked suspects

Each suspect has a test. Do the tests before changing anything, so you know what actually helped.

| Rank | Suspect | How to test it |
|------|---------|----------------|
| 1 | Mic amplifier gain and ADC noise. The ESP32's built-in ADC is noisy, more so with Wi-Fi on. | Record with the chestpiece lying still in a quiet room. If you still hear hiss, it is electronic. |
| 2 | Firmware high-pass near 160 Hz (F1) removes lung sound, so hiss dominates. | Change one line (see Phase 1). Compare the same chest position before and after. |
| 3 | No anti-alias filter (F2). | Add the RC filter. Record again in the quiet test. |
| 4 | Power noise: Wi-Fi spikes and LM2596 switching ripple on the mic supply. | Run the board from a USB power bank instead of the LM2596. If hiss drops, it is power. |
| 5 | Acoustic leak: air gap between tube and mic. | Seal the joint with hot glue or putty. Tap the chestpiece gently. It should sound strong and clear. |
| 6 | App boosts the clean track up to 8 times. | Turn off `normalizeSafeForPlayback` and listen. |

---

## 7. The plan

Ordered so each phase gives you something you can hear or measure. Phases 1 to 3 cost nothing.

### Phase 0: Measure first (1 evening, free)
1. Add a "Share WAV" button to Library so you can copy raw files to a laptop.
2. Record 4 clips of 10 s each, gain slider at 0 dB:
   - A. Chestpiece on chest, normal breathing.
   - B. Chestpiece still on a table, quiet room.
   - C. Mic unplugged from the tube, covered with a finger.
   - D. Same as B, but powered from a USB power bank.
3. Plot the spectrum of each clip (a short Python script). B, C and D tell us how much hiss is electronic, and how much comes from power.

### Phase 1: Firmware fixes (free)
1. **Fix the DC remover.** Change the `>> 4` to `>> 10` in both places, and change the start value to `2048 << 10`. Cutoff moves from about 160 Hz to about 2.5 Hz. The app already has a proper 45 Hz filter.
2. **Oversample more.** Sample at 64 kHz and average 4 samples (or use a small FIR filter). Averaging 4 instead of 2 lowers random ADC noise by about 3 dB more. The ESP32-S3 continuous ADC can go up to about 83 kHz; check the Espressif docs for your core version.
3. **Lower Wi-Fi power.** Add `WiFi.setTxPower(WIFI_POWER_8_5dBm);` after `softAP`. The phone is close, so this is enough. Fewer current spikes, less noise.
4. **Send bigger packets.** Send 1024 samples (64 ms) per frame, and make the DMA buffer 16 frames. Fewer Wi-Fi bursts and fewer lost samples.
5. **Count lost samples.** Add a frame counter to each packet. The app can then show "dropped audio" if it happens.
6. **Calibrate the ADC.** Use `adc_cali` so readings are linear.

### Phase 2: Small hardware fixes (a few taka of parts you may already have)
1. **Set the MAX4466 screw.** Tap the chestpiece. Turn the screw until the loudest taps reach about half of the screen, not the edges. Then leave the app slider near 0 dB.
2. **RC low-pass on the mic output.** 1 kΩ resistor in series, 47 nF capacitor to ground, at the ESP32 pin. Cutoff about 3.4 kHz. This blocks noise that would fold into the audio (F2).
3. **Clean mic power.** Feed the mic VCC through 100 Ω, with 100 µF and 100 nF capacitors to ground at the mic. This filters Wi-Fi spikes.
4. **Short wires.** Keep the mic signal wire short and away from the LM2596 coil. Twist it with its ground wire.
5. **Seal the tube.** No air gap between the stethoscope tube and the mic capsule.
6. **Check the charger.** You list two 3.7 V cells **in series** (7.4 V). Check that the CA-033-T you bought is a **2-cell (8.4 V)** charger. A 1-cell charger on two series cells is a fire risk and does not balance the cells.

**Optional, costs money:** an I2S digital MEMS microphone such as INMP441 (about 200 to 300 taka). It skips the ESP32's noisy ADC completely. This is the biggest single quality jump if Phases 1 and 2 are not enough.

### Phase 3: App audio fixes (free)
1. **Noise print.** Before each recording, capture 2 seconds with the chestpiece held still. Use that as the noise floor for spectral subtraction. This is how most real denoisers remove steady hiss.
2. **Remove the 0.18 minimum gain**, or lower it to 0.05, so leftover noise is not kept.
3. **Limit the playback boost** to 2 times, not 8.
4. **Keep sound up to 2000 Hz** instead of cutting at 1250 Hz, so crackles and wheezes survive. Offer a "Heart" mode (20 to 200 Hz) and a "Lung" mode (100 to 2000 Hz), like real digital stethoscopes.
5. **Live listening.** Play the sound to the phone's earphones while recording (Android `AudioTrack`). A stethoscope you cannot hear live is hard to place.
6. **Show signal quality.** A clip warning (red when samples hit the edge) and a dropped-audio counter.
7. **Fix the waveform view.** `downsampleWaveform` multiplies by 1.8 and clips, so the graph looks clipped even when the sound is fine. Remove the 1.8.

### Phase 4: Honest numbers (free, needed for the report)
1. Find or rewrite `ml_training/train_and_export.py`. Put it in the repo.
2. Train and test on a real dataset (ICBHI 2017 is free) with a held-out test set. Put the **real** confusion matrix and accuracy in the report.
3. Measure denoising on your own hardware recordings (the Phase 0 clips): noise floor before and after, in dB.
4. Replace the PPG graph with a real breathing envelope. Remove BPM unless you add a real method (heart sounds band 20 to 150 Hz, autocorrelation).
5. Make the report match the app: either a "Normal / Noise / Mixed" classifier, or train a real "Normal / Abnormal" one.

### Phase 5: Better looking, easier app
1. **One big record button** in the middle, with a live level ring around it. Move gain into a small settings sheet.
2. **Step-by-step flow:** Connect -> pick patient -> pick chest spot -> listen live -> record -> clean -> save. Show where you are with a small step bar.
3. **Body map instead of 3 chips.** Tap a spot on a front/back chest drawing. Support more spots (doctors use 6 to 12).
4. **Scrolling spectrogram** during recording instead of the 16 bars. It shows hiss as a grey haze, and breaths as clear bands.
5. **Library cards:** shorter titles, show patient name and chest spot, small waveform preview, before/after toggle. Replace "PURE LUNG 44%" with plain words like "Good quality", "Noisy".
6. **Dark mode** and larger text. The lime palette is fine; use fewer greens at once so the important button stands out.
7. **Connection screen:** a clear status card (searching, connected, streaming) with one "Fix connection" button that opens Wi-Fi settings.
8. **Export:** share WAV and a PDF report for each patient.
9. **Record length:** let the user choose 10, 20 or 30 s.

### Phase 6: Code clean-up (free, lower priority)
- `recordedSamples` is a `List<Float>`. Use a growing `float[]` or `ShortBuffer`. Faster, less memory.
- `streamPreviewBuffer.remove(0)` in a loop is slow. Use a ring buffer.
- Remove the unused HTTP and raw TCP paths, or add them to the firmware. Today they are dead code.
- Split `LiveAudioFragment` (941 lines) into a ViewModel and smaller views.

---

## 8. Suggested order

1. Phase 0 (measure) and Phase 1, step 1 (the one-line DC fix). You will likely hear a difference the same day.
2. Phase 2 hardware fixes, plus the charger check.
3. Phase 3 app audio fixes.
4. Phase 4 honest numbers before the report goes out.
5. Phase 5 and 6 when the sound is good.
