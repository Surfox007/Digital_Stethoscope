"""NumPy copy of the Android app's audio pipeline (AudioDSP.java, LungDenoiserEngine.java),
so evaluation measures exactly what the app does. hiss_remove() is a classical spectral noise
suppression baseline used only for comparison; the app does not use it."""
import numpy as np
import onnxruntime as ort
from common import N_FFT, HOP, PATCH_FRAMES, PATCH_SAMPLES, preprocess

NB = N_FFT // 2 + 1
W = np.sqrt(0.5 * (1 - np.cos(2 * np.pi * np.arange(N_FFT) / N_FFT)))
F_HZ = np.arange(NB) * 16000 / N_FFT


def stft(x):
    nf = max(0, (len(x) - N_FFT) // HOP + 1)
    idx = np.arange(N_FFT)[None, :] + HOP * np.arange(nf)[:, None]
    return np.fft.rfft(x[idx] * W, axis=1).T          # [257, nf]


def istft(S, L):
    nf = S.shape[1]
    fr = np.fft.irfft(S.T, n=N_FFT, axis=1) * W
    out = np.zeros(L); acc = np.zeros(L)
    for t in range(nf):
        s = t * HOP; e = min(L, s + N_FFT)
        out[s:e] += fr[t, :e - s]; acc[s:e] += W[:e - s] ** 2
    m = acc > 1e-6
    out[m] /= acc[m]
    return out


def band_weight():
    w = np.ones(NB)
    f = F_HZ
    w[f < 40] = 0
    r = (f >= 40) & (f < 70); w[r] = 0.5 - 0.5 * np.cos(np.pi * (f[r] - 40) / 30)
    r = (f > 1800) & (f < 2500); w[r] = 0.5 + 0.5 * np.cos(np.pi * (f[r] - 1800) / 700)
    w[f >= 2500] = 0
    return w


BAND = band_weight()
STRENGTH = {"light": (1.0, 0.10), "normal": (1.6, 0.03), "strong": (2.5, 0.012)}


def noise_auto(S):
    P = np.abs(S) ** 2
    e = P[2:128].sum(axis=0)
    lim = np.sort(e)[len(e) // 2] * 1e-4
    valid = np.where(e > lim)[0]
    if len(valid) == 0:
        valid = np.arange(len(e))
    k = min(len(valid), max(4, int(len(valid) * 0.15)))
    idx = valid[np.argsort(e[valid])[:k]]
    return P[:, idx].mean(axis=1)


def hiss_remove(proc, strength="normal", alpha=0.98):
    S = stft(proc)
    lam0 = noise_auto(S)
    beta, gmin = STRENGTH[strength]
    lam = np.maximum(beta * lam0, 1e-12)
    P = np.abs(S) ** 2
    G = np.zeros_like(P)
    prev = np.zeros(NB)
    for t in range(S.shape[1]):
        gamma = P[:, t] / lam
        xi = alpha * prev / lam + (1 - alpha) * np.maximum(gamma - 1, 0)
        g = np.maximum(xi / (1 + xi), gmin)
        G[:, t] = g
        prev = g * g * P[:, t]
    Gs = G.copy()
    Gs[1:-1] = 0.25 * G[:-2] + 0.5 * G[1:-1] + 0.25 * G[2:]
    Gs = np.maximum(Gs, gmin) * BAND[:, None]
    return istft(S * Gs, len(proc))


BLEND = 0.5 * (1 - np.cos(2 * np.pi * np.arange(PATCH_FRAMES) / (PATCH_FRAMES - 1))) + 0.05


def feature(mag):
    m = mag.mean() + 1e-7
    return np.clip((np.log10(mag / m + 1e-3) + 3) / 4.5, 0, 1).astype(np.float32)


def window_starts(nf):
    mx = max(0, nf - PATCH_FRAMES)
    s = list(range(0, mx + 1, 128))
    if s[-1] < mx:
        s.append(mx)
    return s


def pad_to_patches(x):
    L = len(x)
    pad = max(0, PATCH_SAMPLES - L)
    if L > PATCH_SAMPLES:
        r = (L - PATCH_SAMPLES) % (128 * HOP)
        if r:
            pad = 128 * HOP - r
    return np.concatenate([x, np.zeros(pad)]) if pad else x


class Models:
    def __init__(self, denoiser_path):
        self.den = ort.InferenceSession(denoiser_path)
        self.den_in = self.den.get_inputs()[0].name

    def unet_mask(self, x):
        xp = pad_to_patches(x)
        S = stft(xp)
        mag = np.abs(S)
        nf = S.shape[1]
        ms = np.zeros((NB, nf)); ws = np.zeros(nf)
        for s in window_starts(nf):
            m = self.den.run(None, {self.den_in: feature(mag[:256, s:s + PATCH_FRAMES])[None, None]})[0][0, 0]
            ms[:256, s:s + PATCH_FRAMES] += m * BLEND
            ws[s:s + PATCH_FRAMES] += BLEND
        return xp, S, ms / np.maximum(ws, 1e-6)

    def unet(self, x):
        """U-Net mask only, no band limit (used for comparison)."""
        L = len(x)
        xp, S, M = self.unet_mask(x)
        return istft(S * M, len(xp))[:L]

    def clean(self, raw):
        """Same as LungDenoiserEngine.denoise: preprocess -> U-Net mask -> lung band ->
        inverse STFT -> 40 ms fades."""
        proc = preprocess(raw)
        L = len(proc)
        xp, S, M = self.unet_mask(proc)
        M = M * BAND[:, None]
        M[-1] = 0
        y = istft(S * M, len(xp))[:L]
        fade = min(640, L // 8)
        g = 0.5 * (1 - np.cos(np.pi * np.arange(fade) / fade))
        y[:fade] *= g; y[L - fade:] *= g[::-1]
        return np.clip(y, -1, 1)
