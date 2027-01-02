"""Step 6: the low stance, which is his action pose with the clean mask. python low.py <work folder>"""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *

info.update(json.load(open("out/a.json")))
a4 = cv2.imread("action_4x.png").astype("f4")
m = cv2.imread("action_m.png", 0)
f = cv2.imread("feet_4x.png").astype("f4")
# the soles go on a little below the piece that was cut out first
H4 = a4.shape[0]
over_ = 100 * 4
a4 = np.vstack([a4[: H4 - 40], f[over_ - 40 : over_ - 40 + 40 + 60]])
M = cv2.resize(m, (4040, 3200), interpolation=cv2.INTER_CUBIC).astype("f4") / 255
M = np.vstack([M[: H4 - 40], np.zeros((100, 4040), "f4")])
y0 = H4 - 46
z = a4[y0:]
lum = z.max(-1)
foot = (lum < 46) | ((z[..., 2] - z[..., 0] > 4) & (lum < 90))
xs = np.arange(4040)[None]
ys = (np.arange(z.shape[0])[:, None] + y0) / 4
sole = ((xs > 880) & (xs < 1184) & (ys < 803.5)) | ((xs > 2880) & (xs < 3360) & (ys < 781))
s = (foot & sole).astype("u1") * 255
s = cv2.morphologyEx(s, cv2.MORPH_CLOSE, np.ones((17, 17)))
M[y0:] = np.maximum(M[y0:], cv2.GaussianBlur(s, (0, 0), 1.6) / 255.0 * (ys < 803.5))
# the mask from the close-up, turned the way his head is turned here
mk = cv2.imread("mask.png", -1).astype("f4")
P = np.float32([(33, 203), (606, 194), (305, 210), (330, 611), (130, 470), (543, 472), (190, 263), (430, 256)])
Q = np.float32([(627.5, 155), (708.5, 175), (664.5, 168.5), (661.5, 219.5), (636, 198.5), (698, 207), (649.5, 168), (686, 176.5)]) * 4
old = np.zeros(a4.shape[:2], "u1")
cv2.fillPoly(
    old,
    [
        np.int32(
            np.array(
                [
                    (626, 152),
                    (640, 163),
                    (655, 169.5),
                    (664, 166.5),
                    (676, 171.5),
                    (690, 176),
                    (709, 169),
                    (711, 186),
                    (700, 209),
                    (672, 222),
                    (655, 220.5),
                    (640, 208),
                    (630, 190),
                ]
            )
            * 4
            * 16
        )
    ],
    255,
    cv2.LINE_AA,
    4,
)
old = cv2.GaussianBlur(old, (0, 0), 1.5) / 255.0
a4 = a4 * (1 - old[..., None]) + np.array([20, 18, 17]) * old[..., None]
T, _ = cv2.findHomography(P, Q)
w = cv2.warpPerspective(cv2.GaussianBlur(mk, (0, 0), 0.8), T, (a4.shape[1], a4.shape[0]), flags=cv2.INTER_AREA, borderValue=(0, 0, 0, 0))
k = np.clip(w[..., 3] / 255, 0, 1)
a4 = a4 * (1 - k[..., None]) + w[..., :3] * k[..., None]
# no light of the old mask on him any more
zx, zy = (600, 740), (140, 240)
r = (slice(zy[0] * 4, zy[1] * 4), slice(zx[0] * 4, zx[1] * 4))
q = a4[r]
X, Y = np.meshgrid(np.arange(q.shape[1]) / 4 + zx[0], np.arange(q.shape[0]) / 4 + zy[0])
g = np.clip((q[..., 1] - np.maximum(q[..., 0], q[..., 2]) - 8) / 22, 0, 1) * ((Y > 166) & (X > 622) & (X < 712)) * (1 - k[r])
gray = q.mean(-1, keepdims=True) * 0.75
a4[r] = q * (1 - g[..., None]) + gray * g[..., None]
K = 2.25
sz = (round(a4.shape[1] * K / 4), round(a4.shape[0] * K / 4))
im = cv2.resize(a4, sz, interpolation=cv2.INTER_AREA)
M = np.clip((cv2.resize(M, sz, interpolation=cv2.INTER_AREA) - 0.5) * 1.5 + 0.5, 0, 1)
save("a_low", im, M, (0, 0, 0, 0), K)
remember("a")
