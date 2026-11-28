"""Build the fixed-size INT8 ANVIL-S model used by Android export.

Source is NihilDigit/anvil@fa97e30f6aabe897bd4f6f82d971ad607f5d61fa,
onnx/D_unet_v3bs_nomv_1080p.onnx (MIT). Use onnx==1.23.2,
numpy==2.5.5, flatbuffers==25.12.19 and tflite==2.18.0.

    python feature-r/tools/convert_anvil.py <anvil-s.onnx> feature-r/src/main/assets/anvil

The Android input is fixed at 384 × 384 and already meets the model's
padding requirement. The convolutional body is preserved with NHWC
layout. Small synthetic pairs calibrate activation ranges and convolution
weights are quantized per output channel.
"""
from collections import Counter
import hashlib
from pathlib import Path
import sys
import numpy as np
import onnx
from onnx import helper, numpy_helper, TensorProto
from onnx.reference import ReferenceEvaluator
import flatbuffers
import tflite as schema


SIDE = 384
source = Path(sys.argv[1])
if hashlib.sha256(source.read_bytes()).hexdigest() != '65e871aed25b331e3a3747cf9019942121a94af71997476f5804a24b768cd0d8':
    raise ValueError('Unexpected ANVIL-S weights')
graph = onnx.load(source).graph
weights = {v.name: numpy_helper.to_array(v) for v in graph.initializer}
nodes = [n for n in graph.node if n.op_type in {'Conv', 'ConvTranspose', 'Relu', 'Add'}]
model_input = nodes[0].input[0]
model_output = nodes[-1].output[0]
refs = [n.output[0] for n in nodes]
probe = 48
reference_graph = helper.make_graph(nodes, 'calibration', [helper.make_tensor_value_info(model_input, TensorProto.FLOAT, [1, 6, probe, probe])], [helper.make_tensor_value_info(name, TensorProto.FLOAT, None) for name in refs], [v for v in graph.initializer if any((v.name in n.input for n in nodes))])
reference = ReferenceEvaluator(helper.make_model(reference_graph, opset_imports=[helper.make_opsetid('', 16)]))
lower_bounds, upper_bounds = ({n: 0.0 for n in refs}, {n: 0.0 for n in refs})
rng = np.random.default_rng(2026)
yy, xx = np.meshgrid(np.linspace(0, 1, probe), np.linspace(0, 1, probe), indexing='ij')
for it in range(18):
    phase = rng.uniform(0, 6.28, size=(1, 1, 3))
    color = 0.5 + 0.23 * np.sin((it % 6 + 2) * xx[..., None] * 7 + phase) + 0.19 * np.cos((it % 4 + 3) * yy[..., None] * 5 + phase)
    color += rng.normal(0, 0.025 + it % 3 * 0.04, size=(probe, probe, 3))
    mask = ((np.floor(xx * (3 + it % 9)) + np.floor(yy * (2 + it % 7))) % 2).astype(bool)
    color[mask] = color[mask] * 0.55 + rng.uniform(0, 0.45, size=3)
    color = np.clip(color, 0, 1).astype('float32')
    second = np.roll(color, shift=(it % 7 - 3, it % 9 - 4), axis=(0, 1))
    pair = np.concatenate([color, second], axis=-1)[None].transpose(0, 3, 1, 2)
    for name, arr in zip(refs, reference.run(refs, {model_input: pair})):
        lower_bounds[name] = min(lower_bounds[name], float(arr.min()))
        upper_bounds[name] = max(upper_bounds[name], float(arr.max()))
    print('calibration', it, flush=True)
builder = flatbuffers.Builder(2000000)
tensors = []
buffers = []
codes = []
ops = []
lookup = {}
shapes = {}
quants = {}

def offsets(values):
    builder.StartVector(4, len(values), 4)
    for v in reversed(values):
        builder.PrependUOffsetTRelative(v)
    return builder.EndVector()

def vec(a, dtype):
    return builder.CreateNumpyVector(np.asarray(a, dtype=dtype))

def buffer(data=None):
    value = None if data is None else builder.CreateByteVector(data.tobytes())
    schema.BufferStart(builder)
    if value is not None:
        schema.BufferAddData(builder, value)
    buffers.append(schema.BufferEnd(builder))
    return len(buffers) - 1

