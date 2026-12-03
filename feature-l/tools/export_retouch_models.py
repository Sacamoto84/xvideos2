"""Export the CSRNet LUT predictor and the Zero-DCE++ curve predictor."""

import argparse
import importlib.util
from pathlib import Path

import onnx
import torch
from torch import nn


def load_model_source(path):
    spec = importlib.util.spec_from_file_location(path.stem, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def load_weights(model, path):
    model.load_state_dict(torch.load(path, map_location="cpu", weights_only=True))
    return model.eval()


class CsrLut(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model
        axis = torch.linspace(0, 1, 33)
        b, g, r = torch.meshgrid(axis, axis, axis, indexing="ij")
        self.register_buffer("colors", torch.stack((r, g, b)).reshape(1, 3, 33 ** 2, 33))

    def forward(self, image):
        model = self.model
        condition = model.cond_net(image)
        value = self.colors
        for i in range(1, 4):
            value = getattr(model, f"conv{i}")(value)
            scale = getattr(model, f"cond_scale{i}")(condition)[..., None, None]
            shift = getattr(model, f"cond_shift{i}")(condition)[..., None, None]
            value = value * scale + shift + value
            if i < 3:
                value = model.act(value)
        return value.flatten()


class DceCurves(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, image):
        return self.model(image)[1].flatten()


def export(model, path):
    torch.onnx.export(
        model.eval(), (torch.zeros(1, 3, 128, 128),), str(path),
        input_names=["image"], output_names=["parameters"], opset_version=17, dynamo=False,
        dynamic_axes={"image": {2: "height", 3: "width"}, "parameters": {0: "count"}},
    )
    onnx.checker.check_model(str(path))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csr", type=Path, help="CSRNet repository")
    parser.add_argument("dce", type=Path, help="Zero-DCE++ directory")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    csr = load_model_source(args.csr / "codes/models/archs/CSRNet_arch.py")
    csr_model = load_weights(csr.CSRNet(), args.csr / "experiments/pretrain_models/csrnet.pth")
    export(CsrLut(csr_model), args.output / "csrnet.onnx")

    dce = load_model_source(args.dce / "model.py")
    dce_model = load_weights(dce.enhance_net_nopool(1), args.dce / "snapshots_Zero_DCE++/Epoch99.pth")
    export(DceCurves(dce_model), args.output / "zero-dce-plus-plus.onnx")


if __name__ == "__main__":
    main()
