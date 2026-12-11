"""Horizontal signal-processing and AI pipeline inside the app."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(10.0, 4.1)

# ---- Row 1: Input -> Preprocessing -> STFT -> U-Net ------------------------
raw = d.stadium(1.15, 0.85, 2.0, 0.66, "Raw audio", "16 kHz PCM16 / file", kind="white")
hp = d.box(3.60, 0.85, 2.1, 0.66, "DC + 45 Hz HPF", "2nd-ord. Butterworth")
st = d.box(6.05, 0.85, 2.0, 0.66, "512-pt STFT", "sqrt Hann, hop 128")
un = d.box(8.60, 0.85, 2.45, 0.74, "U-Net patch mask", "256×256, 50% overlap")

d.edge([raw.r(), hp.l()])
d.edge([hp.r(), st.l()])
d.edge([st.r(), un.l()])

# ---- Row 2: Band limit -> iSTFT -> Cleaned -> Outputs ----------------------
bd = d.box(1.25, 2.95, 2.15, 0.74, "Lung band limit", "70 Hz–1.8 kHz\n0 above 2.5 kHz")
ist = d.box(3.80, 2.95, 2.05, 0.68, "Inverse STFT", "overlap-add + fade")
cl = d.box(6.20, 2.95, 1.95, 0.58, "Cleaned audio")

lib = d.cylinder(8.80, 2.30, 2.2, 0.72, "Library", "WAV + spec. + PPG")
pb = d.box(8.80, 3.45, 2.2, 0.64, "Playback & visuals", "Raw & Cleaned views")

ym = 1.78
d.edge([un.b(), (8.60, ym), (1.25, ym), bd.t()])
d.edge([bd.r(), ist.l()])
d.edge([ist.r(), cl.l()])

d.edge([cl.r(), (7.45, 2.95), (7.45, 2.30), lib.l()])
d.edge([(7.45, 2.95), (7.45, 3.45), pb.l()])
d.dot(7.45, 2.95)

d.save(__file__)
