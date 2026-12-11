# Spondon diagrams

Each diagram has three files: a Python source (`.py`), a vector `.svg`, and a 300 dpi `.png`.
All sources use the shared helper `_kit.py`. It holds the colours, the shapes, and a layout
checker that reports crossing edges, edges running through boxes, overflowing text, and
labels sitting on lines, and any connector segment that is not horizontal or vertical.

Text sizes (in `_kit.py`): box text 14 pt, second lines 12 pt, edge labels and notes 12 pt.
At 16 cm print width box text comes out at about 10 to 11.5 pt and second lines at about 8.6 to 10 pt. `save()` prints the printed size
of each figure (16 cm wide, at most 23 cm tall).

Rebuild one diagram: `python3 03_firmware_flowchart.py`
Rebuild all: `for f in [01]*.py; do python3 "$f"; done`
(Needs Python 3 and matplotlib. The text is drawn in Arial and saved as outlines in the SVG.)

| Files | Caption |
|---|---|
| `01_system_architecture.*` | System architecture: acquisition hardware (signal and power paths), Wi-Fi SoftAP link, Android app with the on-device U-Net denoiser, Library and playback. |
| `02_hardware_block.*` | Hardware block diagram with a signal lane and a power lane; dashed boxes are the two RC noise fixes. |
| `03_firmware_flowchart.*` | ESP32-S3 firmware flowchart: setup, main loop, command handling, per-sample path, live and quiet modes. |
| `04_quiet_capture_sequence.*` | Quiet capture protocol between the app and the ESP32-S3 (sequence diagram). |
| `05_dsp_ml_pipeline.*` | Signal processing and AI pipeline, from raw audio through the U-Net denoiser to the cleaned lung sound, the Library and playback. |
| `06_app_user_flow.*` | User flow through the Android app, from opening the app to playback and reports. |
| `07_data_flow.*` | Level-1 data flow diagram: external entities, three processes, four data stores. |
| `08_unet_architecture.*` | U-Net denoiser architecture with tensor sizes and skip connections (1.58 M parameters). |
| `10_training_pipeline.*` | Training pipeline for the U-Net denoiser: SPRSound preparation, split by patient, synthetic electrical noise, training, test evaluation, ONNX export. |
| `11_app_process_flowchart.*` | Flowchart of the app process: preprocessing, STFT, U-Net mask, lung band limit, inverse STFT, saving to the Library and showing the cleaned sound. |
| `12_project_gantt.*` | Project Gantt chart, weeks 1 to 14. |
