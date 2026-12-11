"""Horizontal U-Net denoiser: encoder (top row), bottleneck (right), decoder (bottom row)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(11.2, 4.4)

XS = [1.05, 2.95, 4.85, 6.75, 8.65]
YT, YB = 0.85, 3.10
BW, BH = 1.40, 0.62

inp = d.stadium(XS[0], YT, 1.55, 0.62, "Input", "1×256×256", kind="white")
CHS = [16, 32, 64, 128]
SZS = [256, 128, 64, 32]

enc, dec = [], []
for c, s, x in zip(CHS, SZS, XS[1:]):
    enc.append(d.box(x, YT, BW, BH, f"Enc · {c}", f"{c}×{s}×{s}"))
    dec.append(d.box(x, YB, BW, BH, f"Dec · {c}", f"{c}×{s}×{s}"))

bot = d.box(10.35, 1.98, 1.25, 1.15, "Bottleneck\n192 ch", "192×16×16")
conv_mask = d.stadium(XS[0], YB, 1.85, 0.70, "Mask 1×256×256", "1×1 conv + sigmoid", kind="ok")

d.edge([inp.r(), enc[0].l()])
for a, b in zip(enc[:-1], enc[1:]):
    d.edge([a.r(), b.l()], label="2×2", lpos=((a.right + b.left) / 2, YT - 0.18))

d.edge([enc[3].r(), (bot.x, YT), bot.t()], label="2×2", lpos=(9.85, YT - 0.18))
d.edge([bot.b(), (bot.x, YB), dec[3].r()], label="up", lpos=(9.85, YB + 0.18))

for a, b in zip(dec[1:][::-1], dec[:-1][::-1]):
    d.edge([a.l(), b.r()], label="up", lpos=((b.right + a.left) / 2, YB + 0.18))
d.edge([dec[0].l(), conv_mask.r()])

for i, (e, dd) in enumerate(zip(enc, dec)):
    lab = "skip" if i == 0 else None
    d.edge([e.b(), dd.t()], label=lab, lpos=(e.x + 0.08, (YT + YB) / 2), lha="left", lcolor="#334155")

d.note(5.6, 4.10, "Block: 2 × (conv 3×3 + BN + ReLU)   ·   Skip: copy + concat   ·   Total parameters: 1.58 M",
       color="#0F172A", fontweight="bold")

d.save(__file__)
