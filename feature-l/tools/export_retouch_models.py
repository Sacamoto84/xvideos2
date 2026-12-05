"""Export the Zero-DCE++ curve predictor."""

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
    parser.add_argument("dce", type=Path, help="Zero-DCE++ directory")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    dce = load_model_source(args.dce / "model.py")
    dce_model = load_weights(dce.enhance_net_nopool(1), args.dce / "snapshots_Zero_DCE++/Epoch99.pth")
    export(DceCurves(dce_model), args.output / "zero-dce-plus-plus.onnx")


if __name__ == "__main__":
    main()
