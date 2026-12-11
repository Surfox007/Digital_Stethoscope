<p align="center"><img src="branding/spondon_logo.png" width="110" alt="Spondon logo"></p>

<h1 align="center">Spondon: Wireless AI Digital Stethoscope</h1>

<p align="center">CSE 3200 System Development Project · Khulna University of Engineering &amp; Technology<br>
Mehrab Hossen Sakal (2207066) and Md. Abu Sufian (2207072) · Supervisor: Dr. Md. Milon Islam</p>

<p align="center"><b>Start here:</b> open <a href="SHOWCASE.html"><code>SHOWCASE.html</code></a> in any browser. It shows the whole project on one page, works offline, and plays the before and after audio.</p>

---

Spondon turns an ordinary stethoscope into a recording device. An ESP32-S3 and a MAX4466 microphone send lung sounds to an Android phone over Wi-Fi. The app removes the device's electrical hiss with a U-Net trained for this project and keeps the cleaned recordings in a library and patient records. Everything runs offline on the phone.

> A recording and teaching aid. It does not make a diagnosis.

## Results on unseen patients
Tested once on 258 recordings from 37 children who were never used in training.

| Measure | Result |
|---|---|
| Noise removal, input noise at 0 / 5 / 10 dB | Lung band SI-SDR from -5.2 / -0.2 / 4.7 dB to 6.5 / 10.2 / 14.3 dB |
| Gain over the noisy input | 9.6 to 11.7 dB |
| Hiss only (covered microphone) | About 29 dB quieter |
| Time to clean 20 s | About 0.4 s on a laptop processor |

<p align="center">
<img src="ml/outputs/figures/res_real_example.png" width="49%" alt="Real recording before and after cleaning">
<img src="ml/outputs/figures/res_denoising_comparison.png" width="49%" alt="Noise removal comparison">
</p>

## Deliverables
| What | Where |
|---|---|
| Android app | [`release/Spondon-v2.1.apk`](release/) |
| Project report (PDF) | [`release/Spondon_Report.pdf`](release/Spondon_Report.pdf) |
| Report source (LaTeX) | [`report/`](report/) |
| Showcase page | [`SHOWCASE.html`](SHOWCASE.html) |

## Project layout
```
SpondonApp/
├── SHOWCASE.html          one page overview of the whole project (open in a browser)
├── README.md              this file
├── release/               APK and report PDF, ready to hand over
├── report/                report in LaTeX and PDF, figures, generated tables
├── app/                   Android app source (Java), ONNX models, unit tests
├── firmware/              ESP32-S3 firmware, current and original
├── ml/                    denoiser training and evaluation code, results, figures, model
├── diagrams/              11 diagrams and flowcharts (PNG, SVG, source)
├── hardware/              parts list, wiring, photos, hardware noise guide
├── demo_audio/            before and after audio examples
├── branding/              logo
├── docs/                  first design review and improvement plan
├── archive/               older reports, slides and reference material
└── build.gradle, settings.gradle, gradle/, gradlew   Android build files
```
Every folder has its own README.

## How it works
<p align="center">
<img src="diagrams/01_system_architecture.png" width="49%" alt="System architecture">
<img src="diagrams/05_dsp_ml_pipeline.png" width="40%" alt="Pipeline">
</p>

1. **Recording.** The ESP32-S3 samples the microphone and sends the sound over its own Wi-Fi hotspot. In quiet recording mode it records into memory with the radio silent, then sends the whole clip.
2. **Noise removal.** A U-Net trained on SPRSound recordings with realistic electrical noise removes the hiss. The sound is then limited to the lung band, 70 Hz to 2.5 kHz.
3. **Upload.** Any WAV, MP3, M4A, OGG or FLAC file goes through the same steps, so the app works without the hardware.

## Build from source
- **App:** open this folder in Android Studio (JDK 17, SDK 34) and run `app`. `gradle.properties` points `org.gradle.java.home` at Android Studio's JDK on Windows; on another computer remove that line or pass `-Dorg.gradle.java.home=<JDK 17>` to `./gradlew assembleDebug`.
- **Firmware:** see [`firmware/README.md`](firmware/README.md).
- **Denoiser model:** see [`ml/README.md`](ml/README.md).
- **Report:** see [`report/README.md`](report/README.md).

## Status
- **Done:** app built (version 2.1, all 6 unit tests pass), denoiser trained and tested on unseen patients, report complete, diagrams drawn.
- **To do:** try the app on a phone and add screenshots to the report, flash and test the new firmware, fit the hardware noise fixes, evaluate with doctors.
