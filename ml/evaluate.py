"""One-time evaluation of noise removal on the held-out TEST patients, using the exported ONNX
model through the same pipeline as the app (app_pipeline.py). Writes outputs/results.json.

Test recordings + synthetic electrical noise at 0, 5 and 10 dB SNR.
Score = SI-SDR and SNR in the lung band (70 Hz to 2.5 kHz) against the clean recording.
"""
import json, os
import numpy as np
from common import OUT_DIR, preprocess
from data import load_split
from noise import make_noise
from app_pipeline import Models, stft, istft, BAND, hiss_remove

NEW = Models(os.path.join(OUT_DIR, "lung_denoiser_unet.onnx"))
OLD = Models(os.path.join(OUT_DIR, "old_models", "lung_denoiser_unet_old.onnx"))
METHODS = ["noisy input", "band-pass only", "spectral suppression", "old U-Net (v1)", "new U-Net only",
           "app pipeline (U-Net + band)"]


def lung_band(x):
    return istft(stft(x) * BAND[:, None], len(x))


def si_sdr(est, ref):
    a = np.dot(est, ref) / (np.dot(ref, ref) + 1e-12)
    e = est - a * ref
    return 10 * np.log10(np.sum((a * ref) ** 2) / (np.sum(e ** 2) + 1e-12) + 1e-12)


def snr(est, ref):
    return 10 * np.log10(np.sum(ref ** 2) / (np.sum((est - ref) ** 2) + 1e-12) + 1e-12)


def make_mix(w, snr_db, rng):
    c = w.astype(np.float64)
    n = make_noise(len(c), rng).astype(np.float64)
    scale = np.sqrt(np.mean(preprocess(c) ** 2) / (np.mean(preprocess(n) ** 2) * 10 ** (snr_db / 10)))
    return c + n * scale


def denoise_eval(waves, rng):
    res = {}
    for snr_db in (0, 5, 10):
        acc = {m: [] for m in METHODS}
        for w in waves:
            mix = make_mix(w, snr_db, rng)
            ref = lung_band(preprocess(w))
            sl = slice(16000, len(ref) - 16000) if len(ref) > 48000 else slice(0, len(ref))
            proc = preprocess(mix)
            outs = {"noisy input": proc, "band-pass only": lung_band(proc), "spectral suppression": hiss_remove(proc),
                    "old U-Net (v1)": OLD.unet(proc), "new U-Net only": NEW.unet(proc),
                    "app pipeline (U-Net + band)": NEW.clean(mix)}
            for m, y in outs.items():
                acc[m].append((si_sdr(y[sl], ref[sl]), snr(y[sl], ref[sl])))
        res[f"{snr_db} dB"] = {m: dict(si_sdr=float(np.mean([a for a, _ in v])), snr=float(np.mean([b for _, b in v])))
                               for m, v in acc.items()}
        print(f"SNR {snr_db} dB:", flush=True)
        for m, v in res[f"{snr_db} dB"].items():
            print(f"   {m:30s} SI-SDR {v['si_sdr']:6.2f} dB   SNR {v['snr']:6.2f} dB", flush=True)
    return res


if __name__ == "__main__":
    te_w, *_ = load_split("test")
    results = {"denoising": denoise_eval(te_w, np.random.default_rng(777))}
    json.dump(results, open(os.path.join(OUT_DIR, "results.json"), "w"), indent=1)
    print("saved", os.path.join(OUT_DIR, "results.json"))
