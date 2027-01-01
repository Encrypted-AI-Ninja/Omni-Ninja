"""The ninja's head, drawn like in his cutscene: a narrow face, spiky hair, a steel headband and a mask that never comes off.

His eyes, his brows, the mask and the lights on it are a picture that the app paints anew whenever something in his face moves. This
script only makes the surface for it. See FacePainter in the app.
"""
import numpy as np
from kit import Part, blade, joined, sheet, smooth, tube, unit

SKIN, SKIN_DARK, MASK, HAIR = "#e6b48e", "#c98f6c", "#2b2f37", "#1b1e2a"

# What the painted picture covers: from the left to the right, and from the chin up. In metres.
WIDE, HIGH, LOW = 0.18, 0.21, 1.512
LIGHTS = 0.14, 0.088, 1.533


class Head:
    def __init__(self, rig):
        self.rig = rig
        self.eye = 1.645
        self.chin = 1.527
        self.axis = 0.050
        # From the crown to the chin: height, half the width, how far the front and the back reach.
        self.table = np.array([
            (1.788, 0.000, 0.045, 0.045), (1.784, 0.030, 0.085, 0.005), (1.770, 0.052, 0.112, -0.028), (1.745, 0.069, 0.134, -0.050),
            (1.715, 0.0755, 0.1450, -0.061), (1.690, 0.0765, 0.1490, -0.063), (1.665, 0.0755, 0.1475, -0.061), (1.645, 0.0740, 0.1455, -0.055),
            (1.620, 0.0720, 0.1500, -0.045), (1.600, 0.0695, 0.1540, -0.034), (1.580, 0.0645, 0.1535, -0.025), (1.562, 0.0555, 0.1515, -0.018),
            (1.545, 0.0420, 0.1480, -0.014), (1.534, 0.0290, 0.1435, -0.012), (1.527, 0.0160, 0.1370, -0.010),
        ])

    def surface(self, a, y, lift=0.0):
        """The place on his head at an angle from the front, and at a height."""
        a, y = np.broadcast_arrays(np.asarray(a, float), np.asarray(y, float))
        h, w, f, b = self.table[::-1].T
        wide, front, back = np.interp(y, h, w) + lift, np.interp(y, h, f) + lift, np.interp(y, h, b) - lift
        s, c = np.sin(a), np.cos(a)
        x = wide * np.sign(s) * np.abs(s) ** 0.92
        # A flat face, and a round back of the head.
        z = np.where(c > 0, self.axis + (front - self.axis) * np.abs(c) ** 0.82, self.axis + (self.axis - back) * -np.abs(c))
        # The nose lifts the mask a little.
        z = z + 0.0095 * np.exp(-((x / 0.011) ** 2)) * np.exp(-(((y - 1.612) / 0.020) ** 2)) * (c > 0)
        return np.stack([x, y, z], -1)

    def weigh(self, part):
        """The head moves it, and near the collar the neck does."""
        t = smooth((part.pos[:, 1] - 1.50) / 0.05)
        part.weights = np.zeros((len(part.pos), len(self.rig.names)))
        part.weights[:, self.rig.names.index("head")] = t
        part.weights[:, self.rig.names.index("neck_01")] = 1 - t
        return part

    def jaw(self, pos):
        """What opens with his mouth: the lower half of the mask."""
        t = smooth((1.598 - pos[:, 1]) / 0.05) * smooth((pos[:, 2] - 0.045) / 0.06)
        return np.stack([pos[:, 0] * 0.04 * t, -0.0095 * t, -0.0025 * t], -1)

    @staticmethod
    def picture_spot(pos, wide=WIDE, high=HIGH, low=LOW):
        return np.stack([pos[:, 0] / wide + 0.5, 1 - (pos[:, 1] - low) / high], -1)

    def face(self):
        angles = np.linspace(-1.50, 1.50, 37)
        rows = np.linspace(1.716, 1.530, 27)
        a, y = np.meshgrid(angles, rows, indexing="ij")
        front = sheet("face", "face", self.surface(a, y), np.zeros((*a.shape, 2)), flip=True)
        # Under the chin.
        u = np.linspace(0, 1, 4)
        rim = self.surface(angles, np.full(37, 1.530))
        throat = np.stack([np.sin(angles) * 0.040, np.full(37, 1.546), 0.030 + np.cos(angles) * 0.038], -1)
        under = rim[:, None] * (1 - u[None, :, None]) + throat[:, None] * u[None, :, None]
        under[..., 1] -= 0.003 * np.sin(u * np.pi)
        below = sheet("below", "toon", under, np.zeros((37, 4, 2)), flip=True).look(MASK, ink=0.0014)
        back_a = np.linspace(1.50, 2 * np.pi - 1.50, 17)
        a, y = np.meshgrid(back_a, np.linspace(1.716, 1.530, 11), indexing="ij")
        back = sheet("back", "toon", self.surface(a, y), np.zeros((*a.shape, 2)), flip=True).look(MASK, ink=0)
        skin = (back.pos[:, 1] > 1.622) & (back.pos[:, 2] > 0.01)
        back.spots(skin, SKIN)
        out = [front, below, back]
        for part in out:
            part.ink = 0.0014
            part.morphs = {"jawOpen": self.jaw(part.pos)}
            self.weigh(part)
        front.uv = self.picture_spot(front.pos)
        front.has_hem = back.has_hem = False
        return out

    def lights(self):
        """Lies in front of the mask. The app paints the glowing mouth on it."""
        angles = np.linspace(-0.98, 0.98, 27)
        a, y = np.meshgrid(angles, np.linspace(1.617, 1.537, 18), indexing="ij")
        part = sheet("led", "led", self.surface(a, y, 0.0012), np.zeros((*a.shape, 2)), flip=True)
        part.morphs = {"jawOpen": self.jaw(part.pos)}
        part.uv = self.picture_spot(part.pos, *LIGHTS)
        part.ink = 0
        return [self.weigh(part)]

    def ears(self):
        out = []
        for s in (1, -1):
            u, v = np.linspace(0, 2 * np.pi, 18, endpoint=False), np.linspace(0.02, 1, 6)
            gu, gv = np.meshgrid(u, v, indexing="ij")
            high, deep = 0.0265 * (1 - 0.18 * np.sin(gu)), 0.0135
            bowl = 0.0065 * smooth(gv / 0.5) - 0.0055 * smooth((gv - 0.55) / 0.45)
            grid = np.stack([s * (0.0735 + 0.0085 * (1 - np.cos(gu)) * gv + bowl), 1.632 + np.sin(gu) * gv * high, 0.040 - np.cos(gu) * gv * deep], -1)
            part = sheet("ear", "toon", grid, np.zeros((19, 6, 2)), closed=True, flip=s > 0).look(SKIN, ink=0.0013)
            inner = np.tile(v, 19)[part.grid_index] < 0.62
            out.append(part.spots(inner, SKIN_DARK).bound_to(self.rig, "head"))
        return out

    # --- Hair ---

    def outward(self, line):
        return line - np.array([0, 1.665, 0.045])

    def lock(self, p0, middle, p2, width, thick=0.5):
        """A lock that passes through its middle point on the way to the tip."""
        p0, middle, p2 = (np.asarray(p, float) for p in (p0, middle, p2))
        part = blade("lock", (p0, 2 * middle - (p0 + p2) / 2, p2), width, thick, self.outward, sides=10)
        return part.look(HAIR, 0.5, 0.0013).bound_to(self.rig, "head")

    def hair(self):
        """Jet-black spikes in layers, over a cap that hides the skull."""
        angles = np.linspace(-np.pi, np.pi, 41)
        t = np.linspace(0, 1, 9)
        edge = np.interp(np.abs(angles), [0, 0.9, 1.35, 1.8, np.pi], [1.722, 1.712, 1.690, 1.615, 1.560])
        grid = self.surface(angles[:, None], 1.7875 + (edge[:, None] - 1.7875) * t[None], 0.006)
        out = [sheet("cap", "toon", grid, np.zeros((41, 9, 2)), flip=True).look(HAIR, 0.5, 0.0013).bound_to(self.rig, "head")]
        # Back to front, as they lie on top of each other. First those that stand off: where each of them ends.
        middle = np.array([0, 1.700, 0.028])
        tips = [
            (0.000, 1.838, -0.020), (0.046, 1.836, 0.030), (0.088, 1.822, 0.034), (0.122, 1.790, 0.036), (0.056, 1.838, -0.044), (0.106, 1.806, -0.032),
            (0.000, 1.826, -0.086), (0.060, 1.808, -0.096), (0.112, 1.762, -0.060), (0.000, 1.780, -0.136), (0.056, 1.756, -0.130), (0.100, 1.716, -0.094),
            (-0.004, 1.716, -0.150), (0.052, 1.690, -0.140), (0.094, 1.660, -0.098), (0.002, 1.650, -0.142), (0.046, 1.620, -0.126), (0.080, 1.600, -0.092),
            (0.000, 1.580, -0.118), (0.036, 1.556, -0.098), (0.066, 1.552, -0.068),
        ]
        for i, (x, y, z) in enumerate(tips):
            for side in (1, -1) if abs(x) > 0.02 else (1,):
                # Not quite the same on both sides.
                tip = np.array([side * x, y + (0.008 if (i + side) % 2 else -0.006), z + (0.005 if i % 3 == 0 and side > 0 else 0)])
                way = tip - middle
                root = middle + unit(way + np.array([-side * 0.020, 0.040, 0.060])) * np.array([0.066, 0.076, 0.080])
                bend = (root + tip) / 2 + unit(way) * 0.006 + np.array([0, 0.008, 0])
                out.append(self.lock(root, bend, tip, 0.036 if y > 1.66 else 0.027, 0.75))
        on = lambda side, a, y, lift: self.surface(side * a, y, lift)
        for side in (1, -1):
            odd = 1.0 if side > 0 else 0.0
            for r, m, e, w, thick in (
                # Pointing away at the sides.
                ((1.9, 1.750, 0.0), (2.20, 1.690, 0.030), (2.15, 1.580 + 0.010 * odd, 0.052), 0.030, 1.0),
                ((1.55, 1.765, 0.0), (1.85, 1.712, 0.034), (1.80, 1.606 - 0.008 * odd, 0.064), 0.032, 1.1),
                ((1.20, 1.770, 0.0), (1.50, 1.728, 0.036), (1.46, 1.650 + 0.012 * odd, 0.068), 0.030, 1.1),
                # In front of the ears.
                ((1.05, 1.765, 0.002), (1.20, 1.705, 0.022), (1.16, 1.590 - 0.010 * odd, 0.016), 0.019, 0.7),
                # The fringe: it parts in the middle and falls over the headband.
                ((0.40, 1.784, 0.0), (1.10, 1.746, 0.032), (1.02, 1.612 + 0.010 * odd, 0.024), 0.024, 0.55),
                ((0.12, 1.786, 0.0), (0.80, 1.754, 0.030), (0.72, 1.642 - 0.006 * odd, 0.020), 0.0205, 0.5),
                ((0.05, 1.785, 0.0), (0.52, 1.764, 0.026), (0.46 + 0.03 * odd, 1.662 + 0.008 * odd, 0.017), 0.0175, 0.45),
                ((0.01, 1.783, 0.0), (0.27, 1.764, 0.023), (0.30 - 0.05 * odd, 1.694 - 0.008 * odd, 0.016), 0.0135, 0.45),
            ):
                out.append(self.lock(on(side, *r), on(side, *m), on(side, *e), w, thick))
        return out

    # --- The headband ---

    def band_at(self, a, v, lift):
        """A place on the headband: v from -1 at its lower edge to 1."""
        tilt = 0.010 * (1 - np.cos(a)) * 0.5
        return self.surface(a, 1.6915 + 0.0215 * np.asarray(v) - tilt, lift)

    def headband(self):
        nu = 72
        angles = np.linspace(-np.pi, np.pi, nu + 1)
        v = np.array([-1, -0.86, 0, 0.86, 1])
        lift = np.array([0.0015, 0.0042, 0.0046, 0.0042, 0.0015])
        cloth = sheet("band", "toon", self.band_at(angles[:, None], v[None], lift[None]), np.zeros((nu + 1, 5, 2)), flip=True).look("#1d2027", ink=0.0013)
        half = 0.74
        pu = np.concatenate([[-1, -0.985, -0.96], np.linspace(-0.93, 0.93, 40), [0.96, 0.985, 1]])
        pv = np.array([-1, -0.93, -0.86, -0.4, 0, 0.4, 0.86, 0.93, 1]) * 0.93
        high = np.minimum(smooth((1 - np.abs(pu)) / 0.05)[:, None], smooth((0.93 - np.abs(pv)) / 0.12)[None])
        grid = self.band_at(pu[:, None] * half, pv[None], 0.0045 + 0.0035 * high)
        plate = sheet("plate", "toon", grid, np.zeros((len(pu), 9, 2)), flip=True).look("#8f99a3", 1.0, 0.0014)
        gu = np.repeat(pu, 9)[plate.grid_index]
        gv = np.tile(pv, len(pu))[plate.grid_index]
        # A slanting strip of light, as an artist paints steel.
        slant = gu * 1.0 + gv * 0.10
        plate.spots((slant > -0.72) & (slant < -0.44), "#d5dde3")
        plate.spots((slant > 0.52) & (slant < 0.60), "#b9c3cb")
        plate.spots(gv < -0.84, "#5d6670")
        # The star: four points and a hole.
        n = 65
        turn = np.linspace(0, 2 * np.pi, n)
        quarter = np.abs(((turn + np.pi / 4) % (np.pi / 2)) - np.pi / 4)
        reach = np.minimum(0.20 / (np.sin(quarter) + 0.205 * np.cos(quarter)), 0.96)
        rings = np.linspace(0, 1, 5)
        r = (0.16 + (reach[:, None] - 0.16) * rings[None]) * 0.0175
        x, z = np.sin(turn)[:, None] * r, np.cos(turn)[:, None] * r
        star = sheet("star", "toon", self.band_at(x / 0.0905, z / 0.0215, 0.0093), np.zeros((n, 5, 2)), flip=True).look("#343a43", 0.0, 0)
        rivets = []
        for px in (-0.62, 0.62):
            for pz in (-0.45, 0.45):
                w = np.linspace(0, 2 * np.pi, 11)
                rr = np.array([0.0, 1.0]) * 0.0020
                rivets.append(sheet("rivet", "toon", self.band_at(px + np.sin(w)[:, None] * rr / 0.09, pz + np.cos(w)[:, None] * rr / 0.0215, 0.0095), np.zeros((11, 2, 2)), flip=True).look("#4a525c", 0, 0))
        return [p.bound_to(self.rig, "head") for p in [cloth, plate, star] + rivets]

    def parts(self):
        return dict(face=self.face() + self.ears(), led=self.lights(), hair=self.hair() + self.headband())
