"""Step 3: cuts the figure into layers, draws what one sees of him from behind, and packs all of it into one picture.

python layers.py <work folder>. Writes atlas.webp (the app calls it drawing.webp), atlas.json and masks.npz."""

import json
import os
import sys

import cv2
import numpy as np

os.chdir(sys.argv[1])
S = 3
pic = cv2.imread("pic.png")
al = cv2.imread("pic_m.png", 0).astype("f4") / 255
H, W = al.shape


def poly(pts, soft=1.2):
    z = np.zeros((H, W), "u1")
    cv2.fillPoly(z, [np.int32(np.array(pts, float) * S * 16)], 255, lineType=cv2.LINE_AA, shift=4)
    return cv2.GaussianBlur(z, (0, 0), soft).astype("f4") / 255


HEAD = [
    (190, 60),
    (230, 20),
    (300, 10),
    (350, 40),
    (372, 60),
    (372, 108),
    (358, 132),
    (339, 131),
    (338, 152),
    (331, 164),
    (328, 178),
    (321, 178),
    (314.5, 186),
    (303.5, 199),
    (290, 209.5),
    (278, 211.5),
    (266, 209.5),
    (252, 198.5),
    (245.5, 187),
    (241, 176),
    (228, 173),
    (212, 157),
    (190, 126),
]
GONE = dict(
    ribbons=[(337, 128), (470, 110), (470, 226), (392, 226), (383, 221), (366, 211), (352, 199), (349, 188), (338, 181), (332, 178), (333, 164), (339, 152)],
    handle=[(120, 78), (160, 76), (236, 190), (226, 196), (217, 206), (214, 213), (200, 222), (192, 230), (170, 226), (120, 110)],
    tail=[
        (368, 368),
        (380.5, 359),
        (392, 388),
        (401, 410),
        (405, 428),
        (407, 445),
        (417, 452),
        (419, 478),
        (430, 520),
        (431, 556),
        (420, 540),
        (400, 502),
        (379, 470),
        (378.5, 440),
        (360, 430),
        (364, 395),
    ],
    tail2=[(475, 546), (545, 560), (545, 800), (455, 800), (461, 690), (461, 627), (472, 592)],
    sheath=[
        (367, 505),
        (378, 499),
        (388, 520),
        (411, 580),
        (427, 622),
        (474, 738),
        (447, 748),
        (428, 722),
        (410, 692),
        (404, 640),
        (401, 607),
        (391, 605),
        (386, 590),
        (385.5, 556),
        (378, 540),
    ],
    star=[(30, 545), (119, 543), (130, 585), (140, 605), (118, 690), (30, 690)],
    hand=[(426, 551), (476, 546), (478, 602), (466, 628), (430, 655), (402, 622), (408, 580)],
)
head = al * poly(HEAD)
body = al * (1 - poly(HEAD, 0.6))
for k, p in GONE.items():
    body = body * (1 - poly(p))
    if k == "ribbons":
        head = head * (1 - poly(p))
body = body * (1 - poly([(232, 168), (252, 168), (247, 196), (232, 192)], 0.8))
# his ear there is half behind the hair: dark
sk = (pic[..., 2].astype(int) - pic[..., 0] > 22) & (pic[..., 2] > 80)
zone = poly([(205, 132), (236.5, 132), (238, 166), (205, 170)], 0.5) > 0.5
pic[cv2.dilate((sk & zone).astype("u1"), np.ones((5, 5))) > 0] = (30, 27, 26)
head[head < 0.05] = 0
body[body < 0.05] = 0
# small islands that are left over
for m in (head, body):
    n, lab, st, _ = cv2.connectedComponentsWithStats((m > 0.5).astype("u1"))
    big = st[1:, 4].max()
    for i in range(1, n):
        if st[i, 4] < big * 0.02:
            m[lab == i] = 0
    keep = cv2.dilate((m > 0.5).astype("u1"), np.ones((7, 7)))
    m[keep == 0] = 0


