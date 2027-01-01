"""The room that the ninja's steel reflects: a dark studio with soft lamps. python studio.py <out.env>

One small cube for every step from mirror to matt, in the form that Filament wants (R11F G11F B10F), after the nine numbers that say
how much light comes from where (spherical harmonics).
"""
import struct, sys
import numpy as np

SIZE, LEVELS = 128, 6


def light(d):
    """What the room looks like in these directions."""
    x, y, z = d[..., 0], d[..., 1], d[..., 2]
    out = np.zeros(d.shape)
    # Floor, walls and ceiling.
    out += np.array([0.20, 0.225, 0.27]) * (0.55 + 0.45 * np.clip(y * 1.4, -1, 1))[..., None]
    out += np.array([0.10, 0.085, 0.07]) * np.clip(-y, 0, 1)[..., None]

    def lamp(at, wide, high, color, soft=0.16):
        at = np.array(at, float) / np.linalg.norm(at)
        side = np.cross([0, 1, 0], at)
        side /= np.linalg.norm(side)
        up = np.cross(at, side)
        front = d @ at
        u, v = (d @ side) / np.maximum(front, 1e-3), (d @ up) / np.maximum(front, 1e-3)
        edge = np.minimum(wide - np.abs(u), high - np.abs(v)) / soft
        s = np.clip(edge, 0, 1)
        return ((front > 0) * s * s * (3 - 2 * s))[..., None] * np.array(color)

    out += lamp((0.75, 0.75, 0.9), 0.55, 0.75, (6.2, 5.8, 5.2))
    out += lamp((-1.0, 0.45, 0.55), 0.35, 0.95, (1.9, 2.3, 2.9))
    out += lamp((0.0, 1.0, 0.25), 1.0, 0.22, (3.0, 3.2, 3.5))
    out += lamp((-0.85, 0.30, -0.9), 0.30, 1.1, (5.5, 0.9, 0.7))
    out += lamp((0.95, 0.25, -0.85), 0.28, 1.1, (0.7, 4.6, 2.0))
    return out


def faces(n):
    """Directions of every texel: +x, -x, +y, -y, +z, -z."""
    t = (np.arange(n) + 0.5) / n * 2 - 1
    u, v = np.meshgrid(t, t)
    one = np.ones_like(u)
    d = [np.stack(a, -1) for a in ((one, -v, -u), (-one, -v, u), (u, one, v), (u, -one, -v), (u, -v, one), (-u, -v, -one))]
    d = np.stack(d)
    return d / np.linalg.norm(d, axis=-1, keepdims=True)


def prefilter(n, rough, samples):
    d = faces(n).reshape(-1, 3)
    if rough == 0:
        return light(d).reshape(6, n, n, 3)
    i = np.arange(samples)
    u = (i + 0.5) / samples
    v = np.zeros(samples)
    for bit in range(16):
        v += ((i >> bit) & 1) * 0.5 ** (bit + 1)
    a2 = (rough * rough) ** 2 if False else rough ** 2
    cos = np.sqrt((1 - u) / (1 + (a2 - 1) * u))
    sin = np.sqrt(1 - cos * cos)
    phi = 2 * np.pi * v
    h = np.stack([sin * np.cos(phi), sin * np.sin(phi), cos], -1)
    l = np.stack([2 * h[:, 2] * h[:, 0], 2 * h[:, 2] * h[:, 1], 2 * h[:, 2] ** 2 - 1], -1)
    l = l[l[:, 2] > 0]
    up = np.where(np.abs(d[:, 1:2]) < 0.99, [[0, 1.0, 0]], [[1.0, 0, 0]])
    tx = np.cross(up, d)
    tx /= np.linalg.norm(tx, axis=1, keepdims=True)
    ty = np.cross(d, tx)
    total, weight = np.zeros(d.shape), 0.0
    for s in l:
        total += light(tx * s[0] + ty * s[1] + d * s[2]) * s[2]
        weight += s[2]
    return (total / weight).reshape(6, n, n, 3)


def harmonics():
    d = faces(48).reshape(-1, 3)
    t = (np.arange(48) + 0.5) / 48 * 2 - 1
    u, v = np.meshgrid(t, t)
    area = np.tile((1 / (1 + u * u + v * v) ** 1.5).ravel(), 6)
    area *= 4 * np.pi / area.sum()
    x, y, z = d.T
    basis = [0.282095 + 0 * x, 0.488603 * y, 0.488603 * z, 0.488603 * x, 1.092548 * x * y, 1.092548 * y * z, 0.315392 * (3 * z * z - 1), 1.092548 * x * z, 0.546274 * (x * x - y * y)]
    c = light(d)
    return np.array([(c * (b * area)[:, None]).sum(0) for b in basis])


def packed(c):
    """Three small floats in 32 bits."""
    def small(x, bits):
        x = np.clip(x, 0, 64000).astype(np.float32)
        raw = x.view(np.uint32)
        e = ((raw >> 23) & 255).astype(int) - 127 + 15
        m = (raw >> (23 - bits)) & ((1 << bits) - 1)
        return np.where(e <= 0, 0, (np.clip(e, 0, 30) << bits) | m).astype(np.uint32)

    return small(c[..., 0], 6) | (small(c[..., 1], 6) << 11) | (small(c[..., 2], 5) << 22)


with open(sys.argv[1], "wb") as f:
    f.write(struct.pack("<II", SIZE, LEVELS) + harmonics().astype("<f4").tobytes())
    for level in range(LEVELS):
        lod = level / (LEVELS - 1)
        perceptual = 1 - np.sqrt(1 - lod)  # Filament looks for roughness r in level r * (2 - r).
        f.write(packed(prefilter(SIZE >> level, perceptual**2, (1, 48, 96, 160, 256, 400)[level])).astype("<u4").tobytes())
