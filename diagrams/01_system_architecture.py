"""Horizontal system architecture: acquisition hardware (left), Wi-Fi link (mid), Android app (right)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(11.4, 4.9)

# ---- (a) Acquisition Hardware (left lane) ---------------------------------
d.lane(0.1, 0.1, 4.75, 4.8, "ACQUISITION HARDWARE")
SX, PX = 1.22, 3.68

cp = d.box(SX, 0.90, 2.00, 0.56, "Chest piece", "+ acoustic tube", kind="white")
mic = d.box(SX, 1.90, 2.00, 0.62, "INMP441 I2S mic", "24-bit digital", kind="hw")
esp = d.box(SX, 3.55, 2.00, 1.15, "ESP32-S3", "I2S GPIO 4/5/6\n16 kHz PCM16", kind="hw", bold=True)
d.edge([cp.b(), mic.t()], label="sound", lpos=(SX + 0.08, (cp.bottom + mic.top) / 2), lha="left")
d.edge([mic.b(), esp.t()], label="I2S", lpos=(SX + 0.08, (mic.bottom + esp.top) / 2), lha="left")

chg = d.box(PX, 0.90, 1.80, 0.56, "CA-033-T", "USB-C charger", kind="hw")
bat = d.box(PX, 1.75, 1.80, 0.48, "2× Li-Po cells", kind="hw")
sw = d.box(PX, 2.52, 1.80, 0.46, "Slide switch", kind="hw")
buck = d.box(PX, 3.55, 1.80, 0.62, "LM2596 buck", "5 V output", kind="hw")
d.edge([chg.b(), bat.t()])
d.edge([bat.b(), sw.t()])
d.edge([sw.b(), buck.t()])
d.edge([buck.l(), (esp.right, 3.55)], label="5 V", lpos=((esp.right + buck.left) / 2, 3.38))

# ---- (b) Wireless Link (middle lane) --------------------------------------
d.lane(4.95, 0.1, 7.25, 4.8, "WIRELESS LINK")
ap = d.box(6.10, 2.45, 2.00, 1.30, "Wi-Fi SoftAP\nSpondon-ESP32S3",
           "192.168.4.1\nws://...:81/ws\n20 s PCM16")

# Route from ESP32-S3 bottom below LM2596 buck to Wireless Link (zero crossings)
d.edge([esp.b(), (SX, 4.50), (4.85, 4.50), (4.85, ap.y), ap.l()],
       label="PCM16", lpos=(4.62, 4.30), lha="right")

# ---- (c) Android App (right lane) -----------------------------------------
d.lane(7.45, 0.1, 11.30, 4.8, "ANDROID APP")
live = d.box(8.45, 1.15, 1.70, 0.68, "Live Audio", "20 s / upload")
dsp = d.box(10.30, 1.15, 1.65, 0.80, "DSP + AI", "U-Net\n(ONNX)")
lib = d.cylinder(10.30, 3.45, 1.80, 0.90, "Library + Pat.", "WAV + JSON")
play = d.box(8.45, 3.45, 1.70, 0.86, "Raw & cleaned", "waveform,\nspec., PPG")

d.edge([ap.r(), (7.35, ap.y), (7.35, live.y), live.l()])
d.edge([live.r(), dsp.l()])
d.edge([dsp.b(), lib.t()], label="WAV", lpos=(10.40, (dsp.bottom + lib.top) / 2), lha="left")
d.edge([lib.l(), play.r()])

d.save(__file__)
