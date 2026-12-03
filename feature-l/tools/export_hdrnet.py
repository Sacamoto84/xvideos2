"""Export an HDRNetCurves checkpoint with native bilateral slicing.

The input can also be an NPZ of the checkpoint variables with unchanged keys.
"""

import argparse
from pathlib import Path

import numpy as np
import onnx
import torch
from torch import nn
from torch.nn import functional as F


def checkpoint_weights(path):
    if path.suffix == ".npz":
        with np.load(path, allow_pickle=False) as archive:
            return {key: archive[key] for key in archive.files}
    import tensorflow as tf

    reader = tf.train.load_checkpoint(str(path))
    return {
        key: reader.get_tensor(key) for key in reader.get_variable_to_shape_map()
        if key.startswith("inference/") and "/Adam" not in key
    }


class SameConv(nn.Module):
    def __init__(self, weights, bias, stride):
        super().__init__()
        self.stride = stride
        # All stride-two layers take even-sized inputs in this checkpoint.
        self.padding = (0, 1, 0, 1) if stride == 2 else (1, 1, 1, 1) if weights.shape[0] == 3 else None
        self.register_buffer("weights", torch.from_numpy(weights.transpose(3, 2, 0, 1).copy()))
        self.register_buffer("bias", None if bias is None else torch.from_numpy(bias.copy()))

    def forward(self, image):
        if self.padding is not None:
            image = F.pad(image, self.padding)
        return F.conv2d(image, self.weights, self.bias, stride=self.stride)


class HdrNetCurves(nn.Module):
    def __init__(self, weights):
        super().__init__()
        coefficients = "inference/coefficients/"

        def conv(name, stride=1):
            prefix = coefficients + name
            return SameConv(weights[prefix + "/weights"], weights.get(prefix + "/biases"), stride)

        def dense(name):
            prefix = coefficients + "global/" + name
            kernel = weights[prefix + "/weights"]
            layer = nn.Linear(*kernel.shape)
            with torch.no_grad():
                layer.weight.copy_(torch.from_numpy(kernel.T))
                layer.bias.copy_(torch.from_numpy(weights[prefix + "/biases"]))
            return layer

        self.splat = nn.Sequential(*(
            layer for index in range(1, 5) for layer in (conv(f"splat/conv{index}", 2), nn.ReLU())
        ))
        self.global_conv = nn.Sequential(conv("global/conv1", 2), nn.ReLU(), conv("global/conv2", 2), nn.ReLU())
        self.global_fc = nn.Sequential(dense("fc1"), nn.ReLU(), dense("fc2"), nn.ReLU(), dense("fc3"))
        self.local = nn.Sequential(conv("local/conv1"), nn.ReLU(), conv("local/conv2"))
        self.prediction = conv("prediction/conv1")
        self.register_buffer("grid_shape", torch.tensor([16, 16, 8], dtype=torch.float32))
        self.register_buffer("guide", torch.from_numpy(guide_lut(weights)))

    def forward(self, image):
        splat = self.splat(image)
        global_features = self.global_conv(splat).permute(0, 2, 3, 1).reshape(1, -1)
        context = self.global_fc(global_features)[..., None, None]
        prediction = self.prediction(torch.relu(self.local(splat) + context))
        grid = prediction.reshape(4, 3, 8, 16, 16).permute(3, 4, 2, 1, 0)
        return torch.cat((self.grid_shape, grid.flatten(), self.guide))


def guide_lut(weights):
    keys = "inference/guide/"
    axis = np.linspace(0, 1, 33, dtype=np.float32)
    b, g, r = np.meshgrid(axis, axis, axis, indexing="ij")
    rgb = np.stack((r, g, b), axis=-1).reshape(-1, 3)
    derived = rgb @ weights[keys + "ccm"] + weights[keys + "ccm_bias"]
    curve = np.maximum(derived[..., None] - weights[keys + "shifts"].reshape(3, 16), 0)
    curve = (curve * weights[keys + "slopes"].reshape(3, 16)).sum(axis=-1)
    mixed = curve @ weights[keys + "channel_mixing/weights"].reshape(3)
    return np.clip(mixed + weights[keys + "channel_mixing/biases"], 0, 1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkpoint", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    model = HdrNetCurves(checkpoint_weights(args.checkpoint)).eval()
    torch.onnx.export(
        model, (torch.zeros(1, 3, 256, 256),), str(args.output),
        input_names=["image"], output_names=["parameters"], opset_version=17, dynamo=False,
    )
    onnx.checker.check_model(str(args.output))


if __name__ == "__main__":
    main()
