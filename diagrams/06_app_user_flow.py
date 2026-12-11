"""Horizontal user flow through the Spondon Android app (without quiet mode)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(10.2, 4.7)

# ---- Row 1: Acquisition (left -> right) ------------------------------------
op = d.stadium(0.85, 1.05, 1.4, 0.52, "Open app", kind="white")
dev = d.diamond(2.65, 1.05, 1.95, 1.05, "Device\navailable?")
d.edge([op.r(), dev.l()])

con = d.box(4.85, 0.52, 1.95, 0.52, "Connect ESP32", kind="hw")
pos = d.box(7.15, 0.52, 1.95, 0.52, "Chest position")
rec = d.box(9.35, 0.52, 1.65, 0.58, "Record 20 s", "16 kHz PCM16", kind="hw")
d.edge([dev.t(), (2.65, 0.52), con.l()], label="yes", lpos=(3.20, 0.34))
d.edge([con.r(), pos.l()])
d.edge([pos.r(), rec.l()])

up = d.box(5.95, 1.62, 2.5, 0.58, "Upload audio file", "or bundled sample")
d.edge([dev.b(), (2.65, 1.62), up.l()], label="no", lpos=(4.00, 1.44))

# ---- Row 2: Processing & Storage (left -> right) ---------------------------
cap = d.box(1.15, 2.92, 1.9, 0.52, "Captured audio")
rm = d.box(3.45, 2.92, 2.0, 0.60, "Remove noise", "U-Net, on device")
vis = d.box(6.00, 2.92, 2.4, 0.60, "Raw & Cleaned", "Waveform, Spec., PPG")
sv = d.cylinder(8.85, 2.92, 2.1, 0.66, "Saved to Library")

ym = 2.22
d.line([rec.b(), (9.35, ym), (1.15, ym)])
d.edge([(1.15, ym), cap.t()])
d.line([up.b(), (5.95, ym)])
d.dot(5.95, ym)

d.edge([cap.r(), rm.l()])
d.edge([rm.r(), vis.l()])
d.edge([vis.r(), sv.l()])

# ---- Row 3: Patient assignment & end ---------------------------------------
asg = d.diamond(2.65, 4.02, 1.70, 0.96, "Assign to\npatient?")
pt = d.box(4.85, 4.02, 1.75, 0.50, "Patient chart")
lb = d.box(7.00, 4.02, 1.75, 0.50, "Stay in Library")
end = d.stadium(9.20, 4.02, 1.95, 0.52, "Play / view report", kind="white")

d.edge([sv.b(), (8.85, 3.48), (0.45, 3.48), (0.45, 4.02), asg.l()])
d.edge([asg.r(), pt.l()], label="yes", lpos=(3.72, 3.84))
d.edge([asg.b(), (2.65, 4.58), (7.00, 4.58), lb.b()], label="no", lpos=(4.85, 4.44))
d.edge([pt.r(), lb.l()], head=False)
d.edge([lb.r(), end.l()])

d.save(__file__)
