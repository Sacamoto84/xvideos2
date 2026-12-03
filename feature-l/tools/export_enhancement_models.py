"""Export the sRGB predictors from checked-out upstream repositories."""

import argparse
import importlib.util
import sys
import types
from pathlib import Path

import onnx
import torch
from torch import nn
from torchvision.models import resnet18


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
    def __init__(self, models, path, portrait=False):
        super().__init__()
        rank = 10 if portrait else 8
        model = models.SVDLUT(
            backbone_type="resnet" if portrait else "cnn",
            lut_n_vertices=33, lut_n_ranks=rank, lut_weight_ranks=rank, grid_n_ranks=8,
        )
        model.load_state_dict(checkpoint(path))
        # Android resizes once, before running the predictor.
        self.backbone = model.backbone.model if portrait else model.backbone.model[1:]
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


def export(model, path, side=256, compact=False):
    torch.onnx.export(
        model.eval(), (torch.zeros(1, 3, side, side),), str(path),
        input_names=["image"], output_names=["parameters"], opset_version=17, dynamo=False,
    )
    if compact:
        # Store large weights in FP16 while keeping all inference operators in FP32.
        graph = onnx.load(path)
        casts = []
        for weight in graph.graph.initializer:
            if weight.data_type != onnx.TensorProto.FLOAT:
                continue
            values = onnx.numpy_helper.to_array(weight)
            if values.size < 4096:
                continue
            physical_name = weight.name + "_fp16"
            casts.append(onnx.helper.make_node("Cast", [physical_name], [weight.name], to=onnx.TensorProto.FLOAT))
            weight.CopyFrom(onnx.numpy_helper.from_array(values.astype("float16"), physical_name))
        nodes = casts + list(graph.graph.node)
        del graph.graph.node[:]
        graph.graph.node.extend(nodes)
        onnx.save(graph, path)
    onnx.checker.check_model(str(path))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("adaptive", type=Path, help="directory with models.py and sRGB checkpoints")
    parser.add_argument("spatial", type=Path, help="SVDLUT repository with models.py and pretrained/")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)

    # The full-resolution CUDA renderers are outside the predictor graphs.
    for name in ("trilinear", "trilinear_c", "trilinear_c._ext", "cpp_ext_interface"):
        sys.modules[name] = types.ModuleType(name)
    sys.modules["cpp_ext_interface"].bilinear_2Dslicing_lut_transform = None
    sys.modules["trilinear_c._ext"].trilinear = None

    adaptive = load_models("adaptive_models", args.adaptive)
    spatial = load_models("svdlut_models", args.spatial)
    # The checkpoints contain all ResNet weights, so avoid downloading ImageNet weights.
    spatial.models = types.SimpleNamespace(resnet18=lambda **_: resnet18(weights=None))
    export(AdaptivePredictor(adaptive, args.adaptive), args.output / "adaptive-lut.onnx")
    weights = args.spatial / "pretrained"
    export(SpatialPredictor(spatial, weights / "fiveK_sRGB.pth"), args.output / "svdlut.onnx")
    for version in ("a", "b", "c"):
        model = SpatialPredictor(spatial, weights / f"ppr10K_{version}.pth", portrait=True)
        export(model, args.output / f"svdlut-ppr10k-{version}.onnx", side=224, compact=True)


if __name__ == "__main__":
    main()
