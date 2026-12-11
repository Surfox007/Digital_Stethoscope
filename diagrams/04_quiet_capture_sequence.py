"""Quiet-capture protocol between the Android app and the ESP32-S3 (sequence diagram)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from matplotlib.lines import Line2D
from _kit import Diagram, BLUE, NAVY

d = Diagram(7.6, 8.45)
AX, EX = 1.85, 5.75
TOP, BOT = 0.75, 8.25

app = d.box(AX, 0.45, 2.4, 0.56, "Android app", bold=True)
esp = d.box(EX, 0.45, 2.4, 0.56, "ESP32-S3", kind="hw", bold=True)
for x in (AX, EX):
    d.ax.add_line(Line2D([x, x], [TOP, BOT], color="#94A3B8", lw=1.2, ls=(0, (5, 3)), zorder=1))

# "time" axis on the far left
d.edge([(0.25, 1.0), (0.25, 7.9)], color="#94A3B8", lw=1.1)
d.note(0.45, 4.45, "time", rotation=90)

MID = (AX + EX) / 2


def msg(y, text, to_esp=True, dashed=False, end=None):
    a, b = (AX, EX) if to_esp else (EX, AX)
    if end is not None:
        b = end
    d.edge([(a, y), (b, y)], dashed=dashed, label=text, lpos=((a + b) / 2, y - 0.2), lva="center")


msg(1.25, "open WebSocket  ws://192.168.4.1:81/ws")
msg(1.85, "CAPTURE 20")
msg(2.45, "CAPTURING 20.00", to_esp=False)

rec = d.box(EX, 3.65, 2.7, 1.5, "Recording 20 s into RAM",
            "Wi-Fi silent (TX −1 dBm)\nno packets sent", kind="hw")
tmr = d.box(AX, 3.35, 2.5, 0.9, "Local 20 s timer", "progress shown on screen")
msg(4.15, "STOP (optional)", dashed=True, end=rec.left)

msg(4.95, "DONE <samples> <overflows>", to_esp=False)
for i, y in enumerate((5.6, 5.75, 5.9)):
    d.edge([(EX, y), (AX, y)])
d.note(MID, 5.36, "binary PCM chunks × N  (4 KB each)", color=NAVY,
       bbox=dict(boxstyle="square,pad=0.12", fc="white", ec="none"))
msg(6.55, "END", to_esp=False)

cls = d.box(AX, 7.1, 2.5, 0.5, "Close socket")
ana = d.box(AX, 7.85, 2.5, 0.6, "Noise removal (U-Net)")

d.save(__file__)
