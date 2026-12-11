"""Horizontal flowchart of the app process: what the app does with audio after capture."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(11.0, 3.7)

# ---- Row 1: Capture -> Preprocess -> STFT -> U-Net ------------------------
st = d.stadium(1.00, 0.85, 1.70, 0.58, "Audio captured", kind="white")
pre = d.box(3.30, 0.85, 2.25, 0.66, "Preprocess", "DC + 45 Hz high pass")
ft = d.box(6.15, 0.85, 2.35, 0.66, "512-pt STFT", "sqrt Hann, hop 128")
un = d.box(9.20, 0.85, 2.75, 0.66, "U-Net patch mask", "2 s (256×256) patches")

d.edge([st.r(), pre.l()])
d.edge([pre.r(), ft.l()])
d.edge([ft.r(), un.l()])

# ---- Row 2: Band limit -> iSTFT -> Save -> Visualize -> End ---------------
lb = d.box(1.30, 2.75, 2.20, 0.66, "Lung band limit", "70 Hz to 2.5 kHz")
ist = d.box(3.85, 2.75, 2.05, 0.60, "Inverse STFT", "overlap-add + fade")
sv = d.cylinder(6.25, 2.75, 2.05, 0.78, "Save WAV", "to Library")
sh = d.box(8.75, 2.75, 2.30, 0.78, "Show Raw & Cleaned", "waveform, spec., PPG")
en = d.stadium(10.45, 2.75, 0.85, 0.52, "End", kind="white")

ym = 1.72
d.edge([un.b(), (9.20, ym), (1.30, ym), lb.t()])
d.edge([lb.r(), ist.l()])
d.edge([ist.r(), sv.l()])
d.edge([sv.r(), sh.l()])
d.edge([sh.r(), en.l()])

d.save(__file__)
