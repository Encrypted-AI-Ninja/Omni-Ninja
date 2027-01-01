"""Step 7: the classic hooded ninja, out of his medallion. python hood.py <work folder>

All places are in pixels of its 400 x 400 picture."""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import *

h4 = cv2.imread("hood_4x.png").astype("f4")
mm = cv2.resize(cv2.imread("hood_m.png", 0), (1600, 1600), interpolation=cv2.INTER_CUBIC).astype("f4") / 255
mm = np.clip((mm - 0.5) * 1.7 + 0.5, 0, 1)
yy, xx = np.mgrid[0:1600, 0:1600].astype("f4") / 4
r = np.hypot(xx - 200, yy - 199.5)
ss = lambda a, b, v: np.clip((v - a) / (b - a), 0, 1) ** 2 * (3 - 2 * np.clip((v - a) / (b - a), 0, 1))
mm = mm * (1 - ss(186, 189, r))
mm = mm * (1 - ss(150, 186, r) * ss(235, 285, yy))


def pl(pts, soft=0.6):
    z = np.zeros((1600, 1600), "u1")
    cv2.fillPoly(z, [np.int32(np.array(pts, float) * 4 * 16)], 255, cv2.LINE_AA, 4)
    return cv2.GaussianBlur(z, (0, 0), soft * 4 / 3).astype("f4") / 255


HEAD = [
    (203, 31),
    (180, 36),
    (158, 48),
    (146, 70),
    (138, 88),
    (132, 106),
    (127, 113),
    (127.5, 130),
    (133, 152),
    (137.5, 158),
    (139.5, 168),
    (145, 184),
    (152.5, 198),
    (160, 210),
    (168, 221),
    (182, 228.5),
    (203, 231),
    (224, 228.5),
    (238, 221),
    (247, 211),
    (254, 198),
    (261.5, 183),
    (265.5, 168),
    (267.5, 158),
    (271, 152),
    (274.5, 130),
    (273.5, 112),
    (267, 104),
    (262, 88),
    (254, 68),
    (246, 48),
    (226, 36),
]
hm = pl(HEAD)
box = (0, 0, 400, 400)
SOCK = dict(
    r=[(149, 133.5), (158, 133), (170, 137), (183, 143), (190, 149), (186, 155), (176, 157.5), (164, 156), (156, 151), (151, 143)],
    l=[(257, 133.5), (248, 133), (236, 137), (223, 143), (216, 149), (220, 155), (230, 157.5), (242, 156), (250, 151), (255, 143)],
)
eyes = np.maximum(pl(SOCK["r"], 1.5), pl(SOCK["l"], 1.5))
amber = np.clip((h4[..., 2] - h4[..., 0] - 14) / 46, 0, 1) * eyes
dark = over(h4, hexc("#141315"), np.clip(eyes * 1.15, 0, 1) * np.clip((h4[..., 2] - h4[..., 0] - 4) / 24, 0, 1))
for a, b, c in (((151, 137), (172, 149), (190, 151)), ((255, 137), (234, 149), (216, 151))):
    dark = stroke(dark, (a, b, c), 1.6, "#050506", box, 4)
    dark = stroke(dark, ((a[0], a[1] + 3), (b[0], b[1] + 3), (c[0], c[1] + 1.5)), 0.8, "#3a3634", box, 4, 0.7)
save("b_head", dark, mm * hm, box, 4)
save("b_eyes", h4, np.clip(amber * 1.3, 0, 1) * eyes, box, 4, clean=False)
neck = pl([(150, 190), (256, 190), (262, 214), (240, 238), (203, 250), (166, 238), (144, 214)], 0.8)
cut = np.clip(hm * 1.3, 0, 1)
b = over(h4, hexc("#08080a"), neck * cut)
m = mm * (1 - cut)
m = np.maximum(m, neck * cut * (yy > 196))
save("b_body", b, m, box, 4)
# back of the hood: dark, a little smaller
save("b_hair", np.zeros_like(h4) + hexc("#121317"), pl([(203 + (x - 203) * 0.92, 134 + (y - 134) * 0.92) for x, y in HEAD], 1.5) * (yy < 212), box, 4)
remember("b")
