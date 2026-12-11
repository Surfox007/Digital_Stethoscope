"""Hardware block diagram: INMP441 signal lane and power lane."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(7.9, 6.0)
SX, PX = 1.95, 5.95
Y0, STEP = 0.78, 0.80
W, H1, H2 = 2.75, 0.48, 0.58
GX = 3.95  # gutter between the lanes

d.lane(0.1, 0.1, 3.55, 5.9, "SIGNAL")
d.lane(4.35, 0.1, 7.8, 5.9, "POWER", title_side="right")


def col(x, specs):
    nodes = []
    for i, sp in enumerate(specs):
        main, sub, kw = sp
        y = Y0 + i * STEP
        h = H2 if sub else H1
        nodes.append(d.box(x, y, W, h, main, sub, **kw))
    for a, b in zip(nodes[:-1], nodes[1:]):
        d.edge([a.b(), b.t()])
    return nodes


sig = col(SX, [
    ("Patient's chest", None, dict(kind="white", stadium=True)),
    ("Chest piece & tube", "acoustic coupling", dict(kind="white")),
    ("INMP441 MEMS mic", "24-bit I2S digital", dict(kind="hw")),
    ("I2S bus", "SD:4, SCK:5, WS:6", dict(kind="hw")),
    ("ESP32-S3", "16 kHz PCM16", dict(kind="hw", bold=True)),
    ("Wi-Fi to phone", "20 s WebSocket", dict(kind="process", stadium=True)),
])

pwr = col(PX, [
    ("USB-C 5 V input", None, dict(kind="white", stadium=True)),
    ("CA-033-T charger", None, dict(kind="hw")),
    ("Li-Po pack", "2 × 3.7 V cells", dict(kind="hw")),
    ("Slide switch", None, dict(kind="hw")),
    ("LM2596 buck", "5 V output", dict(kind="hw")),
    ("ESP32-S3 3V3 rail", "powers INMP441 VDD", dict(kind="hw")),
])

mic, vdd = sig[2], pwr[5]
d.edge([vdd.l(), (GX, vdd.y), (GX, mic.y), mic.r()], label="3.3 V", lpos=(GX + 0.15, (mic.y + vdd.y) / 2))
d.labels[-1][0].set_rotation(90)

d.save(__file__)
