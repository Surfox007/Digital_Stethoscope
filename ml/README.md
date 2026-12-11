# Machine learning

Training and evaluation of the U-Net denoiser used by the app.

| Model | Task | Size | Test result |
|---|---|---|---|
| U-Net denoiser | Removes electrical noise from lung sounds | 1.58 M parameters, 6 MB | Lung band SI-SDR from -0.2 dB to 10.2 dB at 5 dB input noise; 9.6 to 11.7 dB gain from 0 to 10 dB |

Data: SPRSound (children's breath sounds), 1,772 usable recordings, split by patient into train, validation and test (no child in two sets). Training adds synthetic electrical noise: white, pink, brown and tilted noise, 50/60 Hz hum and a Wi-Fi like buzz.

## Run order
```bash
python prepare_data.py        # SPRSound -> 16 kHz, split by patient
python train_denoiser.py      # U-Net denoiser
python export_onnx.py         # ONNX export, copied into app/src/main/assets
python select_pipeline.py     # choose the cleaning steps on the validation set
python evaluate.py            # one-time test-set evaluation -> outputs/results.json
python make_figures.py        # result figures
python make_extra_results.py  # real recording example, timing
python make_report_tables.py  # LaTeX tables and numbers for the report
```
Dataset location: `$SPONDON_DATA/sprsound/` (default `../../spondon_data`). Packages: torch, numpy, scipy, pyarrow, soundfile, onnx, onnxruntime, matplotlib.

## Code
| File | Purpose |
|---|---|
| `common.py` | Settings and features; must match the app's `AudioDSP.java` |
| `noise.py` | Synthetic electrical noise (hiss, hum, Wi-Fi buzz) |
| `models.py` | U-Net definition |
| `data.py` | Loading, cropping and mixing |
| `app_pipeline.py` | Exact Python copy of the app's cleaning, plus a classical spectral suppression baseline for comparison |

## outputs/
| Item | Contents |
|---|---|
| `results.json` | Test-set results used in the report |
| `pipeline_selection_val.json` | Validation comparison used to choose the cleaning steps |
| `extra_results.json`, `dataset_split.json` | Timing and size, data split |
| `figures/` | Result charts used in the report |
| `logs/` | Training and evaluation logs |
| `denoiser_best.pt`, `lung_denoiser_unet.onnx` | Trained weights and exported model |
| `denoiser_history.json` | Training curve |
| `old_models/` | Models from the first version of the app |
