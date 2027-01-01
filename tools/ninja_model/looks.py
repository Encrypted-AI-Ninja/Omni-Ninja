"""The pictures on the ninja: cloth, forged carbon, steel, skin and light. All of them are computed, apart from the skin and the eyes."""
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

rng = np.random.default_rng(13)


def picture(a):
    return Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8))


def grey(a, tint=(1, 1, 1)):
    return picture(np.stack([a * t for t in tint], -1))


def normal_map(height, strength, wrap="wrap"):
    dy, dx = np.gradient(np.pad(height, 1, mode=wrap if wrap == "wrap" else "edge"))
    dx, dy = dx[1:-1, 1:-1] * strength, dy[1:-1, 1:-1] * strength
    n = np.stack([-dx, dy, np.ones_like(dx)], -1)
    return picture(n / np.linalg.norm(n, axis=-1, keepdims=True) / 2 + 0.5)


def rough_metal(rough, metal, shade=None):
    """Red is the shade in the grooves, green the roughness and blue the metal."""
    metal = np.broadcast_to(metal, rough.shape)
    return picture(np.stack([np.ones_like(rough) if shade is None else shade, rough, metal], -1))


def noise(n, size):
    return (lambda x: (x - x.min()) / np.ptp(x))(gaussian_filter(rng.random((n, n)), size, mode="wrap"))


def cloth(n=512, threads=32, color=(0.030, 0.033, 0.039)):
    """A ballistic weave: threads over and under each other, two by two."""
    y, x = np.mgrid[0:n, 0:n] / n * threads
    over = ((np.floor(x) // 2 + np.floor(y) // 2) % 2).astype(bool)
    across = np.sin(np.pi * (y % 1)) ** 0.7 * (0.72 + 0.28 * np.sin(np.pi * ((x / 2) % 1)))
    down = np.sin(np.pi * (x % 1)) ** 0.7 * (0.72 + 0.28 * np.sin(np.pi * ((y / 2) % 1)))
    height = np.where(over, across, down)
    fibres = np.where(over, gaussian_filter(rng.random((n, n)), (0.5, 5), mode="wrap"), gaussian_filter(rng.random((n, n)), (5, 0.5), mode="wrap"))
    wear = noise(n, 22)
    shade = (0.45 + 0.55 * height) * (0.75 + 0.5 * fibres) * (0.85 + 0.3 * wear)
    return grey(shade * 1.5, color), normal_map(height + fibres * 0.5, 2.2), rough_metal(0.95 - 0.2 * height * (0.5 + 0.5 * wear), 0.0, 0.55 + 0.45 * height)


def forged_carbon(n=512, chips=1500):
    """Chopped carbon pressed into a block: flakes that lie in every direction and catch the light differently."""
    tone, high, line = np.full((n, n), 0.3), np.zeros((n, n)), np.zeros((n, n))
    ys, xs = np.mgrid[0:n, 0:n]
    for _ in range(chips):
        cx, cy, angle = rng.random() * n, rng.random() * n, rng.random() * np.pi
        long, wide = rng.uniform(26, 70), rng.uniform(9, 24)
        r = int(long)
        px, py = np.arange(int(cx) - r, int(cx) + r), np.arange(int(cy) - r, int(cy) + r)
        gx, gy = np.meshgrid(px, py)
        u = (gx - cx) * np.cos(angle) + (gy - cy) * np.sin(angle)
        v = -(gx - cx) * np.sin(angle) + (gy - cy) * np.cos(angle)
        ragged = 2.2 * np.sin(u * 0.35 + cx) + 1.6 * np.sin(v * 0.8 + cy)
        inside = (np.abs(u) < long / 2 + ragged) & (np.abs(v) < wide / 2 + ragged * 0.5)
        iy, ix = np.broadcast_arrays((gy % n), (gx % n))
        shine = 0.5 + 0.5 * np.cos(2 * angle)
        fibre = 0.5 + 0.5 * np.sin(v * 2.1 + 3 * np.sin(u * 0.05))
        tone[iy[inside], ix[inside]] = (0.10 + 0.80 * shine ** 1.6) * (0.8 + 0.25 * fibre[inside])
        high[iy[inside], ix[inside]] = rng.random()
    tone = gaussian_filter(tone, 0.7, mode="wrap")
    base = np.stack([0.02 + 0.105 * tone, 0.022 + 0.11 * tone, 0.026 + 0.122 * tone], -1)
    return picture(base), normal_map(gaussian_filter(high, 1.4, mode="wrap"), 1.1), rough_metal(0.30 + 0.28 * (1 - tone), 0.35)


def steel(n=512):
    lines = gaussian_filter(rng.random((n, n)), (0.6, 34), mode="wrap")
    lines = (lines - lines.min()) / np.ptp(lines)
    scratch = np.zeros((n, n))
    for _ in range(40):
        x, y, a, long = rng.random() * n, rng.random() * n, rng.normal(0, 0.5), rng.uniform(20, 130)
        t = np.arange(0, long, 0.5)
        scratch[(y + t * np.sin(a)).astype(int) % n, (x + t * np.cos(a)).astype(int) % n] = rng.uniform(0.3, 1)
    scratch = gaussian_filter(scratch, 0.6, mode="wrap")
    spots = noise(n, 30)
    tone = 0.50 + 0.22 * lines - 0.18 * (spots > 0.62) * (spots - 0.62) / 0.38 + 0.2 * scratch
    return grey(tone, (0.95, 0.98, 1.0)), normal_map(lines * 0.7 - scratch, 1.1), rough_metal(0.22 + 0.2 * lines + 0.2 * spots, 1.0)


def scarf(n=512):
    base, bumps, rough = cloth(n, 64, (0.62, 0.018, 0.022))
    return base, bumps, rough


def skin(path, box, n=1024):
    """Only the face, cut out of MakeHuman's picture, and its pores."""
    whole = Image.open(path).convert("RGB")
    w, h = whole.size
    u0, v0, u1, v1 = box
    face = whole.crop((int(u0 * w), int((1 - v1) * h), int(u1 * w), int((1 - v0) * h))).resize((n, n), Image.LANCZOS)
    a = np.asarray(face).astype(float) / 255
    light = a.mean(-1)
    detail = light - gaussian_filter(light, 9)
    pores = gaussian_filter(rng.random((n, n)), 0.9)
    pores = (pores - pores.mean()) / pores.std()
    # A tan, and a beard that was shaved this morning.
    a = np.clip(a * np.array([0.90, 0.80, 0.72]) * (1 + 0.5 * detail[..., None]), 0, 1)
    rough = 0.52 + 0.10 * gaussian_filter(rng.random((n, n)), 12) + np.clip(-detail * 2, -0.05, 0.12)
    return picture(a), normal_map(detail * 2.2 + pores * 0.012, 2.6, "edge"), rough_metal(rough, 0.0)


def eye(path, n=512):
    """A brown eye, and the same iris once more as a light of its own."""
    a = np.asarray(Image.open(path).convert("RGB").resize((n, n), Image.LANCZOS)).astype(float) / 255
    y, x = np.mgrid[0:n, 0:n] / n
    glow = np.zeros((n, n))
    for cx, cy in ((0.706, 0.298), (0.292, 0.710)):
        r = np.hypot(x - cx, y - cy)
        glow += np.exp(-(((r - 0.083) / 0.022) ** 2)) + 0.25 * np.exp(-(((r - 0.06) / 0.02) ** 2))
    return picture(a), picture(np.stack([glow * (0.35 + 0.65 * a[..., 0] / a[..., 0].max())] * 3, -1))

