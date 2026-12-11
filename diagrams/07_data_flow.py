"""Level-1 data flow diagram: entities (left), processes (middle), data stores (right)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _kit import Diagram

d = Diagram(8.0, 5.78)
EX, PX, SX = 0.7, 3.15, 6.85
EW, PW, SW = 1.2, 2.0, 2.0
LO = 0.2  # label offset above a horizontal line

d.note(EX, 0.08, "Entities", style="italic", va="top")
d.note(PX, 0.08, "Processes", style="italic", va="top")
d.note(SX, 0.08, "Data stores", style="italic", va="top")

p1 = d.box(PX, 0.95, PW, 0.75, "1  Acquire audio", r=0.18)
p2 = d.box(PX, 2.45, PW, 0.9, "2  Clean audio", r=0.18)
p3 = d.box(PX, 4.75, PW, 1.2, "3  Manage\nrecords", r=0.18)

esp = d.box(EX, 0.8, EW, 0.7, "ESP32\ndevice", kind="hw", r=0.02)
cli = d.box(EX, 4.45, EW, 2.3, "Clinician", kind="white", r=0.02)

d4 = d.cylinder(SX, 0.95, SW, 1.0, "D4  Settings", "ESP32 Wi-Fi config")
d1 = d.cylinder(SX, 2.25, SW, 0.75, "D1  WAV recordings")
d2 = d.cylinder(SX, 3.4, SW, 0.85, "D2  Recording index", "JSON")
d3 = d.cylinder(SX, 5.15, SW, 0.85, "D3  Patient records", "JSON")

# entities -> processes
d.edge([(esp.right, 0.8), (p1.left, 0.8)], label="raw PCM",
       lpos=((esp.right + p1.left) / 2, 0.8 - LO))
GX = 1.7
d.edge([(cli.right, 3.6), (GX, 3.6), (GX, 1.15), (p1.left, 1.15)],
       label="record / upload", lpos=(GX - 0.17, 2.4))
d.labels[-1][0].set_rotation(90)
d.edge([(cli.right, 4.45), (p3.left, 4.45)], label="patient\ndetails",
       lpos=((cli.right + p3.left) / 2, 4.45 - 0.3))
d.edge([(p3.left, 5.05), (cli.right, 5.05)], label="reports,\nplayback",
       lpos=((cli.right + p3.left) / 2, 5.05 + 0.3))

# process chain
d.edge([p1.b(), p2.t()], label="raw PCM", lpos=(PX + 0.1, (p1.bottom + p2.top) / 2), lha="left")

# processes <-> stores
d.edge([(d4.left, p1.y), (p1.right, p1.y)], label="settings",
       lpos=((p1.right + d4.left) / 2, p1.y - LO))
d.edge([(p2.right, d1.y), d1.l()], label="cleaned WAV",
       lpos=((p2.right + d1.left) / 2, d1.y - LO))
GX2 = 4.45
d.edge([(p2.right, 2.75), (GX2, 2.75), (GX2, d2.y), d2.l()], label="new entry",
       lpos=((GX2 + d2.left) / 2, d2.y - LO))
XR = 6.2
d.edge([(XR, d2.bottom - 0.08 * (1 - 0.76)), (XR, 4.45), (p3.right, 4.45)], label="recording index",
       lpos=((p3.right + XR) / 2 - 0.15, 4.45 - LO))
d.edge([(p3.right, 5.05), (d3.left, 5.05)], label="patient details",
       lpos=((p3.right + d3.left) / 2, 5.05 - LO))

d.save(__file__)
