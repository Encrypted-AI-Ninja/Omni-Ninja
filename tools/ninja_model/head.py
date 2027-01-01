"""The ninja's head: his face, and around it the hood, the mask with its seam of light, and the steel headband."""
from multiprocessing import Pool
import numpy as np
from scipy.spatial import cKDTree
import looks
from kit import Part, blur, fill, joined, normals_of, rays, sheet, smooth, triangles, tube, unit

RACE = {"asian": 0.55, "caucasian": 0.45}

# The fifteen mouth shapes that Oculus defined, mixed from MakeHuman's muscles.
VISEMES = {
    "viseme_sil": {},
    "viseme_PP": {"mouth-compression": 0.85, "mouth-pursing": 0.10},
    "viseme_FF": {"mouth-compression": 0.35, "mouth-upward-retraction": 0.30, "mouth-part-later": 0.25, "mouth-open": 0.06},
    "viseme_TH": {"mouth-open": 0.20, "mouth-part-later": 0.45, "mouth-retraction": 0.10},
    "viseme_DD": {"mouth-open": 0.16, "mouth-part-later": 0.55, "mouth-retraction": 0.18},
    "viseme_kk": {"mouth-open": 0.24, "mouth-part-later": 0.50, "mouth-retraction": 0.12},
    "viseme_CH": {"mouth-open": 0.10, "mouth-protusion": 0.45, "mouth-eversion": 0.60, "mouth-part-later": 0.45},
    "viseme_SS": {"mouth-open": 0.04, "mouth-retraction": 0.45, "mouth-part-later": 0.75},
    "viseme_nn": {"mouth-open": 0.14, "mouth-part-later": 0.45, "mouth-retraction": 0.10},
    "viseme_RR": {"mouth-open": 0.14, "mouth-pursing": 0.45, "mouth-eversion": 0.35, "mouth-part-later": 0.20},
    "viseme_aa": {"mouth-open": 0.80, "mouth-part-later": 0.25},
    "viseme_E": {"mouth-open": 0.40, "mouth-retraction": 0.45, "mouth-part-later": 0.40},
    "viseme_I": {"mouth-open": 0.20, "mouth-retraction": 0.65, "mouth-part-later": 0.50},
    "viseme_O": {"mouth-open": 0.58, "mouth-pursing": 0.60, "mouth-protusion": 0.25},
    "viseme_U": {"mouth-open": 0.22, "mouth-pursing": 0.85, "mouth-protusion": 0.50},
}
FACES = {
    "jawOpen": {"mouth-open": 1.0},
    "mouthSmile": {"mouth-corner-puller": 0.9, "nose-left-elevation": 0.1, "nose-right-elevation": 0.1},
    "mouthFrown": {"mouth-depression": 0.8},
    "eyeBlinkLeft": {"eye-left-closure": 1.0},
    "eyeBlinkRight": {"eye-right-closure": 1.0},
    "eyeSquint": {"eye-left-slit": 0.7, "eye-right-slit": 0.7},
    "eyeWide": {"eye-left-opened-up": 0.8, "eye-right-opened-up": 0.8},
    "browInnerUp": {"eyebrows-left-inner-up": 1.0, "eyebrows-right-inner-up": 1.0},
    "browUp": {"eyebrows-left-up": 0.9, "eyebrows-right-up": 0.9},
    "browDown": {"eyebrows-left-down": 0.9, "eyebrows-right-down": 0.9},
}
TONGUE = {"viseme_TH": (0, 0.006, 0.016), "viseme_DD": (0, 0.009, 0.004), "viseme_nn": (0, 0.009, 0.004), "viseme_kk": (0, 0.005, -0.006)}


