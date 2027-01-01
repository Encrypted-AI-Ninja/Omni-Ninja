"""Step 4: paints his mask anew: solid matte-black cloth, with a hem, a nose bridge and drawn folds. python mask.py <work folder>"""

import os
import sys

import cv2
import numpy as np

os.chdir(sys.argv[1])
N = 640
yy, xx = np.mgrid[0:N, 0:N].astype("f4")
hexc = lambda c: np.array([int(c[i : i + 2], 16) for i in (5, 3, 1)], "f4")


def spline(pts, n=24, closed=False):
    """A soft curve through the points."""
    p = np.array(pts, float)
    q = np.vstack([p[-1:], p, p[:2]]) if closed else np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    out = []
    for i in range(1, len(q) - 2):
        t = np.linspace(0, 1, n, endpoint=False)[:, None]
        a, b, c, d = q[i - 1 : i + 3]
        out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t**3))
    return np.vstack(out + [q[-2:-1]])


def area(pts, soft=1.0, curve=True):
    z = np.zeros((N * 2, N * 2), "u1")
    p = spline(pts, closed=True) if curve else np.array(pts, float)
    cv2.fillPoly(z, [np.int32(p * 2 * 16)], 255, lineType=cv2.LINE_AA, shift=4)
    z = cv2.resize(z, (N, N), interpolation=cv2.INTER_AREA)
    return cv2.GaussianBlur(z, (0, 0), soft).astype("f4") / 255


def over(img, col, a):
    return img * (1 - a[..., None]) + col * a[..., None]


def stroke(img, pts, wide, color, alpha=1.0, taper=0.7, soft=0.5):
    p = spline(pts, 30)
    k = len(p)
    z = np.zeros((N * 3, N * 3), "u1")
    for i in range(k - 1):
        w = wide * (1 - taper + taper * np.sin(np.pi * (i + 0.5) / k) ** 0.8)
        cv2.line(z, tuple(np.int32(p[i] * 3 * 16)), tuple(np.int32(p[i + 1] * 3 * 16)), 255, max(1, int(round(w * 3))), cv2.LINE_AA, 4)
    z = cv2.GaussianBlur(cv2.resize(z, (N, N), interpolation=cv2.INTER_AREA), (0, 0), soft).astype("f4") / 255
    return over(img, hexc(color), z * alpha)


TOP = [(33, 200), (90, 244), (150, 264), (190, 263), (228, 248), (268, 218), (305, 209), (338, 217), (380, 241), (430, 256), (482, 251), (540, 233), (608, 190)]
LOW = [
    (608, 240),
    (605, 284),
    (589, 360),
    (571, 425),
    (543, 472),
    (492, 522),
    (440, 569),
    (394, 602),
    (330, 611),
    (280, 604),
    (222, 571),
    (173, 522),
    (131, 470),
    (98, 400),
    (69, 322),
    (45, 286),
    (33, 240),
]
shape = area(list(spline(TOP)) + list(spline(LOW)), 0.8, False)
# cloth: matte, a little lighter where the light from above falls on it
base = np.zeros((N, N, 3), "f4") + hexc("#1b1c20")
light = np.exp(-(((xx - 236) / 170) ** 2) - ((yy - 330) / 170) ** 2)
base = over(base, hexc("#2c2e34"), light * 0.85)
base = over(base, hexc("#0e0f12"), np.clip((np.abs(xx - 322) - 150) / 170, 0, 1) ** 1.3 * 0.85)
base = over(base, hexc("#0c0d10"), np.clip((yy - 440) / 190, 0, 1) ** 1.4 * 0.8)
# the side away from the light lies in shade, with a clear edge as in a cartoon
shade = area(
    [
        (318, 214),
        (326, 262),
        (334, 312),
        (352, 336),
        (346, 372),
        (356, 430),
        (346, 500),
        (336, 560),
        (330, 620),
        (640, 620),
        (640, 180),
        (560, 232),
        (482, 256),
        (430, 259),
        (380, 244),
        (340, 218),
    ],
    1.6,
    False,
)
base = over(base, hexc("#121317"), shade * 0.62)
# the bridge of his nose
base = over(
    base,
    hexc("#474a52"),
    area([(287, 216), (300, 211), (307, 212), (312, 250), (315, 290), (314, 312), (303, 318), (291, 312), (289, 280), (290, 246)], 2.2) * 0.72,
)
base = over(base, hexc("#5f636c"), area([(296, 222), (302, 220), (305, 250), (308, 284), (308, 304), (302, 306), (298, 280), (296, 250)], 2.5) * 0.45)
base = over(
    base, hexc("#0b0c0f"), area([(310, 214), (322, 222), (330, 262), (340, 300), (345, 322), (330, 332), (316, 322), (316, 290), (313, 250)], 2.0) * 0.75
)
base = over(
    base, hexc("#08090b"), area([(276, 316), (292, 322), (306, 328), (324, 334), (344, 324), (352, 330), (338, 346), (308, 350), (284, 338)], 3.0) * 0.8
)
# folds that the cloth throws from his nose to his jaw
for p, c, a, s in (
    ([(272, 300), (232, 330), (180, 352), (126, 362), (178, 362), (232, 346), (272, 318)], "#0d0e11", 0.38, 2.6),
    ([(262, 344), (222, 386), (178, 420), (150, 436), (186, 426), (232, 398), (268, 356)], "#0e0f12", 0.28, 3.0),
    ([(362, 300), (404, 326), (462, 344), (524, 346), (462, 356), (402, 344), (360, 320)], "#08090b", 0.42, 2.6),
    ([(372, 344), (414, 384), (462, 414), (500, 426), (458, 424), (404, 398), (366, 356)], "#08090b", 0.28, 3.0),
    ([(250, 268), (214, 284), (160, 292), (110, 286), (158, 300), (216, 296), (252, 280)], "#33363d", 0.55, 2.0),
    ([(268, 352), (244, 386), (216, 408), (246, 394), (274, 366)], "#33363c", 0.5, 2.0),
    ([(190, 470), (232, 508), (286, 536), (240, 520), (196, 486)], "#2b2d33", 0.5, 2.2),
):
    base = over(base, hexc(c), area(p, s) * a)
