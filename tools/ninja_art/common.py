"""What the scripts here have in common. Every one of them works in the folder that is given as its first argument."""

import json
import os
import sys

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(sys.argv[1])
S = 3
os.makedirs("out", exist_ok=True)
pic = cv2.imread("pic.png")
al = cv2.imread("pic_m.png", 0).astype("f4") / 255
H, W = al.shape
f4 = cv2.imread("front_4x.png")
c4 = cv2.imread("close_4x.png")
flow = np.load("flow.npy").astype("f4")
share = np.load("share.npy").astype("f4")
B = np.load("B.npy")
inv = cv2.invertAffineTransform(B)
c4b = cv2.GaussianBlur(c4, (0, 0), 0.8)
hexc = lambda c: np.array([int(c[i : i + 2], 16) for i in (5, 3, 1)], "f4")


def grid(box, K):
    x0, y0, x1, y1 = box
    py, px = np.mgrid[0 : round((y1 - y0) * K), 0 : round((x1 - x0) * K)].astype("f4")
    return (px + 0.5) / K + x0, (py + 0.5) / K + y0


def take(img, X, Y, k, it=cv2.INTER_CUBIC, border=cv2.BORDER_REPLICATE):
    return cv2.remap(img, (X * k - 0.5).astype("f4"), (Y * k - 0.5).astype("f4"), it, borderMode=border)


def drawn(box, K):
    """The full figure with the sharp close-up in it, at so many dots for a pixel of the sheet."""
    X, Y = grid(box, K)
    small = f4 if K >= 3 else cv2.resize(f4, None, fx=K / 4, fy=K / 4, interpolation=cv2.INTER_AREA)
    f = take(small, X, Y, small.shape[1] / 562).astype("f4")
    dx, dy, sh = (take(a, X, Y, S, cv2.INTER_LINEAR) for a in (flow[..., 0].copy(), flow[..., 1].copy(), share))
    qx, qy = X * S + dx, Y * S + dy
    cx, cy = inv[0, 0] * qx + inv[0, 1] * qy + inv[0, 2], inv[1, 0] * qx + inv[1, 1] * qy + inv[1, 2]
    src = c4b if K >= 6 else cv2.GaussianBlur(c4, (0, 0), 11.8 / K / 2.2)
    c = cv2.remap(src, cx.astype("f4"), cy.astype("f4"), cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE).astype("f4")
    return f * (1 - sh[..., None]) + c * sh[..., None]


def poly(pts, box, K, soft=1.2):
    """A shape in the picture of a layer."""
    x0, y0, x1, y1 = box
    z = np.zeros((round((y1 - y0) * K), round((x1 - x0) * K)), "u1")
    cv2.fillPoly(z, [np.int32((np.array(pts, float) - [x0, y0]) * K * 16)], 255, lineType=cv2.LINE_AA, shift=4)
    return cv2.GaussianBlur(z, (0, 0), max(0.3, soft * K / 3)).astype("f4") / 255


def matte(box, K):
    X, Y = grid(box, K)
    return take(al, X, Y, S, cv2.INTER_LINEAR, cv2.BORDER_CONSTANT)


def over(img, col, a):
    return img * (1 - a[..., None]) + col * a[..., None]


def ramp(v, stops):
    k = [q[0] for q in stops]
    c = np.array([hexc(q[1]) for q in stops])
    return np.stack([np.interp(v, k, c[:, i]) for i in range(3)], -1).astype("f4")


def stroke(img, pts, wide, color, box, K, alpha=1.0, soft=0.7):
    p = np.array(pts, float)
    t = np.linspace(0, 1, 40)[:, None]
    q = ((1 - t) ** 2 * p[0] + 2 * t * (1 - t) * p[1] + t * t * p[2] - [box[0], box[1]]) * K
    z = np.zeros(img.shape[:2], "u1")
    for i in range(39):
        cv2.line(
            z,
            tuple(np.int32(q[i] * 16)),
            tuple(np.int32(q[i + 1] * 16)),
            255,
            max(1, int(round(wide * K * np.sin(np.pi * (i + 0.5) / 39) ** 0.6))),
            cv2.LINE_AA,
            4,
        )
    return over(img, hexc(color), cv2.GaussianBlur(z, (0, 0), soft * K / 3).astype("f4") / 255 * alpha)


def crisp(m):
    return np.clip((m - 0.5) * 1.7 + 0.5, 0, 1)


def bleed(img, m):
    """The color goes on beyond the edge, so that no light seam shows there."""
    out = img.copy().astype("f4")
    w = (m > 0.95).astype("f4")
    acc = out * w[..., None]
    ww = w.copy()
    for s in (2, 4, 8, 16, 32, 64):
        a = cv2.GaussianBlur(acc, (0, 0), s)
        b = cv2.GaussianBlur(ww, (0, 0), s)
        new = (w < 0.5) & (b > 1e-3)
        out[new] = (a / np.maximum(b, 1e-3)[..., None])[new]
        w = np.where(new, 1, w)
        acc = out * w[..., None]
        ww = w
    return np.where((m > 0.95)[..., None], img, out)


info = {}


def remember(name):
    json.dump(info, open(f"out/{name}.json", "w"), indent=1)


def save(name, img, m, box, K, quality=90, clean=True):
    m = np.where(m < 0.12, 0, m)
    if clean:
        n, lab, st, _ = cv2.connectedComponentsWithStats((m > 0.12).astype("u1"))
        if n > 2:
            big = st[1:, 4].max()
            for i in range(1, n):
                if st[i, 4] < big * 0.01:
                    m = np.where(lab == i, 0, m)
    ys, xs = np.where(m > 0.03)
    a, b, c, d = max(xs.min() - 2, 0), max(ys.min() - 2, 0), min(xs.max() + 3, m.shape[1]), min(ys.max() + 3, m.shape[0])
    o = np.dstack([bleed(img, m), m * 255]).clip(0, 255).astype("u1")[b:d, a:c]
    cv2.imwrite(f"out/{name}.png", o)
    cv2.imwrite(f"out/{name}.webp", o, [cv2.IMWRITE_WEBP_QUALITY, quality])
    info[name] = dict(x=round(box[0] + a / K, 3), y=round(box[1] + b / K, 3), scale=K)
    print(name, o.shape, os.path.getsize(f"out/{name}.webp") // 1024, "KB")
