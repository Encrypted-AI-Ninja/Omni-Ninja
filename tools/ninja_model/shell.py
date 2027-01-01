"""The painted ninja: the drawing from his model sheet, laid over the body as a relief and hung on the same bones.

There are two reliefs, one for the front and one for the back. They meet where he is drawn to end, so he is closed like a pillow.

All places in the drawing are in pixels of the sheet's front view: x to the right, y down. His right arm is on the left.
"""
import json
import numpy as np
from scipy.ndimage import distance_transform_edt, gaussian_filter, gaussian_filter1d, maximum_filter, minimum_filter1d
from kit import Part, blade, smooth, unit

PX = 1 / 564  # metres
STEP = 5.0
EDGE, HEAD_EDGE = 24, 32
INNER = 20
SHIFT = 128  # texels
JOINTS = dict(
    upperarm_r=(167, 268), lowerarm_r=(160, 412), hand_r=(97, 546), upperarm_l=(397, 268), lowerarm_l=(432, 420), hand_l=(450, 548),
    thigh_r=(206, 510), calf_r=(203, 745), foot_r=(198, 957), thigh_l=(327, 510), calf_l=(354, 755), foot_l=(386, 972), ball_r=(140, 1012), ball_l=(397, 1030),
)
# How far each limb stands out, and half the width over which it is round.
ROUND = dict(upperarm=(0.066, 44), lowerarm=(0.056, 40), thigh=(0.098, 74), calf=(0.072, 44), foot=(0.070, 44))
# What the two painted pictures on his face cover. See FacePainter in the app.
FACE = (233, 124, 323, 214)
LIGHTS = (235, 148, 321, 214)
APRON = [(206, 502), (322, 500), (322, 702), (262, 712), (204, 696)]


def inside(points, x, y):
    out = np.zeros(x.shape, bool)
    for (x0, y0), (x1, y1) in zip(points, points[1:] + points[:1]):
        with np.errstate(divide="ignore", invalid="ignore"):
            out ^= ((y0 > y) != (y1 > y)) & (x < (x1 - x0) * (y - y0) / (y1 - y0) + x0)
    return out


