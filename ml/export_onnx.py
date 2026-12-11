"""Export the trained denoiser to ONNX for the Android app and check it matches PyTorch."""
import os, shutil
import numpy as np
import onnxruntime as ort
import torch
from common import OUT_DIR, HERE
from models import DenoiserUNet

ASSETS = os.path.join(HERE, "..", "app", "src", "main", "assets")
# Load best PyTorch weights on CPU
m = DenoiserUNet()
m.load_state_dict(torch.load(os.path.join(OUT_DIR, "denoiser_best.pt"), map_location="cpu"))
m.eval()

# Export to ONNX (opset 17) with fixed [1, 1, 256, 256] spectrogram patch input
path = os.path.join(OUT_DIR, "lung_denoiser_unet.onnx")
torch.onnx.export(m, torch.rand(1, 1, 256, 256), path, input_names=["input"], output_names=["mask"],
                  opset_version=17, dynamo=False)

# Verify ONNX Runtime output matches PyTorch output closely, then copy into Android assets
x = np.random.default_rng(0).random((1, 1, 256, 256), dtype=np.float32)
a = ort.InferenceSession(path).run(None, {"input": x})[0]
with torch.no_grad():
    b = m(torch.from_numpy(x)).numpy()
print("max |onnx - torch| =", float(np.abs(a - b).max()), "size", os.path.getsize(path) // 1024, "KB")
assert np.abs(a - b).max() < 1e-3
shutil.copy(path, os.path.join(ASSETS, "lung_denoiser_unet.onnx"))
print("copied to", os.path.abspath(ASSETS))
