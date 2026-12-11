"""Extra real-data results for the report: a qualitative example on a real recording and
processing time / model size. Writes a figure and outputs/extra_results.json."""
import json, os, time
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from scipy.io import wavfile
from scipy.signal import resample_poly
from common import OUT_DIR, preprocess
from app_pipeline import Models, stft
from models import DenoiserUNet, count_params

FIG = os.path.join(OUT_DIR, "figures")
BLUE, NAVY, TEAL, GREEN, RED, GREY = "#1D4ED8", "#0F172A", "#0EA5E9", "#059669", "#DC2626", "#94A3B8"
plt.rcParams.update({"font.family": "Helvetica", "font.size": 13, "axes.edgecolor": "#334155",
                     "axes.labelcolor": NAVY, "xtick.color": NAVY, "ytick.color": NAVY,
                     "axes.spines.top": False, "axes.spines.right": False})
M = Models(os.path.join(OUT_DIR, "lung_denoiser_unet.onnx"))


def envelope(x, points=400):
    """Same as AudioDSP.computeBreathEnvelope."""
    block = 800; n = len(x) // block
    env = np.sqrt(np.mean(x[:n * block].reshape(n, block) ** 2, axis=1))
    sm = np.array([env[max(0, i - 3):i + 4].mean() for i in range(n)])
    sm = (sm - sm.min()) / max(1e-9, sm.max() - sm.min())
    return sm[np.minimum(n - 1, (np.arange(points) * n) // points)]


def load(name):
    sr, x = wavfile.read("../app/src/main/assets/samples/" + name)
    x = x.astype(np.float64); x = x / 32768 if np.abs(x).max() > 2 else x
    return resample_poly(x, 16000, sr) if sr != 16000 else x


# 1. Qualitative example on a real recording
x = load("recording_10.wav")[: 16000 * 12]
p = preprocess(x); y = M.clean(x)
t = np.arange(len(p)) / 16000
fig, ax = plt.subplots(3, 2, figsize=(12.5, 8.0), gridspec_kw={"width_ratios": [1, 1], "wspace": 0.34, "hspace": 0.36})
for col, (sig, title) in enumerate([(p, "Before cleaning"), (y, "After cleaning")]):
    ax[0, col].plot(t, sig / max(1e-9, np.abs(p).max()), color=BLUE if col else GREY, lw=0.5)
    ax[0, col].set_ylim(-1.05, 1.05); ax[0, col].set_title(title, fontsize=14, fontweight="bold", pad=10, color=NAVY)
    ax[0, col].set_ylabel("Amplitude")
    S = 20 * np.log10(np.abs(stft(sig))[:129] + 1e-6)
    ref = 20 * np.log10(np.abs(stft(p))[:129] + 1e-6).max()
    ax[1, col].imshow(S, origin="lower", aspect="auto", extent=[0, t[-1], 0, 4000], cmap="magma", vmin=ref - 80, vmax=ref)
    ax[1, col].set_ylabel("Frequency (Hz)")
    e = envelope(sig)
    ax[2, col].fill_between(np.linspace(0, t[-1], len(e)), e, color="#DBEAFE")
    ax[2, col].plot(np.linspace(0, t[-1], len(e)), e, color=BLUE, lw=1.5)
    ax[2, col].set_ylabel("Breathing envelope"); ax[2, col].set_xlabel("Time (s)"); ax[2, col].set_ylim(0, 1.05)
fig.savefig(os.path.join(FIG, "res_real_example.png"), dpi=300, bbox_inches="tight", pad_inches=0.18); plt.close()

# 3. Processing time for a 20 s recording on this computer's CPU (ONNX Runtime, same models as the app)
x20 = np.tile(load("recording_6.wav"), 2)[: 16000 * 20]
for _ in range(2):
    M.clean(x20)
times = []
for _ in range(5):
    t0 = time.perf_counter(); M.clean(x20); times.append(time.perf_counter() - t0)
extra = dict(
    denoise_seconds_20s=float(np.median(times)), denoiser_params=count_params(DenoiserUNet()),
    denoiser_onnx_kb=os.path.getsize(os.path.join(OUT_DIR, "lung_denoiser_unet.onnx")) // 1024,
    apk_mb=round(os.path.getsize(sorted(__import__("glob").glob("../release/Spondon-v*.apk"))[-1]) / 1e6, 1))
json.dump(extra, open(os.path.join(OUT_DIR, "extra_results.json"), "w"), indent=1)
print(extra)
