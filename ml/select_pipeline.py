"""Choose the app's cleaning steps on the VALIDATION set (not the test set)."""
import json, os
import numpy as np
import app_pipeline as A
from common import OUT_DIR, preprocess
from data import load_split
from evaluate import make_mix, lung_band, si_sdr, NEW

va_w, *_ = load_split("val")
rng = np.random.default_rng(31)
idx = rng.choice(len(va_w), 100, replace=False)
names = ["U-Net only", "U-Net + band limit", "spectral suppression -> U-Net"]
res = {}
for snr_db in (0, 5, 10):
    acc = {n: [] for n in names}
    for i in idx:
        w = va_w[i]; mix = make_mix(w, snr_db, rng)
        ref = lung_band(preprocess(w)); L = len(ref); sl = slice(16000, L - 16000) if L > 48000 else slice(0, L)
        proc = preprocess(mix)
        xp, S, M = NEW.unet_mask(proc)
        outs = {"U-Net only": A.istft(S * M, len(xp))[:L],
                "U-Net + band limit": A.istft(S * M * A.BAND[:, None], len(xp))[:L],
                "spectral suppression -> U-Net": NEW.unet(A.hiss_remove(proc))}
        for n, y in outs.items():
            acc[n].append(si_sdr(y[sl], ref[sl]))
    res[f"{snr_db} dB"] = {n: float(np.mean(v)) for n, v in acc.items()}
    print(snr_db, {n: round(v, 2) for n, v in res[f"{snr_db} dB"].items()}, flush=True)
json.dump(res, open(os.path.join(OUT_DIR, "pipeline_selection_val.json"), "w"), indent=1)