class Shell:
    def __init__(self, rig, atlas, masks):
        self.rig, self.atlas = rig, json.load(open(atlas))
        self.masks = np.load(masks)
        self.names = rig.names

    def joint(self, name):
        return self.rig.bones[name]["head"]

    def grid(self, layer):
        """A net over one layer of the drawing, and the squares in which there is something.

        All layers use the same net. Where he is drawn to end, its corners are pulled onto his outline, so that front and back meet there.
        """
        mask = self.masks[layer] > 110
        k = mask.shape[0] / 1079
        x0, y0, x1, y1 = self.atlas[layer]["box"]
        line = lambda a, b: np.arange(np.floor(a / STEP), np.ceil(b / STEP) + 1) * STEP
        x, y = np.meshgrid(line(x0, x1), line(y0, y1))
        at = lambda field, x, y: field[np.clip(np.round(y * k).astype(int), 0, mask.shape[0] - 1), np.clip(np.round(x * k).astype(int), 0, mask.shape[1] - 1)]
        inner, near_in = distance_transform_edt(mask, return_indices=True)
        outer, near_out = distance_transform_edt(~mask, return_indices=True)
        far_in, far_out = at(inner, x, y) / k, at(outer, x, y) / k
        for far, near in ((far_in, near_in), (far_out, near_out)):
            pull = (far > 0) & (far < STEP * 0.62)
            row, column = (at(near[i], x, y) / k for i in (0, 1))
            x, y = np.where(pull, column, x), np.where(pull, row, y)
        # How far it is to where he ends, in pixels of the sheet. Towards there he gets flat.
        rim = at(inner, x, y) / k
        rim = np.where(rim < 1.2 / k, 0, rim)
        self.rim = np.sqrt(1 - (1 - np.clip(rim / (HEAD_EDGE if layer in ("head", "hair") else EDGE), 0, 1)) ** 2)
        # Seen from the side, what is drawn at his rim would be a broad smear. So every corner also knows a place further inside.
        depth = gaussian_filter(inner - outer, 3 * k)
        up, across = np.gradient(depth)
        way = np.stack([at(across, x, y), at(up, x, y)], -1)
        way = way / np.maximum(np.linalg.norm(way, axis=-1, keepdims=True), 1e-6)
        scale = self.atlas[layer]["scale"]
        inward = way * np.clip(INNER - rim, 0, None)[..., None] * scale
        self.aside = np.concatenate([inward / SHIFT * 0.5 + 0.5, np.full((*x.shape, 1), float(layer in ("head", "hair"))), np.full((*x.shape, 1), scale / 4)], -1)
        centre = lambda f: (f[:-1, :-1] + f[1:, :-1] + f[1:, 1:] + f[:-1, 1:]) / 4
        # A square belongs to him when there is anything of him in it. The picture cuts away the rest.
        reach = maximum_filter(mask, size=int(STEP * k))
        keep = at(reach, centre(x), centre(y))
        place = self.atlas[layer]
        w, h = self.atlas["size"]
        uv = np.stack([(place["at"][0] + (x - x0) * place["scale"]) / w, (place["at"][1] + (y - y0) * place["scale"]) / h], -1)
        return x, y, keep, uv

    def part(self, name, pos, keep, uv, weights, behind=False):
        """A piece of the net. keep says which squares belong to it. behind is for what faces backwards."""
        n, m = pos.shape[:2]
        index = np.arange(n * m).reshape(n, m)
        quads = np.stack([index[:-1, :-1], index[1:, :-1], index[1:, 1:], index[:-1, 1:]], -1)[keep]
        tris = np.concatenate([quads[:, [0, 1, 2]], quads[:, [0, 2, 3]]])
        if behind:
            tris = tris[:, ::-1]
        used, new = np.unique(tris, return_inverse=True)
        out = Part(name, "shell", pos.reshape(-1, 3)[used], new.reshape(-1, 3), uv.reshape(-1, 2)[used], weights.reshape(n * m, -1)[used])
        out.color = self.aside.reshape(-1, 4)[used]
        out.ink = 0
        return out

    # --- The body ---

    def upright(self, y):
        """Height in metres for a height in the drawing."""
        return np.interp(y, [150, 209, 268, 470, 510], [1.632, 1.527, 1.415, 1.053, 0.980])

    def middle(self, y):
        return np.interp(y, [268, 470, 510], [277, 265, 264])

    def body(self, behind=False, under=False):
        """Everything below his head: its front, its back, or the trousers under the apron."""
        x, y, keep, uv = self.grid("back" if behind or under else "body")
        rim, to = self.rim, -1 if behind else 1
        index = {n: i for i, n in enumerate(self.names)}
        # Which part of him is it?
        left = np.interp(y, [235, 370, 400, 420, 440, 470, 560], [191, 191, 189, 180, 164, 160, 140])
        right = np.interp(y, [232, 262, 300, 340, 365, 400, 430, 470, 560], [380, 366, 376, 378, 380, 393, 404, 415, 430])
        arm_r, arm_l = (x < left) & (y < 560), (x > right) & (y < 562)
        apron = inside(APRON, x, y) & (not behind and not under)
        leg = ~arm_r & ~arm_l & ~apron & (y > 500)
        split = np.interp(y, [500, 700, 760], [265, 275, 278])
        leg_r, leg_l = leg & (x < split), leg & (x >= split)

        zero = lambda: np.zeros((*x.shape, len(self.names)))
        # --- Chest, belly and hips
        flat = lambda wide: np.sqrt(np.clip(1 - ((x - self.middle(y)) / wide) ** 2, 0.0, 1))
        wide = np.interp(y, [200, 260, 330, 430, 500], [95, 118, 108, 96, 106])
        wide = wide + 16
        levels = [180, 230, 268, 330, 430, 470, 520]
        depth = np.interp(y, levels, [0.095, 0.110, 0.125, 0.122, 0.098, 0.120, 0.118] if behind else [0.090, 0.140, 0.152, 0.150, 0.128, 0.150, 0.140])
        body = np.stack([(x - self.middle(y)) * PX, self.upright(y), -0.01 + to * depth * flat(wide) ** 0.8 * rim], -1)
        own = zero()
        high, low = smooth((425 - y) / 50), smooth((y - 440) / 45)
        neck = smooth((222 - y) / 30) * 0.5 * (np.abs(x - 277) < 70)
        for name, v in (("spine_03", high), ("pelvis", low), ("spine_01", np.clip(1 - high - low, 0, 1))):
            own[..., index[name]] = v * (1 - neck)
        own[..., index["neck_01"]] = neck
        fields = {0: (body, own)}

        def limb(a, b):
            """Places along a bone, and how far along it they are in the drawing."""
            p, q = np.array(JOINTS[a], float), np.array(JOINTS[b], float)
            long = np.linalg.norm(q - p)
            way = (q - p) / long
            side = np.array([-way[1], way[0]])
            dx, dy = x - p[0], y - p[1]
            t, s = (dx * way[0] + dy * way[1]) / long, dx * side[0] + dy * side[1]
            A = self.joint(a)
            bone = self.joint(b) - A
            real = np.linalg.norm(bone)
            along = bone / real
            # The same side in the drawing and in the room: down in the drawing is down here too.
            want = np.array([side[0], -side[1], 0])
            aside = unit(want - along * (want @ along))
            inner = np.clip(t, 0, 1)
            m = inner * real + (t - inner) * long * PX
            high, half = ROUND[a[:-2]]
            bulge = high * np.sqrt(np.clip(1 - (s / half) ** 2, 0.0, 1)) ** 0.8
            return A + m[..., None] * along + (s * PX)[..., None] * aside + (to * bulge * rim)[..., None] * np.array([0, 0, 1.0]), t

        def blend(steps):
            """steps: a place, its bones, and how much it takes over from the ones before, from the body outwards."""
            mix, own, rest = np.zeros((*x.shape, 3)), zero(), np.ones(x.shape)
            for place, bones, share in reversed(steps):
                v = rest * share
                mix += v[..., None] * place
                own += v[..., None] * (bones if isinstance(bones, np.ndarray) else np.eye(len(self.names))[index[bones]])
                rest = rest * (1 - share)
            return mix, own

        for number, s in ((1, "r"), (2, "l")):
            upper, _ = limb(f"upperarm_{s}", f"lowerarm_{s}")
            lower, tl = limb(f"lowerarm_{s}", f"hand_{s}")
            at = JOINTS[f"upperarm_{s}"][0]
            outward = smooth((at + 24 - x) / 26) if s == "r" else smooth((x - at + 30) / 26)
            collar = own * 0.0
            collar[..., index[f"clavicle_{s}"]] = 1
            shoulder = own * 0.65 + collar * 0.35
            fields[number] = blend([(body, own, np.ones(x.shape)), (body, shoulder, outward), (upper, f"upperarm_{s}", np.maximum(outward, smooth((y - 300) / 40))), (lower, f"lowerarm_{s}", smooth((tl + 0.13) / 0.24))])
        for number, s in ((4, "r"), (5, "l")):
            thigh, _ = limb(f"thigh_{s}", f"calf_{s}")
            calf, tc = limb(f"calf_{s}", f"foot_{s}")
            # The feet stand on the floor and point to the front.
            a, b = np.array(JOINTS[f"foot_{s}"], float), np.array(JOINTS[f"ball_{s}"], float)
            A, B = self.joint(f"foot_{s}"), self.joint(f"ball_{s}")
            far = (y - a[1]) / (b[1] - a[1])
            f = np.clip(far, 0, 1)
            foot = np.stack([A[0] + (B[0] - A[0]) * f + (x - (a[0] + (b[0] - a[0]) * f)) * PX, np.clip(A[1] + 0.022 - (A[1] + 0.012) * np.clip(far, -0.3, 1.25) / 1.25, 0.004, 1), 0.055 + 0.105 * np.clip(far, 0, 1.3)], -1)
            fields[number] = blend([
                (body, "pelvis", np.ones(x.shape)), (thigh, f"thigh_{s}", smooth((y - 500) / 60)), (calf, f"calf_{s}", smooth((tc + 0.10) / 0.20)),
                (foot, f"foot_{s}", smooth((y - a[1] + 14) / 24)), (foot, f"ball_{s}", smooth((far - 0.55) / 0.5)),
            ])
        # --- The apron hangs in front of both thighs
        g = np.clip((y - 502) / 200, 0, 1)
        cloth = np.stack([(x - 264) * PX, self.upright(510) - (y - 510) * PX * 1.04, 0.150 + 0.020 * g + 0.018 * flat(90)], -1)
        swing, side = 0.62 * smooth(g * 1.2), np.clip(0.5 + (x - 264) / 90, 0, 1)
        hung = zero()
        hung[..., index["pelvis"]], hung[..., index["thigh_l"]], hung[..., index["thigh_r"]] = 1 - swing, swing * side, swing * (1 - side)
        start = smooth((y - 500) / 22)[..., None]
        fields[3] = (body * (1 - start) + cloth * start, own * (1 - start) + hung * start)

        regions = np.select([arm_r, arm_l, apron, leg_r, leg_l], [1, 2, 3, 4, 5], 0)
        corners = np.stack([regions[:-1, :-1], regions[1:, :-1], regions[1:, 1:], regions[:-1, 1:]], -1)
        # What lies in front takes the squares on the border.
        front = np.array([0, 4, 5, 3, 1, 2])
        owner = front[np.argsort(front)[corners].max(-1)]
        if under:
            covered = inside([(190, 498), (334, 498), (336, 722), (190, 722)], x, y)[:-1, :-1]
            return [self.part("under", pos - [0, 0, 0.006], keep & (owner == number) & covered, uv, w) for number, (pos, w) in fields.items() if number in (4, 5)]
        return [self.part("shell_back" if behind else "shell", pos, keep & (owner == number), uv, w, behind) for number, (pos, w) in fields.items() if (keep & (owner == number)).any()]

    # --- The head ---

    def on_head(self, x, y, behind=False):
        """A ball for the skull, and the hair a little further out."""
        X, Y = (x - 277) * PX, 1.527 + (209 - y) * PX
        ball = np.sqrt(np.clip(1 - (X / 0.150) ** 2 - ((Y - 1.690) / 0.215) ** 2, 0, 1)) ** 0.75
        return np.stack([X, Y, 0.030 + (-0.125 if behind else 0.150) * ball * self.rim], -1)

    def jaw(self, x, y):
        """What opens with his mouth: the lower part of the mask."""
        t = smooth((y - 176) / 26) * smooth((46 - np.abs(x - 277)) / 12)
        return np.stack([np.zeros_like(x), -0.0085 * t, -0.002 * t], -1)

    def on_skull(self, name, pos, keep, uv, behind=False):
        weights = np.zeros((*pos.shape[:2], len(self.names)))
        weights[..., self.names.index("head")] = 1
        part = self.part(name, pos, keep, uv, weights, behind)
        part.morphs = {"jawOpen": self.jaw(277 + part.pos[:, 0] / PX, 209 - (part.pos[:, 1] - 1.527) / PX) * (not behind)}
        return part

    def heads(self):
        """His head from the front and from behind, and two pieces in front of his face that the app paints on."""
        x, y, keep, uv = self.grid("hair")
        out = [self.on_skull("shell_hair", self.on_head(x, y, True), keep, uv, True)]
        x, y, keep, uv = self.grid("head")
        front = self.on_head(x, y)
        out.append(self.on_skull("shell_head", front, keep, uv))
        for name, (x0, y0, x1, y1), lift in (("face", FACE, 0.0015), ("led", LIGHTS, 0.0030)):
            # Their net is the same as the one below, so nothing of that can come through.
            touches = keep & (x[:-1, 1:] > x0) & (x[:-1, :-1] < x1) & (y[1:, :-1] > y0) & (y[:-1, :-1] < y1)
            part = self.on_skull(name, front + [0, 0, lift], touches, np.stack([(x - x0) / (x1 - x0), (y - y0) / (y1 - y0)], -1))
            part.material = name
            out.append(part)
        return out + self.locks()

    def locks(self):
        """Hair at the sides of his head, where front and back meet. It stays inside of his outline, so one sees it only from the side."""
        mask = self.masks["hair"] > 110
        k = mask.shape[0] / 1079
        rows = (np.arange(20, 200) * k).astype(int)
        out, rng = [], np.random.default_rng(3)
        for side in (1, -1):
            column = mask[rows][:, int(277 * k) :] if side > 0 else mask[rows][:, : int(277 * k)][:, ::-1]
            # The narrowest place nearby counts, without the spikes.
            wide = gaussian_filter1d(minimum_filter1d(column.argmin(1) / k * PX, 21), 5)
            wall = lambda y: np.interp(-y, -(1.527 + (209 - np.arange(20, 200)) * PX), wide)
            def surface(y, z):
                """How far out the relief is at this height, this far to the front or to the back."""
                f = np.clip((z - 0.030) / (0.145 if z > 0.030 else -0.120), 0, 0.97)
                return max(wall(y), 0.045) - HEAD_EDGE * PX * (1 - np.sqrt(1 - f * f))

            for top, count, long in ((1.625, 6, 0.055), (1.655, 8, 0.075), (1.690, 9, 0.090), (1.725, 9, 0.095), (1.760, 8, 0.095), (1.790, 7, 0.085), (1.812, 5, 0.070)):
                for i in range(count):
                    z = np.interp(i, [0, count - 1], [0.118 if top > 1.70 else 0.070, -0.070]) + rng.normal(0, 0.005)
                    start = np.array([0, top + rng.normal(0, 0.006), z])
                    # Down, and the further back the more backwards.
                    way = np.array([0, -1.0, np.interp(z, [-0.05, 0.10], [-0.20, -0.75]) + rng.normal(0, 0.12)])
                    line = [start + way / np.linalg.norm(way) * long * rng.uniform(0.85, 1.2) * t for t in (0, 0.5, 1)]
                    for p, off in zip(line, (-0.007, 0.0045, 0.0025)):
                        p[0] = side * (surface(p[1], p[2]) + off)
                    bend = 2 * line[1] - (line[0] + line[2]) / 2
                    lock = blade("lock", (line[0], bend, line[2]), 0.0175, 0.40, lambda q: np.broadcast_to([side * 1.0, 0.2, 0.0], q.shape), sides=8)
                    out.append(lock.look("#2d3036", 0.5, 0.0012).bound_to(self.rig, "head"))
        return out + self.tufts(rng)

    def tufts(self, rng):
        """Spikes behind his head. From the front they hide behind the drawing, and when he turns his head they keep it from being round."""
        mask = self.masks["hair"] > 110
        k = mask.shape[0] / 1079

        def is_hidden(p):
            x, y = (277 + p[0] / PX) * k, (209 - (p[1] - 1.527) / PX) * k
            return mask[np.clip(int(y), 0, mask.shape[0] - 1), np.clip(int(x), 0, mask.shape[1] - 1)]

        out, centre = [], np.array([0, 1.690, 0.020])
        for up, count, long in ((80, 5, 0.060), (58, 8, 0.072), (36, 10, 0.078), (14, 11, 0.078), (-8, 11, 0.070), (-28, 9, 0.058)):
            for i in range(count):
                # All around the back, from one ear to the other.
                around = np.radians(np.interp(i, [0, count - 1], [-98, 98]) + rng.normal(0, 5))
                high = np.radians(up + rng.normal(0, 5))
                way = np.array([np.sin(around) * np.cos(high), np.sin(high), -np.cos(around) * np.cos(high)])
                root = centre + way * [0.094, 0.120, 0.090]
                # Swept back, and the lower ones down.
                sweep = way + np.array([0, 0.25 if up > 50 else -0.35, -0.30])
                sweep = sweep / np.linalg.norm(sweep)
                size = long * rng.uniform(0.85, 1.25)
                while size > 0.02 and not all(is_hidden(root + sweep * size * t) for t in (0.5, 0.8, 1.0)):
                    size *= 0.85
                tip = root + sweep * size
                middle = (root + tip) / 2 + way * size * 0.10
                lock = blade("tuft", (root, middle, tip), 0.0200, 0.55, lambda q, way=way: np.broadcast_to(way, q.shape), sides=8)
                out.append(lock.look("#2b2e34", 0.5, 0.0012).bound_to(self.rig, "head"))
        return out


