"""Step 3: takes his face apart: the skin and the mask without eyes, brows and lights, and each of those as a picture of its own. python face.py <work folder>"""

import json
import os
import sys

import cv2
import numpy as np

os.chdir(sys.argv[1])
a = cv2.imread("face_raw.png")
N = 640


def poly(p, soft=1.0, grow=0):
    z = np.zeros((N, N), "u1")
    cv2.fillPoly(z, [np.int32(np.array(p, float) * 16)], 255, lineType=cv2.LINE_AA, shift=4)
    if grow:
        z = cv2.dilate(z, np.ones((grow * 2 + 1,) * 2))
    return cv2.GaussianBlur(z, (0, 0), soft).astype("f4") / 255 if soft else z


FACE = [
    (43, 42),
    (100, 47),
    (200, 57),
    (290, 60),
    (380, 57),
    (480, 48),
    (559, 39),
    (563, 60),
    (572, 120),
    (577, 178),
    (604, 190),
    (604, 240),
    (603, 283),
    (590, 360),
    (572, 425),
    (545, 470),
    (492, 522),
    (440, 570),
    (395, 604),
    (330, 611),
    (280, 606),
    (222, 572),
    (172, 522),
    (130, 470),
    (98, 400),
    (68, 322),
    (48, 286),
    (36, 236),
    (42, 196),
]
MASK = [
    (40, 214),
    (90, 246),
    (150, 264),
    (190, 263),
    (225, 249),
    (270, 216),
    (305, 210),
    (335, 216),
    (380, 241),
    (430, 256),
    (480, 253),
    (540, 236),
    (602, 196),
    (604, 283),
    (590, 360),
    (572, 425),
    (545, 470),
    (492, 522),
    (440, 570),
    (395, 604),
    (330, 611),
    (280, 606),
    (222, 572),
    (172, 522),
    (130, 470),
    (98, 400),
    (68, 322),
    (48, 286),
]
EYE = dict(
    l=[(87, 120), (126, 116), (160, 115), (196, 130), (214, 145), (222, 162), (200, 171), (160, 177), (120, 173), (105, 161), (95, 142)],
    r=[(400, 164), (412, 148), (430, 128), (442, 120), (470, 111), (505, 108), (545, 112), (539, 131), (527, 149), (500, 166), (470, 170), (440, 170)],
)
LASH = dict(
    l=[
        (53, 106),
        (90, 100),
        (124, 99),
        (160, 102),
        (190, 110),
        (216, 129),
        (236, 166),
        (219, 161),
        (208, 147),
        (195, 134),
        (168, 122),
        (126, 120),
        (92, 121),
        (70, 116),
    ],
    r=[
        (384, 163),
        (399, 139),
        (418, 116),
        (448, 101),
        (480, 94),
        (520, 92),
        (560, 96),
        (575, 97),
        (556, 110),
        (544, 115),
        (505, 112),
        (470, 114),
        (442, 124),
        (426, 134),
        (408, 152),
    ],
)
BROW = dict(
    l=[
        (44, 52),
        (75, 47),
        (105, 46),
        (140, 63),
        (200, 92),
        (250, 113),
        (266, 116),
        (249, 133),
        (236, 131),
        (198, 113),
        (148, 93),
        (116, 75),
        (88, 60),
        (50, 57),
    ],
    r=[
        (334, 104),
        (350, 109),
        (380, 109),
        (420, 87),
        (458, 69),
        (496, 48),
        (520, 42),
        (562, 38),
        (563, 46),
        (524, 54),
        (484, 77),
        (422, 113),
        (382, 129),
        (354, 126),
    ],
)
IRIS = dict(l=(163, 131, 37.5, 34), r=(468.5, 122, 38, 36))
b = a.astype("f4")
# brows, lashes and the white of the eyes: skin instead. The eyes are painted in again later.
hole = np.zeros((N, N), "u1")
for k in "lr":
    hole |= (poly(BROW[k], 0, 9) > 40).astype("u1") | (poly(LASH[k], 0, 10) > 40).astype("u1") | (poly(EYE[k], 0, 7) > 40).astype("u1")
# Only real skin may run into the hole, and no ink.
R = b[..., 2].astype("f4")
B_ = b[..., 0].astype("f4")
skin = ((R > 150) & (R - B_ > 28) & (hole == 0) & (poly(MASK, 0, 6) < 1)).astype("f4")
acc, ww, out = b * skin[..., None], skin.copy(), b.copy()
done = hole == 0
for sg in (5, 10, 20, 40, 80):
    c = cv2.GaussianBlur(acc, (0, 0), sg)
    d = cv2.GaussianBlur(ww, (0, 0), sg)
    new = ~done & (d > 0.06)
    out[new] = (c / np.maximum(d, 1e-4)[..., None])[new]
    done |= new