def tensor(name, shape, scale=None, zero=None, data=None, dtype=schema.TensorType.INT8):
    name_off = builder.CreateString(name)
    shape_off = vec(shape, np.int32)
    buffer_id = 0 if data is None else buffer(data)
    quant = 0
    if scale is not None:
        scale_off = vec(np.atleast_1d(scale), np.float32)
        zero_off = vec(np.atleast_1d(zero), np.int64)
        schema.QuantizationParametersStart(builder)
        schema.QuantizationParametersAddScale(builder, scale_off)
        schema.QuantizationParametersAddZeroPoint(builder, zero_off)
        quant = schema.QuantizationParametersEnd(builder)
    schema.TensorStart(builder)
    schema.TensorAddName(builder, name_off)
    schema.TensorAddShape(builder, shape_off)
    schema.TensorAddType(builder, dtype)
    schema.TensorAddBuffer(builder, buffer_id)
    schema.TensorAddHasRank(builder, True)
    if quant:
        schema.TensorAddQuantization(builder, quant)
    tensors.append(schema.TensorEnd(builder))
    lookup[name] = len(tensors) - 1
    shapes[name] = shape
    quants[name] = (scale, zero)
    return len(tensors) - 1

def output_tensor(name, shape):
    bottom, top = (lower_bounds[name] * 1.1, upper_bounds[name] * 1.1)
    scale = max(top - bottom, 0.001) / 255
    zero = int(np.clip(np.rint(-128 - bottom / scale), -128, 127))
    return tensor(name, shape, scale, zero)

def op(code, version, input_ids, out, opts=0, kind=0):
    key = (code, version)
    if key not in codes:
        codes.append(key)
    inputs = vec(input_ids, np.int32)
    outputs = vec([out], np.int32)
    schema.OperatorStart(builder)
    schema.OperatorAddOpcodeIndex(builder, codes.index(key))
    schema.OperatorAddInputs(builder, inputs)
    schema.OperatorAddOutputs(builder, outputs)
    if opts:
        schema.OperatorAddBuiltinOptionsType(builder, kind)
        schema.OperatorAddBuiltinOptions(builder, opts)
    ops.append(schema.OperatorEnd(builder))
