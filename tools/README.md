# Tools

These scripts are optional developer utilities. They are not needed to run the app.
Any generated models are untrained demonstration weights and must not be presented
as diagnostic models.

## `generate_demo_models.py`

Generates the random-init ResNet-18 and ViT-Tiny TFLite demo models. It requires
Python 3.11 with TensorFlow 2.15 (CPU is sufficient). The script writes to:

```text
app/src/main/assets/models/
```

## `vim_pure_pytorch.py`

An independent pure-PyTorch Vision Mamba demonstration implementation used to
generate the random-init Vision Mamba-Ti demo TFLite model. It requires PyTorch
and, for TFLite export, a LiteRT Torch export environment. It is not a trained
classifier.

## `make_test_wav.py`

Generates synthetic WAV test signals. It does not use patient recordings.

Do not commit generated WAV files, patient data, trained weights, or local
environment paths.
