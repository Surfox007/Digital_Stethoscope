"""Synthetic electrical noise like the Spondon hardware makes (mic-amp hiss, ADC noise,
power-supply hum, Wi-Fi burst buzz). Used to make noisy/clean training pairs."""
import numpy as np
from common import SR


def _shaped(L, rng, exponent):
    """Gaussian noise with power spectrum ~ f^exponent (0 white, -1 pink, -2 brown)."""
    spec = np.fft.rfft(rng.standard_normal(L))
    f = np.fft.rfftfreq(L, 1 / SR)
    f[0] = f[1]
    spec *= f ** (exponent / 2.0)
    return np.fft.irfft(spec, n=L)


# Simulates 50 Hz or 60 Hz AC power hum and its harmonics
def _hum(L, rng):
    f0 = rng.choice([50.0, 60.0]) * (1 + rng.uniform(-0.01, 0.01))
    t = np.arange(L) / SR
    out = np.zeros(L)
    for h in range(1, int(1000 // f0) + 1):
        out += rng.uniform(0, 1) / h ** rng.uniform(0.3, 1.2) * np.sin(2 * np.pi * f0 * h * t + rng.uniform(0, 2 * np.pi))
    return out


def _buzz(L, rng):
    """Wi-Fi transmit bursts: a short decaying ring repeated 15.6-62.5 times per second."""
    rate = rng.choice([15.625, 31.25, 62.5]) * (1 + rng.uniform(-0.02, 0.02))
    period = SR / rate
    n = int(0.004 * SR)
    tt = np.arange(n) / SR
    ring = np.exp(-tt / rng.uniform(0.0005, 0.002)) * np.sin(2 * np.pi * rng.uniform(150, 2500) * tt)
    out = np.zeros(L + n)
    pos = rng.uniform(0, period)
    while pos < L:
        i = int(pos)
        out[i:i + n] += ring * rng.uniform(0.6, 1.0)
        pos += period * (1 + rng.uniform(-0.05, 0.05))
    return out[:L]


# Mixes 1 to 3 random noise types and normalizes the final noise to unit RMS
def make_noise(L, rng):
    kinds = ["white", "pink", "brown", "tilt", "hum", "buzz"]
    k = rng.integers(1, 4)
    chosen = rng.choice(kinds, size=k, replace=False, p=[0.28, 0.2, 0.1, 0.2, 0.1, 0.12])
    out = np.zeros(L)
    for c in chosen:
        if c == "white":
            x = rng.standard_normal(L)
        elif c == "pink":
            x = _shaped(L, rng, -1.0)
        elif c == "brown":
            x = _shaped(L, rng, -2.0)
        elif c == "tilt":
            x = _shaped(L, rng, rng.uniform(-1.0, 0.6))
        elif c == "hum":
            x = _hum(L, rng)
        else:
            x = _buzz(L, rng)
        x = x / (np.sqrt(np.mean(x ** 2)) + 1e-12)
        out += x * np.exp(rng.uniform(np.log(0.3), 0))
    return (out / (np.sqrt(np.mean(out ** 2)) + 1e-12)).astype(np.float32)
