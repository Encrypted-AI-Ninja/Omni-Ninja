"""Step 1: cuts the figures out of the model sheet, and the hooded one out of his medallion, and draws them four times as large. python cut.py <work folder> [close] [front] [action] [feet] [hood]

The work folder needs isnet.onnx (isnet-anime) and esr.onnx (Real-ESRGAN, x4plus_anime_6B)."""

import os
import sys
import time

import cv2
import numpy as np
import onnxruntime as ort

HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(sys.argv[1])
so = ort.SessionOptions()
so.intra_op_num_threads = 3
img = cv2.imread(os.path.join(HERE, "sheet.jpg"))
P = {
    "close": img[60:1139, 0:562],
    "front": img[60:1139, 563:1125],
    "action": img[1160:1960, 60:1070],
    "feet": img[1860:1990, 60:1070],
    "hood": cv2.imread(os.path.join(HERE, "hood.png")),
}
seg = ort.InferenceSession("isnet.onnx", so)
inp = seg.get_inputs()[0]
print(inp.name, inp.shape)


def matte(im):
    h, w = im.shape[:2]
    s = 1024 / max(h, w)
    nh, nw = int(h * s), int(w * s)
    c = np.zeros((1024, 1024, 3), "f4")
    oy, ox = (1024 - nh) // 2, (1024 - nw) // 2
    c[oy : oy + nh, ox : ox + nw] = cv2.resize(im, (nw, nh), interpolation=cv2.INTER_CUBIC)[:, :, ::-1] / 255.0
    for mean in ((0, 0, 0),):
        y = seg.run(None, {inp.name: ((c - np.array(mean))[None].transpose(0, 3, 1, 2)).astype("f4")})[0][0, 0]
    return cv2.resize(y[oy : oy + nh, ox : ox + nw], (w, h), interpolation=cv2.INTER_CUBIC).clip(0, 1)


esr = ort.InferenceSession("esr.onnx", so)


def up4(im, tile=140, pad=12):
    h, w = im.shape[:2]
    out = np.zeros((h * 4, w * 4, 3), "f4")
    x = im[:, :, ::-1].astype("f4") / 255
    x = cv2.copyMakeBorder(x, pad, pad, pad, pad, cv2.BORDER_REFLECT)
    for y in range(0, h, tile):
        for xx in range(0, w, tile):
            th, tw = min(tile, h - y), min(tile, w - xx)
            t = x[y : y + th + 2 * pad, xx : xx + tw + 2 * pad]
            r = esr.run(None, {"x": t.transpose(2, 0, 1)[None]})[0][0].transpose(1, 2, 0)
            out[y * 4 : (y + th) * 4, xx * 4 : (xx + tw) * 4] = r[pad * 4 : (pad + th) * 4, pad * 4 : (pad + tw) * 4]
    return (out.clip(0, 1) * 255).astype("u1")[:, :, ::-1]


for k in sys.argv[2:] or P:
    im = P[k]
    t = time.time()
    m = matte(im)
    cv2.imwrite(f"{k}_m.png", (m * 255).astype("u1"))
    print(k, im.shape, "matte", round(time.time() - t, 1))
    t = time.time()
    u = up4(im)
    cv2.imwrite(f"{k}_4x.png", u)
    print("4x", u.shape, round(time.time() - t, 1))
    g = (im * m[..., None] + np.array([200, 80, 200]) * (1 - m[..., None])).astype("u1")
    cv2.imwrite(f"{k}_cut.png", g)
