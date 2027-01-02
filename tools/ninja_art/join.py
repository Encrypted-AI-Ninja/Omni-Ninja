"""Step 2: lays the sharp close-up onto the head and the scarf of the full figure. python join.py <work folder>"""

import os
import sys

import cv2
import numpy as np

os.chdir(sys.argv[1])
f4 = cv2.imread("front_4x.png")
c4 = cv2.imread("close_4x.png")
fm = cv2.imread("front_m.png", 0)
cm = cv2.imread("close_m.png", 0)
S = 3  # pixels of the picture for one pixel of the sheet
H, W = fm.shape
f = cv2.resize(f4, (W * S, H * S), interpolation=cv2.INTER_AREA)
# same spots in both drawings (crop coordinates): star, band corners, eyes, chin, ear, buckles, sign
C = np.float32(
    [(292, 326), (212, 300), (378, 298), (214, 352), (372, 358), (237, 408), (363, 407), (288, 603), (455, 395), (80, 834), (470, 838), (385, 889), (300, 440)]
)
F = np.float32(
    [
        (276, 114),
        (250, 106),
        (304, 106),
        (252, 126),
        (302, 127),
        (257.5, 145.5),
        (304.5, 145.5),
        (277, 208),
        (334, 140),
        (194, 293),
        (346, 291),
        (316, 307),
        (277.5, 155),
    ]
)
A, _ = cv2.estimateAffinePartial2D(C, F, ransacReprojThreshold=6)
print(A, np.abs(cv2.transform(C[None], A)[0] - F).round(1).tolist())
B = A.copy()
B[:, :2] /= 4
B *= S  # from close_4x to the picture
w = cv2.warpAffine(c4, B, (W * S, H * S), flags=cv2.INTER_AREA, borderMode=cv2.BORDER_REPLICATE)
inside = cv2.warpAffine(np.full(c4.shape[:2], 255, "u1"), B, (W * S, H * S))
g = lambda x: cv2.createCLAHE(3, (8, 8)).apply(cv2.cvtColor(x, cv2.COLOR_BGR2GRAY))
# only around him, smaller for the search
d = cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM)
d.setFinestScale(1)
d.setPatchSize(16)
d.setPatchStride(6)
d.setVariationalRefinementAlpha(60)
k = 2
a = cv2.resize(g(f), None, fx=1 / k, fy=1 / k)
b = cv2.resize(g(w), None, fx=1 / k, fy=1 / k)
flow = d.calc(a, b, None)
flow = cv2.GaussianBlur(flow, (0, 0), 9)
flow = cv2.resize(flow, (W * S, H * S)) * k
yy, xx = np.mgrid[0 : H * S, 0 : W * S].astype("f4")
w2 = cv2.remap(w, xx + flow[..., 0], yy + flow[..., 1], cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
in2 = cv2.remap(inside, xx + flow[..., 0], yy + flow[..., 1], cv2.INTER_LINEAR)
cm4 = cv2.resize(cm, (c4.shape[1], c4.shape[0]), interpolation=cv2.INTER_CUBIC)
wm = cv2.remap(cv2.warpAffine(cm4, B, (W * S, H * S)), xx + flow[..., 0], yy + flow[..., 1], cv2.INTER_LINEAR)
# the close-up wins for the head, the scarf and the chest, and fades out to all sides
# only the middle: the face, the headband and the scarf. The rest of the full figure is sharp enough, and its outline stays as it is.
poly = np.int32(
    np.array(
        [
            (249, 100),
            (306, 98),
            (318, 128),
            (322, 160),
            (318, 200),
            (336, 232),
            (332, 262),
            (300, 290),
            (262, 290),
            (226, 262),
            (222, 238),
            (240, 214),
            (236, 160),
            (238, 126),
        ]
    )
    * S
)
z = np.zeros((H * S, W * S), "u1")
cv2.fillPoly(z, [poly], 255)
in2 = np.minimum(in2, z)
dist = cv2.distanceTransform((in2 > 250).astype("u1"), cv2.DIST_L2, 5)
low = np.clip((318 * S - yy) / (26 * S), 0, 1)
share = np.clip(dist / (7 * S), 0, 1) * low
m = cv2.resize(fm, (W * S, H * S), interpolation=cv2.INTER_CUBIC).astype("f4") / 255
out = f * (1 - share[..., None]) + w2 * share[..., None]
al = m * (1 - share) + wm / 255 * share
np.save("share.npy", share.astype("f2"))
cv2.imwrite("pic.png", out.astype("u1"))
cv2.imwrite("pic_m.png", (al * 255).clip(0, 255).astype("u1"))
# A look at both, side by side.
v = (out * al[..., None] + np.array([200, 80, 200]) * (1 - al[..., None])).astype("u1")
cv2.imwrite(
    "pv.png",
    np.hstack(
        [
            v[20 * S : 360 * S, 90 * S : 460 * S],
            (f * m[..., None] + np.array([200, 80, 200]) * (1 - m[..., None])).astype("u1")[20 * S : 360 * S, 90 * S : 460 * S],
        ]
    ),
)

# The face by itself, as sharp as the close-up is. 640 pixels for 90 of the sheet.
K = 640 / 90
x0, y0 = 233, 124
py, px = np.mgrid[0:640, 0:640].astype("f4")
fx, fy = (px / K + x0) * S, (py / K + y0) * S
dx, dy = cv2.remap(flow[..., 0], fx, fy, cv2.INTER_LINEAR), cv2.remap(flow[..., 1], fx, fy, cv2.INTER_LINEAR)
inv = cv2.invertAffineTransform(B)
qx, qy = fx + dx, fy + dy
cx, cy = inv[0, 0] * qx + inv[0, 1] * qy + inv[0, 2], inv[1, 0] * qx + inv[1, 1] * qy + inv[1, 2]
cv2.imwrite("face_raw.png", cv2.remap(cv2.GaussianBlur(c4, (0, 0), 0.8), cx.astype("f4"), cy.astype("f4"), cv2.INTER_CUBIC))

np.save("flow.npy", flow.astype("f2"))
np.save("B.npy", B)