w = cv2.GaussianBlur(hole.astype("f4"), (0, 0), 2)[..., None]
out = np.where(hole[..., None] > 0, cv2.GaussianBlur(out, (0, 0), 4), out)
b = b * (1 - w) + out * w
# the lights on the mask
g = b[..., 1].astype("f4")
med = cv2.medianBlur(b.astype("u1"), 45)[..., 1].astype("f4")
mk = poly(MASK, 0, -0) > 128
lit = ((g - med > 13) | ((g - np.maximum(b[..., 0], b[..., 2]) > 26) & (np.mgrid[0:N, 0:N][1] > 118) & (np.mgrid[0:N, 0:N][1] < 560))) & mk
smile = (
    poly(
        [
            (132, 336),
            (160, 338),
            (190, 368),
            (250, 385),
            (300, 398),
            (350, 398),
            (420, 368),
            (460, 345),
            (480, 328),
            (510, 328),
            (508, 360),
            (470, 400),
            (430, 440),
            (390, 475),
            (330, 495),
            (240, 480),
            (190, 440),
            (150, 390),
        ],
        0,
    )
    > 40
)
rim = poly([(36, 205), (60, 225), (100, 255), (112, 330), (135, 420), (190, 520), (150, 520), (90, 410), (40, 290)], 0) > 128
lit = (lit & ~rim) | smile | (lit & rim & (g - med > 22))
hole = cv2.dilate((lit & mk).astype("u1") * 255, np.ones((7, 7)))
sm = cv2.resize(b.astype("u1"), None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA)
hs = cv2.resize(hole, None, fx=0.5, fy=0.5, interpolation=cv2.INTER_NEAREST)
f2 = cv2.resize(cv2.inpaint(sm, hs, 5, cv2.INPAINT_TELEA), (N, N), interpolation=cv2.INTER_CUBIC).astype("f4")
f2 = cv2.GaussianBlur(f2, (0, 0), 5)
gray = f2.mean(2, keepdims=True)
f2 = f2 * 0.35 + gray * np.array([1.06, 1.0, 0.94]) * 0.65 * 0.92  # no green light left over
w = cv2.GaussianBlur(hole, (0, 0), 2.5).astype("f4")[..., None] / 255
b = b * (1 - w) + f2 * w
inner = poly([(112, 262), (190, 272), (305, 222), (430, 266), (560, 240), (560, 430), (480, 520), (395, 598), (280, 600), (180, 520), (135, 430)], 6)[..., None]
gr = b.mean(2, keepdims=True) * np.array([1.05, 1.0, 0.95])
b = b * (1 - inner) + gr * inner
b = b.clip(0, 255).astype("u1")


def save(n, rgb, al):
    cv2.imwrite(n + ".png", np.dstack([rgb, (al * 255).clip(0, 255).astype("u1")]))
    cv2.imwrite(n + ".webp", np.dstack([rgb, (al * 255).clip(0, 255).astype("u1")]), [cv2.IMWRITE_WEBP_QUALITY, 94])


save("face", b, poly(FACE, 2.0))
# parts: dark ink on skin. How dark it is says how much of it is there.
info = {}


def part(n, p, grow=1):
    al = poly(p, 1.0, grow)
    lum = cv2.cvtColor(a, cv2.COLOR_BGR2GRAY).astype("f4")
    al = al * np.clip((132 - lum) / 46, 0, 1)
    y, x = np.where(al > 0.03)
    x0, y0, x1, y1 = x.min() - 2, y.min() - 2, x.max() + 3, y.max() + 3
    info[n] = [int(x0), int(y0)]
    ink = np.zeros_like(a[y0:y1, x0:x1])
    ink[:] = (18, 15, 20)
    save(n, ink, al[y0:y1, x0:x1])


for k in "lr":
    part(f"brow_{k}", BROW[k], 2)
    part(f"lash_{k}", LASH[k])
# The iris as light and shade, without its color. Its upper part is behind the lid, so a dark lid shadow goes on there.
cx, cy, rx, ry = IRIS["l"]
r = 40
ir = a[int(cy - r) : int(cy + r), int(cx - r) : int(cx + r)].astype("f4")
yy, xx = np.mgrid[0 : 2 * r, 0 : 2 * r] - r + 0.5
al = np.clip((1 - np.hypot(xx / rx, yy / ry)) * 18, 0, 1)
lum = ir.max(2) / 255.0
top = yy < -14
lum = np.where(top, np.minimum(lum, 0.42), lum)
lum = np.where(top, cv2.GaussianBlur(lum.astype("f4"), (0, 0), 3), lum)
# Red says how bright it is, and green how much of that is white light. The app mixes the color in.
white = np.clip((ir.min(2) / np.maximum(ir.max(2), 1) - 0.62) / 0.33, 0, 1) * ~top
iris = np.dstack([np.zeros_like(lum), white, np.clip(lum * 1.08, 0, 1), al])
iris = (iris * 255).astype("u1")
cv2.imwrite("iris.png", iris)
# More than 100 is without any loss.
cv2.imwrite("iris.webp", iris, [cv2.IMWRITE_WEBP_QUALITY, 101])
json.dump(info, open("face.json", "w"))
print(info)
v = cv2.imread("face.png", -1)
g = v[..., 3:] / 255.0
s = (v[..., :3] * g + np.array([200, 80, 200]) * (1 - g)).astype("u1")
t = np.full((640, 420, 3), 90, "u1")
y = 5
for n in ("brow_l", "brow_r", "lash_l", "lash_r", "iris"):
    q = cv2.imread(n + ".png", -1)
    gg = q[..., 3:] / 255.0
    t[y : y + q.shape[0], 5 : 5 + q.shape[1]] = q[..., :3] * gg + t[y : y + q.shape[0], 5 : 5 + q.shape[1]] * (1 - gg)
    y += q.shape[0] + 6
cv2.imwrite("fv.png", np.hstack([s, a, t]))
