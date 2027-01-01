"""Small tools for building meshes: rays, sheets, blades and tubes, and the ink around them."""
import numpy as np
from scipy.ndimage import gaussian_filter
from scipy.spatial import cKDTree


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-12)


def smooth(x):
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def triangles(faces):
    """Quads and triangles of (vertex, uv) become triangles."""
    out = []
    for f in faces:
        for i in range(1, len(f) - 1):
            out.append((f[0], f[i], f[i + 1]))
    return out


def rays(origins, directions, verts, tris, far=False, limit=None):
    """How far each ray goes before it hits the mesh, or NaN. With far, the last hit counts."""
    a, b, c = (verts[tris[:, k]] for k in range(3))
    e1, e2 = b - a, c - a
    out = np.full(len(directions), np.nan)
    for i in range(0, len(directions), 256):
        o, d = origins[i : i + 256, None], directions[i : i + 256, None]
        p = np.cross(d, e2[None])
        det = (e1[None] * p).sum(-1)
        det = np.where(np.abs(det) < 1e-14, np.nan, det)
        t = o - a[None]
        u = (t * p).sum(-1) / det
        q = np.cross(t, e1[None])
        v = (d * q).sum(-1) / det
        s = (e2[None] * q).sum(-1) / det
        with np.errstate(invalid="ignore"):
            good = (u >= -1e-6) & (v >= -1e-6) & (u + v <= 1 + 1e-6) & (s > 1e-5)
            if limit is not None:
                good &= s < limit
        s = np.where(good, s, -np.inf if far else np.inf)
        best = s.max(1) if far else s.min(1)
        out[i : i + 256] = np.where(np.isfinite(best), best, np.nan)
    return out


def fill(field, wrap):
    """Holes take the value of their nearest neighbour. wrap says for each axis whether it runs in a circle."""
    bad = np.isnan(field)
    if not bad.any():
        return field
    grid = np.argwhere(~bad).astype(float)
    values = field[~bad]
    if wrap[0]:
        n = field.shape[0]
        grid = np.concatenate([grid, grid + [n, 0], grid - [n, 0]])
        values = np.tile(values, 3)
    field = field.copy()
    field[bad] = values[cKDTree(grid).query(np.argwhere(bad))[1]]
    return field


def blur(field, size, wrap):
    return gaussian_filter(field, size, mode=["wrap" if w else "nearest" for w in wrap])


def paint(code):
    """#rrggbb as the engine wants it: linear."""
    c = np.array([int(code[i : i + 2], 16) for i in (1, 3, 5)]) / 255
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


class Part:
    """A piece of the ninja. Every corner has a place, a color, and the bones that move it.

    shine is 0 for cloth, 0.5 for hair and 1 for steel. ink is how thick the line around it is, in metres.
    """

    def __init__(self, name, material, pos, tris, uv, weights=None, morphs=None, normals=None, color="#808080", shine=0.0, ink=0.0016):
        self.name, self.material = name, material
        self.color = np.broadcast_to(np.append(paint(color), shine), (len(pos), 4)).copy()
        self.ink, self.has_hem = ink, True
        self.pos, self.tris, self.uv = np.asarray(pos, float), np.asarray(tris, int), np.asarray(uv, float)
        self.weights, self.morphs = weights, morphs or {}
        self.normals = normals if normals is not None else normals_of(self.pos, self.tris)

    def look(self, color, shine=0.0, ink=None):
        self.color = np.broadcast_to(np.append(paint(color), shine), (len(self.pos), 4)).copy()
        if ink is not None:
            self.ink = ink
        return self

    def spots(self, where, color, shine=None):
        """Another color for some corners."""
        self.color[where, :3] = paint(color)
        if shine is not None:
            self.color[where, 3] = shine
        return self

    def bound_to(self, rig, bone):
        self.weights = np.zeros((len(self.pos), len(rig.names)))
        self.weights[:, rig.names.index(bone)] = 1
        return self

    def bound_by(self, tree, matrix, near=4):
        """Moves like the nearest spots of the body."""
        d, i = tree.query(self.pos, k=near)
        w = 1 / np.maximum(d, 1e-4) ** 2
        self.weights = (matrix[i] * (w / w.sum(1, keepdims=True))[..., None]).sum(1)
        return self


