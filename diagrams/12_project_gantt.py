"""Project Gantt chart: weeks 1 to 12 of the Spondon project."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import matplotlib.pyplot as plt
from _kit import BLUE, NAVY, SUB

TASKS = [  # (label, first week, last week), both inclusive
    ("Literature review", 1, 2),
    ("Design hardware", 2, 4),
    ("Medical Certification", 3, 5),
    ("Data Collection", 4, 7),
    ("Change Device design", 6, 8),
    ("Training Noise\nCancelation model", 7, 10),
    ("Creating Mobile App", 8, 12),
]

fig, ax = plt.subplots(figsize=(7.9, 4.6), facecolor="white")
for i, (name, a, b) in enumerate(TASKS):
    ax.barh(i, b - a + 1, left=a - 0.5, height=0.56, color=BLUE, zorder=3)
    ax.text(b + 0.62, i, f"{a} to {b}" if a != b else f"{a}", va="center", ha="left",
            fontsize=13, color=NAVY, zorder=4)

ax.set_yticks(range(len(TASKS)))
ax.set_yticklabels([t[0] for t in TASKS], fontsize=13.5, color=NAVY, linespacing=1.1)
ax.invert_yaxis()
ax.set_xlim(0.5, 13.6)
ax.set_xticks(range(1, 13))
ax.tick_params(axis="x", labelsize=13, colors=NAVY, length=0)
ax.tick_params(axis="y", length=0, pad=8)
ax.set_xlabel("Week", fontsize=14, color=NAVY, labelpad=6)
ax.grid(axis="x", color="#CBD5E1", lw=0.8, zorder=0)
ax.set_axisbelow(True)
for side in ("top", "right", "left"):
    ax.spines[side].set_visible(False)
ax.spines["bottom"].set_color("#94A3B8")
ax.spines["bottom"].set_bounds(0.5, 12.5)
# grid lines on week boundaries read better than on week centres
ax.set_xticks([w + 0.5 for w in range(0, 13)], minor=True)
ax.grid(False, axis="x", which="major")
ax.grid(True, axis="x", which="minor", color="#CBD5E1", lw=0.8)
ax.tick_params(axis="x", which="minor", length=0)

fig.tight_layout()
here = os.path.dirname(os.path.abspath(__file__))
name = os.path.splitext(os.path.basename(__file__))[0]
fig.savefig(os.path.join(here, name + ".svg"), facecolor="white")
fig.savefig(os.path.join(here, name + ".png"), dpi=300, facecolor="white")
w, h = fig.get_size_inches()
print(f"{name}: {w:.2f} x {h:.2f} in")