# a panel for the chin, sewn in
for p, w, c, a in (
    ([(262, 352), (250, 420), (262, 500), (292, 566)], 2.2, "#060709", 0.9),
    ([(260, 354), (247, 420), (259, 500), (289, 566)], 1.4, "#3b3e46", 0.55),
    ([(374, 350), (390, 420), (380, 500), (356, 566)], 2.2, "#050608", 0.9),
    ([(377, 352), (393, 420), (383, 500), (359, 566)], 1.3, "#2b2d33", 0.6),
    ([(262, 352), (292, 366), (318, 370), (346, 366), (374, 350)], 2.0, "#060709", 0.85),
    ([(264, 357), (294, 371), (318, 375), (344, 371), (372, 356)], 1.3, "#383b42", 0.5),
    # the sides
    ([(74, 262), (92, 330), (126, 412), (170, 484), (214, 540)], 2.2, "#060709", 0.85),
    ([(78, 261), (96, 328), (130, 410), (174, 481), (217, 536)], 1.4, "#41454d", 0.5),
    ([(566, 252), (556, 330), (530, 410), (488, 484), (446, 534)], 2.2, "#050608", 0.85),
    ([(570, 252), (560, 331), (534, 412), (492, 487)], 1.3, "#2c2f35", 0.55),
):
    base = stroke(base, p, w, c, a)
# the hem along the upper edge
off = lambda d: [(x, y + d) for x, y in TOP]
base = stroke(base, off(17), 2.0, "#07080a", 0.9, 0.2)
base = stroke(base, off(8), 9.0, "#2e3037", 0.55, 0.1, 1.6)
base = stroke(base, off(19.5), 1.3, "#40434b", 0.45, 0.3)
# outline
base = stroke(base, off(1), 6.2, "#07070a", 1.0, 0.15)
edge = LOW + []
base = stroke(base, edge, 6.5, "#060608", 1.0, 0.15)
# the light from behind, thin, on both jaws
base = stroke(base, [(62, 290), (84, 344), (112, 408), (148, 470)], 2.4, "#3c5a58", 0.55, 0.8)
base = stroke(base, [(588, 300), (578, 360), (560, 420), (534, 464)], 2.2, "#5a3436", 0.6, 0.8)
cv2.imwrite("mask.png", np.dstack([base, shape * 255]).clip(0, 255).astype("u1"))
