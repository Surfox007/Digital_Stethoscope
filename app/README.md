# Android app

Java app for Android 8.0 and newer (API 26 to 34). Open the **project root** (the folder above this one) in Android Studio and run the `app` configuration.

## Screens
| Tab | What it does |
|---|---|
| Tutorial | Camera view with a chest overlay that shows where to place the chest piece |
| Live Audio | Connect the device or upload a file, choose the chest position, record (live or quiet), remove noise, play the raw and cleaned sound |
| Library | Play, compare raw and cleaned sound, view the spectrogram report, rename, delete, assign to a patient |
| Patients | Simple patient records with their recordings |

## Source layout (`src/main/java/com/spondon/lungdenoiser/`)
| Folder | Main files |
|---|---|
| `audio/` | `LungDenoiserEngine` (runs the U-Net denoiser), `AudioDSP` (filters, STFT, lung band limit, breathing envelope), `WavIO`, `AudioFileDecoder`, `AudioPlayerManager` |
| `esp32/` | `Esp32WifiManager` (Wi-Fi, live stream and quiet recording), `Esp32Config` |
| `ui/` | The four tabs, dialogs, graph views (`AcousticGraphView`, `BreathEnvelopeView`, `SpectrogramView`) |
| `data/` | `AppRepository` (recordings, patients, settings) |
| `model/` | `RecordingItem`, `DenoiseResult`, `PatientRecord` |

`src/main/assets/` holds the denoiser model `lung_denoiser_unet.onnx` (produced by `ml/export_onnx.py`).

## Tests
`src/test/java/.../AudioDspAndOnnxTest.java` has 6 unit tests (signal processing, lung band limit, breathing rate, WAV files, the ONNX denoiser). Run with `./gradlew testDebugUnitTest`.