def tuck(parts, shells, margin=0.010, cell=0.004):
    """Hides what is modelled behind what is drawn: seen from the front, nothing may stick out beside the drawing or through it."""
    from scipy.ndimage import binary_closing, binary_erosion, distance_transform_edt, maximum_filter
    low = np.array([-0.8, -0.05])
    size = (int(1.6 / cell), int(2.0 / cell))
    deep = np.full(size, -np.inf)
    for p in shells:
        a, b, c = (p.pos[p.tris[:, k]] for k in range(3))
        for u in np.linspace(0, 1, 5):
            for v in np.linspace(0, 1 - u, 5):
                q = a + (b - a) * u + (c - a) * v
                at = ((q[:, :2] - low) / cell).astype(int)
                np.maximum.at(deep, tuple(at.T), q[:, 2])
    there = binary_closing(np.isfinite(deep), iterations=2)
    deep = np.where(np.isfinite(deep), deep, maximum_filter(np.where(np.isfinite(deep), deep, -1), 5))
    safe = binary_erosion(there, iterations=max(1, int(margin / cell)))
    far, near = distance_transform_edt(~safe, return_indices=True)
    for p in parts:
        at = np.clip(((p.pos[:, :2] - low) / cell).astype(int), 0, np.array(size) - 1)
        out = far[tuple(at.T)] > 0
        goal = np.stack([near[0][tuple(at.T)], near[1][tuple(at.T)]], -1)
        p.pos[out, :2] = low + (goal[out] + 0.5) * cell
        p.pos[:, 2] = np.minimum(p.pos[:, 2], deep[tuple(goal.T)] - margin)
