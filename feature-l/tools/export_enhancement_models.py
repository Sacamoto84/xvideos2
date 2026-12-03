"""Export the sRGB predictors from checked-out upstream repositories."""

import argparse
import importlib.util
import sys
import types
from pathlib import Path

import onnx
import torch
from torch import nn


def load_models(name, directory):
    spec = importlib.util.spec_from_file_location(name, directory / "models.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def checkpoint(path):
    return torch.load(path, map_location="cpu", weights_only=True)


class AdaptivePredictor(nn.Module):
    def __init__(self, models, directory):
        super().__init__()
        classifier = models.Classifier()
        classifier.load_state_dict(checkpoint(directory / "classifier.pth"))
        self.classifier = classifier.model[1:]
        bases = checkpoint(directory / "LUTs.pth")
        self.register_buffer("bases", torch.stack([bases[str(i)]["LUT"].flatten() for i in range(3)]))

    def forward(self, image):
        return torch.matmul(self.classifier(image).reshape(1, 3), self.bases).flatten()


class SpatialPredictor(nn.Module):
    def __init__(self, models, directory):
        super().__init__()
        model = models.SVDLUT(lut_n_vertices=33, lut_n_ranks=8, grid_n_ranks=8)
        model.load_state_dict(checkpoint(directory / "fiveK_sRGB.pth"))
        self.backbone = model.backbone.model[1:]
        self.lut = model.gen_2d_lut
        self.lut_coefficients = model.gen_2d_lut_weight_bias
        self.grid = model.gen_2d_bilateral
        self.grid_coefficients = model.gen_2d_grid_weight_bias

    def forward(self, image):
        features = self.backbone(image).reshape(1, -1)
        lut = self.lut
        factors = lut.basis_luts_bank(lut.weights_generator(features)).reshape(-1, lut.n_svd)
        size, rank = lut.n_vertices, lut.n_singlar
        u, s, v = factors.split([size * rank, rank, rank * size], dim=1)
        tables = torch.bmm(u.reshape(-1, size, rank) * s.unsqueeze(1), v.reshape(-1, rank, size))
        lut_weights, lut_bias = self.lut_coefficients(features)
        grid, _ = self.grid(features)
        grid_weights, grid_bias = self.grid_coefficients(features)
        return torch.cat([value.flatten() for value in (tables, lut_weights, lut_bias, grid, grid_weights, grid_bias)])


def export(model, path):
    torch.onnx.export(
        model.eval(), (torch.zeros(1, 3, 256, 256),), str(path),
        input_names=["image"], output_names=["parameters"], opset_version=17, dynamo=False,
    )
    onnx.checker.check_model(str(path))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("adaptive", type=Path, help="directory with models.py and sRGB checkpoints")
    parser.add_argument("spatial", type=Path, help="directory with models.py and fiveK_sRGB.pth")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)

    # The upstream models import these modules for other backbones and for the
    # full-resolution CUDA renderer. Neither is used by this predictor export.
    for name in ("torchvision", "torchvision.models", "torchvision.transforms", "torchvision.transforms.functional",
                 "trilinear", "trilinear_c", "trilinear_c._ext", "cpp_ext_interface"):
        sys.modules[name] = types.ModuleType(name)
    sys.modules["torchvision"].models = sys.modules["torchvision.models"]
    sys.modules["torchvision"].transforms = sys.modules["torchvision.transforms"]
    sys.modules["torchvision.transforms"].functional = sys.modules["torchvision.transforms.functional"]
    sys.modules["torchvision.transforms.functional"].to_pil_image = None
    sys.modules["cpp_ext_interface"].bilinear_2Dslicing_lut_transform = None
    sys.modules["trilinear_c._ext"].trilinear = None

    adaptive = load_models("adaptive_models", args.adaptive)
    spatial = load_models("svdlut_models", args.spatial)
    export(AdaptivePredictor(adaptive, args.adaptive), args.output / "adaptive-lut.onnx")
    export(SpatialPredictor(spatial, args.spatial), args.output / "svdlut.onnx")


if __name__ == "__main__":
    main()