def bleed(img, m):
    """The color goes on beyond the edge, so that no light seam shows there."""
    out = img.copy().astype("f4")
    w = (m > 0.9).astype("f4")
    acc = out * w[..., None]
    ww = w.copy()
    for s in (2, 4, 8, 16, 32):
        a = cv2.GaussianBlur(acc, (0, 0), s)
        b = cv2.GaussianBlur(ww, (0, 0), s)
        fillm = (w < 0.5) & (b > 1e-3)
        cur = a / np.maximum(b, 1e-3)[..., None]
        new = fillm
        out[new] = cur[new]
        w = np.where(new, 1, w)
        acc = out * w[..., None]
        ww = w
    return np.where((m > 0.9)[..., None], img, out).clip(0, 255).astype("u1")


def over(img, col, a):
    return img * (1 - a[..., None]) + col * a[..., None]


yy, xx = np.mgrid[0:H, 0:W].astype("f4")
X, Y = xx / S, yy / S
hexc = lambda c: np.array([int(c[i : i + 2], 16) for i in (5, 3, 1)], "f4")


def ramp(v, stops):
    """A color that changes with a number."""
    k = [q[0] for q in stops]
    c = np.array([hexc(q[1]) for q in stops])
    return np.stack([np.interp(v, k, c[:, i]) for i in range(3)], -1)


def stroke(img, pts, wide, color, alpha=1.0, soft=0.7):
    """A line as drawn with a pen: thin at both ends."""
    p = np.array(pts, float)
    t = np.linspace(0, 1, 40)[:, None]
    q = (1 - t) ** 2 * p[0] + 2 * t * (1 - t) * p[1] + t * t * p[2]
    z = np.zeros((H, W), "u1")
    for i in range(39):
        cv2.line(
            z,
            tuple(np.int32(q[i] * S * 16)),
            tuple(np.int32(q[i + 1] * S * 16)),
            255,
            max(1, int(round(wide * S * np.sin(np.pi * (i + 0.5) / 39) ** 0.6))),
            cv2.LINE_AA,
            4,
        )
    return over(img, hexc(color), cv2.GaussianBlur(z, (0, 0), soft * S / 3).astype("f4") / 255 * alpha)


# --- What one sees from behind: the same man without lapels, sign, buckle and apron
back = pic.astype("f4")
bm = body.copy()
coat = poly(
    [
        (228, 250),
        (238, 292),
        (232, 330),
        (214, 352),
        (206, 372),
        (200, 400),
        (199, 434),
        (366, 434),
        (362, 400),
        (366, 378),
        (352, 348),
        (338, 322),
        (336, 292),
        (338, 262),
        (300, 246),
    ],
    2.5,
)
scarf = poly(
    [
        (183, 232),
        (216, 206),
        (240, 214),
        (300, 219),
        (345, 203),
        (386, 226),
        (372, 238),
        (338, 263),
        (312, 272),
        (298, 276),
        (262, 290),
        (250, 286),
        (226, 268),
        (200, 250),
    ],
    1.0,
)
c = ramp(Y, [(250, "#26272b"), (310, "#303136"), (380, "#2b2c31"), (434, "#18181c")])
c = c * (1 - 0.34 * np.clip(np.abs(X - 282) / 92, 0, 1) ** 2)[..., None]
back = over(back, c, coat * (1 - scarf))
for l in (
    ((281, 268), (284, 350), (280, 434), 1.6, "#0b0b0e"),
    ((246, 300), (262, 340), (250, 392), 1.3, "#101014"),
    ((318, 300), (304, 340), (316, 392), 1.3, "#101014"),
    ((214, 420), (244, 412), (262, 426), 1.3, "#0f0f13"),
    ((352, 420), (322, 410), (300, 426), 1.3, "#0f0f13"),
):
    back = stroke(back, l[:3], *l[3:])
for l in (
    ((240, 306), (258, 350), (246, 400), 7, "#1d1e22", 0.7, 8),
    ((324, 306), (308, 350), (322, 400), 7, "#1d1e22", 0.7, 8),
    ((262, 300), (270, 340), (266, 390), 6, "#3b3c42", 0.5, 8),
    ((302, 300), (294, 340), (298, 390), 6, "#3b3c42", 0.5, 8),
):
    back = stroke(back, l[:3], *l[3:])
