import torch
import torch.nn as nn


# Double 3x3 convolution block (Conv -> BatchNorm -> ReLU, repeated twice)
def block(cin, cout):
    return nn.Sequential(
        nn.Conv2d(cin, cout, 3, padding=1, bias=False), nn.BatchNorm2d(cout), nn.ReLU(inplace=True),
        nn.Conv2d(cout, cout, 3, padding=1, bias=False), nn.BatchNorm2d(cout), nn.ReLU(inplace=True))


class DenoiserUNet(nn.Module):
    """Input [B,1,256,256] log-spectrogram patch in [0,1]. Output [B,1,256,256] mask in [0,1]."""

    def __init__(self, ch=(16, 32, 64, 128), mid=192):
        super().__init__()
        # Encoder: 4 stages (1 -> 16 -> 32 -> 64 -> 128 channels)
        self.enc = nn.ModuleList()
        cin = 1
        for c in ch:
            self.enc.append(block(cin, c))
            cin = c
        self.pool = nn.MaxPool2d(2)     # halves height & width at each stage
        self.mid = block(ch[-1], mid)   # bottleneck (192 channels at 16x16)

        # Decoder: 4 upsampling stages (128 -> 64 -> 32 -> 16 channels)
        self.up = nn.ModuleList()
        self.dec = nn.ModuleList()
        cin = mid
        for c in reversed(ch):
            self.up.append(nn.ConvTranspose2d(cin, c, 2, stride=2))
            self.dec.append(block(2 * c, c)) # 2*c because skip features are concatenated
            cin = c
        self.out = nn.Conv2d(ch[0], 1, 1)    # 1x1 conv to predict 1 mask channel

    def forward(self, x):
        # Downsample through encoder and save feature maps for skip connections
        skips = []
        for e in self.enc:
            x = e(x)
            skips.append(x)
            x = self.pool(x)
        x = self.mid(x)
        # Upsample through decoder and merge matching skip features
        for up, dec, s in zip(self.up, self.dec, reversed(skips)):
            x = dec(torch.cat([up(x), s], dim=1))
        return torch.sigmoid(self.out(x)) # squash mask values between 0 and 1


def count_params(m):
    return sum(p.numel() for p in m.parameters())
