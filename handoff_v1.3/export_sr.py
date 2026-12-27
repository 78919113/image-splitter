import torch
import torch.nn as nn
import torch.nn.functional as F
import onnx, onnxruntime as ort
import numpy as np, time, sys

class ResidualDenseBlock(nn.Module):
    def __init__(self, num_feat=64, num_grow_ch=32):
        super().__init__()
        self.conv1 = nn.Conv2d(num_feat, num_grow_ch, 3, 1, 1)
        self.conv2 = nn.Conv2d(num_feat + num_grow_ch, num_grow_ch, 3, 1, 1)
        self.conv3 = nn.Conv2d(num_feat + 2 * num_grow_ch, num_grow_ch, 3, 1, 1)
        self.conv4 = nn.Conv2d(num_feat + 3 * num_grow_ch, num_grow_ch, 3, 1, 1)
        self.conv5 = nn.Conv2d(num_feat + 4 * num_grow_ch, num_feat, 3, 1, 1)
        self.lrelu = nn.LeakyReLU(negative_slope=0.2, inplace=False)

    def forward(self, x):
        x1 = self.lrelu(self.conv1(x))
        x2 = self.lrelu(self.conv2(torch.cat((x, x1), 1)))
        x3 = self.lrelu(self.conv3(torch.cat((x, x1, x2), 1)))
        x4 = self.lrelu(self.conv4(torch.cat((x, x1, x2, x3), 1)))
        x5 = self.conv5(torch.cat((x, x1, x2, x3, x4), 1))
        return x5 * 0.2 + x

class RRDB(nn.Module):
    def __init__(self):
        super().__init__()
        self.rdb1 = ResidualDenseBlock()
        self.rdb2 = ResidualDenseBlock()
        self.rdb3 = ResidualDenseBlock()

    def forward(self, x):
        out = self.rdb3(self.rdb2(self.rdb1(x)))
        return out * 0.2 + x

class RRDBNet(nn.Module):
    def __init__(self, num_block):
        super().__init__()
        self.conv_first = nn.Conv2d(3, 64, 3, 1, 1)
        self.body = nn.Sequential(*[RRDB() for _ in range(num_block)])
        self.conv_body = nn.Conv2d(64, 64, 3, 1, 1)
        self.conv_up1 = nn.Conv2d(64, 64, 3, 1, 1)
        self.conv_up2 = nn.Conv2d(64, 64, 3, 1, 1)
        self.conv_hr = nn.Conv2d(64, 64, 3, 1, 1)
        self.conv_last = nn.Conv2d(64, 3, 3, 1, 1)
        self.lrelu = nn.LeakyReLU(negative_slope=0.2, inplace=False)

    def forward(self, x):
        feat = self.conv_first(x)
        body_feat = self.conv_body(self.body(feat))
        feat = feat + body_feat
        feat = self.lrelu(self.conv_up1(F.interpolate(feat, scale_factor=2, mode='nearest')))
        feat = self.lrelu(self.conv_up2(F.interpolate(feat, scale_factor=2, mode='nearest')))
        out = self.conv_last(self.lrelu(self.conv_hr(feat)))
        return out

def export_model(pth, out_onnx, num_block):
    raw = torch.load(pth, map_location='cpu', weights_only=True)
    sd = raw.get('params_ema', raw.get('params', raw)) if isinstance(raw, dict) else raw
    model = RRDBNet(num_block)
    model.load_state_dict(sd, strict=True)
    model.eval()
    dummy = torch.rand(1, 3, 48, 64)
    torch.onnx.export(
        model, dummy, out_onnx,
        input_names=['image'], output_names=['upscaled_image'],
        dynamic_axes={'image': {2: 'input_h', 3: 'input_w'}, 'upscaled_image': {2: 'out_h', 3: 'out_w'}},
        opset_version=17, dynamo=False, do_constant_folding=True,
    )
    onnx.checker.check_model(onnx.load(out_onnx))
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 4
    sess = ort.InferenceSession(out_onnx, sess_options=opts, providers=['CPUExecutionProvider'])
    for h, w in [(48, 96), (96, 64), (192, 192)]:
        inp = np.random.default_rng(h).random((1, 3, h, w), dtype=np.float32)
        with torch.no_grad():
            ref = model(torch.from_numpy(inp)).numpy()
        t0 = time.time()
        got = sess.run(None, {'image': inp})[0]
        dt = time.time() - t0
        max_diff = float(np.max(np.abs(ref - got)))
        print(f'{out_onnx} {h}x{w} -> {got.shape[2]}x{got.shape[3]}, max_diff={max_diff:.2e}, 4-thread CPU time={dt:.3f}s', flush=True)
        assert got.shape == (1, 3, h * 4, w * 4), got.shape
        assert max_diff < 1e-3, max_diff

if __name__ == '__main__':
    dest = sys.argv[1]
    export_model('/tmp/image_models/x4plus_official.pth', f'{dest}/real_esrgan_x4plus.onnx', 23)
    export_model('/tmp/image_models/anime6b_amd.pth', f'{dest}/realesrgan_x4plus_anime_6b.onnx', 6)