class Head:
    def __init__(self, human, rig, matrix):
        self.h, self.rig, self.matrix = human, rig, matrix
        self.changes = {name: human.expression(mix, RACE) for name, mix in {**VISEMES, **FACES}.items()}
        body = human.groups["body"]
        skull = rig.names.index("head")
        on_head = matrix[:, skull] > 0.5
        self.face_tris = np.array([[c[0] for c in t] for t in triangles(body) if all(on_head[c[0]] or matrix[c[0], rig.names.index("neck_01")] > 0.1 for c in t)])
        v = human.verts
        self.eye = v[sorted({c[0] for f in human.groups["helper-l-eye"] for c in f})].mean(0)
        moved = np.linalg.norm(self.changes["viseme_PP"], axis=1) > 0.002
        lips = np.where(moved & on_head)[0]
        self.mouth = np.array([0, v[lips, 1].mean(), v[lips, 2].max()])
        front = np.where(on_head & (np.abs(v[:, 0]) < 0.012) & (v[:, 2] > self.eye[2] - 0.02))[0]
        front = [i for i in front if i in {c[0] for f in body for c in f}]
        nose = front[int(np.argmax(v[front, 2]))]
        self.nose = v[nose]
        low = [i for i in front if v[i, 1] < self.mouth[1] - 0.02 and v[i, 2] > self.mouth[2] - 0.035]
        self.chin = v[low[int(np.argmin(v[low, 1]))]]
        self.top = max(v[i, 1] for f in body for i in (c[0] for c in f))
        self.middle = np.array([0, self.eye[1] + 0.012, self.eye[2] - 0.075])
        self.neck = rig.bones["neck_01"]["head"]
        self.collar = self.neck[1] - 0.015
        print("eye", self.eye.round(3), "nose", self.nose.round(3), "mouth", self.mouth.round(3), "chin", self.chin.round(3), "top", round(self.top, 3), "middle", self.middle.round(3), "neck", self.neck.round(3))

    # --- The space around the head: an angle around it, and a row from the crown down to the collar ---

    def rows(self, n_up, n_down):
        up = np.linspace(np.pi / 2 - 0.02, 0, n_up, endpoint=False)
        down = np.linspace(self.middle[1], self.collar, n_down)
        return up, down

    def frame(self, angles, up, down):
        """Where the rays start, and where they go."""
        a = angles[:, None]
        d_up = np.stack([np.sin(a) * np.cos(up), np.broadcast_to(np.sin(up), (len(angles), len(up))), np.cos(a) * np.cos(up)], -1)
        o_up = np.broadcast_to(self.middle, d_up.shape)
        d_down = np.broadcast_to(np.stack([np.sin(a), np.zeros_like(a), np.cos(a)], -1), (len(angles), len(down), 3))
        t = smooth((self.middle[1] - down) / (self.middle[1] - self.collar))
        o_down = np.zeros((len(angles), len(down), 3))
        o_down[..., 1] = down
        o_down[..., 2] = self.middle[2] * (1 - t) + (self.neck[2] + 0.004) * t
        return np.concatenate([o_up, o_down], 1), np.concatenate([d_up, d_down], 1)

    def reach(self, origins, directions, change=None, far=False, wrap=True):
        v = self.h.verts if change is None else self.h.verts + change
        tris = self.face_tris
        if not wrap:  # Only the front of the face.
            at = self.h.verts[tris].mean(1)
            tris = tris[(at[:, 2] > self.middle[2]) & (at[:, 1] < self.eye[1] + 0.02)]
        r = rays(origins.reshape(-1, 3), directions.reshape(-1, 3), v, tris, far=far, limit=0.19).reshape(origins.shape[:2])
        return fill(r, (wrap, False))

    def face(self):
        """The skin that shows when the mask is down, with the inside of the mouth."""
        v = self.h.verts
        keep = []
        for f in self.h.groups["body"]:
            p = v[[c[0] for c in f]].mean(0)
            side = np.arctan2(abs(p[0]), p[2] - self.middle[2])
            inner = np.linalg.norm(p - self.mouth * [1, 1, 0] - [0, 0, self.mouth[2] - 0.03]) < 0.05
            if (side < 1.25 or inner) and self.chin[1] - 0.045 < p[1] < self.eye[1] + 0.055 and p[2] > self.middle[2] - 0.02:
                keep.append(f)
        corners = {}
        tris = []
        for t in triangles(keep):
            tris.append([corners.setdefault(c, len(corners)) for c in t])
        ids = np.array([c[0] for c in corners])
        uv = self.h.uvs[[c[1] for c in corners]]
        lo, hi = uv.min(0), uv.max(0)
        # The inside of the mouth lies elsewhere in the picture. It gets a corner of its own.
        in_face = (uv[:, 0] > 0.62)
        lo, hi = uv[in_face].min(0) - 0.004, uv[in_face].max(0) + 0.004
        self.skin_box = (lo[0], lo[1], hi[0], hi[1])
        new = (uv - lo) / (hi - lo)
        new[:, 1] = 1 - new[:, 1]
        tris = np.array(tris)
        # Parts that are split between both get the dark red of the mouth.
        mouth = [not in_face[t].all() for t in tris]
        skin = self.cut("face", "skin", ids, tris[~np.array(mouth)], new)
        gums = self.cut("gums", "gums", ids, tris[np.array(mouth)], np.zeros_like(new) + 0.5)
        return [skin, gums]

    def cut(self, name, material, ids, tris, uv):
        used, new = np.unique(tris, return_inverse=True)
        ids = ids[used]
        part = Part(name, material, self.h.verts[ids], new.reshape(-1, 3), uv[used], self.matrix[ids])
        part.morphs = self.with_normals(part, {k: c[ids] for k, c in self.changes.items()})
        return part

    def with_normals(self, part, changes):
        out = {}
        for name, change in changes.items():
            out[name] = change
        return out

    def worn(self, name, kind, item, material, change=None):
        thing = self.h.worn(kind, item)
        rest = self.h.wear(thing, self.h.raw)
        corners, tris = {}, []
        for t in triangles(thing["faces"]):
            tris.append([corners.setdefault(c, len(corners)) for c in t])
        ids = np.array([c[0] for c in corners])
        uv = thing["uvs"][[c[1] for c in corners]] * [1, -1] + [0, 1]
        part = Part(name, material, rest[ids], tris, uv)
        for k, c in self.changes.items():
            moved = self.h.wear(thing, self.h.raw + c * 10) - rest
            if change and k in change:
                moved = moved + change[k](rest)
            part.morphs[k] = moved[ids]
        part.bound_to(self.rig, "head")
        return part

    def eyes(self):
        """Two balls, each on a bone of its own, so that he can look around."""
        out = []
        both = self.worn("eyes", "eyes", "high-poly", "eye")
        both.morphs = {}
        # The clear shell in front of the iris has no picture of its own.
        shown = ~((both.uv[both.tris][:, :, 0] > 0.86) & (both.uv[both.tris][:, :, 1] > 0.86)).all(1)
        both.tris = both.tris[shown]
        for side, bone in ((1, "eye_l"), (-1, "eye_r")):
            tris = both.tris[(both.pos[both.tris][:, :, 0] * side > 0).all(1)]
            used, new = np.unique(tris, return_inverse=True)
            out.append(Part(bone, "eye", both.pos[used], new.reshape(-1, 3), both.uv[used]).bound_to(self.rig, bone))
        return out

    def mouth_parts(self):
        def forward(by):
            return lambda rest: np.outer(smooth((rest[:, 2] - rest[:, 2].min()) / np.ptp(rest[:, 2])), by)

        teeth = self.worn("teeth", "teeth", "teeth_shape01", "teeth")
        tongue = self.worn("tongue", "tongue", "tongue01", "tongue", {k: forward(v) for k, v in TONGUE.items()})
        return [teeth, tongue]

    def hair(self):
        return [self.worn("brows", "eyebrows", "eyebrow012", "brows"), self.worn("lashes", "eyelashes", "eyelashes02", "lashes")]

    # --- Cloth ---

    def hood(self):
        nu = 88
        angles = np.linspace(0, 2 * np.pi, nu, endpoint=False)
        up, down = self.rows(18, 26)
        o, d = self.frame(angles, up, down)
        hit = self.reach(o, d)
        r = blur(hit, (2.2, 1.6), (True, False))
        # The corner of the jaw stands out, but the ears do not.
        before_ear = smooth((1.25 - np.minimum(angles, 2 * np.pi - angles)) / 0.25)[:, None]
        r = r + before_ear * np.maximum(0, blur(hit, (0.8, 0.8), (True, False)) - r)
        # All rows meet at the crown.
        r[:, :6] = r[:, :6] * smooth(np.arange(6) / 5) + r[:, 6].mean() * (1 - smooth(np.arange(6) / 5))
        row_y = np.concatenate([self.middle[1] + np.sin(up) * 0.1, down])
        a = np.minimum(angles, 2 * np.pi - angles)
        back = smooth((a - 1.9) / 1.2)
        low = smooth((self.eye[1] - 0.02 - row_y) / 0.09)
        # Loose at the back and at the neck, with folds that fall down.
        loose = 0.011 + (0.008 * np.outer(back, np.ones(len(row_y))) + 0.005 * np.outer(np.ones(nu), low)) * smooth(np.arange(len(row_y)) / 9)
        folds = 0.0028 * np.sin(angles[:, None] * 7 + row_y[None] * 60) * low[None] + 0.0018 * np.sin(angles[:, None] * 13 - row_y[None] * 95) * low[None] * back[:, None]
        # The side lies flat where the ears are.
        grid = o + d * (r + loose + folds)[..., None]
        self.hood_reach, self.hood_angles, self.hood_rows = r + loose, angles, row_y
        brow, chin = self.eye[1] + 0.022, self.chin[1] - 0.012
        y = grid[..., 1]
        half = 0.80 - 0.10 * smooth((self.mouth[1] - y) / 0.05)
        hole = (a[:, None] < half) & (y < brow) & (y > chin)
        nxt = np.roll(np.arange(nu), -1)
        keep = ~(hole[:, :-1] & hole[nxt][:, :-1] & hole[:, 1:] & hole[nxt][:, 1:])
        uv = np.stack(np.broadcast_arrays((np.arange(nu + 1) / nu * 9)[:, None], np.concatenate([self.middle[1] + up * 0.1, down])[None] * 14), -1)
        cloth = sheet("hood", "cloth", grid, uv, closed=True, keep=keep)
        cloth.bound_by(self.tree(), self.matrix)
        # A rolled edge around the face.
        ring = self.edge(grid, keep)
        hem = tube("hem", "cloth", ring, 0.0042, 8, 14, side_hint=np.tile([0.0, 0.2, 1.0], (len(ring), 1)))
        hem.bound_to(self.rig, "head")
        return [cloth, hem]

    def edge(self, grid, keep):
        """The line around the opening, smoothed and closed."""
        nu = grid.shape[0]
        gone = np.argwhere(~keep)
        columns = sorted(set(gone[:, 0]), key=lambda i: (i + nu // 2) % nu)
        top = [grid[i, gone[gone[:, 0] == i, 1].min()] for i in columns] + [grid[(columns[-1] + 1) % nu, gone[gone[:, 0] == columns[-1], 1].min()]]
        low = [grid[i, gone[gone[:, 0] == i, 1].max() + 1] for i in columns] + [grid[(columns[-1] + 1) % nu, gone[gone[:, 0] == columns[-1], 1].max() + 1]]
        right = (columns[-1] + 1) % nu
        left = columns[0]
        rs = gone[gone[:, 0] == columns[-1], 1]
        ls = gone[gone[:, 0] == columns[0], 1]
        line = top + [grid[right, j] for j in range(rs.min() + 1, rs.max() + 1)] + low[::-1] + [grid[left, j] for j in range(ls.max(), ls.min(), -1)]
        line = np.array(line)
        line = np.concatenate([line, line[:1]])
        for _ in range(3):
            line[1:-1] = (line[:-2] + 2 * line[1:-1] + line[2:]) / 4
            line[0] = line[-1] = (line[-2] + 2 * line[0] + line[1]) / 4
        return line

    def tree(self):
        if not hasattr(self, "_tree"):
            self.ids = np.array(sorted({c[0] for f in self.h.groups["body"] for c in f}))
            self._tree = cKDTree(self.h.verts[self.ids])
            self.near = self.matrix[self.ids]
        return self._tree

    def mask_surface(self):
        """Cloth stretched over nose and mouth, for the face at rest and for each of its shapes."""
        nu, nv = 69, 34
        angles = np.linspace(-1.30, 1.30, nu)
        top, low = self.nose[1] + 0.017, self.chin[1] - 0.030
        ys = np.linspace(top, low, nv)
        a = angles[:, None]
        # High on the nose, lower below the eyes, and up again to the sides.
        t = np.linspace(0, 1, nv)[None]
        dip = 0.014 * np.exp(-(((np.abs(a) - 0.50) / 0.24) ** 2)) - 0.006 * np.exp(-((a / 0.13) ** 2))
        y = (top - dip) * (1 - t) + low * t
        d = np.broadcast_to(np.stack([np.sin(a), np.zeros_like(a), np.cos(a)], -1), (nu, nv, 3))
        o = np.zeros((nu, nv, 3))
        o[..., 1] = y
        o[..., 2] = self.middle[2] - 0.004 * 0
        shapes = {}
        names = ["rest"] + [n for n in self.changes if not n.startswith(("eye", "brow"))]
        with Pool(3) as pool:
            hits = pool.starmap(self.reach, [(o, d, self.changes.get(n), True, False) for n in names])
        for name, r in zip(names, hits):
            tight = blur(r, (2.0, 1.7), (False, False))
            # Cloth bridges what is hollow and lies on what stands out.
            shapes[name] = np.maximum(np.maximum(tight, blur(r, (0.8, 0.8), (False, False)) - 0.0004), r - 0.0022) + 0.0046
        return angles, y, o, d, shapes

    def mask(self):
        angles, y, o, d, shapes = self.mask_surface()
        nu, nv = y.shape
        grid = o + d * shapes["rest"][..., None]
        uv = np.stack([np.broadcast_to(angles[:, None] * 0.085 * 14, y.shape), y * 14], -1)
        part = sheet("mask", "cloth", grid, uv)
        part.bound_by(self.tree(), self.near)
        deltas = {k: d * (s - shapes["rest"])[..., None] for k, s in shapes.items() if k != "rest"}
        part.morphs = {k: v.reshape(-1, 3)[part.grid_index] for k, v in deltas.items()}

        def on(line_a, line_y, lift):
            """Places on the mask, and how they move with the face."""
            from scipy.interpolate import RegularGridInterpolator as Field
            tops, lows = y[:, 0], y[:, -1]
            i = np.interp(line_a, angles, np.arange(nu))
            j = (np.interp(line_a, angles, tops) - line_y) / (np.interp(line_a, angles, tops) - np.interp(line_a, angles, lows)) * (nv - 1)
            spots = np.stack([i, np.clip(j, 0, nv - 1)], -1)
            take = lambda f: Field((np.arange(nu), np.arange(nv)), f)(spots)
            place = take(grid) + take(d) * lift
            return place, {k: take(v) for k, v in deltas.items()}

        def cord(name, material, a, yy, radius, lift, flat=1.0, sides=6):
            line, moves = on(a, yy, lift)
            part = tube(name, material, line, radius, sides, 30, flat)
            n = len(line)
            ring = part.grid_index % n
            part.morphs = {k: v[ring] for k, v in moves.items()}
            part.bound_by(self.tree(), self.near)
            return part

        m, c = self.mouth[1], self.chin[1]
        # The seam of light: a line across the mouth, sewn with short stitches, and a line along each jaw.
        s = np.linspace(-1, 1, 60)
        level = lambda a: m + 0.0015 - 0.006 * (a / 0.42) ** 2
        seams = [cord("seam", "neon", s * 0.42, level(s * 0.42), 0.00085, 0.0012)]
        for k in np.linspace(-0.36, 0.36, 11):
            t = np.linspace(-1, 1, 6)
            seams.append(cord("seam", "neon", k + t * 0.010, level(k) + t * 0.0055 * (1 - 0.3 * abs(k) / 0.36), 0.00095, 0.0016))
        for side in (-1, 1):
            t = np.linspace(0, 1, 40)
            seams.append(cord("jaw", "neon", side * (0.47 + 0.75 * t), m - 0.0045 + 0.012 * t ** 2, 0.0010, 0.0016))
        # Plates of carbon: one on the chin that goes along with the jaw, and one on each cheek.
        plates = [self.plate(on, a0, a1, y0, y1, lift, cut) for a0, a1, y0, y1, lift, cut in (
            (-0.36, 0.36, m - 0.0135, c - 0.006, 0.0042, 0.35),
            (0.44, 1.18, m - 0.0105, m - 0.040, 0.0046, 0.25),
            (-1.18, -0.44, m - 0.0105, m - 0.040, 0.0046, 0.25),
            (0.50, 1.18, m + 0.026, m + 0.0015, 0.0040, 0.30),
            (-1.18, -0.50, m + 0.026, m + 0.0015, 0.0040, 0.30),
        )]
        hem_line = grid[:, 0] + d[:, 0] * 0.0008
        hem = tube("mask_hem", "cloth", hem_line, 0.0021, 6, 30)
        hem.morphs = {k: v[:, 0][hem.grid_index % nu] for k, v in deltas.items()}
        hem.bound_by(self.tree(), self.near)
        return [part, hem] + plates, seams

    def plate(self, on, a0, a1, y0, y1, thick, cut):
        """A plate that lies on the mask, with corners cut off and an edge that slopes."""
        e = 0.045
        s = np.concatenate([[0, e * 0.45, e], np.linspace(e, 1 - e, 20)[1:-1], [1 - e, 1 - e * 0.45, 1]])
        gu, gv = np.meshgrid(s, s, indexing="ij")
        # Towards the corners the rows get shorter.
        pinch = cut * 0.22 * np.clip((np.abs(gv - 0.5) - 0.28) / 0.22, 0, 1)
        a = a0 + (a1 - a0) * (gu * (1 - 2 * pinch) + pinch)
        yy = y0 + (y1 - y0) * gv
        edge = np.minimum(np.minimum(gu, 1 - gu) * 1.0, np.minimum(gv, 1 - gv) * 0.6)
        lift = -0.001 + (thick + 0.001) * smooth(edge / (e * 0.62))
        # A ridge along the middle.
        lift = lift + 0.0011 * smooth(1 - np.abs(gv - 0.45) / 0.10) * smooth(edge / (e * 2))
        place, moves = on(a.ravel(), yy.ravel(), 0)
        out = unit((place - np.array([0, 0, 0]) - np.stack([np.zeros(a.size), place[:, 1], np.full(a.size, self.middle[2])], -1)))
        grid = (place + out * lift.ravel()[:, None]).reshape(*a.shape, 3)
        uv = np.stack([a * 0.085, yy], -1) * 9
        part = sheet("plate", "carbon", grid, uv, flip=(y1 - y0) * (a1 - a0) > 0)
        part.morphs = {k: v[part.grid_index] for k, v in moves.items()}
        part.bound_by(self.tree(), self.near)
        return part

    def headband(self):
        nu, nv = 120, 9
        angles = np.linspace(0, 2 * np.pi, nu, endpoint=False)
        from scipy.interpolate import RegularGridInterpolator as Field
        # Around the forehead and a little lower at the back.
        v = np.linspace(0, 1, nv)
        high = self.eye[1] + 0.064
        y = (high - 0.043 * v)[None] - 0.022 * (0.5 - 0.5 * np.cos(angles))[:, None]
        up, down = self.rows(18, 26)
        o, d = self.frame(angles, up, down)
        r = np.stack([np.interp(angles, np.append(self.hood_angles, 2 * np.pi), np.append(c, c[0])) for c in self.hood_reach.T], 1)
        near = o + d * r[..., None]
        place = np.zeros((nu, nv, 3))
        for i in range(nu):
            # Where the hood is this high at this angle.
            ys, zs = near[i, :, 1], np.linalg.norm(near[i, :, [0, 2]].T - self.middle[[0, 2]], axis=1)
            order = np.argsort(ys)
            out = np.interp(y[i], ys[order], zs[order])
            place[i] = np.stack([np.sin(angles[i]) * out, y[i], self.middle[2] + np.cos(angles[i]) * out], -1)
        normal = unit(np.stack([np.sin(angles), np.full(nu, 0.25), np.cos(angles)], -1))[:, None]
        lift = 0.0030 * smooth(np.minimum(v, 1 - v) / 0.10) + 0.0004
        wrinkle = 0.0009 * np.sin(angles * 5)[:, None] * np.sin(v * np.pi)[None]
        grid = place + normal * (lift[None] + wrinkle)[..., None]
        uv = np.stack(np.broadcast_arrays((np.arange(nu + 1) / nu * 9)[:, None], y[:1] * 14), -1)
        band = sheet("band", "cloth", grid, uv, closed=True).bound_to(self.rig, "head")

        # The plate in front, bent like the forehead, and on it the star.
        pu, pv = 73, 35
        e = 0.05
        s = np.concatenate([[0, e * 0.35, e * 0.7], np.linspace(e, 1 - e, pu - 6), [1 - e * 0.7, 1 - e * 0.35, 1]])
        w = np.concatenate([[0, e * 0.8, e * 1.6], np.linspace(e * 2.2, 1 - e * 2.2, pv - 6), [1 - e * 1.6, 1 - e * 0.8, 1]])
        gu, gv = np.meshgrid(s, w, indexing="ij")
        half = 0.60
        a = -half + 2 * half * gu
        vv = -0.02 + 1.04 * gv
        ring = np.concatenate([place, place[:1]])
        take = Field((np.arange(nu + 1), v), ring, bounds_error=False, fill_value=None)
        spots = np.stack([(a % (2 * np.pi)) / (2 * np.pi) * nu, vv], -1)
        base = take(spots)
        out = unit(np.stack([np.sin(a), np.full_like(a, 0.22), np.cos(a)], -1))
        x = (gu - 0.5) * 2 * half * 0.098
        z = (0.5 - gv) * 0.045
        corner = np.minimum(np.minimum(gu, 1 - gu) * 0.1176, np.minimum(gv, 1 - gv) * 0.045)
        round_ = np.hypot(np.maximum(0, np.abs(x) - 0.0588 + 0.009), np.maximum(0, np.abs(z) - 0.0225 + 0.009))
        slope = smooth(np.minimum(corner, 0.009 - round_ + 0.0005) / 0.0022)
        plate = sheet("band_plate", "steel", base + out * (0.0012 + 0.0042 * slope)[..., None], np.stack([x, z], -1) * 7, flip=False).bound_to(self.rig, "head")
        star = self.star_on(take, nu, half)
        rivets = []
        for px in (-0.050, 0.050):
            for pz in (-0.014, 0.014):
                rivets.append(self.dome(take, nu, px, pz))
        return [band], [plate, star] + rivets

    def on_band(self, take, nu, x, z, lift):
        a = x / 0.098
        spot = take(np.stack([(a % (2 * np.pi)) / (2 * np.pi) * nu, 0.5 - z / 0.045 * (1 / 1.04)], -1))
        return spot + unit(np.stack([np.sin(a), np.full_like(a, 0.22), np.cos(a)], -1)) * np.asarray(lift)[..., None]

    def star_on(self, take, nu, half):
        """The throwing star stands out of the plate: four points with a ridge, and a hole in the middle."""
        size = 0.0195
        rim, inner, rows = [], [], 24
        for k in range(4):
            for t, r in ((0.0, 0.94), (0.5, 0.235)):
                for s in np.linspace(0, 1, 6, endpoint=False):
                    pass
        angles = np.linspace(0, 2 * np.pi, 97)[:-1]
        quarter = np.abs(((angles + np.pi / 4) % (np.pi / 2)) - np.pi / 4)
        # From the tip, where the angle is zero, to the notch between two points.
        r_out = 0.215 / (np.sin(quarter) + 0.229 * np.cos(quarter)) * 1.0
        r_out = np.minimum(r_out, 0.94)
        r_hole = np.full_like(angles, 0.15)
        levels = [(1.0, 0.0), (0.90, 0.55), (0.55, 1.0), (0.12, 0.72), (0.0, 0.0)]
        grid = np.zeros((96, len(levels), 3))
        for j, (f, high) in enumerate(levels):
            r = r_hole + (r_out - r_hole) * f
            ridge = 1 - 0.55 * smooth(quarter / 0.5) if 0 < j < 3 else 1
            grid[:, j] = self.on_band(take, nu, np.cos(angles) * r * size, np.sin(angles) * r * size, 0.0050 + 0.0034 * high * ridge)
        uv = np.stack(np.broadcast_arrays(np.linspace(0, 1, 97)[:, None], np.linspace(0, 0.2, len(levels))[None]), -1)
        return sheet("band_star", "dark_steel", grid, uv, closed=True).bound_to(self.rig, "head")

    def dome(self, take, nu, x, z):
        a = np.linspace(0, 2 * np.pi, 10, endpoint=False)
        rs, hs = np.array([1, 0.8, 0.45, 0.02]) * 0.0022, np.array([0, 0.6, 0.95, 1]) * 0.0012
        grid = np.stack([self.on_band(take, nu, x + np.cos(a) * r, z + np.sin(a) * r, np.full(10, 0.0050 + h)) for r, h in zip(rs, hs)], 1)
        uv = np.stack(np.broadcast_arrays(np.linspace(0, 0.1, 11)[:, None], np.linspace(0, 0.1, 4)[None]), -1)
        return sheet("rivet", "dark_steel", grid, uv, closed=True).bound_to(self.rig, "head")
