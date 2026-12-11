"""Result figures for the report, from outputs/*.json (all numbers measured, nothing typed in)."""
import json, os
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from common import OUT_DIR, preprocess
from data import load_split
from app_pipeline import Models, stft
from evaluate import make_mix

FIG = os.path.join(OUT_DIR, "figures")
os.makedirs(FIG, exist_ok=True)
BLUE, NAVY, TEAL, GREY = "#1D4ED8", "#0F172A", "#0EA5E9", "#94A3B8"
plt.rcParams.update({"font.family": "Helvetica", "font.size": 12, "axes.edgecolor": "#334155",
                     "axes.labelcolor": NAVY, "xtick.color": NAVY, "ytick.color": NAVY,
                     "axes.spines.top": False, "axes.spines.right": False})
R = json.load(open(os.path.join(OUT_DIR, "results.json")))

# 1. Denoiser training curve
dh = json.load(open(os.path.join(OUT_DIR, "denoiser_history.json")))
fig, ax = plt.subplots(figsize=(8, 4))
ax.plot([h["epoch"] for h in dh], [h["train_loss"] for h in dh], color=BLUE, lw=2, label="Training")
ax.plot([h["epoch"] for h in dh], [h["val_loss"] for h in dh], color=TEAL, lw=2, ls="--", label="Validation")
ax.set_xlabel("Epoch"); ax.set_ylabel("Compressed magnitude L1 loss"); ax.legend(frameon=False)
plt.tight_layout(); plt.savefig(os.path.join(FIG, "res_training_curves.png"), dpi=300); plt.close()

# 2. Denoising comparison (SI-SDR)
methods = ["noisy input", "band-pass only", "spectral suppression", "old U-Net (v1)", "new U-Net only",
           "app pipeline (U-Net + band)"]
labels = ["Noisy\ninput", "Band pass\nonly", "Spectral\nsuppression", "Original\nU-Net", "Retrained\nU-Net only", "Spondon\napp pipeline"]
fig, ax = plt.subplots(figsize=(11, 4.2))
wd = 0.26
for k, (s, col) in enumerate(zip(["0 dB", "5 dB", "10 dB"], ["#93C5FD", TEAL, BLUE])):
    ax.bar(np.arange(len(methods)) + (k - 1) * wd, [R["denoising"][s][m]["si_sdr"] for m in methods], wd,
           color=col, label=f"input SNR {s}")
ax.axhline(0, color="#334155", lw=0.8)
ax.set_xticks(np.arange(len(methods)), labels, fontsize=10.5)
ax.set_ylabel("SI-SDR in lung band (dB)"); ax.legend(frameon=False, ncol=3, loc="upper left")
plt.tight_layout(); plt.savefig(os.path.join(FIG, "res_denoising_comparison.png"), dpi=300); plt.close()

# 3. Spectrogram example: clean / noisy / cleaned
te_w, _, te_k, _ = load_split("test")
i = int(np.argmax([len(w) if k == "Normal" else 0 for w, k in zip(te_w, te_k)]))
w = te_w[i][: 16000 * 8]
mix = make_mix(w, 5, np.random.default_rng(11))
y = Models(os.path.join(OUT_DIR, "lung_denoiser_unet.onnx")).clean(mix)
fig, ax = plt.subplots(3, 1, figsize=(10, 7.6), sharex=True)
for a, x, title in zip(ax, [preprocess(w), preprocess(mix), y],
                       ["Original recording", "With electrical noise at 5 dB", "After the app's cleaning"]):
    S = 20 * np.log10(np.abs(stft(x))[:129] + 1e-6)
    t = np.arange(S.shape[1]) * 128 / 16000
    a.imshow(S, origin="lower", aspect="auto", extent=[0, t[-1], 0, 4000], cmap="magma", vmin=S.max() - 80, vmax=S.max())
    a.set_ylabel("Hz"); a.set_title(title, loc="left", fontsize=12)
ax[-1].set_xlabel("Time (s)")
plt.tight_layout(); plt.savefig(os.path.join(FIG, "res_spectrogram_example.png"), dpi=300); plt.close()
print("figures in", FIG)
