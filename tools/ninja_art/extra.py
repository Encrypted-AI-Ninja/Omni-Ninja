"""Step 8: the flying end of the scarf from the action pose, and a medallion for each style. python extra.py <work folder>"""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *

info.update(json.load(open("out/a.json")))
a4 = cv2.imread("action_4x.png").astype("f4")
M = cv2.resize(cv2.imread("action_m.png", 0), (4040, 3200), interpolation=cv2.INTER_CUBIC).astype("f4") / 255
K = 4
x0, y0, x1, y1 = 735, 155, 960, 265
im = a4[y0 * 4 : y1 * 4, x0 * 4 : x1 * 4]
m = crisp(M[y0 * 4 : y1 * 4, x0 * 4 : x1 * 4]) * poly(
    [(757, 193), (790, 196), (828, 166), (884, 166), (926, 186), (956, 258), (930, 258), (898, 232), (872, 216), (838, 206), (800, 226), (757, 224)],
    (x0, y0, x1, y1),
    K,
    0.5,
)
save("a_sash", im, m, (x0 - 403, y0 + 8, 0, 0), K)
remember("a")


# --- medallions
def medal(layers, box, name, glow):
    n = 720
    X, Y = np.meshgrid(np.arange(n), np.arange(n))
    r = np.hypot(X - n / 2 + 0.5, Y - n / 2 + 0.5)
    bg = np.zeros((n, n, 3), "f4") + hexc("#101417") + (hexc(glow) - hexc("#101417")) * np.clip(1 - r / (n * 0.52), 0, 1)[..., None] ** 1.2 * 0.75
    s = n / (box[2] - box[0])
    for file, j in layers:
        p = cv2.imread(f"out/{file}.png", -1).astype("f4")
        i = j[file]
        k = s / i["scale"]
        p[..., :3] *= p[..., 3:] / 255
        T = np.float32([[k, 0, (i["x"] - box[0]) * s], [0, k, (i["y"] - box[1]) * s]])
        big = cv2.GaussianBlur(p, (0, 0), max(0.3, 0.4 / k)) if k < 0.8 else p
        w = cv2.warpAffine(big, T, (n, n), flags=cv2.INTER_LINEAR)
        bg = bg * (1 - w[..., 3:] / 255) + w[..., :3]
    if name == "spiky":
        # his eyes, as in the close-up
        f = cv2.imread("face_raw.png").astype("f4")
        e = np.zeros((640, 640), "u1")
        for q in (
            [(40, 50), (75, 45), (140, 61), (266, 114), (250, 134), (238, 166), (200, 174), (160, 180), (118, 176), (88, 150), (50, 110)],
            [(334, 102), (380, 107), (496, 46), (563, 37), (578, 97), (545, 140), (500, 169), (470, 173), (400, 168), (380, 164), (354, 128)],
        ):
            cv2.fillPoly(e, [np.int32(q)], 255, cv2.LINE_AA)
        e = cv2.GaussianBlur(e, (0, 0), 3).astype("f4") / 255
        k = s * 90 / 640
        T = np.float32([[k, 0, (233 - box[0]) * s], [0, k, (124 - box[1]) * s]])
        w = cv2.warpAffine(np.dstack([f * e[..., None], e]), T, (n, n), flags=cv2.INTER_AREA)
        bg = bg * (1 - w[..., 3:]) + w[..., :3]
    a = np.clip(n / 2 - 2 - r, 0, 1)
    R = n / 2
    g = np.clip(1 - np.abs(r - (R - 13)) / 11, 0, 1)
    g = np.minimum(g * 4, 1)
    c = hexc("#b88a4e") * (1.1 - 0.45 * (Y / n))[..., None] + 30 * np.clip(1 - np.abs(r - (R - 17)) / 3, 0, 1)[..., None]
    bg = bg * (1 - g[..., None]) + c * g[..., None]
    out = cv2.resize(np.dstack([bg, a * 255]).clip(0, 255).astype("u1"), (300, 300), interpolation=cv2.INTER_AREA)
    out = out.astype("u1")
    cv2.imwrite(f"out/style_{name}.webp", out, [cv2.IMWRITE_WEBP_QUALITY, 90])
    cv2.imwrite(f"out/style_{name}.png", out)


A = json.load(open("out/a.json"))
B = json.load(open("out/b.json"))
medal([("a_hair", A), ("a_ribbons", A), ("a_bust", A), ("a_head", A)], (132, 0, 422, 290), "spiky", "#2c4a48")
medal([("b_body", B), ("b_hair", B), ("b_head", B), ("b_eyes", B)], (62, 8, 344, 290), "hooded", "#5a2420")
