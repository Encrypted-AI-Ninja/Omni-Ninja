"""What the ninja wears below the collar: the suit, plates of forged carbon, wraps, a belt, a red scarf and a sword."""
import numpy as np
from scipy.spatial import cKDTree
from kit import Part, blur, fill, joined, normals_of, rays, sheet, smooth, triangles, tube, unit

TILES = 14  # of cloth, for every metre


class Body:
    def __init__(self, human, rig, matrix, head):
        self.h, self.rig, self.matrix, self.head = human, rig, matrix, head
        self.names = rig.names
        v = human.verts
        self.quads = [f for f in human.groups["body"]]
        ids = np.array(sorted({c[0] for f in self.quads for c in f}))
        self.tree, self.near = cKDTree(v[ids]), matrix[ids]
        self.tris = np.array([[c[0] for c in t] for t in triangles(self.quads)])
        self.main = np.array([self.names[i] for i in matrix.argmax(1)])
        self.suit_verts, self.suit_normals = self.smoothed()
        self.w = {n: matrix[:, self.names.index(n)] for n in self.names}

    def joint(self, name):
        return self.rig.bones[name]["head"]

    def smoothed(self):
        """Cloth lies flat where skin has details."""
        v = self.h.verts.copy()
        n = len(v)
        edges = {(min(a[0], b[0]), max(a[0], b[0])) for f in self.quads for a, b in zip(f, f[1:] + f[:1])}
        e = np.array(sorted(edges))
        from scipy.sparse import coo_matrix
        m = coo_matrix((np.ones(len(e) * 2), (np.r_[e[:, 0], e[:, 1]], np.r_[e[:, 1], e[:, 0]])), (n, n)).tocsr()
        count = np.maximum(np.asarray(m.sum(1)).ravel(), 1)
        hand = np.isin(self.main, [x for x in self.names if x.startswith(("hand", "index", "middle", "ring", "pinky", "thumb", "foot", "ball"))])
        for i in range(14):
            mean = m @ v / count[:, None]
            v = np.where(hand[:, None] | (np.asarray(m.sum(1)) == 0), v, v * 0.4 + mean * 0.6)
        return v, normals_of(v, self.tris)

    # --- Cloth that lies on the body ---

    def folds(self, p, main):
        """Cloth gathers where a joint bends."""
        out = np.zeros(len(p))
        for a, b, wide, high, turns in (("upperarm", "lowerarm", 0.075, 0.0045, 230), ("thigh", "calf", 0.09, 0.0050, 190)):
            for s in "lr":
                j, k = self.joint(f"{b}_{s}"), self.joint(f"{a}_{s}")
                along = (p - j) @ unit(k - j)
                near = np.linalg.norm(p - j - np.outer(along, unit(k - j)), axis=1) < 0.12
                turn = np.arctan2(*(p - j)[:, [0, 2]].T)
                out += near * high * np.exp(-((along / wide) ** 2)) * np.sin(along * turns + 1.7 * np.sin(turn * 2) + turn)
        y = p[:, 1]
        waist = self.joint("spine_01")[1]
        turn = np.arctan2(p[:, 0], p[:, 2])
        torso = np.abs(p[:, 0]) < 0.2
        out += torso * 0.0035 * np.exp(-(((y - waist) / 0.07) ** 2)) * np.sin(y * 150 + 2.2 * np.sin(turn * 3))
        return out

    def skin_tight(self, name, material, keep, lift, uv_scale, source=None, extra=None):
        v, n = self.suit_verts, self.suit_normals
        corners, tris = {}, []
        for t in triangles([f for f in self.quads if all(keep[c[0]] for c in f)]):
            tris.append([corners.setdefault(c, len(corners)) for c in t])
        ids = np.array([c[0] for c in corners])
        uv = self.h.uvs[[c[1] for c in corners]] * uv_scale
        up = np.broadcast_to(lift, len(v))[ids]
        pos = v[ids] + n[ids] * (up + (self.folds(v[ids], self.main[ids]) if extra is None else extra(v[ids])))[:, None]
        return Part(name, material, pos, tris, uv, self.matrix[ids])

    def suit(self):
        y = self.h.verts[:, 1]
        hand = np.isin(self.main, [x for x in self.names if x.startswith(("hand", "index", "middle", "ring", "pinky", "thumb"))])
        foot = np.isin(self.main, [x for x in self.names if x.startswith(("foot", "ball"))])
        up = self.main == "head"
        body = ~hand & ~foot & ~up & (y < self.head.collar + 0.03)
        reach = (self.w["hand_l"] + self.w["hand_r"] + sum(self.w[x] for x in self.names if x.startswith(("index", "middle", "ring", "pinky", "thumb")))) > 0.02
        suit = self.skin_tight("suit", "cloth", body | (reach & ~hand), 0.0055, TILES * 1.9)
        gloves = self.skin_tight("gloves", "glove", reach, 0.0016, TILES * 1.9, extra=lambda p: np.zeros(len(p)))
        return [suit, gloves]

    # --- Grids around the torso and the limbs ---

    def torso(self, angles, ys, lift=0.0, sides=0.24):
        """Places on the torso at these angles and heights."""
        tris = self.tris[np.isin(self.main[self.tris], ["pelvis", "spine_01", "spine_02", "spine_03", "neck_01", "clavicle_l", "clavicle_r", "thigh_l", "thigh_r"]).all(1)]
        a, y = np.meshgrid(angles, ys, indexing="ij")
        d = np.stack([np.sin(a), np.zeros_like(a), np.cos(a)], -1)
        o = np.zeros_like(d)
        o[..., 1] = y
        o[..., 2] = 0.0
        r = rays(o.reshape(-1, 3), d.reshape(-1, 3), self.suit_verts, tris, far=True, limit=sides).reshape(a.shape)
        r = fill(r, (False, False))
        return o, d, r

    def limb(self, a, b, t, angles, front, limit=0.13):
        """Places around a limb from joint a to joint b. The angle zero looks towards front."""
        p, q = self.joint(a), self.joint(b)
        along = unit(q - p)
        f = unit(front - along * (front @ along))
        s = np.cross(along, f)
        family = {"upperarm": ["upperarm", "clavicle", "lowerarm"], "lowerarm": ["lowerarm", "hand"], "thigh": ["thigh", "pelvis", "calf"], "calf": ["calf", "foot", "thigh"]}[a[:-2]]
        tris = self.tris[np.isin(self.main[self.tris], [x + a[-2:] for x in family] + ["pelvis"]).all(1)]
        an, ta = np.meshgrid(angles, t, indexing="ij")
        o = p + (q - p) * ta[..., None]
        d = np.cos(an)[..., None] * f + np.sin(an)[..., None] * s
        r = rays(o.reshape(-1, 3), d.reshape(-1, 3), self.suit_verts, tris, far=True, limit=limit).reshape(an.shape)
        return o, d, fill(r, (len(angles) > 20 and np.ptp(angles) > 6, False)), np.linalg.norm(q - p)

    def sleeve(self, name, material, a, b, t0, t1, front, lift, rows=46, around=26):
        t = np.linspace(t0, t1, rows)
        angles = np.linspace(0, 2 * np.pi, around, endpoint=False)
        o, d, r, long = self.limb(a, b, t, angles, front)
        r = blur(r, (1.2, 1.2), (True, False))
        grid = o + d * (r + lift(angles[:, None], t[None], long))[..., None]
        uv = np.stack(np.broadcast_arrays((np.arange(around + 1) / around * 4)[:, None], t[None] * long * TILES), -1)
        return sheet(name, material, grid, uv, closed=True).bound_by(self.tree, self.near)

    def wraps(self):
        out = []
        for s, x in (("l", 1), ("r", -1)):
            def bands(a, t, long, pitch=0.030):
                phase = (t * long + a / (2 * np.pi) * pitch * (1 if x > 0 else -1)) / pitch
                f = phase % 1
                return 0.0075 + 0.0026 * smooth(f / 0.16) * (1 - 0.55 * f)
            out.append(self.sleeve("wrap", "wrap", f"lowerarm_{s}", f"hand_{s}", 0.10, 0.99, np.array([x * 0.4, 0.2, 1.0]), bands))
            out.append(self.sleeve("wrap", "wrap", f"calf_{s}", f"foot_{s}", 0.16, 0.90, np.array([0, 0, 1.0]), lambda a, t, long: bands(a, t, long, 0.040), 56))
        return out

    def shell(self, name, o, d, r, gu, gv, lift, thick, size, uv, edge=0.006, ridges=None, material="carbon", flip=False, cut=None):
        """A hard plate on a grid. size is how wide and long it is, in metres."""
        du = np.minimum(gu, 1 - gu) * size[0]
        dv = np.minimum(gv, 1 - gv) * size[1]
        near = np.minimum(du, dv)
        if cut:
            corner = du + dv - cut
            near = np.minimum(near, corner * 0.7)
        h = lift + thick * smooth(near / edge) - 0.004 * (1 - smooth(near / (edge * 0.5)))
        if ridges is not None:
            h = h + ridges * smooth(near / (edge * 2))
        keep = None
        if cut:
            inside = near > -edge * 0.4
            keep = inside[:-1, :-1] & inside[1:, :-1] & inside[1:, 1:] & inside[:-1, 1:]
        return sheet(name, material, o + d * (r + h)[..., None], uv, flip=flip, keep=keep)

    @staticmethod
    def steps(n, size, edge=0.006):
        e = min(0.2, edge / size)
        return np.concatenate([[0, e * 0.3, e * 0.65], np.linspace(e, 1 - e, n - 6), [1 - e * 0.65, 1 - e * 0.3, 1]])

    def chest(self):
        out = []
        top, low = self.joint("clavicle_l")[1] - 0.005, self.joint("spine_02")[1] + 0.055
        # Two breast plates with a gap in the middle, and one plate on the back.
        for s in (1, -1):
            gu, gv = np.meshgrid(self.steps(24, 0.16), self.steps(26, 0.2), indexing="ij")
            a = s * (0.05 + gu * (0.86 + 0.16 * gv))
            y = top - 0.012 * smooth(1 - gu / 0.25) * (1 - gv) - 0.035 * gu * (1 - gv) - (top - low) * gv + 0.035 * gu * gv
            o, d, r = self.place(a, y)
            ridge = 0.005 * smooth(1 - np.abs(gv - 0.50 + 0.25 * gu) / 0.055) + 0.004 * smooth((gv - 0.5) / 0.06)
            uv = np.stack([a * 0.15, y], -1) * 5
            out.append(self.shell("chest", o, d, r, gu, gv, 0.011, 0.0075, (0.15, 0.2), uv, ridges=ridge, flip=s < 0, cut=0.022).bound_like(self.rig, {"spine_03": 0.85, f"clavicle_{'l' if s > 0 else 'r'}": 0.15}))
        gu, gv = np.meshgrid(self.steps(34, 0.3), self.steps(24, 0.24), indexing="ij")
        a = np.pi - 0.95 + 1.9 * gu
        y = top - 0.005 - 0.25 * gv
        o, d, r = self.place(a, y)
        r = blur(r, (2, 2), (False, False))
        out.append(self.shell("back", o, d, r, gu, gv, 0.011, 0.007, (0.3, 0.24), np.stack([a * 0.15, y], -1) * 5, ridges=0.005 * smooth(1 - np.abs(gu - 0.5) / 0.05), cut=0.05).bound_like(self.rig, {"spine_03": 1.0}))
        # Scales down the belly.
        for i, (y0, y1, bone) in enumerate(((low - 0.008, low - 0.062, "spine_02"), (low - 0.058, low - 0.112, "spine_02"), (low - 0.108, low - 0.160, "spine_01"))):
            gu, gv = np.meshgrid(self.steps(28, 0.22), self.steps(11, 0.055), indexing="ij")
            a = (gu - 0.5) * 2 * (0.78 - 0.06 * i)
            y = y0 + (y1 - y0) * gv - 0.014 * (1 - np.abs(gu - 0.5) * 2) + 0.007
            o, d, r = self.place(a, y)
            r = blur(r, (2, 1), (False, False))
            out.append(self.shell("belly", o, d, r, gu, gv, 0.0125 + 0.0018 * (1 - gv), 0.005, (0.22, 0.055), np.stack([a * 0.15, y], -1) * 5, cut=0.014).bound_like(self.rig, {bone: 1.0}))
        return out

    def place(self, a, y):
        """Like torso(), for places that do not lie on a straight grid."""
        tris = self.tris[np.isin(self.main[self.tris], ["pelvis", "spine_01", "spine_02", "spine_03", "neck_01", "clavicle_l", "clavicle_r", "upperarm_l", "upperarm_r"]).all(1)]
        d = np.stack([np.sin(a), np.zeros_like(a), np.cos(a)], -1)
        o = np.zeros_like(d)
        o[..., 1] = y
        r = rays(o.reshape(-1, 3), d.reshape(-1, 3), self.suit_verts, tris, far=True, limit=0.19).reshape(a.shape)
        return o, d, blur(fill(r, (False, False)), (1, 1), (False, False))

    def shoulders(self):
        """A cap on each shoulder, and under it two plates that slide over the arm."""
        out = []
        for s, x in (("l", 1), ("r", -1)):
            p, q = self.joint(f"upperarm_{s}"), self.joint(f"lowerarm_{s}")
            along = unit(q - p)
            outward = unit(np.array([x * 1.0, 0.75, 0.0]) - along * (np.array([x * 1.0, 0.75, 0.0]) @ along))
            front = np.cross(along, outward) * -x
            for i in range(3):
                gu, gv = np.meshgrid(self.steps(28, 0.2), self.steps(16, 0.07), indexing="ij")
                wide = (1.45, 1.30, 1.15)[i]
                turn = (gu - 0.5) * 2 * wide
                round_ = np.cos(turn)[..., None] * outward + np.sin(turn)[..., None] * front
                if i == 0:
                    lean = -0.95 + 1.30 * gv
                    d = round_ * np.cos(lean)[..., None] + along * np.sin(lean)[..., None]
                    o, r = np.broadcast_to(p + along * 0.030 + outward * 0.002, d.shape), np.full(gu.shape, 0.090) + 0.004 * gv
                else:
                    d = round_
                    o = p + along * (0.048 + 0.046 * (i - 1) + 0.066 * gv)[..., None]
                    r = np.full(gu.shape, (0.0, 0.080, 0.073)[i]) + 0.007 * gv
                ridge = 0.004 * smooth(1 - np.abs(gu - 0.5) / 0.06) + 0.003 * smooth((gv - 0.80) / 0.08)
                uv = np.stack([turn * 0.09, gv * 0.08], -1) * 6
                part = self.shell("shoulder", o, d, r, gu, gv, 0.0, 0.006, (0.24, 0.075), uv, ridges=ridge, flip=x < 0, cut=0.022)
                share = (0.35, 0.12, 0.0)[i]
                out.append(part.bound_like(self.rig, {f"clavicle_{s}": share, f"upperarm_{s}": 1 - share}))
        return out

    def guards(self):
        """On forearms, thighs, knees and shins."""
        out, light = [], []
        for s, x in (("l", 1), ("r", -1)):
            outward = np.array([x * 1.0, 0.35, 0.25])
            todo = [
                ("lowerarm", "hand", 0.14, 0.60, 1.35, outward, 0.011, 0.007, 0.03),
                ("lowerarm", "hand", 0.56, 0.97, 1.15, outward, 0.011, 0.0065, 0.025),
                ("calf", "foot", 0.13, 0.78, 1.05, np.array([x * 0.12, 0, 1.0]), 0.012, 0.0075, 0.03),
                ("thigh", "calf", 0.22, 0.66, 0.85, np.array([x * 1.0, 0, 0.75]), 0.0075, 0.007, 0.03),
            ]
            for a, b, t0, t1, wide, front, lift, thick, cut in todo:
                gu, gv = np.meshgrid(self.steps(22, 0.13), self.steps(20, 0.15), indexing="ij")
                o, d, r, long = self.limb(f"{a}_{s}", f"{b}_{s}", t0 + (t1 - t0) * gv[0], (gu[:, 0] - 0.5) * 2 * wide * x, front)
                r = blur(r, (2.5, 2.5), (False, False))
                ridge = 0.0045 * smooth(1 - np.abs(gu - 0.5) / 0.07)
                uv = np.stack([(gu - 0.5) * wide * 0.1, gv * (t1 - t0) * long], -1) * 7
                out.append(self.shell("guard", o, d, r, gu, gv, lift, thick, (wide * 0.11, (t1 - t0) * long), uv, ridges=ridge, flip=x < 0, cut=cut).bound_to(self.rig, f"{a}_{s}"))
            # A line of light along the forearm, and on the left one the little screen.
            o, d, r, long = self.limb(f"lowerarm_{s}", f"hand_{s}", np.linspace(0.20, 0.90, 30), np.array([0.52 * x]), outward)
            light.append(tube("arm_light", "neon", (o + d * (r + 0.0185)[..., None])[0], 0.0016, 6).bound_to(self.rig, f"lowerarm_{s}"))
            p, q = self.joint(f"calf_{s}"), self.joint(f"thigh_{s}")
            gu, gv = np.meshgrid(self.steps(20, 0.11), self.steps(18, 0.12), indexing="ij")
            turn, lean = (gu - 0.5) * 1.9, (gv - 0.5) * 1.7
            d = np.stack([np.sin(turn) * np.cos(lean), -np.sin(lean), np.cos(turn) * np.cos(lean)], -1)
            o = np.broadcast_to(p + [0, 0.012, 0.0], d.shape)
            out.append(self.shell("knee", o, d, np.full(gu.shape, 0.071), gu, gv, 0.0, 0.007, (0.12, 0.12), np.stack([turn, lean], -1) * 0.45, ridges=0.004 * smooth(1 - np.abs(gu - 0.5) / 0.08), cut=0.035).bound_like(self.rig, {f"calf_{s}": 0.5, f"thigh_{s}": 0.5}))
        return out, light

    def jacket(self):
        """Lapels that cross over the chest, and cloth that hangs below the belt."""
        out = []
        high, low = self.joint("neck_01")[1] - 0.005, self.joint("spine_02")[1] + 0.05
        for s in (-1, 1):
            n = 70
            t = np.linspace(0, 1, n)
            a = s * (0.62 - 0.72 * smooth(t * 1.02))
            y = high + (low - high) * t
            wide = np.linspace(-1, 1, 9)
            line_a = a[None] + wide[:, None] * 0.030 / 0.13
            line_y = y[None] + wide[:, None] * 0.012 * s
            o, d, r = self.place(line_a, line_y)
            r = blur(r, (1, 2), (False, False))
            lift = (0.0085 if s > 0 else 0.0115) + 0.0035 * smooth((1 - np.abs(wide)) / 0.3)[:, None]
            uv = np.stack(np.broadcast_arrays(wide[:, None] * 0.03, y[None]), -1) * TILES
            out.append(sheet("lapel", "cloth", o + d * (r + lift)[..., None], uv, flip=True).bound_by(self.tree, self.near))
        for middle, wide, drop in ((0.0, 0.62, 0.36), (np.pi, 0.80, 0.34)):
            gu, gv = np.meshgrid(np.linspace(0, 1, 26), np.linspace(0, 1, 26), indexing="ij")
            a = middle + (gu - 0.5) * 2 * wide
            hip = self.waist - 0.03
            o, d, r = self.place(a, np.full_like(a, hip))
            r = blur(r, (3, 3), (False, False))
            out_ = 0.014 + 0.034 * gv + 0.010 * gv * np.sin(gu * np.pi * 5 + 1)
            grid = o + d * (r + out_)[..., None]
            grid[..., 1] = hip - drop * gv - 0.03 * (1 - np.abs(gu - 0.5) * 2) * gv
            uv = np.stack([a * 0.15, grid[..., 1]], -1) * TILES
            part = sheet("skirt", "cloth", grid, uv)
            g = gv.reshape(-1)[part.grid_index]
            side = np.clip(0.5 + part.pos[:, 0] / 0.16, 0, 1)
            part.weights = np.zeros((len(part.pos), len(self.names)))
            down = 0.62 * smooth(g * 1.2)
            part.weights[:, self.names.index("pelvis")] = 1 - down
            part.weights[:, self.names.index("thigh_l")] = down * side
            part.weights[:, self.names.index("thigh_r")] = down * (1 - side)
            out.append(part)
        return out

    def belt(self):
        self_parts, hard, red = [], [], []
        angles = np.linspace(0, 2 * np.pi, 100, endpoint=False)
        v = np.linspace(0, 1, 13)
        y = self.waist + 0.030 - 0.066 * v
        a, yy = np.meshgrid(angles, y, indexing="ij")
        o, d, r = self.place(a, yy)
        r = blur(r, (3, 3), (True, False)).max(1, keepdims=True) * 0.5 + blur(r, (3, 3), (True, False)) * 0.5
        lift = 0.0215 + 0.0045 * smooth(np.minimum(v, 1 - v) / 0.1) + 0.0016 * np.sin(v * np.pi * 7 + 0.8 * np.sin(angles[:, None] * 3))
        uv = np.stack(np.broadcast_arrays((np.arange(101) / 100 * 0.95)[:, None], y[None]), -1) * TILES
        red.append(sheet("sash", "scarf", o + d * (r + lift)[..., None], uv, closed=True).bound_by(self.tree, self.near))

        def spot(a, y, lift):
            a, y = np.atleast_1d(a), np.atleast_1d(y)
            o, d, r = self.place(a[:, None], y[:, None])
            return (o + d * (r + lift)[..., None])[:, 0], d[:, 0]

        # The knot on his left hip and its two ends.
        k, n = spot(0.72, self.waist - 0.004, 0.038)
        ball = np.linspace(0, 2 * np.pi, 20, endpoint=False)
        cross = np.linspace(-1, 1, 11)
        aside = np.cross([0, 1, 0], n[0])
        shape = np.sqrt(np.maximum(1 - cross ** 2, 0.0004))
        grid = k[0] + (np.cos(ball)[:, None, None] * np.array([0, 1, 0]) * 0.026 + np.sin(ball)[:, None, None] * n[0] * 0.017) * (shape * (1 + 0.18 * np.cos(cross * 9)))[None, :, None] + (cross * 0.024)[None, :, None] * aside
        red.append(sheet("knot", "scarf", grid, np.stack(np.meshgrid(np.linspace(0, 1, 21), cross * 0.4, indexing="ij"), -1), closed=True, flip=True).bound_to(self.rig, "pelvis"))
        for i, (tilt, long) in enumerate(((-0.10, 0.27), (0.16, 0.22))):
            t = np.linspace(0, 1, 16)
            w = np.linspace(-1, 1, 5)
            line = k[0] + np.outer(t * long, [0, -1, 0]) + np.outer(np.sin(t * 2.2) * 0.022 + 0.004 * i, n[0]) + np.outer(t * tilt * 0.3, aside)
            grid = line[None] + (w[:, None] * (0.017 + 0.009 * t[None]))[..., None] * aside + (0.004 * np.sin(w[:, None] * 2.4 + t[None] * 5))[..., None] * n[0]
            part = sheet("sash_end", "scarf", grid, np.stack(np.meshgrid(w * 0.02, t * long, indexing="ij"), -1) * TILES)
            g = np.tile(t, 5)[part.grid_index]
            part.weights = np.zeros((len(part.pos), len(self.names)))
            part.weights[:, self.names.index("pelvis")] = 1 - 0.7 * g
            part.weights[:, self.names.index("thigh_l")] = 0.7 * g
            red.append(part)
        # Pouches on the other side.
        for at in (-0.95, -1.45):
            c, n = spot(at, self.waist - 0.022, 0.043)
            aside = np.cross([0, 1, 0], n[0])
            hard.append(self.box("pouch", "leather", c[0], aside, np.array([0, 1.0, 0]), n[0], (0.034, 0.036, 0.017)).bound_like(self.rig, {"pelvis": 1.0}))
            hard.append(self.box("flap", "leather", c[0] + n[0] * 0.002 + [0, 0.014, 0], aside, np.array([0, 1.0, 0]), n[0], (0.036, 0.021, 0.0185)).bound_like(self.rig, {"pelvis": 1.0}))
            hard.append(self.box("button", "steel", c[0] + n[0] * 0.0195 + [0, 0.000, 0], aside, np.array([0, 1.0, 0]), n[0], (0.006, 0.006, 0.003)).bound_like(self.rig, {"pelvis": 1.0}))
        return red, hard

    @staticmethod
    def box(name, material, centre, x, y, z, half, edge=0.18):
        """A box with soft edges: a ball that was pressed into a box."""
        n = 14
        a = np.linspace(0, 2 * np.pi, n * 2, endpoint=False)
        b = np.linspace(-np.pi / 2, np.pi / 2, n)
        p = 0.22
        pw = lambda v: np.sign(v) * np.abs(v) ** p
        gx = pw(np.cos(a))[:, None] * pw(np.cos(b))[None]
        gy = pw(np.sin(a))[:, None] * pw(np.cos(b))[None]
        gz = np.broadcast_to(pw(np.sin(b))[None], gx.shape)
        grid = centre + gx[..., None] * x * half[0] + gy[..., None] * y * half[1] + gz[..., None] * z * half[2]
        uv = np.stack(np.meshgrid(np.linspace(0, 0.4, n * 2 + 1), np.linspace(0, 0.3, n), indexing="ij"), -1)
        return sheet(name, material, grid, uv, closed=True)

    def boots(self):
        thing = self.h.worn("clothes", "shoes03")
        rest = self.h.wear(thing, self.h.raw)
        corners, tris = {}, []
        for t in triangles(thing["faces"]):
            tris.append([corners.setdefault(c, len(corners)) for c in t])
        ids = np.array([c[0] for c in corners])
        uv = thing["uvs"][[c[1] for c in corners]]
        part = Part("boots", "leather", rest[ids], tris, uv * 3)
        return [part.bound_by(self.tree, self.near)]

    def scarf(self):
        """Two turns around the neck, and two ends that fly behind him."""
        out = []
        base = self.head.collar + 0.012
        nu, nv = 110, 34
        u = np.linspace(0, 2 * np.pi, nu, endpoint=False)
        v = np.linspace(0, 2 * np.pi, nv, endpoint=False)
        neck = np.array([0, 0, self.head.neck[2] + 0.008])
        gu, gv = np.meshgrid(u, v, indexing="ij")
        front = 0.5 + 0.5 * np.cos(gu)
        fold = 0.0075 * np.sin(gv * 4 + np.sin(gu * 2) * 1.5 + gu) + 0.0045 * np.sin(gv * 7 - gu * 3) + 0.003 * np.sin(gu * 9 + gv * 2)
        r = 0.094 + 0.010 * np.sin(gu) ** 2 + np.cos(gv) * (0.030 + fold)
        y = base + 0.018 - 0.046 * front ** 1.5 + np.sin(gv) * (0.050 - 0.008 * front + fold) + 0.007 * np.sin(gu * 2 + 0.6)
        grid = np.stack([np.sin(gu) * r * 1.08, y, neck[2] + 0.010 * front + np.cos(gu) * r * 1.02], -1)
        grid = np.concatenate([grid, grid[:, :1]], 1)
        uv = np.stack(np.meshgrid(np.arange(nu + 1) / nu * 0.66, np.arange(nv + 1) / nv * 0.28, indexing="ij"), -1) * TILES
        ring = sheet("scarf", "scarf", grid, uv, closed=True)
        ring.bound_like(self.rig, {"neck_01": 0.45, "spine_03": 0.55})
        out.append(ring)
        for side, long, bend in ((1, 0.74, 0.05), (-1, 0.60, -0.02)):
            letter = "l" if side > 0 else "r"
            n, joints = 42, 7
            t = np.linspace(0, 1, n)
            start = np.array([side * 0.045, base + 0.005, neck[2] - 0.108])
            line = start + np.stack([side * 0.05 * t + bend * np.sin(t * 2.5) * 0.3, -long * t, -0.045 * np.sin(np.minimum(t * 1.6, 1) * np.pi / 2)], -1)
            parent = "spine_03"
            for j in range(joints):
                at = line[int(j / joints * (n - 1))]
                self.rig.add(f"scarf_{letter}_{j}", parent, at)
                parent = f"scarf_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, 11)
            half = 0.040 + 0.024 * smooth(t * 1.6)
            wave = 0.011 * np.sin(w[:, None] * 4 + t[None] * 3) * smooth(t * 3)[None] + 0.014 * np.cos(w[:, None] * 3.1) * (1 - smooth(t * 2.2))[None]
            grid = line[None] + (w[:, None] * half[None])[..., None] * np.array([1.0, 0, 0.12 * side]) + wave[..., None] * np.array([0, 0, 1.0])
            # The end is worn: a few threads longer, a few shorter.
            ragged = np.array([0.0, 0.03, -0.012, 0.022, 0.006, 0.034, -0.008, 0.016, 0.03, -0.004, 0.02])
            grid[..., 1] -= ragged[:, None] * smooth((t - 0.86) / 0.14)[None]
            uv = np.stack(np.broadcast_arrays(w[:, None] * 0.06, t[None] * long), -1) * TILES
            part = sheet("scarf_end", "scarf", grid, uv)
            g = np.tile(t, len(w))[part.grid_index] * joints - 0.5
            part.weights = np.zeros((len(part.pos), len(self.names)))
            low = np.clip(np.floor(g), 0, joints - 1).astype(int)
            high = np.minimum(low + 1, joints - 1)
            f = np.clip(g - low, 0, 1)
            index = [self.names.index(f"scarf_{letter}_{j}") for j in range(joints)]
            for k in range(len(part.pos)):
                part.weights[k, index[low[k]]] += 1 - f[k]
                part.weights[k, index[high[k]]] += f[k]
            out.append(part)
        return out

    def grow(self):
        """New bones need their place in the tables."""
        more = len(self.rig.names) - self.near.shape[1]
        self.near = np.concatenate([self.near, np.zeros((len(self.near), more))], 1)
        self.matrix = np.concatenate([self.matrix, np.zeros((len(self.matrix), more))], 1)

    def bunched_mask(self):
        """The mask when it is pulled down: cloth in folds below the chin."""
        nu, nv = 70, 22
        u = np.linspace(-1.75, 1.75, nu)
        v = np.linspace(0, 1, nv)
        gu, gv = np.meshgrid(u, v, indexing="ij")
        c = self.head.chin
        fold = 0.0050 * np.sin(gv * np.pi * 5 + np.sin(gu * 2) * 0.9) + 0.0025 * np.sin(gv * np.pi * 9 + gu * 3)
        edge = smooth((1.75 - np.abs(gu)) / 0.5)
        r = 0.052 + 0.036 * np.cos(gu * 0.8) + 0.017 * np.sin(gv * np.pi) ** 0.7 + fold * edge
        y = c[1] + 0.002 - 0.036 * gv + 0.050 * (1 - np.cos(gu * 0.75))
        grid = np.stack([np.sin(gu) * r, y, self.head.neck[2] + 0.014 + np.cos(gu) * r], -1)
        uv = np.stack([gu * 0.1, gv * 0.14], -1) * TILES
        return [sheet("bunch", "cloth", grid, uv).bound_like(self.rig, {"head": 0.35, "neck_01": 0.65})]

    def band_ends(self):
        """The ends of the headband fly behind his head."""
        out = []
        h = self.head
        at = np.array([0, h.eye[1] + 0.022, h.middle[2] - 0.122])
        for side in (1, -1):
            letter, joints, n, long = "l" if side > 0 else "r", 4, 20, 0.27
            t = np.linspace(0, 1, n)
            line = at + np.stack([side * (0.008 + 0.035 * t), -long * t * 0.9, -0.05 * np.sin(t * 1.5)], -1)
            parent = "head"
            for j in range(joints):
                self.rig.add(f"band_{letter}_{j}", parent, line[int(j / joints * (n - 1))])
                parent = f"band_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, 5)
            grid = line[None] + (w[:, None] * (0.013 + 0.006 * t[None]))[..., None] * np.array([0.9, 0.1, 0.25 * side]) + (0.004 * np.sin(w[:, None] * 2 + t[None] * 6))[..., None] * np.array([0, 0, 1.0])
            part = sheet("band_end", "cloth", grid, np.stack(np.broadcast_arrays(w[:, None] * 0.015, t[None] * long), -1) * TILES)
            g = np.tile(t, 5)[part.grid_index] * joints - 0.5
            part.weights = np.zeros((len(part.pos), len(self.names)))
            low = np.clip(np.floor(g), 0, joints - 1).astype(int)
            f = np.clip(g - low, 0, 1)
            index = np.array([self.names.index(f"band_{letter}_{j}") for j in range(joints)])
            rows = np.arange(len(part.pos))
            np.add.at(part.weights, (rows, index[low]), 1 - f)
            np.add.at(part.weights, (rows, index[np.minimum(low + 1, joints - 1)]), f)
            out.append(part)
        knot = self.box("band_knot", "cloth", at + [0, 0, 0.002], np.array([1.0, 0, 0]), np.array([0, 1.0, 0]), np.array([0, 0, 1.0]), (0.017, 0.014, 0.011))
        out.append(knot.bound_to(self.rig, "head"))
        return out

    def sword(self):
        """Across his back, with the handle above the right shoulder."""
        low, high = np.array([0.155, self.waist + 0.02, -0.165]), np.array([-0.175, self.joint("neck_01")[1] + 0.03, -0.165])
        along = unit(high - low)
        long = np.linalg.norm(high - low)
        out = []
        t = np.linspace(0, 1, 30)
        bow = np.outer(np.sin(t * np.pi) * 0.012, np.cross(along, [0, 0, 1]))
        out.append(tube("sheath", "leather", low + np.outer(t * long, along) + bow, np.concatenate([[0.002, 0.012], np.full(28, 0.0155)]), 14, 3, 0.62, np.tile([0, 0, 1.0], (30, 1))))
        for at in (0.16, 0.62, 0.97):
            p = low + along * at * long + bow[int(at * 29)]
            out.append(tube("ring", "steel", np.stack([p - along * 0.011, p - along * 0.009, p + along * 0.009, p + along * 0.011]), [0.0158, 0.0178, 0.0178, 0.0158], 14, 3, 0.66, np.tile([0, 0, 1.0], (4, 1))))
        g = high + along * 0.006
        out.append(tube("guard", "dark_steel", np.stack([g - along * 0.004, g - along * 0.003, g + along * 0.003, g + along * 0.004]), [0.030, 0.0335, 0.0335, 0.030], 24, 3, 1.0, np.tile([0, 0, 1.0], (4, 1))))
        s = np.linspace(0, 1, 60)
        grip = g + np.outer(0.005 + s * 0.235, along)
        out.append(tube("grip", "wrap", grip, 0.0145 + 0.0016 * np.abs(np.sin(s * np.pi * 11)), 14, 6, 0.72, np.tile([0, 0, 1.0], (60, 1))))
        e = grip[-1]
        out.append(tube("pommel", "dark_steel", np.stack([e - along * 0.002, e, e + along * 0.010, e + along * 0.013]), [0.0165, 0.018, 0.017, 0.002], 14, 3, 0.75, np.tile([0, 0, 1.0], (4, 1))))
        return [p.bound_to(self.rig, "spine_03") for p in out]

    def throwing_star(self):
        """Lies in his right hand. The app shows it when he needs it."""
        hand, finger = self.joint("hand_r"), self.joint("middle_01_r")
        centre = hand + (finger - hand) * 1.15 + np.array([0.0, -0.01, 0.045])
        self.rig.add("star", "hand_r", centre)
        self.grow()
        size = 0.058
        angles = np.linspace(0, 2 * np.pi, 97)[:-1]
        quarter = np.abs(((angles + np.pi / 4) % (np.pi / 2)) - np.pi / 4)
        r_out = np.minimum(0.215 / (np.sin(quarter) + 0.229 * np.cos(quarter)), 0.96)
        levels = [(1.0, 0.0), (0.86, 0.0026), (0.45, 0.0032), (0.0, 0.0026), (0.0, -0.0026), (0.45, -0.0032), (0.86, -0.0026), (1.0, 0.0)]
        grid = np.stack([centre + np.stack([np.cos(angles) * (0.16 + (r_out - 0.16) * f) * size, np.sin(angles) * (0.16 + (r_out - 0.16) * f) * size, np.full(96, z)], -1) for f, z in levels], 1)
        uv = np.stack(np.broadcast_arrays(np.cos(np.linspace(0, 2 * np.pi, 97))[:, None] * 0.3, np.linspace(0, 0.6, len(levels))[None]), -1)
        return [sheet("star", "steel", grid, uv, closed=True).bound_to(self.rig, "star")]

    @property
    def waist(self):
        return self.joint("spine_01")[1] + 0.012
