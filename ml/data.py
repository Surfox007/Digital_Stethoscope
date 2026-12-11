import os
import numpy as np
from scipy.signal import lfilter
from common import DATA_DIR, PATCH_SAMPLES, HPF_A, HPF_B
from noise import make_noise

WARM = 2048   # extra samples before each crop so the high-pass filter has settled


def load_split(split):
    d = np.load(os.path.join(DATA_DIR, "prepared", f"{split}.npz"), allow_pickle=True)
    return list(d["waves"]), d["labels"].astype(np.int64), d["kinds"], d["patients"]


def hpf(x):
    return lfilter(HPF_B, HPF_A, x - np.mean(x)).astype(np.float32)


def random_crop(wave, rng, length=PATCH_SAMPLES + WARM):
    if len(wave) < length:
        out = np.zeros(length, dtype=np.float32)
        off = rng.integers(0, length - len(wave) + 1)
        out[off:off + len(wave)] = wave
        return out
    s = rng.integers(0, len(wave) - length + 1)
    return wave[s:s + length].astype(np.float32)


def clean_and_noise(wave, rng, snr_db):
    """Returns (clean, noise) both high-passed, length PATCH_SAMPLES, noise scaled to snr_db."""
    c = hpf(random_crop(wave, rng))[WARM:]
    n = hpf(make_noise(len(c) + WARM, rng))[WARM:]
    pc = np.mean(c ** 2) + 1e-10
    pn = np.mean(n ** 2) + 1e-12
    n = n * np.sqrt(pc / (pn * 10 ** (snr_db / 10)))
    g = np.exp(rng.uniform(np.log(0.05), np.log(1.0))) / (np.max(np.abs(c + n)) + 1e-6)
    return (c * g).astype(np.float32), (n * g).astype(np.float32)
