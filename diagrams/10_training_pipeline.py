"""Horizontal training pipeline for the U-Net denoiser."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(11.0, 4.4)

# ---- Row 1: Data preparation (left -> right) -------------------------------
db = d.cylinder(1.05, 0.85, 1.80, 0.80, "SPRSound DB", "1,949 rec · 8 kHz")
dp = d.box(3.10, 0.85, 1.60, 0.62, "Drop Poor", "177 removed")
rs = d.box(5.00, 0.85, 1.70, 0.56, "Resample 16 kHz")
sp = d.box(7.10, 0.85, 1.95, 0.86, "Split 70 / 15 / 15", "by patient (37 test)")
nz = d.box(9.45, 0.85, 1.90, 0.86, "Clean + noise", "hum, buzz, −5..20 dB")

d.edge([db.r(), dp.l()])
d.edge([dp.r(), rs.l()])
d.edge([rs.r(), sp.l()])
d.edge([sp.r(), nz.l()])

# ---- Row 2: Training -> Validation -> Test -> Export -> App ----------------
tu = d.box(1.05, 2.90, 1.75, 0.66, "Train U-Net", "compressed L1")
pk = d.box(3.15, 2.90, 1.75, 0.66, "Select pipeline", "validation set")
ev = d.box(5.30, 2.90, 1.80, 0.66, "Evaluate once", "held-out test set")
ox = d.box(7.45, 2.90, 1.70, 0.60, "Export ONNX", "opset 17")
an = d.stadium(9.55, 2.90, 1.75, 0.66, "Android assets", "ORT Mobile", kind="ok")

ym = 1.82
d.edge([nz.b(), (9.45, ym), (1.05, ym), tu.t()])
d.edge([tu.r(), pk.l()])
d.edge([pk.r(), ev.l()])
d.edge([ev.r(), ox.l()])
d.edge([ox.r(), an.l()])

# Route test set dashed shortcut around the top and right to Evaluate bottom (zero crossings)
d.edge([sp.t(), (7.10, 0.15), (10.72, 0.15), (10.72, 3.88), (5.30, 3.88), ev.b()], dashed=True,
       label="test set (held out)", lpos=(8.0, 3.72))

d.save(__file__)
