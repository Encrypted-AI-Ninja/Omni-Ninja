"""Step 5: cuts the spiky-haired ninja into the layers of the living picture. python layers.py <work folder>

All places are in pixels of the sheet's front view."""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *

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
    (290, 210),
    (278, 212),
    (266, 210),
    (252, 199),
    (244.5, 187),
    (239, 176),
    (228, 173),
    (212, 157),
    (190, 126),
]
RIBBONS = [(337, 128), (470, 110), (470, 226), (392, 226), (383, 221), (366, 211), (352, 199), (349, 188), (338, 181), (332, 178), (333, 164), (339, 152)]
TAIL = [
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
]
TAIL2 = [(475, 546), (545, 560), (545, 800), (455, 800), (461, 690), (461, 627), (472, 592)]
STAR = [
    (40, 570),
    (66, 572),
    (71, 583),
    (88.5, 599.5),
    (89.5, 606),
    (93, 610),
    (98.5, 607),
    (101, 611),
    (105, 613.5),
    (109, 611),
    (111, 604),
    (112, 602.5),
    (120, 602),
    (131, 596),
    (134, 606),
    (120, 690),
    (36, 690),
]
# --- The head
K = 6
box = (186, 6, 376, 218)
X, Y = grid(box, K)
im = drawn(box, K)
m = crisp(matte(box, K)) * poly(HEAD, box, K, 0.6) * (1 - poly(RIBBONS, box, K, 0.6))
skin = (im[..., 2] - im[..., 0] > 22) & (im[..., 2] > 80) & (poly([(205, 132), (236.5, 132), (238, 166), (205, 170)], box, K) > 0.5)
im[cv2.dilate(skin.astype("u1"), np.ones((9, 9))) > 0] = (30, 27, 26)
F = 640 / 90
face = cv2.imread("face.png", -1).astype("f4")
mask = cv2.imread("mask.png", -1).astype("f4")
lay = lambda p: cv2.remap(
    cv2.GaussianBlur(p, (0, 0), 0.5),
    ((X - 233) * F - 0.5).astype("f4"),
    ((Y - 124) * F - 0.5).astype("f4"),
    cv2.INTER_LINEAR,
    borderMode=cv2.BORDER_CONSTANT,
    borderValue=(0, 0, 0, 0),
)
a = lay(face)
rgb = a[..., :3]
green = np.clip((rgb[..., 1] - rgb[..., 2] * 0.86) / 12, 0, 1) * (Y < 165)
gray = rgb.mean(-1, keepdims=True)
rgb = rgb * (1 - green[..., None]) + gray * np.array([0.80, 0.98, 1.22]) * green[..., None]
im = over(im, rgb, a[..., 3] / 255)
a = lay(mask)
im = over(im, a[..., :3], a[..., 3] / 255)
save("a_head", im, m, box, K)
# --- The back of his head: fills in what the head uncovers when it turns
K = 3
X, Y = grid(box, K)
m = crisp(matte(box, K)) * poly(
    [(180, 0), (400, 0), (400, 140), (345, 140), (339, 131), (333, 150), (322, 164), (300, 172), (258, 172), (240, 166), (228, 160), (205, 150), (180, 120)],
    box,
    K,
)
im = over(
    drawn(box, K),
    ramp(Y, [(60, "#202126"), (110, "#17181b"), (180, "#0e0e11")]),
    poly([(222, 50), (300, 38), (336, 70), (340, 150), (324, 170), (300, 178), (250, 178), (232, 160), (222, 110)], box, K, 4),
)
save("a_hair", im, np.maximum(m, poly([(228, 90), (336, 90), (336, 150), (324, 166), (300, 174), (256, 174), (238, 164), (230, 140)], box, K)), box, K)


