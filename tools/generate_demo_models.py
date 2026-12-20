"""Generate the two clearly-labelled UNTRAINED demo TFLite models.

These are real ResNet-18 / ViT-Tiny graph structures with random initialization. They exist only
so the app can exercise GPU inference, latency measurement and model management without claiming
any medical capability. Do not present their outputs as diagnoses.

Run with the Python 3.11 TensorFlow environment installed by the project tooling.
"""
from __future__ import annotations

import os
import pathlib
import random

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")
os.environ.setdefault("KERAS_BACKEND", "tensorflow")

import numpy as np
import tensorflow as tf
from tensorflow import keras
from tensorflow.keras import layers

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "app" / "src" / "main" / "assets" / "models"
OUT_DIR.mkdir(parents=True, exist_ok=True)

SEED = 20261104
IMAGE_SIZE = 224
NUM_CLASSES = 3


def set_seed() -> None:
    random.seed(SEED)
    np.random.seed(SEED)
    tf.random.set_seed(SEED)


def basic_block(x, filters: int, stride: int, name: str):
    shortcut = x
    x = layers.Conv2D(
        filters, 3, strides=stride, padding="same", use_bias=False, name=f"{name}_conv1"
    )(x)
    x = layers.BatchNormalization(name=f"{name}_bn1")(x)
    x = layers.ReLU(max_value=None, name=f"{name}_relu1")(x)
    x = layers.Conv2D(
        filters, 3, strides=1, padding="same", use_bias=False, name=f"{name}_conv2"
    )(x)
    x = layers.BatchNormalization(name=f"{name}_bn2")(x)
    if stride != 1 or shortcut.shape[-1] != filters:
        shortcut = layers.Conv2D(
            filters, 1, strides=stride, padding="same", use_bias=False,
            name=f"{name}_proj_conv",
        )(shortcut)
        shortcut = layers.BatchNormalization(name=f"{name}_proj_bn")(shortcut)
    x = layers.Add(name=f"{name}_add")([x, shortcut])
    return layers.ReLU(max_value=None, name=f"{name}_out")(x)


def build_resnet18():
    inputs = keras.Input(batch_shape=(1, IMAGE_SIZE, IMAGE_SIZE, 3), name="input")
    x = layers.ZeroPadding2D(3, name="stem_pad")(inputs)
    x = layers.Conv2D(64, 7, strides=2, use_bias=False, name="stem_conv")(x)
    x = layers.BatchNormalization(name="stem_bn")(x)
    x = layers.ReLU(max_value=None, name="stem_relu")(x)
    x = layers.MaxPooling2D(3, strides=2, padding="same", name="stem_pool")(x)

    for i, stride in ((0, 1), (1, 2)):
        x = basic_block(x, 64, stride, f"layer1_{i}")
    for i, stride in ((0, 1), (1, 2)):
        x = basic_block(x, 128, stride, f"layer2_{i}")
    for i, stride in ((0, 1), (1, 2)):
        x = basic_block(x, 256, stride, f"layer3_{i}")
    for i, stride in ((0, 1), (1, 2)):
        x = basic_block(x, 512, stride, f"layer4_{i}")
    x = layers.GlobalAveragePooling2D(name="gap")(x)
    outputs = layers.Dense(NUM_CLASSES, name="logits")(x)
    return keras.Model(inputs, outputs, name="resnet18_demo_untrained")


class PatchEmbedding(layers.Layer):
    def __init__(self, dim: int, patch: int = 16, **kwargs):
        super().__init__(**kwargs)
        self.dim = dim
        self.patch = patch
        self.projection = layers.Conv2D(
            dim, patch, strides=patch, use_bias=True, name="patch_conv"
        )

    def build(self, input_shape):
        self.class_token = self.add_weight(
            name="class_token", shape=(1, 1, self.dim),
            initializer=keras.initializers.RandomNormal(stddev=0.02), trainable=True,
        )
        self.position = self.add_weight(
            name="position", shape=(1, 197, self.dim),
            initializer=keras.initializers.RandomNormal(stddev=0.02), trainable=True,
        )
        super().build(input_shape)

    def call(self, inputs):
        patches = self.projection(inputs)
        patches = tf.reshape(patches, [1, 196, self.dim])
        tokens = tf.concat([self.class_token, patches], axis=1)
        return tokens + self.position


class Gelu(layers.Layer):
    def call(self, inputs):
        return tf.nn.gelu(inputs, approximate=False)


class TransformerBlock(layers.Layer):
    def __init__(self, dim: int = 192, heads: int = 3, mlp_dim: int = 768, **kwargs):
        super().__init__(**kwargs)
        self.dim = dim
        self.heads = heads
        self.head_dim = dim // heads
        self.mlp_dim = mlp_dim
        self.norm1 = layers.LayerNormalization(epsilon=1e-6, name="norm1")
        self.q = layers.Dense(self.dim, name="q")
        self.k = layers.Dense(self.dim, name="k")
        self.v = layers.Dense(self.dim, name="v")
        self.proj = layers.Dense(self.dim, name="proj")
        self.norm2 = layers.LayerNormalization(epsilon=1e-6, name="norm2")
        self.fc1 = layers.Dense(self.mlp_dim, name="fc1")
        self.gelu = Gelu(name="gelu")
        self.fc2 = layers.Dense(self.dim, name="fc2")

    def call(self, inputs):
        y = self.norm1(inputs)
        q = tf.reshape(self.q(y), [1, 197, self.heads, self.head_dim])
        k = tf.reshape(self.k(y), [1, 197, self.heads, self.head_dim])
        v = tf.reshape(self.v(y), [1, 197, self.heads, self.head_dim])
        q = tf.transpose(q, [0, 2, 1, 3])
        k = tf.transpose(k, [0, 2, 1, 3])
        v = tf.transpose(v, [0, 2, 1, 3])
        scale = tf.cast(self.head_dim, tf.float32) ** -0.5
        weights = tf.matmul(q * scale, k, transpose_b=True)
        weights = tf.nn.softmax(weights, axis=-1)
        attended = tf.matmul(weights, v)
        attended = tf.transpose(attended, [0, 2, 1, 3])
        attended = tf.reshape(attended, [1, 197, self.dim])
        x = inputs + self.proj(attended)
        y = self.norm2(x)
        y = self.fc2(self.gelu(self.fc1(y)))
        return x + y