# the belt goes on where the buckle was
x0, x1 = int(222 * S), int(279 * S)
r = slice(int(433 * S), int(503 * S))
t = np.linspace(0, 1, x1 - x0)[None, :, None]
l_, r_ = back[r, x0 - 6 : x0].mean(1, keepdims=True), back[r, x1 : x1 + 6].mean(1, keepdims=True)
back[r, x0:x1] = l_ * (1 - t) + r_ * t
# trousers under the apron
seat = poly([(197, 500), (330, 500), (330, 640), (326, 716), (286, 716), (277, 648), (268, 716), (194, 716), (192, 600)], 2.5)
c = ramp(Y, [(498, "#0c0c0f"), (520, "#1a1a1f"), (600, "#222227"), (716, "#191a1f")])
fold = 0.5 + 0.5 * np.sin((X - 264) * 0.16 + np.sin(Y * 0.02) * 1.6)
c = c * (0.86 + 0.24 * fold)[..., None] * (1 - 0.45 * np.exp(-(((X - np.interp(Y, [500, 700], [266, 277])) / 13) ** 2)))[..., None]
back = over(back, c, seat)
for l in (
    ((266, 506), (268, 580), (277, 650), 1.8, "#08080a"),
    ((214, 540), (226, 590), (216, 640), 1.2, "#0c0c0f"),
    ((312, 560), (302, 610), (316, 664), 1.2, "#0c0c0f"),
    ((240, 600), (254, 640), (246, 690), 1.1, "#0c0c0f"),
):
    back = stroke(back, l[:3], *l[3:])
bm = np.maximum(bm, seat * (Y < 705))
gap = poly([(277, 646), (288.5, 706), (290, 722), (263, 722), (266, 706)], 1.0)
bm = bm * (1 - gap)
for l in (((277, 646), (284, 672), (289, 712), 2.2, "#060608"), ((277, 646), (271, 672), (265, 712), 2.2, "#060608")):
    back = stroke(back, l[:3], *l[3:])
# the scarf goes all around the neck
ring = poly([(214, 207), (226, 190), (243, 181), (300, 172), (330, 176), (350, 184), (351, 203), (344, 214), (300, 232), (262, 234), (232, 222)], 1.2)
c = ramp(Y, [(172, "#5a1d23"), (186, "#8d2e33"), (206, "#a03537"), (226, "#7a272c")])
back = over(back, c, ring)
bm = np.maximum(bm, ring)
for l in (
    ((222, 204), (282, 222), (346, 196), 1.6, "#2c0c10"),
    ((230, 192), (284, 206), (340, 184), 1.2, "#3d1216"),
    ((216, 214), (270, 240), (340, 214), 1.5, "#2c0c10"),
):
    back = stroke(back, l[:3], *l[3:])
bm = bm * (Y < np.where(X < 278, 962, 978))
bm[bm < 0.05] = 0
# --- The back of his head: hair all the way down
hair = pic.astype("f4")
hm = head * poly(
    [(180, 0), (400, 0), (400, 140), (345, 140), (339, 131), (333, 150), (322, 166), (300, 178), (262, 178), (240, 172), (228, 173), (205, 157), (180, 126)],
    1.0,
)
face = poly([(240, 96), (252, 86), (300, 84), (318, 92), (334, 120), (338, 150), (324, 168), (300, 180), (262, 180), (238, 174), (232, 150), (236, 120)], 3.0)
hair = over(hair, ramp(Y, [(84, "#26272c"), (130, "#1b1c20"), (180, "#101014")]), face)
hm = np.maximum(
    hm,
    poly(
        [
            (232, 100),
            (330, 100),
            (336, 140),
            (326, 160),
            (318, 150),
            (312, 178),
            (302, 160),
            (292, 186),
            (282, 164),
            (270, 188),
            (262, 164),
            (250, 180),
            (244, 160),
            (236, 172),
        ],
        1.0,
    ),
)