def normals_of(pos, tris):
    """Smooth, also across the seams where the picture is cut."""
    face = np.cross(pos[tris[:, 1]] - pos[tris[:, 0]], pos[tris[:, 2]] - pos[tris[:, 0]])
    _, same = np.unique(np.round(pos, 5), axis=0, return_inverse=True)
    same = same.ravel()
    total = np.zeros((same.max() + 1, 3))
    for k in range(3):
        np.add.at(total, same[tris[:, k]], face)
    return unit(total)[same]


def sheet(name, material, grid, uv, closed=False, keep=None, flip=False):
    """A surface from a grid of places. With closed, its first side is joined to its last. keep picks the squares that stay."""
    nu, nv = grid.shape[:2]
    if closed:
        grid, uv = np.concatenate([grid, grid[:1]]), uv
        nu += 1
    index = np.arange(nu * nv).reshape(nu, nv)
    a, b, c, d = index[:-1, :-1], index[1:, :-1], index[1:, 1:], index[:-1, 1:]
    quads = np.stack([a, b, c, d], -1).reshape(-1, 4)
    if keep is not None:
        quads = quads[keep.reshape(-1)]
    tris = np.concatenate([quads[:, [0, 1, 2]], quads[:, [0, 2, 3]]])
    if flip:
        tris = tris[:, ::-1]
    used, new = np.unique(tris, return_inverse=True)
    part = Part(name, material, grid.reshape(-1, 3)[used], new.reshape(-1, 3), uv.reshape(-1, 2)[used])
    part.grid_index = used
    return part


def tube(name, material, line, radius, sides=8, uv_scale=10.0, flat=1.0, side_hint=None):
    """A cord along a line. flat below 1 makes a ribbon of it."""
    n = len(line)
    along = unit(np.gradient(line, axis=0))
    hint = np.tile([0.0, 1.0, 0.3], (n, 1)) if side_hint is None else side_hint
    side = unit(np.cross(along, hint))
    up = np.cross(side, along)
    radius = np.broadcast_to(radius, (n,))
    a = np.linspace(0, 2 * np.pi, sides, endpoint=False)
    ring = np.cos(a)[:, None, None] * side[None] * radius[None, :, None] + np.sin(a)[:, None, None] * up[None] * radius[None, :, None] * flat
    grid = line[None] + ring
    length = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(line, axis=0), axis=1))])
    uv = np.stack(np.meshgrid(np.linspace(0, 1, sides + 1), length * uv_scale, indexing="ij"), -1)
    return sheet(name, material, grid, uv, closed=True, flip=True)


def blade(name, points, width, thick, out, sides=14, start=0.55, full=0.30):
    """A lock of hair: pointed, bent along three points, with a sharp ridge. out is the side that looks away from the head."""
    p0, p1, p2 = (np.asarray(p, float) for p in points)
    t = np.linspace(0, 1, sides)[:, None]
    line = (1 - t) ** 2 * p0 + 2 * t * (1 - t) * p1 + t ** 2 * p2
    along = unit(np.gradient(line, axis=0))
    up = unit(out(line) if callable(out) else np.broadcast_to(np.asarray(out, float), line.shape))
    up = unit(up - along * (up * along).sum(1, keepdims=True))
    side = np.cross(along, up)
    t = t[:, 0]
    w = width * np.where(t < full, start + (1 - start) * smooth(t / full), 1 - (np.clip(t - full, 0, None) / (1 - full)) ** 1.35)
    left, right = line - side * w[:, None], line + side * w[:, None]
    ridge, under = line + up * (w * thick)[:, None], line - up * (w * thick * 0.5)[:, None]
    strips = []
    for a, b in ((left, ridge), (ridge, right), (right, under), (under, left)):
        grid = np.stack([a, b])
        strips.append(sheet(name, "toon", grid, np.zeros((2, sides, 2)), flip=True))
    return joined(name, "toon", strips, keep_normals=True)