buffer()
in_id = tensor(model_input, [1, SIDE, SIDE, 6], 1 / 255, -128)
uses = Counter((x for n in nodes for x in n.input))
i = 0
while i < len(nodes):
    node = nodes[i]
    kind = node.op_type
    name = node.output[0]
    src = node.input[0]
    shape = shapes[src]
    fused = kind in {'Conv', 'Add'} and i + 1 < len(nodes) and (nodes[i + 1].op_type == 'Relu') and (nodes[i + 1].input[0] == name) and (uses[name] == 1)
    if fused:
        i += 1
        name = nodes[i].output[0]
    activation = schema.ActivationFunctionType.RELU if fused else schema.ActivationFunctionType.NONE
    if kind in {'Conv', 'ConvTranspose'}:
        attrs = {a.name: helper.get_attribute_value(a) for a in node.attribute}
        sy, sx = attrs['strides']
        py, px, pry, prx = attrs['pads']
        dil_y, dil_x = attrs['dilations']
        assert dil_y == dil_x == 1 and attrs['group'] == 1
        data = weights[node.input[1]].transpose((0, 2, 3, 1) if kind == 'Conv' else (1, 2, 3, 0)).copy()
        w_scale = np.maximum(np.max(np.abs(data), axis=(1, 2, 3)) / 127, 1e-10)
        quantized = np.clip(np.rint(data / w_scale[:, None, None, None]), -127, 127).astype(np.int8)
        weight_id = tensor(name + '/kernel', list(data.shape), w_scale, np.zeros_like(w_scale, dtype=np.int64), quantized)
        bias_scale = w_scale * quants[src][0]
        bias = np.rint(weights[node.input[2]] / bias_scale).astype('int32')
        bias_id = tensor(name + '/bias', [len(bias)], bias_scale, np.zeros_like(bias, dtype=np.int64), bias, schema.TensorType.INT32)
        if kind == 'ConvTranspose':
            out_shape = [1, shape[1] * sy, shape[2] * sx, data.shape[0]]
            shape_id = tensor(name + '/shape', [4], data=np.asarray(out_shape, dtype='int32'), dtype=schema.TensorType.INT32)
            out = output_tensor(name, out_shape)
            schema.TransposeConvOptionsStart(builder)
            schema.TransposeConvOptionsAddPadding(builder, schema.Padding.VALID)
            schema.TransposeConvOptionsAddStrideH(builder, sy)
            schema.TransposeConvOptionsAddStrideW(builder, sx)
            op(schema.BuiltinOperator.TRANSPOSE_CONV, 3, [shape_id, weight_id, lookup[src], bias_id], out, schema.TransposeConvOptionsEnd(builder), schema.BuiltinOptions.TransposeConvOptions)
        else:
            kh, kw = data.shape[1:3]
            out = output_tensor(name, [1, (shape[1] + py + pry - kh) // sy + 1, (shape[2] + px + prx - kw) // sx + 1, data.shape[0]])
            padding = schema.Padding.SAME
            if sy != 1 or sx != 1:
                pad_data = np.asarray([[0, 0], [py, pry], [px, prx], [0, 0]], dtype='int32')
                pad_values = tensor(name + '/pad_values', [4, 2], data=pad_data, dtype=schema.TensorType.INT32)
                padded = tensor(name + '/padded', [1, shape[1] + py + pry, shape[2] + px + prx, shape[3]], *quants[src])
                op(schema.BuiltinOperator.PAD, 2, [lookup[src], pad_values], padded)
                src = name + '/padded'
                padding = schema.Padding.VALID
            schema.Conv2DOptionsStart(builder)
            schema.Conv2DOptionsAddPadding(builder, padding)
            schema.Conv2DOptionsAddStrideH(builder, sy)
            schema.Conv2DOptionsAddStrideW(builder, sx)
            schema.Conv2DOptionsAddFusedActivationFunction(builder, activation)
            op(schema.BuiltinOperator.CONV_2D, 3, [lookup[src], weight_id, bias_id], out, schema.Conv2DOptionsEnd(builder), schema.BuiltinOptions.Conv2DOptions)
    elif kind == 'Add':
        out = output_tensor(name, shape)
        schema.AddOptionsStart(builder)
        schema.AddOptionsAddFusedActivationFunction(builder, activation)
        op(schema.BuiltinOperator.ADD, 2, [lookup[x] for x in node.input], out, schema.AddOptionsEnd(builder), schema.BuiltinOptions.AddOptions)
    else:
        out = output_tensor(name, shape)
        op(schema.BuiltinOperator.RELU, 2, [lookup[src]], out)
    i += 1
code_offsets = []
for code, version in codes:
    schema.OperatorCodeStart(builder)
    schema.OperatorCodeAddBuiltinCode(builder, code)
    schema.OperatorCodeAddVersion(builder, version)
    schema.OperatorCodeAddDeprecatedBuiltinCode(builder, min(127, code))
    code_offsets.append(schema.OperatorCodeEnd(builder))
tensor_vector = offsets(tensors)
operator_vector = offsets(ops)
input_vector = vec([in_id], np.int32)
output_vector = vec([lookup[model_output]], np.int32)
name = builder.CreateString('main')
schema.SubGraphStart(builder)
schema.SubGraphAddTensors(builder, tensor_vector)
schema.SubGraphAddOperators(builder, operator_vector)
schema.SubGraphAddInputs(builder, input_vector)
schema.SubGraphAddOutputs(builder, output_vector)
schema.SubGraphAddName(builder, name)
subgraph = schema.SubGraphEnd(builder)
subgraph_vector = offsets([subgraph])
code_vector = offsets(code_offsets)
buffer_vector = offsets(buffers)
schema.ModelStart(builder)
schema.ModelAddVersion(builder, 3)
schema.ModelAddOperatorCodes(builder, code_vector)
schema.ModelAddSubgraphs(builder, subgraph_vector)
schema.ModelAddBuffers(builder, buffer_vector)
builder.Finish(schema.ModelEnd(builder), file_identifier=b'TFL3')
path = Path(sys.argv[2])
path.mkdir(parents=True, exist_ok=True)
(path / 'anvil-s-int8.tflite').write_bytes(builder.Output())
scale, zp = quants[model_output]
(path / 'quantization.properties').write_text(f'residual.scale={scale}\nresidual.zeroPoint={zp}\n')
print('scale', scale, 'zero', zp, 'shape', shapes[model_output], 'operators', len(ops), flush=True)
