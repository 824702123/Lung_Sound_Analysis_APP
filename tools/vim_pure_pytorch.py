#!/usr/bin/env python3
"""Pure-PyTorch Vision Mamba (no mamba_ssm / CUDA / Triton custom ops).

This is an export/feasibility model, not a trained lung classifier. The selective
scan is a plain Python loop over the token sequence, so it can be torch.export'ed
and lowered by LiteRT Torch. A small `--probe` model isolates the mobile GPU
compiler question before attempting the full 24-layer Vim-Ti.
"""
from __future__ import annotations

import argparse
import math
from pathlib import Path

import torch
import torch.nn as nn
import torch.nn.functional as F


class PureMambaBlock(nn.Module):
    def __init__(self, dim: int, d_state: int = 8, expand: int = 2, d_conv: int = 4):
        super().__init__()
        inner = dim * expand
        self.dim = dim
        self.inner = inner
        self.d_state = d_state
        self.dt_rank = max(1, math.ceil(dim / 16))
        self.norm = nn.LayerNorm(dim, eps=1e-6)
        # Separate projections are a reparameterization of Mamba's fused in_proj and x_proj.
        self.x_proj = nn.Linear(dim, inner, bias=False)
        self.z_proj = nn.Linear(dim, inner, bias=False)
        self.conv = nn.Conv1d(inner, inner, d_conv, groups=inner, padding=d_conv - 1)
        self.dt_in = nn.Linear(inner, self.dt_rank, bias=False)
        self.b_in = nn.Linear(inner, d_state, bias=False)
        self.c_in = nn.Linear(inner, d_state, bias=False)
        self.dt_proj = nn.Linear(self.dt_rank, inner)
        self.a_log = nn.Parameter(torch.log(torch.arange(1, d_state + 1, dtype=torch.float32)).repeat(inner, 1))
        self.d_skip = nn.Parameter(torch.ones(inner))
        self.out_proj = nn.Linear(inner, dim, bias=False)

    def selective_scan(self, u: torch.Tensor, dt: torch.Tensor, b: torch.Tensor, c: torch.Tensor):
        # u: [B, inner, L], dt: [B, inner, L], b/c: [B, state, L]
        bsz, inner, length = u.shape
        state = self.d_state
        a = -torch.exp(self.a_log)                      # [inner, state]
        h = torch.zeros((bsz, inner, state), dtype=u.dtype, device=u.device)
        ys = []
        for t in range(length):
            dt_t = dt[:, :, t]                          # [B, inner]
            # LiteRT's GPU delegate rejects cross-broadcast MUL such as
            # [B,inner,1] * [1,inner,state] or [B,inner,1] * [B,1,state].
            # Materialize the broadcast explicitly so every MUL has equal shapes.
            dt_col = dt_t.unsqueeze(-1).expand(-1, -1, state)
            a_full = a.unsqueeze(0).expand(bsz, -1, -1)  # [B, inner, state]
            d_a = torch.exp(dt_col * a_full)
            b_full = b[:, :, t].unsqueeze(1).expand(-1, inner, -1)
            d_b = dt_col * b_full
            h = h * d_a + u[:, :, t].unsqueeze(-1) * d_b
            c_full = c[:, :, t].unsqueeze(1).expand(-1, inner, -1)
            y_t = (h * c_full).sum(dim=-1)
            y_t = y_t + self.d_skip.unsqueeze(0) * u[:, :, t]
            ys.append(y_t)
        return torch.stack(ys, dim=-1)

    def forward(self, x: torch.Tensor):
        # x: [B, L, dim]
        residual = x
        y = self.norm(x)
        u = self.x_proj(y).transpose(1, 2)              # [B, inner, L]
        z = self.z_proj(y).transpose(1, 2)
        u = F.silu(self.conv(u)[..., : x.shape[1]])
        dt = F.softplus(self.dt_proj(self.dt_in(u.transpose(1, 2)))).transpose(1, 2)
        b = self.b_in(u.transpose(1, 2)).transpose(1, 2)
        c = self.c_in(u.transpose(1, 2)).transpose(1, 2)
        y = self.selective_scan(u, dt, b, c)
        y = y * F.silu(z)
        y = self.out_proj(y.transpose(1, 2))
        return residual + y


class PatchEmbed(nn.Module):
    def __init__(self, dim: int, patch: int = 16):
        super().__init__()
        self.proj = nn.Conv2d(3, dim, patch, patch)
        self.grid = 224 // patch
        self.num_patches = self.grid * self.grid
        self.cls = nn.Parameter(torch.zeros(1, 1, dim))
        self.pos = nn.Parameter(torch.zeros(1, self.num_patches + 1, dim))
        nn.init.trunc_normal_(self.pos, std=0.02)
        nn.init.trunc_normal_(self.cls, std=0.02)

    def forward(self, x_nhwc: torch.Tensor):
        # PyTorch's NCHW convention is introduced inside the graph so the LiteRT input
        # remains the app contract [1, 224, 224, 3].
        x = x_nhwc.permute(0, 3, 1, 2).contiguous()
        x = self.proj(x).flatten(2).transpose(1, 2)     # [B, 196, dim]
        cls = self.cls.expand(x.shape[0], -1, -1)
        mid = self.num_patches // 2
        x = torch.cat((x[:, :mid], cls, x[:, mid:]), dim=1)
        return x + self.pos


class PureVim(nn.Module):
    def __init__(self, dim: int = 32, depth: int = 1, d_state: int = 8, num_classes: int = 3):
        super().__init__()
        self.embed = PatchEmbed(dim)
        self.blocks = nn.ModuleList([PureMambaBlock(dim, d_state) for _ in range(depth)])
        self.norm = nn.LayerNorm(dim, eps=1e-6)
        self.head = nn.Linear(dim, num_classes)
        self.tokens = self.embed.num_patches + 1
        self.mid = self.embed.num_patches // 2
        mask = torch.zeros(1, self.tokens, 1)
        mask[:, self.mid, :] = float(self.tokens)       # mean over tokens == middle token
        self.register_buffer("cls_mask", mask, persistent=True)

    def forward(self, x: torch.Tensor):
        x = self.embed(x)
        for block in self.blocks:
            x = block(x)
        x = self.norm(x)
        cls = (x * self.cls_mask).mean(dim=1)
        return self.head(cls)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--probe", action="store_true", help="tiny 1-layer probe")
    parser.add_argument("--out", default="testdata/vim_pure_probe.tflite")
    args = parser.parse_args()
    torch.manual_seed(11)
    if args.probe:
        model = PureVim(dim=32, depth=1, d_state=8)
    else:
        # Vim-Ti geometry: patch 16, dim 192, 24 blocks, state 16.
        model = PureVim(dim=192, depth=24, d_state=16)
    model.eval()
    n_params = sum(p.numel() for p in model.parameters())
    print(f"params={n_params/1e6:.2f}M")
    sample = torch.rand(1, 224, 224, 3)
    with torch.no_grad():
        out = model(sample)
    print("torch output", out.tolist())
    import litert_torch

    with torch.no_grad():
        edge = litert_torch.convert(model, (sample,))
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    edge.export(str(out_path))
    print("wrote", out_path, out_path.stat().st_size)


if __name__ == "__main__":
    main()
