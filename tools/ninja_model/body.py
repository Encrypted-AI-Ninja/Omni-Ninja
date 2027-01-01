"""What the ninja wears below the mask: a slim black suit, a charcoal jacket with crossed lapels, straps, guards, a red scarf and a sword."""
import numpy as np
from scipy.sparse import coo_matrix
from scipy.spatial import cKDTree
from kit import Part, blade, blur, fill, joined, normals_of, rays, sheet, smooth, triangles, tube, unit

UNDER, CLOTH, CLOTH_LIGHT, PANTS = "#15171c", "#2c3039", "#3a404b", "#22252d"
STRAP, GUARD, GUARD_LIGHT, STEEL = "#101216", "#39404c", "#66707e", "#98a2ac"
RED, RED_DARK = "#c2262b", "#9a1b22"


class Body:
    def __init__(self, human, rig, matrix, head):
        self.h, self.rig, self.matrix, self.head = human, rig, matrix, head
        self.names = rig.names
        self.quads = [f for f in human.groups["body"]]
        ids = np.array(sorted({c[0] for f in self.quads for c in f}))
        self.tree, self.near = cKDTree(human.verts[ids]), matrix[ids]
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
        m = coo_matrix((np.ones(len(e) * 2), (np.r_[e[:, 0], e[:, 1]], np.r_[e[:, 1], e[:, 0]])), (n, n)).tocsr()
        count = np.maximum(np.asarray(m.sum(1)).ravel(), 1)
        hand = np.isin(self.main, [x for x in self.names if x.startswith(("hand", "index", "middle", "ring", "pinky", "thumb", "foot", "ball"))])
        for i in range(14):
            mean = m @ v / count[:, None]
            v = np.where(hand[:, None] | (np.asarray(m.sum(1)) == 0), v, v * 0.4 + mean * 0.6)
        return v, normals_of(v, self.tris)

    # --- Cloth that lies on the body ---

    def skin_tight(self, name, keep, lift):
        v, n = self.suit_verts, self.suit_normals
        corners, tris = {}, []
        for t in triangles([f for f in self.quads if all(keep[c[0]] for c in f)]):
            tris.append([corners.setdefault(c[0], len(corners)) for c in t])
        ids = np.array(list(corners))
        return Part(name, "toon", v[ids] + n[ids] * np.broadcast_to(lift, len(v))[ids][:, None], tris, np.zeros((len(ids), 2)), self.matrix[ids])

    def suit(self):
        y = self.h.verts[:, 1]
        fingers = ("hand", "index", "middle", "ring", "pinky", "thumb")
        hand = np.isin(self.main, [x for x in self.names if x.startswith(fingers)])
        foot = np.isin(self.main, [x for x in self.names if x.startswith(("foot", "ball"))])
        reach = sum(self.w[x] for x in self.names if x.startswith(fingers)) > 0.02
        # What the jacket, the pants and the guards hide anyway is left out.
        calf = np.isin(self.main, ["calf_l", "calf_r"])
        neck = np.isin(self.main, ["neck_01", "head"]) & (y < 1.545)
        arm = np.isin(self.main, ["lowerarm_l", "lowerarm_r", "upperarm_l", "upperarm_r"])
        suit = self.skin_tight("suit", (arm | neck | calf) & ~foot | (reach & ~hand), 0.0035).look(UNDER, ink=0.0016)
        gloves = self.skin_tight("gloves", reach, 0.0016).look("#1d2027", ink=0.0008)
        hips = self.skin_tight("hips", np.isin(self.main, ["pelvis", "thigh_l", "thigh_r", "spine_01"]) & (y > 0.80) & (y < self.waist + 0.01), 0.0075).look(PANTS, ink=0.0016)
        near = np.minimum(*(np.linalg.norm(self.h.verts - self.joint(f"upperarm_{s}"), axis=1) for s in "lr")) < 0.105
        yoke = self.skin_tight("yoke", (np.isin(self.main, ["clavicle_l", "clavicle_r", "spine_03"]) & (y > 1.33) | np.isin(self.main, ["upperarm_l", "upperarm_r"]) & near) & (y < 1.50), 0.0025 + 0.0115 * smooth((y - 1.365) / 0.045)).look(CLOTH, ink=0.0016)
        yoke.has_hem = hips.has_hem = suit.has_hem = gloves.has_hem = False
        return [suit, gloves, hips, yoke]

    # --- Grids around the torso and the limbs ---

    def place(self, a, y, limit=0.19):
        """Places on the torso at these angles and heights, as where the rays start, where they go and how far."""
        tris = self.tris[np.isin(self.main[self.tris], ["pelvis", "spine_01", "spine_02", "spine_03", "neck_01", "clavicle_l", "clavicle_r", "upperarm_l", "upperarm_r", "thigh_l", "thigh_r"]).all(1)]
        d = np.stack([np.sin(a), np.zeros_like(a), np.cos(a)], -1)
        o = np.zeros_like(d)
        o[..., 1] = y
        o[..., 2] = 0.006
        r = rays(o.reshape(-1, 3), d.reshape(-1, 3), self.suit_verts, tris, far=True, limit=limit).reshape(a.shape)
        return o, d, fill(r, (False, False))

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

    def sleeve(self, name, a, b, t0, t1, front, lift, rows=14, around=26, sag=None):
        t = np.linspace(t0, t1, rows)
        angles = np.linspace(0, 2 * np.pi, around, endpoint=False)
        o, d, r, long = self.limb(a, b, t, angles, front)
        r = blur(r, (1.2, 0.8), (True, False))
        grid = o + d * (r + lift(angles[:, None], ((t - t0) / (t1 - t0))[None]))[..., None]
        if sag is not None:
            grid = grid + sag(angles[:, None], ((t - t0) / (t1 - t0))[None])
        return sheet(name, "toon", grid, np.zeros((around + 1, rows, 2)), closed=True).bound_by(self.tree, self.near)

    def panel(self, name, a0, a1, rows, lift, columns=14, soft=(1, 1)):
        """A piece of cloth on the torso. rows are (height, shift of its left edge, shift of its right edge)."""
        rows = np.array(rows, float)
        fine = np.linspace(0, len(rows) - 1, (len(rows) - 1) * 4 + 1)
        y, left, right = (np.interp(fine, np.arange(len(rows)), rows[:, k]) for k in range(3))
        u = np.linspace(0, 1, columns)[:, None]
        a = (a0 + left) * (1 - u) + (a1 + right) * u
        o, d, r = self.place(a, np.broadcast_to(y, a.shape))
        r = blur(r, soft, (False, False))
        return sheet(name, "toon", o + d * (r + lift)[..., None], np.zeros((*a.shape, 2)))

    # --- The jacket ---

    def jacket(self):
        out = []
        high, waist = self.joint("neck_01")[1] - 0.030, self.waist
        nu, nv = 56, 20
        angles = np.linspace(0, 2 * np.pi, nu, endpoint=False)
        t = np.linspace(0, 1, nv)
        a, v = np.meshgrid(angles, t, indexing="ij")
        y = high - (high - waist) * v
        o, d, r = self.place(a, y)
        r = blur(r, (2.0, 1.5), (True, False))
        # Straight from the chest to the belt, as if it had been cut with a ruler.
        front = np.cos(a) > 0
        lift = 0.012 + 0.004 * np.sin(np.pi * np.clip(v * 1.15, 0, 1)) - 0.004 * smooth((v - 0.5) / 0.5) + 0.0035 * smooth((v - 0.72) / 0.28) * np.abs(np.sin(a * 5 + v * 4))
        coat = sheet("coat", "toon", o + d * (r + lift)[..., None], np.zeros((nu + 1, nv, 2)), closed=True).look(CLOTH, ink=0.0020)
        out.append(coat.bound_by(self.tree, self.near))
        # The lapels cross on the chest, his left one on top.
        for s, up in ((-1, 0.0175), (1, 0.0225)):
            t = np.linspace(0, 1, 26)
            middle = s * (0.66 - 0.92 * t ** 0.9)
            yy = high + 0.004 - (high - waist - 0.03) * t ** 1.05
            w = np.linspace(-1, 1, 5)[:, None]
            la, ly = middle[None] + w * (0.17 - 0.03 * t[None]) * s, yy[None] + w * 0.016
            o, d, r = self.place(la, ly)
            r = blur(r, (1, 1.5), (False, False))
            part = sheet("lapel", "toon", o + d * (r + up)[..., None], np.zeros((5, 26, 2)), flip=s > 0).look(CLOTH_LIGHT if s > 0 else CLOTH, ink=0.0019)
            out.append(part.bound_by(self.tree, self.near))
        # Short sleeves that end in a point.
        for s, x in (("l", 1), ("r", -1)):
            outward = np.array([x * 1.0, 0.6, 0.0])
            sag = lambda a, t: np.multiply.outer(np.zeros(1), 0) if False else (np.cos(a) * 0.030 * t ** 2)[..., None] * unit(self.joint(f"lowerarm_{s}") - self.joint(f"upperarm_{s}"))
            part = self.sleeve("sleeve", f"upperarm_{s}", f"lowerarm_{s}", -0.06, 0.66, outward, lambda a, t: 0.011 + 0.019 * t ** 1.3 + 0.0035 * np.abs(np.sin(a * 2.5)) * t, 12, 26, sag)
            out.append(part.look(CLOTH, ink=0.0020))
            hem = self.sleeve("sleeve_hem", f"upperarm_{s}", f"lowerarm_{s}", 0.56, 0.67, outward, lambda a, t: 0.0285 + 0.0035 * t + 0.0035 * np.abs(np.sin(a * 2.5)) * (0.85 + 0.15 * t), 3, 26, lambda a, t: (np.cos(a) * 0.030 * (0.72 + 0.29 * t) ** 2)[..., None] * unit(self.joint(f"lowerarm_{s}") - self.joint(f"upperarm_{s}")))
            out.append(hem.look(CLOTH_LIGHT, ink=0.0016))
        # It hangs below the belt in two pointed panels.
        for middle, wide, drop, point in ((0.0, 0.66, 0.155, 0.055), (np.pi, 0.80, 0.175, 0.045)):
            gu, gv = np.meshgrid(np.linspace(0, 1, 15), np.linspace(0, 1, 9), indexing="ij")
            a = middle + (gu - 0.5) * 2 * wide * (1 - 0.16 * gv)
            hip = waist - 0.02
            o, d, r = self.place(a, np.full_like(a, hip))
            r = blur(r, (2, 1), (False, False))
            grid = o + d * (r + 0.016 + 0.026 * gv)[..., None]
            grid[..., 1] = hip - drop * gv - point * gv * (1 - np.abs(gu - 0.5) * 2)
            part = sheet("tail", "toon", grid, np.zeros((15, 9, 2))).look(CLOTH, ink=0.0020)
            g = gv.reshape(-1)[part.grid_index]
            side = np.clip(0.5 + part.pos[:, 0] / 0.16, 0, 1)
            down = 0.62 * smooth(g * 1.2)
            part.weights = np.zeros((len(part.pos), len(self.names)))
            part.weights[:, self.names.index("pelvis")] = 1 - down
            part.weights[:, self.names.index("thigh_l")] = down * side
            part.weights[:, self.names.index("thigh_r")] = down * (1 - side)
            out.append(part)
        return out

    def straps(self):
        """Two straps from the belt over the shoulders, with a buckle each, and a thin line of stitches."""
        out = []
        top, low = self.joint("neck_01")[1] - 0.045, self.waist + 0.01
        for s in (1, -1):
            for start, end, face in ((0.66, 0.60, 0), (np.pi - 0.60, np.pi - 0.50, 1)):
                t = np.linspace(0, 1, 16)
                w = np.linspace(-1, 1, 3)[:, None]
                a = s * (start + (end - start) * t[None] + w * 0.085 * (1 if not face else -1))
                y = np.broadcast_to(top - (top - low) * t[None], a.shape)
                o, d, r = self.place(a, y)
                r = blur(r, (1, 1.5), (False, False))
                part = sheet("strap", "toon", o + d * (r + 0.0265)[..., None], np.zeros((3, 16, 2)), flip=(s < 0) != bool(face)).look(STRAP, ink=0.0014)
                out.append(part.bound_by(self.tree, self.near))
                if not face:
                    k = 5
                    c, n = (o + d * (r + 0.0285)[..., None])[1, k], d[1, k]
                    aside = unit(np.cross([0, 1, 0], n))
                    out.append(self.box("buckle", c, aside, np.array([0, 1.0, 0]), n, (0.0165, 0.0125, 0.0035)).look(STEEL, 1.0, 0.0012).bound_by(self.tree, self.near))
                    out.append(self.box("buckle_hole", c + n * 0.0012, aside, np.array([0, 1.0, 0]), n, (0.0095, 0.0060, 0.0036)).look(STRAP, 0, 0).bound_by(self.tree, self.near))
        return out

    def belt(self):
        out = []
        angles = np.linspace(0, 2 * np.pi, 64, endpoint=False)
        for top, low, lift, color in ((0.030, -0.030, 0.0270, STRAP), (0.007, -0.007, 0.0300, RED)):
            v = np.array([0, 0.12, 0.88, 1])
            a, yy = np.meshgrid(angles, self.waist + top + (low - top) * v, indexing="ij")
            o, d, r = self.place(a, yy)
            r = blur(r, (3, 3), (True, False))
            grid = o + d * (r + lift - 0.004 * np.array([1, 0, 0, 1]))[..., None]
            out.append(sheet("belt", "toon", grid, np.zeros((65, 4, 2)), closed=True).look(color, ink=0.0014).bound_by(self.tree, self.near))

        def spot(a, y, lift):
            o, d, r = self.place(np.array([[a]]), np.array([[y]]))
            return (o + d * (r + lift)[..., None])[0, 0], d[0, 0]

        c, n = spot(0.0, self.waist, 0.030)
        out.append(self.box("clasp", c, np.array([1.0, 0, 0]), np.array([0, 1.0, 0]), n, (0.024, 0.021, 0.005)).look(STEEL, 1.0, 0.0013).bound_by(self.tree, self.near))
        for at in (-1.05, -1.50):
            c, n = spot(at, self.waist - 0.020, 0.044)
            aside = unit(np.cross([0, 1, 0], n))
            out.append(self.box("pouch", c, aside, np.array([0, 1.0, 0]), n, (0.031, 0.033, 0.015)).look("#1b1e25", ink=0.0016).bound_like(self.rig, {"pelvis": 1.0}))
            out.append(self.box("flap", c + n * 0.002 + [0, 0.014, 0], aside, np.array([0, 1.0, 0]), n, (0.033, 0.018, 0.0165)).look(CLOTH_LIGHT, ink=0.0013).bound_like(self.rig, {"pelvis": 1.0}))
        return out

    @staticmethod
    def box(name, centre, x, y, z, half, sharp=0.16):
        """A box with its corners cut: a ball that was pressed into a box."""
        n = 8
        a = np.linspace(0, 2 * np.pi, 16, endpoint=False) + np.pi / 16
        b = np.linspace(-np.pi / 2, np.pi / 2, n)
        pw = lambda v: np.sign(v) * np.abs(v) ** sharp
        gx, gy = pw(np.cos(a))[:, None] * pw(np.cos(b))[None], pw(np.sin(a))[:, None] * pw(np.cos(b))[None]
        gz = np.broadcast_to(pw(np.sin(b))[None], gx.shape)
        grid = centre + gx[..., None] * x * half[0] + gy[..., None] * y * half[1] + gz[..., None] * z * half[2]
        return sheet(name, "toon", grid, np.zeros((17, n, 2)), closed=True, flip=np.dot(np.cross(x, y), z) < 0)

    # --- Legs and arms ---

    def legs(self):
        out = []
        for s, x in (("l", 1), ("r", -1)):
            front = np.array([0, 0, 1.0])
            # Wide at the thigh, tucked in below the knee.
            fold = lambda a, t: 0.0045 * np.abs(np.sin(a * 2.5 + 0.7)) * smooth((t - 0.35) / 0.5)
            thigh = self.sleeve("pants", f"thigh_{s}", f"calf_{s}", -0.02, 1.0, front, lambda a, t: 0.009 + 0.018 * smooth(t / 0.9) + fold(a, t), 14, 26)
            out.append(thigh.look(PANTS, ink=0.0020))
            knee = self.sleeve("pants_low", f"calf_{s}", f"foot_{s}", -0.03, 0.34, front, lambda a, t: 0.027 * (1 - smooth(t) * 0.55) + 0.0045 * np.abs(np.sin(a * 2.5 + 0.7)) * (1 - t) + 0.010 * np.exp(-(((t - 0.62) / 0.25) ** 2)), 9, 26)
            out.append(knee.look(PANTS, ink=0.0020))
            # Wraps around the shin, each turn a little above the next.
            for k in range(5):
                t0 = 0.30 + k * 0.118
                part = self.sleeve("wrap", f"calf_{s}", f"foot_{s}", t0, t0 + 0.135, front, lambda a, t: 0.0115 - 0.0045 * t, 3, 22, lambda a, t: (np.sin(a + 0.6) * 0.0065)[..., None] * np.array([0, 1.0, 0]))
                out.append(part.look("#1b1e24" if k % 2 else "#23272f", ink=0.0013))
            # A line across the thigh, as if the cloth were armed.
            out.append(self.line(f"thigh_{s}", f"calf_{s}", ((0.30, 0.55), (0.50, 0.15), (0.50, -0.75)), x, 0.032))
            out.append(self.line(f"thigh_{s}", f"calf_{s}", ((0.72, 1.10), (0.84, 0.60), (0.84, -0.10)), x, 0.036))
        return out

    def line(self, a, b, spots, x, lift, color="#4a5361"):
        """A narrow angular line on a limb. spots are (how far along, angle)."""
        spots = np.array(spots, float)
        fine = np.linspace(0, len(spots) - 1, (len(spots) - 1) * 5 + 1)
        t, an = (np.interp(fine, np.arange(len(spots)), spots[:, k]) for k in (0, 1))
        line = []
        for ti, ai in zip(t, an):
            o, d, r, _ = self.limb(a, b, np.array([ti]), np.array([ai * x]), np.array([0, 0, 1.0]))
            line.append((o + d * (r + lift)[..., None])[0, 0])
        return tube("line", "toon", np.array(line), 0.0016, 4).look(color, ink=0).bound_by(self.tree, self.near)

    def arms(self):
        """A slim guard on each forearm, with a plate that runs to a point."""
        out = []
        for s, x in (("l", 1), ("r", -1)):
            outward = np.array([x * 1.0, 0.35, 0.25])
            out.append(self.sleeve("bracer", f"lowerarm_{s}", f"hand_{s}", 0.20, 0.97, outward, lambda a, t: 0.0075 + 0.0025 * smooth(np.minimum(t, 1 - t) / 0.06), 12, 22).look("#22262e", ink=0.0016))
            gu, gv = np.meshgrid(np.array([0, 0.05, 0.3, 0.5, 0.7, 0.95, 1]), np.linspace(0, 1, 13), indexing="ij")
            wide = 1.25 * np.interp(gv, [0, 0.16, 0.75, 1], [0.15, 0.95, 1.0, 0.72])
            t = 0.10 + 0.84 * gv
            o, d, r = [], [], []
            for j in range(13):
                oo, dd, rr, _ = self.limb(f"lowerarm_{s}", f"hand_{s}", np.array([t[0, j]]), (gu[:, j] - 0.5) * 2 * wide[:, j] * x, outward)
                o.append(oo[:, 0]); d.append(dd[:, 0]); r.append(rr[:, 0])
            o, d, r = np.stack(o, 1), np.stack(d, 1), blur(np.stack(r, 1), (1, 1), (False, False))
            high = 0.0125 + 0.0045 * smooth(np.minimum(gu, 1 - gu) / 0.05) + 0.0045 * (1 - np.abs(gu - 0.5) * 2)
            plate = sheet("plate", "toon", o + d * (r + high)[..., None], np.zeros((7, 13, 2)), flip=x < 0).look(GUARD, 0.8, 0.0017)
            g = np.repeat(gu[:, 0], 13)[plate.grid_index]
            plate.spots((g < 0.02) | (g > 0.98), GUARD_LIGHT)
            out.append(plate.bound_to(self.rig, f"lowerarm_{s}"))
            for at in (0.34, 0.62):
                oo, dd, rr, _ = self.limb(f"lowerarm_{s}", f"hand_{s}", np.array([at]), np.linspace(-1.1, 1.1, 9) * x, outward)
                out.append(tube("seam", "toon", (oo + dd * (rr + 0.0195)[..., None])[:, 0], 0.0011, 4).look("#14161b", ink=0).bound_to(self.rig, f"lowerarm_{s}"))
            # A cap on the shoulder, flat and pointed.
            p, q = self.joint(f"upperarm_{s}"), self.joint(f"lowerarm_{s}")
            along = unit(q - p)
            gu, gv = np.meshgrid(np.linspace(-1, 1, 9), np.linspace(0, 1, 7), indexing="ij")
            turn = gu * 0.85 * np.interp(gv, [0, 0.5, 1], [0.85, 1.0, 0.25])
            tt = 0.02 + 0.52 * gv
            o, d, r = [], [], []
            for j in range(7):
                oo, dd, rr, _ = self.limb(f"upperarm_{s}", f"lowerarm_{s}", np.array([tt[0, j]]), turn[:, j] * x, np.array([x * 1.0, 0.75, 0.0]))
                o.append(oo[:, 0]); d.append(dd[:, 0]); r.append(rr[:, 0])
            o, d, r = np.stack(o, 1), np.stack(d, 1), blur(np.stack(r, 1), (1, 1), (False, False))
            cap = sheet("cap", "toon", o + d * (r + 0.030 + 0.004 * (1 - np.abs(gu)) + 0.004 * gv)[..., None], np.zeros((9, 7, 2)), flip=x < 0).look(GUARD, 0.8, 0.0017)
            out.append(cap.bound_like(self.rig, {f"upperarm_{s}": 0.85, f"clavicle_{s}": 0.15}))
        return out

    def boots(self):
        """Soft boots with a flat sole, as a ninja wears them."""
        out = []
        # From the heel to the toes: how far along, half as wide, how high.
        line = np.array([(0, 0.001, 0.024), (0.012, 0.018, 0.046), (0.04, 0.030, 0.066), (0.14, 0.038, 0.100), (0.30, 0.040, 0.108), (0.46, 0.041, 0.086), (0.64, 0.047, 0.062), (0.82, 0.048, 0.047), (0.93, 0.040, 0.036), (0.985, 0.024, 0.026), (1.0, 0.010, 0.018)])
        t = np.concatenate([[0, 0.02, 0.05], np.linspace(0.10, 0.90, 11), [0.94, 0.97, 0.99, 1.0]])
        wide, high = np.interp(t, line[:, 0], line[:, 1]), np.interp(t, line[:, 0], line[:, 2])
        # A section: flat below, round on top. Starts in the middle of the sole.
        turn = np.linspace(0, 2 * np.pi, 20, endpoint=False)
        across = np.sign(np.sin(turn)) * np.abs(np.sin(turn)) ** 0.75
        down = np.cos(turn)
        up = np.where(down > 0, 0.10 * (1 - np.abs(down) ** 0.5), 0.10 + 0.90 * np.abs(down) ** 0.9)
        for s, x in (("l", 1), ("r", -1)):
            ankle, ball = self.joint(f"foot_{s}"), self.joint(f"ball_{s}")
            ahead = unit((ball - ankle) * [1, 0, 1])
            aside = np.cross([0, 1, 0], ahead)
            heel = ankle * [1, 0, 1] - ahead * 0.066
            grid = heel + (t * 0.272)[None, :, None] * ahead + (across[:, None] * wide[None])[..., None] * aside + (up[:, None] * high[None])[..., None] * np.array([0, 1.0, 0])
            part = sheet("boots", "toon", grid, np.zeros((21, len(t), 2)), closed=True, flip=True).look("#1b1e25", ink=0.0018)
            part.spots(part.pos[:, 1] < 0.013, "#4a5361")
            toes = smooth(((part.pos - heel) @ ahead - 0.175) / 0.05)
            part.weights = np.zeros((len(part.pos), len(self.names)))
            part.weights[:, self.names.index(f"foot_{s}")] = 1 - toes
            part.weights[:, self.names.index(f"ball_{s}")] = toes
            out.append(part)
            shaft = self.sleeve("shaft", f"calf_{s}", f"foot_{s}", 0.82, 1.02, np.array([0, 0, 1.0]), lambda a, t: 0.0125 + 0.003 * smooth(t), 5, 20)
            out.append(shaft.look("#1b1e25", ink=0.0016))
        return out

    # --- Red ---

    def scarf(self):
        """A flat cloth, laid twice around the neck in sharp folds, and two long tails that fly behind him."""
        out = []
        base, nu = 1.500, 60
        u = np.linspace(0, 2 * np.pi, nu, endpoint=False)
        zig = lambda x: np.abs(((x / np.pi) % 2) - 1) * 2 - 1  # Folds with an edge, not waves.
        front = (0.5 + 0.5 * np.cos(u))[:, None]
        # From the neck outwards. Each lies over the one before: how far out and how high it is at its upper edge, at its fold and at
        # its hem, how far it hangs down in front, and how it leans.
        bands = (
            (((0.066, -0.040), (0.070, 0.034), (0.078, 0.038), (0.090, -0.030)), 0.006, 0.004, RED_DARK, 0.85),
            (((0.082, 0.000), (0.094, 0.038), (0.106, 0.030), (0.121, -0.026)), 0.022, 0.012, RED, 0.60),
            (((0.100, -0.008), (0.120, 0.010), (0.136, -0.010), (0.149, -0.058)), 0.034, -0.016, RED, 0.35),
            (((0.122, -0.030), (0.142, -0.030), (0.156, -0.056), (0.160, -0.094)), 0.052, 0.014, RED, 0.15),
        )
        for k, (line, hang, lean, color, by_neck) in enumerate(bands):
            line = np.array(line)
            n = len(line)
            fine = np.linspace(0, n - 1, (n - 1) * 3 + 1)
            r0, y0 = np.interp(fine, np.arange(n), line[:, 0]), np.interp(fine, np.arange(n), line[:, 1])
            v = (fine / (n - 1))[None]
            fold = (0.0042 * zig(u[:, None] * 2.5 + v * (4.0 - k) + k * 1.9) + 0.0030 * zig(u[:, None] * 4.0 - v * 5.0 + k)) * smooth(v * 2.5)
            r = r0[None] + fold - 0.010 * (1 - front) * v
            y = base + y0[None] - hang * front ** 2 * smooth(v * 1.4) + lean * np.sin(u)[:, None] * (0.4 + 0.6 * v) + 0.010 * (1 - front) * (1 - v)
            x = np.sin(u)[:, None] * r * (1.05 + 0.05 * k * v)
            z = 0.012 + np.cos(u)[:, None] * r * 0.96 + 0.020 * front * v
            part = sheet("scarf", "toon", np.stack([x, y, z], -1), np.zeros((nu + 1, v.shape[1], 2)), closed=True, flip=True).look(color, ink=0.0022)
            mix = {"neck_01": by_neck, "spine_03": 1 - by_neck}
            out.append(part.bound_like(self.rig, mix))
            # Creases, as an artist draws them: a dark wedge that runs out into a line.
            place = np.stack([x, y, z], -1)
            for at, slope, v0, v1, wide in ((-0.62, 0.50, 0.30, 0.92, 0.085), (0.46, -0.42, 0.34, 0.86, 0.075), (-1.35, 0.35, 0.28, 0.95, 0.09), (1.30, -0.40, 0.30, 0.95, 0.09), (-0.10, -0.55, 0.52, 0.98, 0.055), (2.3, 0.3, 0.3, 0.9, 0.1), (-2.3, -0.3, 0.3, 0.9, 0.1)) if k else ():
                q = np.linspace(0, 1, 9)
                uu = at + 0.33 * k + slope * q ** 1.4
                half = wide * np.sin(np.pi * np.minimum(q * 1.5 + 0.02, 1) * 0.5) * (1 - q ** 1.5)
                vv = v0 + (v1 - v0) * q
                out.append(self.crease(place, u, v[0], uu - half * 0.15, uu + half, vv, 0.0011).look(RED_DARK, ink=0).bound_like(self.rig, mix))
                out.append(self.crease(place, u, v[0], uu - half * 0.15 - 0.010 * np.sin(np.pi * np.clip(q, 0.02, 0.98)), uu - half * 0.15 + 0.010 * np.sin(np.pi * np.clip(q, 0.02, 0.98)), vv, 0.0015).look("#4a0c11", ink=0).bound_like(self.rig, mix))
        for side, long, sway in ((1, 0.86, 0.05), (-1, 0.70, -0.03)):
            letter, n, joints = "l" if side > 0 else "r", 30, 7
            t = np.linspace(0, 1, n)
            start = np.array([side * 0.040, base - 0.010, -0.118])
            line = start + np.stack([side * 0.05 * t + sway * np.sin(t * 2.5) * 0.3, -long * t, -0.045 * np.sin(np.minimum(t * 1.6, 1) * np.pi / 2)], -1)
            parent = "spine_03"
            for j in range(joints):
                self.rig.add(f"scarf_{letter}_{j}", parent, line[int(j / joints * (n - 1))])
                parent = f"scarf_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, 7)
            half = 0.034 + 0.030 * smooth(t * 1.7)
            crease = 0.010 * zig(w[:, None] * 3.4 + t[None] * 3.0) * smooth(t * 3)[None] * (1 - 0.5 * t[None])
            grid = line[None] + (w[:, None] * half[None])[..., None] * np.array([1.0, 0, 0.12 * side]) + crease[..., None] * np.array([0, 0, 1.0])
            # It ends in two points.
            notch = np.array([0.055, 0.020, -0.012, -0.045, -0.010, 0.010, 0.032])
            grid[..., 1] -= notch[:, None] * smooth((t - 0.82) / 0.18)[None]
            part = sheet("tail", "toon", grid, np.zeros((7, n, 2))).look(RED, ink=0.0021)
            g = np.tile(t, 7)[part.grid_index] * joints - 0.5
            part.weights = np.zeros((len(part.pos), len(self.names)))
            low = np.clip(np.floor(g), 0, joints - 1).astype(int)
            f = np.clip(g - low, 0, 1)
            index = np.array([self.names.index(f"scarf_{letter}_{j}") for j in range(joints)])
            rows = np.arange(len(part.pos))
            np.add.at(part.weights, (rows, index[low]), 1 - f)
            np.add.at(part.weights, (rows, index[np.minimum(low + 1, joints - 1)]), f)
            out.append(part)
        return out

    @staticmethod
    def crease(place, u, v, left, right, down, lift):
        """A flat shape that lies on a cloth, between two lines on it."""
        around = np.append(u, 2 * np.pi)
        closed = np.concatenate([place, place[:1]])
        normals = np.cross(np.gradient(closed, axis=1), np.gradient(closed, axis=0))
        normals = unit(normals)
        centre = np.array([0, 0, 0.012])
        normals = normals * np.sign((normals * (closed - centre) * [1, 0, 1]).sum(-1, keepdims=True))

        def at(a, b):
            i = np.interp(a % (2 * np.pi), around, np.arange(len(around)))
            j = np.interp(b, v, np.arange(len(v)))
            i0, j0 = np.minimum(i.astype(int), len(around) - 2), np.minimum(j.astype(int), len(v) - 2)
            f, g = (i - i0)[:, None], (j - j0)[:, None]
            mix = lambda m: (m[i0, j0] * (1 - f) + m[i0 + 1, j0] * f) * (1 - g) + (m[i0, j0 + 1] * (1 - f) + m[i0 + 1, j0 + 1] * f) * g
            return mix(closed) + unit(mix(normals)) * lift

        mid = (left + right) / 2
        return sheet("crease", "toon", np.stack([at(left, down), at(mid, down), at(right, down)]), np.zeros((3, len(down), 2)))

    def grow(self):
        """New bones need their place in the tables."""
        more = len(self.rig.names) - self.near.shape[1]
        self.near = np.concatenate([self.near, np.zeros((len(self.near), more))], 1)
        self.matrix = np.concatenate([self.matrix, np.zeros((len(self.matrix), more))], 1)

    def band_ends(self):
        """The ends of the headband fly behind his head."""
        out = []
        at = np.array([0, 1.684, -0.072])
        for side in (1, -1):
            letter, joints, n, long = "l" if side > 0 else "r", 4, 14, 0.30
            t = np.linspace(0, 1, n)
            line = at + np.stack([side * (0.008 + 0.035 * t), -long * t * 0.9, -0.05 * np.sin(t * 1.5)], -1)
            parent = "head"
            for j in range(joints):
                self.rig.add(f"band_{letter}_{j}", parent, line[int(j / joints * (n - 1))])
                parent = f"band_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, 3)
            grid = line[None] + (w[:, None] * (0.011 + 0.006 * t[None]))[..., None] * np.array([0.9, 0.1, 0.25 * side]) + (0.003 * np.abs(w)[:, None] * np.ones(n))[..., None] * np.array([0, 0, 1.0])
            grid[..., 1] -= np.array([0.02, 0, -0.012])[:, None] * smooth((t - 0.8) / 0.2)[None]
            part = sheet("band_end", "toon", grid, np.zeros((3, n, 2))).look("#1d2027", ink=0.0013)
            g = np.tile(t, 3)[part.grid_index] * joints - 0.5
            part.weights = np.zeros((len(part.pos), len(self.names)))
            low = np.clip(np.floor(g), 0, joints - 1).astype(int)
            f = np.clip(g - low, 0, 1)
            index = np.array([self.names.index(f"band_{letter}_{j}") for j in range(joints)])
            rows = np.arange(len(part.pos))
            np.add.at(part.weights, (rows, index[low]), 1 - f)
            np.add.at(part.weights, (rows, index[np.minimum(low + 1, joints - 1)]), f)
            out.append(part)
        return out

    # --- Steel ---

    def sword(self):
        """Across his back, with the handle above the right shoulder."""
        low, high = np.array([0.150, self.waist + 0.02, -0.150]), np.array([-0.165, 1.545, -0.150])
        along = unit(high - low)
        long = np.linalg.norm(high - low)
        up = lambda n: np.tile([0, 0, 1.0], (n, 1))
        out = [tube("sheath", "toon", low + np.outer(np.linspace(0, 1, 8) * long, along), np.concatenate([[0.004, 0.014], np.full(6, 0.0160)]), 8, flat=0.62, side_hint=up(8)).look("#16181d", 0.5, 0.0018)]
        for at in (0.16, 0.97):
            p = low + along * at * long
            out.append(tube("ring", "toon", np.stack([p - along * 0.011, p - along * 0.009, p + along * 0.009, p + along * 0.011]), [0.0164, 0.0186, 0.0186, 0.0164], 8, flat=0.66, side_hint=up(4)).look(STEEL, 1.0, 0.0012))
        g = high + along * 0.006
        out.append(tube("guard", "toon", np.stack([g - along * 0.005, g - along * 0.004, g + along * 0.004, g + along * 0.005]), [0.026, 0.0315, 0.0315, 0.026], 12, side_hint=up(4)).look(GUARD_LIGHT, 1.0, 0.0016))
        grip = g + np.outer(0.005 + np.linspace(0, 1, 9) * 0.245, along)
        out.append(tube("grip", "toon", grip, 0.0165, 10, flat=0.78, side_hint=up(9)).look("#14161b", 0, 0.0017))
        # The diamonds between the wraps of the handle, on both sides.
        aside = unit(np.cross(along, [0, 0, 1.0]))
        for face in (1, -1):
            for k in range(7):
                c = g + along * (0.026 + k * 0.0325) + np.array([0, 0, face * 0.0137])
                corners = np.stack([c + along * 0.0135, c + aside * 0.0098 + [0, 0, -face * 0.0025], c - along * 0.0135, c - aside * 0.0098 + [0, 0, -face * 0.0025]])
                out.append(Part("diamond", "toon", corners, [[0, 1, 2], [0, 2, 3]] if face < 0 else [[0, 2, 1], [0, 3, 2]], np.zeros((4, 2))).look("#8b94a0", 0, 0))
        e = grip[-1]
        out.append(tube("pommel", "toon", np.stack([e - along * 0.012, e - along * 0.010, e + along * 0.018, e + along * 0.021]), [0.0175, 0.0205, 0.0195, 0.010], 8, flat=0.80, side_hint=up(4)).look(STEEL, 1.0, 0.0016))
        for p in out:
            # Pipes end open: a lid for the pommel.
            p.bound_to(self.rig, "spine_03")
        lid = np.stack([e + along * 0.021] * 1 + [e + along * 0.021 + 0.010 * (np.cos(w) * aside + 0.80 * np.sin(w) * np.array([0, 0, 1.0])) for w in np.linspace(0, 2 * np.pi, 9)[:-1]])
        out.append(Part("lid", "toon", lid, [[0, 1 + i, 1 + (i + 1) % 8] for i in range(8)], np.zeros((9, 2)), normals=np.tile(along, (9, 1))).look(STEEL, 1.0, 0).bound_to(self.rig, "spine_03"))
        return out

    def throwing_star(self):
        """Lies in his right hand. The app shows it when he needs it."""
        hand, finger = self.joint("hand_r"), self.joint("middle_01_r")
        centre = hand + (finger - hand) * 1.15 + np.array([0.0, -0.01, 0.045])
        self.rig.add("star", "hand_r", centre)
        self.grow()
        size, n = 0.064, 49
        angles = np.linspace(0, 2 * np.pi, n)[:-1]
        quarter = np.abs(((angles + np.pi / 4) % (np.pi / 2)) - np.pi / 4)
        reach = np.minimum(0.215 / (np.sin(quarter) + 0.229 * np.cos(quarter)), 0.96)
        levels = [(1.0, 0.0), (0.45, 0.0042), (0.0, 0.0030), (0.0, -0.0030), (0.45, -0.0042), (1.0, 0.0)]
        grid = np.stack([centre + np.stack([np.cos(angles) * (0.16 + (reach - 0.16) * f) * size, np.sin(angles) * (0.16 + (reach - 0.16) * f) * size, np.full(n - 1, z)], -1) for f, z in levels], 1)
        return [sheet("star", "toon", grid, np.zeros((n, 6, 2)), closed=True).look(STEEL, 1.0, 0.0016).bound_to(self.rig, "star")]

    @property
    def waist(self):
        return self.joint("spine_01")[1] + 0.006
