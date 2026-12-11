"""Shared drawing kit for the Spondon diagrams.

Every diagram is drawn by hand-placed coordinates (inches, y grows downward)
so that no two edges can cross. `Diagram.check()` verifies this after drawing:
edge crossings, edges through nodes, text overflow and label collisions.
"""
import os
import warnings

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, Polygon, PathPatch, Circle
from matplotlib.path import Path
from matplotlib.lines import Line2D
import numpy as np

warnings.filterwarnings("error", message=".*Glyph.*missing.*")

plt.rcParams.update({
    "font.family": "Arial",
    "svg.fonttype": "path",
    "font.size": 12,
})

BLUE, LBLUE = "#1D4ED8", "#DBEAFE"
NAVY = "#0F172A"
TEAL, LTEAL = "#0EA5E9", "#E0F2FE"
GREEN, LGREEN = "#059669", "#D1FAE5"
RED, LRED = "#DC2626", "#FEE2E2"
AMBER, LAMBER = "#D97706", "#FEF3C7"
SUB = NAVY  # second lines and notes in navy for print contrast
LANE_EDGE, LANE_FILL = "#94A3B8", "#FFFFFF"

KIND = {
    "process": (BLUE, LBLUE),
    "hw": (TEAL, LTEAL),
    "ok": (GREEN, LGREEN),
    "err": (RED, LRED),
    "dec": (AMBER, LAMBER),
    "white": (BLUE, "#FFFFFF"),
}

MAIN_FS = 14
SUB_FS = 12
LABEL_FS = 12
NOTE_FS = 12
LW = 1.4
PT = 1 / 72.0


class Node:
    def __init__(self, x, y, w, h, shape):
        self.x, self.y, self.w, self.h, self.shape = x, y, w, h, shape
        self.texts = []

    # ports -------------------------------------------------------------
    def t(self, dx=0.0):
        return (self.x + dx, self.y - self.h / 2)

    def b(self, dx=0.0):
        return (self.x + dx, self.y + self.h / 2)

    def l(self, dy=0.0):
        return (self.x - self.w / 2, self.y + dy)

    def r(self, dy=0.0):
        return (self.x + self.w / 2, self.y + dy)

    @property
    def left(self):
        return self.x - self.w / 2

    @property
    def right(self):
        return self.x + self.w / 2

    @property
    def top(self):
        return self.y - self.h / 2

    @property
    def bottom(self):
        return self.y + self.h / 2

    def inside(self, px, py, margin=0.03):
        dx, dy = abs(px - self.x), abs(py - self.y)
        if self.shape == "diamond":
            return dx / (self.w / 2) + dy / (self.h / 2) < 1 - margin * 2 / min(self.w, self.h)
        return dx < self.w / 2 - margin and dy < self.h / 2 - margin

    def text_fits(self, x0, y0, x1, y1, pad=0.07):
        if self.shape == "diamond":
            for px, py in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
                if abs(px - self.x) / (self.w / 2) + abs(py - self.y) / (self.h / 2) > 0.94:
                    return False
            return True
        top = self.top + (0.12 if self.shape == "cylinder" else 0)
        return (x0 >= self.left + pad and x1 <= self.right - pad
                and y0 >= top + pad * 0.5 and y1 <= self.bottom - pad * 0.5)


