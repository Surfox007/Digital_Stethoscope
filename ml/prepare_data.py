"""Decode SPRSound, resample 8 kHz -> 16 kHz, split by patient (70/15/15), save as .npz.

SPRSound (SJTU Paediatric Respiratory Sound Database, 2022) record labels:
  Normal, CAS (wheeze-type), DAS (crackle-type), CAS & DAS, Poor Quality.
Poor Quality is dropped. The labels are kept only so that patients with and without
abnormal sounds are spread evenly over the train, validation and test sets.
"""
import io
import json
import os
import numpy as np
import pyarrow.parquet as pq
import soundfile as sf
from scipy.signal import resample_poly
from common import DATA_DIR, SR

SRC = os.path.join(DATA_DIR, "sprsound")
LABELS = {0: "CAS", 1: "CAS & DAS", 2: "DAS", 3: "Normal", 4: "Poor Quality"}
rng = np.random.default_rng(2026)

records = []
for f in sorted(os.listdir(SRC)):
    if not f.endswith(".parquet"):
        continue
    pf = pq.ParquetFile(os.path.join(SRC, f))
    for batch in pf.iter_batches(batch_size=64, columns=["audio", "filename", "patient_num", "label", "disease", "age"]):
        for row in batch.to_pylist():
            name = LABELS[row["label"]]
            if name == "Poor Quality":
                continue
            x, sr = sf.read(io.BytesIO(row["audio"]["bytes"]), dtype="float32")
            if x.ndim > 1:
                x = x.mean(axis=1)
            if sr != SR:
                g = np.gcd(sr, SR)
                x = resample_poly(x, SR // g, sr // g).astype(np.float32)
            records.append(dict(wave=x, label=0 if name == "Normal" else 1, kind=name,
                                patient=str(row["patient_num"]), file=row["filename"],
                                disease=row["disease"], age=row["age"]))
print("records kept:", len(records))

# Patient-wise stratified split: a patient's recordings all go to one split.
patients = {}
for r in records:
    patients.setdefault(r["patient"], []).append(r)
crit_pat = [p for p, rs in patients.items() if any(r["label"] for r in rs)]
norm_pat = [p for p, rs in patients.items() if not any(r["label"] for r in rs)]
split_of = {}
for group in (crit_pat, norm_pat):
    group = sorted(group)
    rng.shuffle(group)
    n = len(group)
    a, b = int(round(0.70 * n)), int(round(0.85 * n))
    for i, p in enumerate(group):
        split_of[p] = "train" if i < a else ("val" if i < b else "test")

os.makedirs(os.path.join(DATA_DIR, "prepared"), exist_ok=True)
summary = {}
for split in ("train", "val", "test"):
    rs = [r for r in records if split_of[r["patient"]] == split]
    waves = np.empty(len(rs), dtype=object)
    for i, r in enumerate(rs):
        waves[i] = r["wave"]
    np.savez(os.path.join(DATA_DIR, "prepared", f"{split}.npz"), waves=waves,
             labels=np.array([r["label"] for r in rs]), kinds=np.array([r["kind"] for r in rs]),
             patients=np.array([r["patient"] for r in rs]), files=np.array([r["file"] for r in rs]),
             allow_pickle=True)
    summary[split] = dict(recordings=len(rs), patients=len({r["patient"] for r in rs}),
                          normal=int(sum(r["label"] == 0 for r in rs)),
                          critical=int(sum(r["label"] == 1 for r in rs)),
                          hours=round(sum(len(r["wave"]) for r in rs) / SR / 3600, 2))
    print(split, summary[split])
os.makedirs(os.path.join(os.path.dirname(__file__), "outputs"), exist_ok=True)
with open(os.path.join(os.path.dirname(__file__), "outputs", "dataset_split.json"), "w") as fh:
    json.dump(summary, fh, indent=2)
