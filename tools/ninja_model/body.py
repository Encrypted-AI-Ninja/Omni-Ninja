"""What is modelled of the ninja, because it moves too much for a drawing: his hands, his heels, the ends of the scarf and of the headband, the
sword and the throwing star. Everything else is drawn: see shell.py."""
import numpy as np
from scipy.sparse import coo_matrix
from scipy.spatial import cKDTree
from kit import Part, blur, fill, normals_of, paint, rays, sheet, smooth, triangles, tube, unit

GUARD, GUARD_LIGHT, STEEL = "#3a3b40", "#66686e", "#8b8d92"
RED, RED_DARK = "#a23438", "#6b2024"
SKIN = "#c9987d"


class Body:
    def __init__(self, human, rig, matrix):
        self.h, self.rig, self.matrix = human, rig, matrix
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

    def hands(self):
        """Gloves without fingers, and a plate on the back of each hand."""
        fingers = ("hand", "index", "middle", "ring", "pinky", "thumb")
        reach = sum(self.w[x] for x in self.names if x.startswith(fingers)) > 0.02
        gloves = self.skin_tight("gloves", reach, 0.0016).look("#232327", ink=0.0009)
        # Without fingers: the skin begins behind the first joint.
        bare = sum(gloves.weights[:, self.names.index(x)] for x in self.names if x.startswith(("index", "middle", "ring", "pinky", "thumb")) and not x.split("_")[1] == "01") > 0.5
        gloves.spots(bare, SKIN)
        gloves.pos[bare] -= gloves.normals[bare] * 0.0016
        gloves.has_hem = False
        out = [gloves]
        for s, x in (("l", 1), ("r", -1)):
            hand, finger = self.joint(f"hand_{s}"), self.joint(f"middle_01_{s}")
            along = unit(finger - hand)
            away = unit(np.array([x * 1.0, 0.45, 0.1]) - along * (np.array([x * 1.0, 0.45, 0.1]) @ along))
            plate = self.box("hand_plate", hand + (finger - hand) * 0.52 + away * 0.021, along, np.cross(away, along), away, (0.033, 0.024, 0.0045), 0.3)
            out.append(plate.look(GUARD, 0.8, 0.0014).bound_to(self.rig, f"hand_{s}"))
        return out

    # --- Grids around the torso and the limbs ---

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

    # --- The jacket ---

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
            part = sheet("boots", "toon", grid, np.zeros((21, len(t), 2)), closed=True, flip=True).look("#26272b", 0.31, 0.0018)
            part.spots(part.pos[:, 1] < 0.013, "#3a3b40")
            toes = smooth(((part.pos - heel) @ ahead - 0.175) / 0.05)
            part.weights = np.zeros((len(part.pos), len(self.names)))
            part.weights[:, self.names.index(f"foot_{s}")] = 1 - toes
            part.weights[:, self.names.index(f"ball_{s}")] = toes
            out.append(part)
            shaft = self.sleeve("shaft", f"calf_{s}", f"foot_{s}", 0.82, 1.02, np.array([0, 0, 1.0]), lambda a, t: 0.0125 + 0.003 * smooth(t), 5, 20)
            out.append(shaft.look("#26272b", 0.31, 0.0016))
        return out

    # --- Red ---

    def tails(self):
        """The two ends of the scarf. They fly behind him like a short, torn cape."""
        out = []
        zig = lambda x: np.abs(((x / np.pi) % 2) - 1) * 2 - 1  # Folds with an edge, not waves.
        torn = np.random.default_rng(5)
        for side, long, sway, broad in ((1, 1.02, 0.05, 0.088), (-1, 0.80, -0.03, 0.062)):
            letter, n, joints, across = "l" if side > 0 else "r", 34, 7, 15
            t = np.linspace(0, 1, n)
            start = np.array([side * 0.040, 1.465, -0.102])
            line = start + np.stack([side * 0.085 * t + sway * np.sin(t * 2.5) * 0.3, -long * t, -0.045 * smooth(t * 10) - 0.035 * np.sin(np.minimum(t * 1.6, 1) * np.pi / 2)], -1)
            parent = "spine_03"
            for j in range(joints):
                self.rig.add(f"scarf_{letter}_{j}", parent, line[int(j / joints * (n - 1))])
                parent = f"scarf_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, across)
            # Gathered at the neck, and broad like a short cape further down.
            half = 0.018 + (broad - 0.018) * smooth(t * 1.9)
            # Both sides are worn and torn.
            worn = np.ones((across, n))
            worn[0] -= torn.uniform(0, 0.16, n) * smooth(t * 4)
            worn[-1] -= torn.uniform(0, 0.16, n) * smooth(t * 4)
            crease = 0.013 * zig(w[:, None] * 5.0 + t[None] * 2.2) * smooth(t * 3)[None] * (1 - 0.35 * t[None])
            grid = line[None] + (w[:, None] * worn * half[None])[..., None] * np.array([1.0, 0, 0.12 * side]) + crease[..., None] * np.array([0, 0, 1.0])
            threads = torn.uniform(-0.055, 0.075, across)
            threads[1::2] -= 0.05
            grid[..., 1] -= (threads[:, None] + 0.10 * w[:, None] * side) * smooth((t - 0.80) / 0.20)[None]
            part = sheet("tail", "toon", grid, np.zeros((across, n, 2))).look(RED, ink=0.0020)
            # Light and dark run along the folds, and the ends are dirty.
            ridge, down = np.repeat(np.arange(across), n)[part.grid_index], np.tile(t, across)[part.grid_index]
            light = 0.55 + 0.45 * np.cos(ridge * np.pi / 2 + down * 3.0)
            part.color[:, :3] = paint(RED_DARK) + (paint(RED) - paint(RED_DARK)) * (light * (1 - 0.45 * smooth((down - 0.55) / 0.45)))[:, None]
            g = np.tile(t, across)[part.grid_index] * joints - 0.5
            part.weights = np.zeros((len(part.pos), len(self.names)))
            low = np.clip(np.floor(g), 0, joints - 1).astype(int)
            f = np.clip(g - low, 0, 1)
            index = np.array([self.names.index(f"scarf_{letter}_{j}") for j in range(joints)])
            rows = np.arange(len(part.pos))
            np.add.at(part.weights, (rows, index[low]), 1 - f)
            np.add.at(part.weights, (rows, index[np.minimum(low + 1, joints - 1)]), f)
            out.append(part)
        return out

    def grow(self):
        """New bones need their place in the tables."""
        more = len(self.rig.names) - self.near.shape[1]
        self.near = np.concatenate([self.near, np.zeros((len(self.near), more))], 1)
        self.matrix = np.concatenate([self.matrix, np.zeros((len(self.matrix), more))], 1)

    def band_ends(self):
        """The ends of the headband fly behind his head."""
        out = []
        for side, drop, wave in ((1, 0.10, 0.0), (-1, 0.26, 1.0)):
            letter, joints, n, long = "l" if side > 0 else "r", 4, 22, 0.36
            t = np.linspace(0, 1, n)
            # From the knot behind his head, and then to his left.
            line = np.array([0.004, 1.683, -0.092]) + np.stack([long * t, -drop * t + 0.018 * np.sin(t * 6.0 + wave) * smooth(t * 3), -0.035 * smooth(t * 5) - 0.02 * np.sin(t * 5 + wave)], -1)
            parent = "head"
            for j in range(joints):
                self.rig.add(f"band_{letter}_{j}", parent, line[int(j / joints * (n - 1))])
                parent = f"band_{letter}_{j}"
            self.grow()
            w = np.linspace(-1, 1, 3)
            grid = line[None] + (w[:, None] * (0.008 + 0.009 * smooth(t * 2))[None])[..., None] * np.array([0.10, 1.0, 0.25 * side])
            # The ends are torn.
            grid[..., 0] -= np.array([0.035, 0.0, 0.012])[:, None] * smooth((t - 0.8) / 0.2)[None]
            part = sheet("band_end", "toon", grid, np.zeros((3, n, 2))).look("#39383d", ink=0.0013)
            down = np.tile(t, 3)[part.grid_index]
            part.color[:, :3] = paint("#39383d") + (paint("#4c2a30") - paint("#39383d")) * smooth((down - 0.35) / 0.4)[:, None]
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
        low, high = np.array([0.315, 0.600, -0.150]), np.array([-0.125, 1.520, -0.135])
        along = unit(high - low)
        long = np.linalg.norm(high - low)
        up = lambda n: np.tile([0, 0, 1.0], (n, 1))
        out = [tube("sheath", "toon", low + np.outer(np.linspace(0, 1, 8) * long, along), np.concatenate([[0.004, 0.014], np.full(6, 0.0160)]), 8, flat=0.62, side_hint=up(8)).look("#22252a", 0.5, 0.0018)]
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
                out.append(Part("diamond", "toon", corners, [[0, 1, 2], [0, 2, 3]] if face < 0 else [[0, 2, 1], [0, 3, 2]], np.zeros((4, 2))).look("#6d7075", 0, 0))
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