def shade(parts, cell=0.006, reach=0.045, most=0.62):
    """Darkens what lies in corners and under other things, as light from everywhere would. Measured in a coarse grid of boxes."""
    every = np.concatenate([p.pos for p in parts])
    low = every.min(0) - 0.1
    size = np.ceil((every.max(0) + 0.1 - low) / cell).astype(int)
    full = np.zeros(size, np.float32)
    for p in parts:
        a, b, c = (p.pos[p.tris[:, k]] for k in range(3))
        for u, v in ((0, 0), (1, 0), (0, 1), (0.5, 0), (0, 0.5), (0.5, 0.5), (0.33, 0.33), (0.2, 0.6), (0.6, 0.2)):
            at = ((a + (b - a) * u + (c - a) * v - low) / cell).astype(int)
            full[tuple(at.T)] = 1
    near = gaussian_filter(full, reach / cell / 2)
    for p in parts:
        at = ((p.pos + p.normals * reach * 0.8 - low) / cell).astype(int)
        dark = np.clip((near[tuple(at.T)] - 0.06) / 0.16, 0, 1)
        p.color[:, :3] *= (1 - most * dark)[:, None]


def edges(part):
    """The open edges of a surface, as pairs of corners, and for each pair the corner on the other side of its triangle."""
    _, same = np.unique(np.round(part.pos, 5), axis=0, return_inverse=True)
    same = same.ravel()
    seen = {}
    for t in part.tris:
        for k in range(3):
            a, b, c = t[k], t[(k + 1) % 3], t[(k + 2) % 3]
            key = (min(same[a], same[b]), max(same[a], same[b]))
            seen.setdefault(key, []).append((a, b, c))
    return [v[0] for v in seen.values() if len(v) == 1 and same[v[0][0]] != same[v[0][1]]]


def ink(part):
    """The line that an artist would draw: a slightly larger copy turned inside out, and a dark hem along every open edge."""
    if part.ink <= 0:
        return []
    out = []
    smooth_normals = normals_of(part.pos, part.tris)
    hull = Part(part.name + "_ink", "ink", part.pos + smooth_normals * part.ink, part.tris[:, ::-1], part.uv, part.weights, part.morphs, -smooth_normals)
    out.append(hull)
    rim = edges(part) if part.has_hem else []
    if rim:
        pos, tris, weights, morphs = [], [], [], {k: [] for k in part.morphs}
        for a, b, c in rim:
            pa, pb, pc = part.pos[a], part.pos[b], part.pos[c]
            along = unit(pb - pa)
            away = unit((pa - pc) - along * ((pa - pc) @ along))
            at = len(pos)
            drop = smooth_normals[a] * 0.0004
            pos += [pa - away * part.ink * 0.3 + drop, pb - away * part.ink * 0.3 + drop, pb + away * part.ink, pa + away * part.ink]
            tris += [[at, at + 1, at + 2], [at, at + 2, at + 3], [at, at + 2, at + 1], [at, at + 3, at + 2]]
            weights += [part.weights[a], part.weights[b], part.weights[b], part.weights[a]]
            for k, m in part.morphs.items():
                morphs[k] += [m[a], m[b], m[b], m[a]]
        out.append(Part(part.name + "_hem", "ink", np.array(pos), np.array(tris), np.zeros((len(pos), 2)), np.array(weights), {k: np.array(v) for k, v in morphs.items()}))
    return out


def joined(name, material, parts, keep_normals=True):
    parts = [p for p in parts if p is not None]
    at, tris = 0, []
    for p in parts:
        tris.append(p.tris + at)
        at += len(p.pos)
    keys = sorted({k for p in parts for k in p.morphs})
    morphs = {k: np.concatenate([p.morphs.get(k, np.zeros_like(p.pos)) for p in parts]) for k in keys}
    out = Part(
        name, material, np.concatenate([p.pos for p in parts]), np.concatenate(tris), np.concatenate([p.uv for p in parts]),
        np.concatenate([p.weights for p in parts]) if parts[0].weights is not None else None, morphs, np.concatenate([p.normals for p in parts]),
    )
    out.color = np.concatenate([p.color for p in parts])
    out.ink = parts[0].ink
    return out