# --- Everything below it
def body(name, box, K, fade=None):
    X, Y = grid(box, K)
    im = drawn(box, K)
    m = crisp(matte(box, K))
    neck = poly([(238, 150), (318, 150), (324, 182), (338, 206), (312, 222), (290, 228), (262, 228), (240, 218), (226, 206), (234, 184)], box, K, 0.8)
    cut = poly(HEAD, box, K, 0.8)
    fill = ramp(Y, [(160, "#0c0c0f"), (205, "#141519"), (228, "#0e0f12")])
    im = over(im, fill, neck * np.clip(cut * 1.4, 0, 1))
    m = m * (1 - cut)
    m = np.maximum(m, neck * np.clip(cut * 1.4, 0, 1) * (Y > 160))
    for l in (
        ((250, 186), (258, 206), (276, 224), 1.2, "#050507"),
        ((312, 186), (302, 206), (286, 224), 1.2, "#050507"),
        ((262, 180), (270, 202), (280, 220), 1.0, "#1f2026"),
    ):
        im = stroke(im, *(l[:3],), *l[3:], box, K)
    for p in (RIBBONS, TAIL, TAIL2, STAR):
        m = m * (1 - poly(p, box, K, 0.5))
    m = m * (1 - poly([(206, 140), (252, 140), (247, 178), (232, 190), (222, 182)], box, K, 0.5) * (im.max(-1) < 60) * (Y < 180) * (X < 236))
    if fade:
        m = m * (1 - np.clip((Y - fade[0]) / (fade[1] - fade[0]), 0, 1) ** 1.5)
    save(name, im, m, box, K)


body("a_bust", (90, 150, 480, 452), 4, (404, 450))
body("a_stand", (60, 150, 490, 1066), 2.25)
# --- What flies: both ends of the scarf as one piece of cloth, also behind his arm
K = 3
box = (355, 350, 546, 790)
X, Y = grid(box, K)
im = drawn(box, K)
m = crisp(matte(box, K)) * np.maximum(poly(TAIL, box, K, 0.4), poly(TAIL2, box, K, 0.4))
hid = poly([(366, 366), (382, 358), (408, 420), (446, 520), (476, 556), (480, 600), (462, 620), (440, 560), (408, 520), (380, 474), (362, 430)], box, K, 1.0)
c = ramp(Y, [(350, "#4a171c"), (440, "#6b2126"), (520, "#7d272b"), (620, "#8d2f31")])
c = c * (0.8 + 0.3 * np.sin((X - Y * 0.52) * 0.22))[..., None]
under = hid * (1 - m)
im = over(im, c, under)
m = np.maximum(m, hid)
for l in (
    ((372, 372), (420, 470), (470, 600), 1.5, "#1f080b"),
    ((386, 372), (436, 470), (486, 580), 1.3, "#2c0c10"),
    ((364, 400), (394, 490), (446, 566), 1.6, "#14060a"),
):
    im = over(im, stroke(im, l[:3], *l[3:], box, K) - im + im, under) if 0 else np.where(under[..., None] > 0.3, stroke(im, l[:3], *l[3:], box, K), im)
save("a_tail", im, m, box, K)
K = 4
box = (326, 108, 476, 230)
save("a_ribbons", drawn(box, K), crisp(matte(box, K)) * poly(RIBBONS, box, K, 0.5), box, K)
# --- The star, whole again: what his fingers hide is the same as on the other points
K = 6
c = (88.2, 623.3)
R = 47
box = (c[0] - R, c[1] - R, c[0] + R, c[1] + R)
im = drawn(box, K)
m = crisp(matte(box, K))
n = im.shape[0]
X, Y = grid(box, K)
own = np.clip(((X - c[0]) * -20 + (Y - c[1]) * 68) / 71 * 2 + 0.5, 0, 1).astype("f4")
turn = lambda z, d: cv2.warpAffine(z, cv2.getRotationMatrix2D((n / 2 - 0.5, n / 2 - 0.5), d, 1), (n, n), flags=cv2.INTER_LINEAR)
other = turn(im, 180)
om = turn(m * own, 180)
w = own[..., None]
im = im * w + other * (1 - w)
m = m * own + om * (1 - own)
rr = np.hypot(X - c[0], Y - c[1])
im = over(im, hexc("#8d9297"), np.clip((7.6 - rr) * 3, 0, 1))
im = over(im, hexc("#0c0e11"), np.clip((6.2 - rr) * 3, 0, 1))
save("a_star", im, m, box, K)
remember("a")
