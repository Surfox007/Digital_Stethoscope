"""Shared settings and feature code. Must match the Android app (AudioDSP.java) exactly."""
import os
import numpy as np
import torch

SR = 16000
N_FFT = 512
HOP = 128
N_BINS_MODEL = 256          # bins 0..255 go into the models (bin 256 = 8 kHz is dropped)
PATCH_FRAMES = 256
PATCH_SAMPLES = (PATCH_FRAMES - 1) * HOP + N_FFT   # 33152 samples = 2.07 s

DATA_DIR = os.environ.get("SPONDON_DATA", "/Users/aurnob/Desktop/Freelance/CLAUDE/Sufian/spondon_data")
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "outputs")

# 2nd-order Butterworth 45 Hz high-pass @ 16 kHz, same numbers as AudioDSP.java
HPF_B = [0.9875821347049547, -1.9751642694099094, 0.9875821347049547]
HPF_A = [1.0, -1.9750100600862954, 0.9753184787335250]


def preprocess(x: np.ndarray) -> np.ndarray:
    from scipy.signal import lfilter
    x = x.astype(np.float64) - np.mean(x)
    return lfilter(HPF_B, HPF_A, x).astype(np.float32)


def sqrt_hann(device=None):
    n = torch.arange(N_FFT, dtype=torch.float32, device=device)
    return torch.sqrt(0.5 * (1 - torch.cos(2 * np.pi * n / N_FFT)))


def stft_mag(x: torch.Tensor, window: torch.Tensor):
    """x: [B, L] -> complex [B, 257, T], same framing as AudioDSP.stft (no centre padding)."""
    return torch.stft(x, n_fft=N_FFT, hop_length=HOP, win_length=N_FFT, window=window,
                      center=False, return_complex=True)


def patch_feature(mag: torch.Tensor) -> torch.Tensor:
    """mag: [B, 256, 256] magnitudes -> gain-invariant feature in [0,1], as makePatchFeature()."""
    mean = mag.mean(dim=(1, 2), keepdim=True) + 1e-7
    f = (torch.log10(mag / mean + 1e-3) + 3.0) / 4.5
    return f.clamp(0.0, 1.0)


def pick_device():
    if torch.backends.mps.is_available():
        return torch.device("mps")
    return torch.device("cpu")
