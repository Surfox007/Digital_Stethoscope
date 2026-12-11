"""Train the binary lung sound classifier: Normal (0) vs Critical (1 = wheeze and/or crackle).

Labels exist per recording, but a wheeze or crackle may fill only part of it. So training uses
groups of K windows from the same recording and scores the group by the mean P(critical), the
same rule the app uses for a whole recording (multiple-instance learning).
Training: K random 2.07 s windows per recording, balanced sampling, noise augmentation (so it copes with the
device's hiss), band-limit augmentation (so it copes with the cleaned, 70-2500 Hz audio the app
feeds it), SpecAugment masks. Model selection and the decision threshold use the VALIDATION
split only; the test split is touched once, in evaluate.py.
"""
import json, os, time
import numpy as np
import torch
import torch.nn.functional as F
from sklearn.metrics import roc_auc_score
from common import OUT_DIR, N_BINS_MODEL, PATCH_FRAMES, PATCH_SAMPLES, pick_device, sqrt_hann, stft_mag, patch_feature
from data import load_split, clean_and_noise, hpf, random_crop, WARM
from models import LungClassifierCNN, count_params

EPOCHS = int(os.environ.get("EPOCHS", 45))
STEPS = int(os.environ.get("STEPS", 110))
RECS = 8          # recordings per step
K = 4             # windows per recording
BATCH = RECS * K
LR = float(os.environ.get("LR", 1e-3))
dev = pick_device()
torch.manual_seed(1)
rng = np.random.default_rng(1)
win = sqrt_hann(dev)
os.makedirs(OUT_DIR, exist_ok=True)

tr_w, tr_y, _, _ = load_split("train")
va_w, va_y, _, _ = load_split("val")
idx_by_class = [np.where(tr_y == k)[0] for k in (0, 1)]

# Band weight like HissRemover: 0 below 40 Hz, 1 for 70-1800 Hz, 0 above 2500 Hz
f = np.arange(N_BINS_MODEL) * 16000 / 512
bw = np.ones(N_BINS_MODEL)
bw[f < 40] = 0
r = (f >= 40) & (f < 70); bw[r] = 0.5 - 0.5 * np.cos(np.pi * (f[r] - 40) / 30)
r = (f > 1800) & (f < 2500); bw[r] = 0.5 + 0.5 * np.cos(np.pi * (f[r] - 1800) / 700)
bw[f >= 2500] = 0
BAND = torch.tensor(bw, dtype=torch.float32, device=dev).view(1, -1, 1)


def make_batch():
    xs, ys, band = [], [], []
    for r in range(BATCH):
        if r % K == 0:
            k = int(rng.integers(2))                   # balanced classes
            i = idx_by_class[k][rng.integers(len(idx_by_class[k]))]
        if rng.random() < 0.4:
            c, n = clean_and_noise(tr_w[i], rng, rng.uniform(0, 30))
            x = c + n
        else:
            x = hpf(random_crop(tr_w[i], rng))[WARM:]
        xs.append(x); ys.append(k); band.append(rng.random() < 0.3)
    X = stft_mag(torch.from_numpy(np.stack(xs)).to(dev), win)[:, :N_BINS_MODEL].abs()
    bmask = torch.tensor(band, device=dev).view(-1, 1, 1)
    X = torch.where(bmask, X * BAND, X)
    feat = patch_feature(X)
    # SpecAugment: 1 frequency and 1 time mask
    for b in range(BATCH):
        for _ in range(1):
            w = int(rng.integers(0, 16)); s = int(rng.integers(0, N_BINS_MODEL - w))
            feat[b, s:s + w, :] = 0
            w = int(rng.integers(0, 20)); s = int(rng.integers(0, PATCH_FRAMES - w))
            feat[b, :, s:s + w] = 0
    return feat.unsqueeze(1), torch.tensor(ys, device=dev)


def window_starts(nf):
    mx = max(0, nf - PATCH_FRAMES)
    s = list(range(0, mx + 1, 128))
    if s[-1] < mx:
        s.append(mx)
    return s


@torch.no_grad()
def record_probs(model, waves, transform=None):
    """App-style: whole recording, windows every 128 frames, average P(critical)."""
    out = []
    for w in waves:
        x = hpf(w)
        if transform is not None:
            x = transform(x)
        if len(x) < PATCH_SAMPLES:
            x = np.pad(x, (0, PATCH_SAMPLES - len(x)))
        X = stft_mag(torch.from_numpy(x).to(dev).unsqueeze(0), win)[0, :N_BINS_MODEL].abs()
        feats = torch.stack([patch_feature(X[:, s:s + PATCH_FRAMES].unsqueeze(0))[0] for s in window_starts(X.shape[1])])
        p = F.softmax(model(feats.unsqueeze(1)), dim=1)[:, 1].mean().item()
        out.append(p)
    return np.array(out)


def best_threshold(y, p):
    best = (0, 0.5)
    for t in np.linspace(0.05, 0.95, 91):
        pred = p >= t
        sens = np.mean(pred[y == 1]); spec = np.mean(~pred[y == 0])
        score = (sens + spec) / 2
        if score > best[0]:
            best = (score, float(t))
    return best


if __name__ == "__main__":
    model = LungClassifierCNN().to(dev)
    print("params", count_params(model), "device", dev, flush=True)
    opt = torch.optim.AdamW(model.parameters(), lr=LR, weight_decay=1e-3)
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=LR, total_steps=EPOCHS * STEPS, pct_start=0.2)
    hist, best_auc = [], -1
    for ep in range(EPOCHS):
        model.train(); t0 = time.time(); tl = 0; correct = 0; total = 0
        for _ in range(STEPS):
            xb, yb = make_batch()
            p = F.softmax(model(xb), dim=1)[:, 1].view(RECS, K).mean(dim=1).clamp(1e-5, 1 - 1e-5)
            yr = yb.view(RECS, K)[:, 0].float()
            loss = F.binary_cross_entropy(p, yr * 0.95 + 0.025)
            opt.zero_grad(); loss.backward(); opt.step(); sched.step()
            tl += loss.item(); correct += ((p >= 0.5).float() == yr).sum().item(); total += RECS
        model.eval()
        pv = record_probs(model, va_w)
        auc = roc_auc_score(va_y, pv)
        score, thr = best_threshold(va_y, pv)
        acc05 = np.mean((pv >= 0.5) == va_y)
        hist.append(dict(epoch=ep + 1, train_loss=tl / STEPS, train_acc=correct / total,
                         val_auc=auc, val_acc_at_0_5=acc05, val_icbhi_score=score, val_threshold=thr))
        print(f"epoch {ep+1:2d} loss {tl/STEPS:.3f} acc {correct/total:.3f} | val AUC {auc:.3f} acc@0.5 {acc05:.3f} "
              f"score {score:.3f} @thr {thr:.2f} {time.time()-t0:.0f}s", flush=True)
        if auc > best_auc:
            best_auc = auc
            torch.save(model.state_dict(), os.path.join(OUT_DIR, "classifier_best.pt"))
            json.dump(dict(epoch=ep + 1, val_auc=auc, threshold=thr, val_score=score),
                      open(os.path.join(OUT_DIR, "classifier_selection.json"), "w"), indent=1)
    json.dump(hist, open(os.path.join(OUT_DIR, "classifier_history.json"), "w"), indent=1)
    print("best val AUC", best_auc)