# the crown once more, upside down and a little narrower: its spikes now fall down to his neck
def crown(top, bottom, wide, mid, src=(20, 97), flip=False):
    """Hair from the top of the drawing, hanging down between two heights."""
    my = ((bottom - Y) / (bottom - top) * (src[1] - src[0]) + src[0]) * S
    q = (X - mid) / wide * (-1 if flip else 1)
    mx = (277 + q * 66) * S
    im = cv2.remap(pic, mx.astype("f4"), my.astype("f4"), cv2.INTER_AREA).astype("f4")
    al = cv2.remap(head.astype("f4"), mx.astype("f4"), my.astype("f4"), cv2.INTER_LINEAR) * (np.abs(q) < 1) * (Y > top - 2)
    return im, al * np.clip((Y - top) / 12, 0, 1) * np.clip((1 - np.abs(q)) / 0.12, 0, 1)


for top, bottom, wide, mid, flip, dim in ((104, 192, 48, 283, False, 0.62), (92, 160, 44, 276, True, 0.82), (84, 128, 40, 288, False, 0.95)):
    im, al = crown(top, bottom, wide, mid, flip=flip)
    hair = over(hair, im * dim, al)
    hm = np.maximum(hm, al * (Y > 100) * (Y < 192))
# no skin and no light from the mask
skin = ((hair[..., 2] - hair[..., 0] > 24) & (hair[..., 2] > 90) & (Y > 118)) | ((hair[..., 1] - hair[..., 2] > 30) & (Y > 150))
hair[skin] = hexc("#17181b")
hm = hm * (1 - poly([(180, 128), (226, 128), (232, 176), (180, 176)], 1.0) * (Y > 136))
hm[hm < 0.05] = 0


def box(m):
    y, x = np.where(m > 0.02)
    return max(x.min() - 6, 0), max(y.min() - 6, 0), min(x.max() + 7, W), min(y.max() + 7, H)


LAYERS = dict(body=(pic, body, 2.0, (0, 0)), head=(pic, head, 3.5, None), back=(back, bm, 1.4, None), hair=(hair, hm, 2.0, None))
pieces = {}
info = {}


def piece(img, m, b, k):
    r = bleed(img[b[1] : b[3], b[0] : b[2]].clip(0, 255).astype("u1"), m[b[1] : b[3], b[0] : b[2]])
    mm = m[b[1] : b[3], b[0] : b[2]]
    sz = (round((b[2] - b[0]) / S * k), round((b[3] - b[1]) / S * k))
    it = cv2.INTER_AREA if k < S else cv2.INTER_CUBIC
    return np.dstack([cv2.resize(r, sz, interpolation=it), (cv2.resize(mm, sz, interpolation=it) * 255).clip(0, 255)]).astype("u1")


for n, (img, m, k, _) in LAYERS.items():
    b = box(m)
    pieces[n] = piece(img, m, b, k)
    info[n] = dict(box=[v / S for v in b], scale=k)
size = lambda n: pieces[n].shape[1::-1]
x0 = size("body")[0] + 8
info["body"]["at"] = [0, 0]
info["head"]["at"] = [x0, 0]
info["back"]["at"] = [x0, size("head")[1] + 8]
info["hair"]["at"] = [x0 + size("back")[0] + 8, size("head")[1] + 8]
w = max(info[n]["at"][0] + size(n)[0] for n in info)
h = max(info[n]["at"][1] + size(n)[1] for n in info)
w = (w + 7) // 8 * 8
h = (h + 7) // 8 * 8
at = np.zeros((h, w, 4), "u1")
for n in info:
    x, y = info[n]["at"]
    at[y : y + size(n)[1], x : x + size(n)[0]] = pieces[n]
cv2.imwrite("atlas.png", at)
cv2.imwrite("atlas.webp", at, [cv2.IMWRITE_WEBP_QUALITY, 92])
json.dump(dict(size=[w, h], **info), open("atlas.json", "w"))
g = at[..., 3:] / 255.0
v = (at[..., :3] * g + np.array([200, 80, 200]) * (1 - g)).astype("u1")
cv2.imwrite("av.png", cv2.resize(v, None, fx=0.6, fy=0.6, interpolation=cv2.INTER_AREA))
np.savez_compressed("masks.npz", **{n: (v[1] * 255).clip(0, 255).astype("u1") for n, v in LAYERS.items()})
print(at.shape)