def build_vit_tiny(head: str = "class_mask_mean"):
    inputs = keras.Input(batch_shape=(1, IMAGE_SIZE, IMAGE_SIZE, 3), name="input")
    x = PatchEmbedding(192, name="patch_embedding")(inputs)
    for i in range(12):
        x = TransformerBlock(192, 3, 768, name=f"block_{i}")(x)
    x = layers.LayerNormalization(epsilon=1e-6, name="final_norm")(x)
    # LiteRT's GPU delegate rejects STRIDED_SLICE with shrink_axis_mask. The standard
    # x[:, 0, :] class-token extraction exports exactly that. These variants keep the ViT
    # backbone unchanged while producing a GPU-compatible classifier head.
    if head == "class_mask_mean":
        # 197 at the class-token position, 0 elsewhere; mean over 197 positions == token 0.
        mask = tf.constant(
            ([[197.0] + [0.0] * 196]), dtype=tf.float32, shape=(1, 197, 1)
        )
        cls = tf.reduce_mean(x * mask, axis=1)
    elif head == "mask_matmul":
        mask = tf.constant(
            ([[[1.0] + [0.0] * 196]]), dtype=tf.float32, shape=(1, 1, 197)
        )
        cls = tf.reshape(tf.matmul(mask, x), [1, 192])
    elif head == "mean_pool":
        cls = tf.reduce_mean(x, axis=1)
    elif head == "strided_slice":
        cls = tf.reshape(x[:, :1, :], [1, 192])
    else:
        raise ValueError(f"unknown ViT head: {head}")
    outputs = layers.Dense(NUM_CLASSES, name="logits")(cls)
    return keras.Model(inputs, outputs, name="vit_tiny_demo_untrained")


def convert_and_check(model, destination: pathlib.Path, fp16: bool = False) -> None:
    run_model = tf.function(lambda x: model(x))
    concrete = run_model.get_concrete_function(
        tf.TensorSpec([1, IMAGE_SIZE, IMAGE_SIZE, 3], tf.float32, name="input")
    )
    converter = tf.lite.TFLiteConverter.from_concrete_functions([concrete], run_model)
    if fp16:
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
        converter.target_spec.supported_types = [tf.float16]
    else:
        converter.optimizations = []
    converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS]
    try:
        converter._experimental_disable_per_channel = True  # broadest mobile compatibility
    except Exception:
        pass
    tflite = converter.convert()
    destination.write_bytes(tflite)

    interpreter = tf.lite.Interpreter(model_path=str(destination), num_threads=1)
    interpreter.allocate_tensors()
    in_detail = interpreter.get_input_details()[0]
    out_detail = interpreter.get_output_details()[0]
    assert list(in_detail["shape"]) == [1, IMAGE_SIZE, IMAGE_SIZE, 3], in_detail["shape"]
    assert list(out_detail["shape"]) == [1, NUM_CLASSES], out_detail["shape"]
    interpreter.set_tensor(in_detail["index"], np.zeros((1, IMAGE_SIZE, IMAGE_SIZE, 3), np.float32))
    interpreter.invoke()
    result = interpreter.get_tensor(out_detail["index"])
    assert result.shape == (1, NUM_CLASSES)
    print(
        f"wrote {destination.name}: {destination.stat().st_size / 1e6:.1f} MB "
        f"input={list(in_detail['shape'])} output={list(out_detail['shape'])} "
        f"demo_output={np.round(result[0], 3).tolist()}"
    )


def main() -> None:
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("--vit-only", action="store_true")
    parser.add_argument("--resnet-only", action="store_true")
    parser.add_argument("--vit-head", default="class_mask_mean")
    parser.add_argument("--fp16", action="store_true")
    parser.add_argument("--out-dir", default=None)
    args = parser.parse_args()
    out_dir = pathlib.Path(args.out_dir) if args.out_dir else OUT_DIR
    out_dir.mkdir(parents=True, exist_ok=True)
    suffix = "_fp16" if args.fp16 else ""
    set_seed()
    print("TensorFlow", tf.__version__)
    if not args.vit_only:
        print("building ResNet-18 demo (untrained)")
        resnet = build_resnet18()
        resnet.summary(line_length=100)
        convert_and_check(resnet, out_dir / f"resnet18_demo{suffix}.tflite", fp16=args.fp16)
    if not args.resnet_only:
        set_seed()
        print(f"building ViT-T demo (untrained, head={args.vit_head})")
        vit = build_vit_tiny(args.vit_head)
        vit.summary(line_length=100)
        convert_and_check(vit, out_dir / f"vit_t_demo{suffix}.tflite", fp16=args.fp16)
    print("done. These are random-weight demos, not lung-sound classifiers.")


if __name__ == "__main__":
    main()
