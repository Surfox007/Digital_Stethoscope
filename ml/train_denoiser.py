"""Train the lung-sound denoiser U-Net on SPRSound + synthetic electrical noise.

Target: |S| (clean magnitude). The net predicts a mask M in [0,1]; loss compares
(M*|X|)^0.3 with |S|^0.3 (compressed magnitude L1), which weights quiet details fairly.
"""
import json, os, sys, time
import numpy as np
import torch
from common import OUT_DIR, N_BINS_MODEL, pick_device, sqrt_hann, stft_mag, patch_feature
from data import load_split, clean_and_noise
from models import DenoiserUNet, count_params

EPOCHS = int(os.environ.get("EPOCHS", 24))
STEPS = int(os.environ.get("STEPS", 125))
BATCH = 16
dev = pick_device()
torch.manual_seed(0)
rng = np.random.default_rng(0)
win = sqrt_hann(dev)
os.makedirs(OUT_DIR, exist_ok=True)

train_w, _, _, _ = load_split("train")
val_w, _, _, _ = load_split("val")


# Builds a training/validation batch of clean crops and synthetic noise at random SNR (-5..20 dB)
def batch(waves, rng, snr_lo=-5, snr_hi=20, n=BATCH):
    cs, ns = [], []
    for _ in range(n):
        c, nz = clean_and_noise(waves[rng.integers(len(waves))], rng, rng.uniform(snr_lo, snr_hi))
        cs.append(c); ns.append(nz)
    return torch.from_numpy(np.stack(cs)).to(dev), torch.from_numpy(np.stack(ns)).to(dev)


# Runs U-Net on noisy spectrogram and computes compressed L1 loss against clean spectrogram
def forward(model, c, n):
    S = stft_mag(c, win)[:, :N_BINS_MODEL]       # clean spectrogram
    X = stft_mag(c + n, win)[:, :N_BINS_MODEL]   # noisy spectrogram
    xm, sm = X.abs(), S.abs()
    m = model(patch_feature(xm).unsqueeze(1)).squeeze(1) # predicted mask in [0, 1]
    loss = (torch.pow(m * xm + 1e-6, 0.3) - torch.pow(sm + 1e-6, 0.3)).abs().mean()
    return loss


# fixed validation batches so validation loss is directly comparable across epochs
vrng = np.random.default_rng(123)
val_batches = [batch(val_w, vrng, snr, snr, 16) for snr in (0, 5, 10, 15) for _ in range(3)]

model = DenoiserUNet().to(dev)
print("params", count_params(model), "device", dev, flush=True)
opt = torch.optim.AdamW(model.parameters(), lr=2e-3, weight_decay=1e-4)
sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=2e-3, total_steps=EPOCHS * STEPS)
hist, best = [], 1e9
for ep in range(EPOCHS):
    # Train for STEPS batches
    model.train(); t0 = time.time(); tl = 0
    for _ in range(STEPS):
        c, n = batch(train_w, rng)
        loss = forward(model, c, n)
        opt.zero_grad(); loss.backward(); opt.step(); sched.step()
        tl += loss.item()
    # Evaluate on held-out validation set and save best checkpoint
    model.eval()
    with torch.no_grad():
        vl = float(np.mean([forward(model, c, n).item() for c, n in val_batches]))
    hist.append(dict(epoch=ep + 1, train_loss=tl / STEPS, val_loss=vl))
    print(f"epoch {ep+1:2d} train {tl/STEPS:.4f} val {vl:.4f} {time.time()-t0:.0f}s", flush=True)
    if vl < best:
        best = vl
        torch.save(model.state_dict(), os.path.join(OUT_DIR, "denoiser_best.pt"))
json.dump(hist, open(os.path.join(OUT_DIR, "denoiser_history.json"), "w"), indent=1)
print("best val", best)
