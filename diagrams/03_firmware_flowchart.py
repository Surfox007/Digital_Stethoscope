"""Horizontal ESP32-S3 INMP441 firmware flowchart (setup, main loop, I2S 20s streaming)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(11.4, 5.30)
LO = 0.16

# ---- Row 1: Setup (left -> right) ------------------------------------------
y0 = 0.50
s = d.stadium(0.75, y0, 1.05, 0.48, "Start", kind="white")
i2s = d.box(2.75, y0, 2.20, 0.62, "Init INMP441 I2S", "16 kHz, 32-bit mono")
ap = d.box(5.65, y0, 2.25, 0.62, "Start Wi-Fi SoftAP", "192.168.4.1")
srv = d.box(8.60, y0, 2.25, 0.62, "Start servers", "HTTP :80, WS :81")
d.edge([s.r(), i2s.l()])
d.edge([i2s.r(), ap.l()])
d.edge([ap.r(), srv.l()])

# ---- Row 2: Main Loop & WS Connection (right -> left) ----------------------
y1 = 1.72
L = d.box(10.05, y1, 2.25, 0.56, "Main loop:\nhandle HTTP")
d1 = d.diamond(7.20, y1, 2.25, 1.04, "WS client\nconnected?")
acc = d.box(4.55, y1, 2.05, 0.62, "Accept client", "WS handshake")
rd = d.box(1.75, y1, 2.25, 0.62, "Poll WS cmds", "START / STOP")

d.edge([srv.b(), (srv.x, 1.12), (10.05, 1.12), L.t()])
d.edge([L.l(), d1.r()])
d.edge([d1.l(), acc.r()], label="no", lpos=((d1.left + acc.right) / 2, y1 - LO))
d.edge([acc.l(), rd.r()])
d.edge([d1.t(), (7.20, 1.12), (1.75, 1.12), rd.t()], label="yes", lpos=(4.55, 0.96))

# ---- Row 3: I2S Read & PCM16 Conversion (left -> right) --------------------
y2 = 2.98
rd_i2s = d.box(1.55, y2, 2.15, 0.62, "Read I2S block", "512 × 32-bit")
dc = d.box(4.30, y2, 2.20, 0.62, "Shift & DC block", ">>14, 1.2 Hz HPF")
sc = d.box(7.05, y2, 2.05, 0.62, "Clamp int16", "512 PCM16")
d2 = d.diamond(9.85, y2, 1.90, 0.92, "Streaming\nactive?")

d.edge([rd.b(), (1.75, 2.35), (1.55, 2.35), rd_i2s.t()])
d.edge([rd_i2s.r(), dc.l()])
d.edge([dc.r(), sc.l()])
d.edge([sc.r(), d2.l()])

# ---- Row 4: WebSocket Streaming & 20s Stop (right -> left) -----------------
y3 = 4.28
send = d.box(7.05, y3, 2.55, 0.64, "Send WS binary", "1024 B (32 ms); +=512")
d3 = d.diamond(3.95, y3, 1.85, 0.92, "20 s\nreached?")
stop = d.box(1.45, y3, 1.95, 0.56, "Close WS cleanly")

d.edge([d2.b(), (9.85, y3), send.r()], label="yes", lpos=(10.02, 3.85), lha="left")
d.edge([send.l(), d3.r()])
d.edge([d3.l(), stop.r()], label="yes", lpos=((d3.left + stop.right) / 2, y3 - LO))

# ---- Clean return lane to Main Loop (along right edge & bottom) ------------
RX = 11.20
YB = 5.08
d.edge([d2.r(), (RX, y2), (RX, y1), L.r()], label="no", lpos=(10.95, 2.35), lha="right")
d.edge([d3.b(), (3.95, YB), (RX, YB), (RX, y2)], head=False, label="no", lpos=(4.14, 4.92), lha="left")
d.edge([stop.b(), (1.45, YB), (3.95, YB)], head=False)
d.dot(3.95, YB)
d.dot(RX, y2)

d.save(__file__)
