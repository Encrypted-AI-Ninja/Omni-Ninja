"""Makes the sounds of the Ninja Seek keyboard: python make.py <res/raw>. Needs numpy. Nothing is recorded, everything is computed."""
import sys, wave
import numpy as np

RATE = 24_000
rng = np.random.default_rng(13)


def t(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def noise(n, low, high):
    """Noise between two heights."""
    spectrum = np.fft.rfft(rng.normal(size=n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum *= np.exp(-(np.clip(low - f, 0, None) / (low * 0.3 + 1)) ** 2) * np.exp(-(np.clip(f - high, 0, None) / (high * 0.2)) ** 2)
    x = np.fft.irfft(spectrum, n)
    return x / np.abs(x).max()


def fall(x, time):
    return np.exp(-x / time)


def save(name, x, peak):
    x = x / np.abs(x).max() * peak
    end = min(len(x), 96)
    x[-end:] *= np.linspace(1, 0, end)
    with wave.open(f"{sys.argv[1]}/{name}.wav", "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(RATE)
        f.writeframes((x * 32767).astype("<i2").tobytes())


def tick(height):
    """A mechanical switch: the click of the leaf, and the cap that hits the plate a moment later."""
    x = t(0.045)
    leaf = noise(len(x), 3500, 9000) * fall(x, 0.0016)
    later = np.clip(x - 0.0055, 0, None)
    cap = (np.sin(2 * np.pi * height * later) * fall(later, 0.0075) + 0.6 * np.sin(2 * np.pi * height * 2.7 * later) * fall(later, 0.003)) * (x > 0.0055)
    return 0.8 * leaf + 0.7 * cap + 0.25 * noise(len(x), 700, 2500) * fall(later, 0.006) * (x > 0.0055)


def thud(height, length, ring):
    """A hammer on forged steel, far away in the smithy."""
    x = t(length)
    body = np.sin(2 * np.pi * (height * x + height * 0.018 * (1 - np.exp(-x / 0.018)) * 2)) * fall(x, length * 0.24)
    hit = noise(len(x), 900, 5000) * fall(x, 0.0035)
    steel = sum(np.sin(2 * np.pi * f * x + i) * fall(x, ring / (1 + i * 0.5)) / (i + 2) for i, f in enumerate((1730, 2690, 4210, 5870)))
    return body + 0.5 * hit + 0.16 * steel


def star():
    """A throwing star: it whirls past and sticks in the wood."""
    x = t(0.34)
    whirl = noise(len(x), 1800, 7000) * (0.5 + 0.5 * np.sin(2 * np.pi * (26 * x + 40 * x * x))) ** 2 * np.exp(-(((x - 0.13) / 0.06) ** 2))
    later = np.clip(x - 0.2, 0, None)
    ting = sum(np.sin(2 * np.pi * f * later) * fall(later, 0.07 / (1 + i * 0.6)) / (i + 1) for i, f in enumerate((3120, 4870, 7230))) * (x > 0.2)
    wood = np.sin(2 * np.pi * 210 * later) * fall(later, 0.018) * (x > 0.2)
    return whirl + 0.55 * ting + 0.9 * wood


def boom():
    """The detonator: a dull blow that sinks, and the smoke after it."""
    x = t(0.62)
    low = np.sin(2 * np.pi * (52 * x + 70 * 0.06 * (1 - np.exp(-x / 0.06)))) * fall(x, 0.17)
    blast = noise(len(x), 120, 2600) * fall(x, 0.055)
    smoke = noise(len(x), 500, 4000) * fall(x, 0.20) * np.clip(x / 0.05, 0, 1)
    return np.tanh(1.8 * (low + 0.8 * blast)) + 0.16 * smoke


def fuse():
    """A short crackle. It comes again and again while the fuse burns."""
    x = t(0.06)
    return noise(len(x), 2500, 9500) * (rng.random(len(x)) < 0.05).astype(float).cumsum() % 2 * fall(x, 0.03) + 0.4 * noise(len(x), 3000, 9000) * fall(x, 0.02)


save("key_tick_1", tick(1150), 0.50)
save("key_tick_2", tick(1240), 0.50)
save("key_tick_3", tick(1080), 0.50)
save("key_erase", tick(820), 0.48)
save("key_space", thud(128, 0.11, 0.03), 0.62)
save("key_enter", thud(98, 0.20, 0.09), 0.72)
save("cue_star", star(), 0.6)
save("cue_fuse", fuse(), 0.35)
save("cue_boom", boom(), 0.85)