class Diagram:
    def __init__(self, w, h):
        self.W, self.H = w, h
        self.fig = plt.figure(figsize=(w, h), facecolor="white")
        self.ax = self.fig.add_axes([0, 0, 1, 1])
        self.ax.set_xlim(0, w)
        self.ax.set_ylim(h, 0)
        self.ax.axis("off")
        self.nodes = []
        self.edges = []      # list of point lists
        self.labels = []     # text artists of edge labels
        self.free = []       # free text artists
        self.dots = []
        self.lanes = []

    # --------------------------------------------------------------- shapes
    def _text(self, n, main, sub, fs=MAIN_FS, sfs=SUB_FS, color=NAVY, bold=False, dy=0.0):
        nm = main.count("\n") + 1 if main else 0
        ns = sub.count("\n") + 1 if sub else 0
        mh = nm * fs * 1.22 * PT
        sh = ns * sfs * 1.22 * PT
        gap = 3 * PT if (main and sub) else 0
        tot = mh + sh + gap
        cy = n.y + dy
        if main:
            t = self.ax.text(n.x, cy - tot / 2 + mh / 2, main, ha="center", va="center",
                             fontsize=fs, color=color, linespacing=1.15,
                             fontweight="bold" if bold else "normal", zorder=5)
            n.texts.append(t)
        if sub:
            t = self.ax.text(n.x, cy + tot / 2 - sh / 2, sub, ha="center", va="center",
                             fontsize=sfs, color=SUB, linespacing=1.15, zorder=5)
            n.texts.append(t)

    def box(self, x, y, w, h, main, sub=None, kind="process", dashed=False,
            stadium=False, bold=False, fs=MAIN_FS, sfs=SUB_FS, r=0.07):
        ec, fc = KIND[kind]
        n = Node(x, y, w, h, "box")
        rs = h / 2 if stadium else r
        p = FancyBboxPatch((x - w / 2, y - h / 2), w, h,
                           boxstyle=f"round,pad=0,rounding_size={rs}",
                           ec=ec, fc=fc, lw=LW, ls=(0, (4, 2.5)) if dashed else "-", zorder=3)
        self.ax.add_patch(p)
        self._text(n, main, sub, fs=fs, sfs=sfs, bold=bold)
        self.nodes.append(n)
        return n

    def stadium(self, x, y, w, h, main, sub=None, kind="process", **kw):
        return self.box(x, y, w, h, main, sub, kind=kind, stadium=True, **kw)

    def diamond(self, x, y, w, h, main, sub=None, kind="dec", fs=MAIN_FS, sfs=SUB_FS):
        ec, fc = KIND[kind]
        n = Node(x, y, w, h, "diamond")
        p = Polygon([(x, y - h / 2), (x + w / 2, y), (x, y + h / 2), (x - w / 2, y)],
                    closed=True, ec=ec, fc=fc, lw=LW, zorder=3, joinstyle="miter")
        self.ax.add_patch(p)
        self._text(n, main, sub, fs=fs, sfs=sfs)
        self.nodes.append(n)
        return n

    def cylinder(self, x, y, w, h, main, sub=None, kind="process", fs=MAIN_FS, sfs=SUB_FS):
        ec, fc = KIND[kind]
        n = Node(x, y, w, h, "cylinder")
        ry = 0.08
        x0, x1 = x - w / 2, x + w / 2
        yt, yb = y - h / 2 + ry, y + h / 2 - ry
        th = np.linspace(0, np.pi, 40)
        # outline: left side down, bottom half-ellipse, right side up, top back half
        bot = [(x - (w / 2) * np.cos(a), yb + ry * np.sin(a)) for a in th]
        top_back = [(x + (w / 2) * np.cos(a), yt - ry * np.sin(a)) for a in th]
        outline = [(x0, yt)] + bot + [(x1, yt)] + top_back
        self.ax.add_patch(Polygon(outline, closed=True, ec=ec, fc=fc, lw=LW, zorder=3))
        front = [(x + (w / 2) * np.cos(a), yt + ry * np.sin(a)) for a in th]
        self.ax.add_line(Line2D([p[0] for p in front], [p[1] for p in front],
                                color=ec, lw=LW, zorder=4))
        self._text(n, main, sub, fs=fs, sfs=sfs, dy=ry * 0.8)
        self.nodes.append(n)
        return n

    def lane(self, x0, y0, x1, y1, title=None, title_side="left", fs=12.5):
        p = FancyBboxPatch((x0, y0), x1 - x0, y1 - y0,
                           boxstyle="round,pad=0,rounding_size=0.12",
                           ec=LANE_EDGE, fc=LANE_FILL, lw=1.0, ls=(0, (5, 3)), zorder=0)
        self.ax.add_patch(p)
        self.lanes.append((x0, y0, x1, y1))
        if title:
            xx = x0 + 0.12 if title_side == "left" else x1 - 0.12
            t = self.ax.text(xx, y0 + 0.08, title, ha=title_side, va="top",
                             fontsize=fs, color=SUB, fontweight="bold", zorder=1)
            self.free.append(t)

    def note(self, x, y, s, fs=NOTE_FS, ha="center", va="center", color=SUB, **kw):
        t = self.ax.text(x, y, s, ha=ha, va=va, fontsize=fs, color=color, zorder=6,
                         linespacing=1.15, **kw)
        self.free.append(t)
        return t

    # ---------------------------------------------------------------- edges
    def edge(self, pts, label=None, lpos=None, lha="center", lva="center", color=BLUE,
             dashed=False, head=True, tail=False, lw=LW, lfs=LABEL_FS, lcolor=NAVY):
        pts = [tuple(map(float, p)) for p in pts]
        xs, ys = zip(*pts)
        ls = (0, (4, 2.5)) if dashed else "-"
        # shorten the ends so the line does not poke through the arrow tip
        draw = list(pts)
        hl = 0.11
        if head:
            draw[-1] = self._back(pts[-2], pts[-1], hl * 0.8)
        if tail:
            draw[0] = self._back(pts[1], pts[0], hl * 0.8)
        self.ax.add_line(Line2D([p[0] for p in draw], [p[1] for p in draw], color=color,
                                lw=lw, ls=ls, zorder=2, solid_joinstyle="miter",
                                solid_capstyle="butt"))
        if head:
            self._head(pts[-2], pts[-1], color, hl)
        if tail:
            self._head(pts[1], pts[0], color, hl)
        self.edges.append(pts)
        if label:
            if lpos is None:
                # midpoint of the longest segment
                segs = list(zip(pts[:-1], pts[1:]))
                a, b = max(segs, key=lambda s: abs(s[0][0] - s[1][0]) + abs(s[0][1] - s[1][1]))
                lpos = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
            t = self.ax.text(lpos[0], lpos[1], label, ha=lha, va=lva, fontsize=lfs,
                             color=lcolor, zorder=7, linespacing=1.12,
                             bbox=dict(boxstyle="square,pad=0.12", fc="white", ec="none"))
            self.labels.append((t, len(self.edges) - 1))
        return pts

    def line(self, pts, color=BLUE, dashed=False):
        """A plain connector without arrow head (bus segments)."""
        return self.edge(pts, head=False, color=color, dashed=dashed)

    def dot(self, x, y, color=BLUE):
        self.ax.add_patch(Circle((x, y), 0.035, color=color, zorder=4))
        self.dots.append((x, y))

    @staticmethod
    def _back(a, b, d):
        v = np.array(b) - np.array(a)
        L = np.hypot(*v)
        return tuple(np.array(b) - v / L * d)

    def _head(self, a, b, color, hl):
        v = np.array(b, float) - np.array(a, float)
        v /= np.hypot(*v)
        n = np.array([-v[1], v[0]])
        tip = np.array(b, float)
        base = tip - v * hl
        hw = hl * 0.42
        self.ax.add_patch(Polygon([tip, base + n * hw, base - n * hw], closed=True,
                                  color=color, zorder=4, lw=0))

    # ---------------------------------------------------------------- check
    def _ext(self, t, r):
        bb = t.get_window_extent(r)
        if t.get_bbox_patch() is not None:
            bb = t.get_bbox_patch().get_window_extent(r)
        inv = self.ax.transData.inverted()
        (x0, y0), (x1, y1) = inv.transform([(bb.x0, bb.y0), (bb.x1, bb.y1)])
        return min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1)

    def check(self):
        self.fig.canvas.draw()
        r = self.fig.canvas.get_renderer()
        problems = []

        def ov(a, b, m=0.0):
            return a[0] < b[2] - m and b[0] < a[2] - m and a[1] < b[3] - m and b[1] < a[3] - m

        # 1. node text fits its shape
        for i, n in enumerate(self.nodes):
            for t in n.texts:
                e = self._ext(t, r)
                if not n.text_fits(*e):
                    problems.append(f"text overflow in node {i}: {t.get_text()[:40]!r}")
        # 2. nodes overlapping each other
        for i, a in enumerate(self.nodes):
            for j, b in enumerate(self.nodes[:i]):
                ea = (a.left, a.top, a.right, a.bottom)
                eb = (b.left, b.top, b.right, b.bottom)
                if ov(ea, eb, 0.02):
                    problems.append(f"nodes overlap: {i} and {j}")
        # 3. edges: crossings and passing through nodes
        segs = []
        for k, pts in enumerate(self.edges):
            for a, b in zip(pts[:-1], pts[1:]):
                segs.append((k, a, b))
        for k, a, b in segs:
            if abs(a[0] - b[0]) > 1e-6 and abs(a[1] - b[1]) > 1e-6:
                problems.append(f"edge {k} has a diagonal segment {a}->{b}")
        for i, (k1, a1, b1) in enumerate(segs):
            for (k2, a2, b2) in segs[:i]:
                if k1 == k2:
                    continue
                if _cross(a1, b1, a2, b2):
                    problems.append(f"edges {k1} and {k2} cross near {a1}->{b1}")
        for k, a, b in segs:
            L = np.hypot(b[0] - a[0], b[1] - a[1])
            m = max(2, int(L / 0.01))
            for s in np.linspace(0, 1, m):
                px, py = a[0] + (b[0] - a[0]) * s, a[1] + (b[1] - a[1]) * s
                hit = [i for i, n in enumerate(self.nodes) if n.inside(px, py)]
                if hit:
                    problems.append(f"edge {k} passes through node {hit[0]} at ({px:.2f},{py:.2f})")
                    break
        # 4. labels vs nodes / other edges / other labels / free text
        lab_ext = [(self._ext(t, r), k, t) for t, k in self.labels]
        free_ext = [(self._ext(t, r), t) for t in self.free]
        for e, k, t in lab_ext:
            for i, n in enumerate(self.nodes):
                if ov(e, (n.left, n.top, n.right, n.bottom), -0.02):
                    problems.append(f"label {t.get_text()[:30]!r} overlaps node {i}")
            for k2, a, b in segs:
                if _seg_box(a, b, e, m=-0.03):
                    who = "its own edge" if k2 == k else f"edge {k2}"
                    problems.append(f"label {t.get_text()[:30]!r} touches {who}")
        everything = [(e, t) for e, k, t in lab_ext] + free_ext
        for i, (e1, t1) in enumerate(everything):
            for e2, t2 in everything[:i]:
                if ov(e1, e2):
                    problems.append(f"texts overlap: {t1.get_text()[:25]!r} / {t2.get_text()[:25]!r}")
        for e, t in free_ext:
            for i, n in enumerate(self.nodes):
                if ov(e, (n.left, n.top, n.right, n.bottom), 0.0):
                    problems.append(f"free text {t.get_text()[:30]!r} overlaps node {i}")
            for k2, a, b in segs:
                if _seg_box(a, b, e, m=-0.03):
                    problems.append(f"free text {t.get_text()[:30]!r} sits on edge {k2}")
        # 4b. labels and free text must not sit on a lane border
        for e, t in [(e, t) for e, k, t in lab_ext] + free_ext:
            for (x0, y0, x1, y1) in self.lanes:
                for a, b in (((x0, y0), (x1, y0)), ((x0, y1), (x1, y1)),
                             ((x0, y0), (x0, y1)), ((x1, y0), (x1, y1))):
                    if _seg_box(a, b, e, m=-0.03):
                        problems.append(f"text {t.get_text()[:30]!r} sits on a lane border")
        # 5. everything inside the canvas
        for t in [t for t, _ in self.labels] + self.free + [t for n in self.nodes for t in n.texts]:
            x0, y0, x1, y1 = self._ext(t, r)
            if x0 < 0.02 or y0 < 0.02 or x1 > self.W - 0.02 or y1 > self.H - 0.02:
                problems.append(f"text clipped at canvas edge: {t.get_text()[:30]!r}")
        for n in self.nodes:
            if n.left < 0.02 or n.top < 0.02 or n.right > self.W - 0.02 or n.bottom > self.H - 0.02:
                problems.append("node clipped at canvas edge")
        return problems

    def save(self, script_file):
        probs = self.check()
        here = os.path.dirname(os.path.abspath(script_file))
        name = os.path.splitext(os.path.basename(script_file))[0]
        self.fig.savefig(os.path.join(here, name + ".svg"), facecolor="white")
        self.fig.savefig(os.path.join(here, name + ".png"), dpi=300, facecolor="white")
        w, h = self.W, self.H
        k = min(16 / (w * 2.54), 23 / (h * 2.54))
        print(f"{name}: {w:.2f} x {h:.2f} in, printed {w * 2.54 * k:.1f} x {h * 2.54 * k:.1f} cm, "
              f"main {MAIN_FS * k:.1f} pt, sub {SUB_FS * k:.1f} pt, problems: {len(probs)}")
        for p in probs:
            print("   ", p)
        return probs


def _cross(a1, b1, a2, b2, eps=1e-6):
    """True if two segments intersect at a point interior to both (a real crossing).
    Touching at an endpoint (T-junction, merge) is not a crossing."""
    d1 = np.subtract(b1, a1)
    d2 = np.subtract(b2, a2)
    den = d1[0] * d2[1] - d1[1] * d2[0]
    if abs(den) < eps:
        return False  # parallel / collinear (bus sharing) is not a crossing
    w = np.subtract(a2, a1)
    s = (w[0] * d2[1] - w[1] * d2[0]) / den
    u = (w[0] * d1[1] - w[1] * d1[0]) / den
    tol = 1e-3
    return tol < s < 1 - tol and tol < u < 1 - tol


def _seg_box(a, b, e, m=0.005):
    x0, y0, x1, y1 = e[0] + m, e[1] + m, e[2] - m, e[3] - m
    L = np.hypot(b[0] - a[0], b[1] - a[1])
    for s in np.linspace(0, 1, max(2, int(L / 0.01))):
        px, py = a[0] + (b[0] - a[0]) * s, a[1] + (b[1] - a[1]) * s
        if x0 < px < x1 and y0 < py < y1:
            return True
    return False
