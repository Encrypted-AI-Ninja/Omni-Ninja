"""How the ninja moves. A pose says where the limbs point, and the turns of the bones are computed from that."""
import numpy as np
from kit import smooth, unit

FPS = 24


def quat(axis, angle):
    axis = unit(np.asarray(axis, float))
    return np.concatenate([axis * np.sin(angle / 2), [np.cos(angle / 2)]])


def mul(a, b):
    x1, y1, z1, w1 = a
    x2, y2, z2, w2 = b
    return np.array([w1 * x2 + x1 * w2 + y1 * z2 - z1 * y2, w1 * y2 - x1 * z2 + y1 * w2 + z1 * x2, w1 * z2 + x1 * y2 - y1 * x2 + z1 * w2, w1 * w2 - x1 * x2 - y1 * y2 - z1 * z2])


def inv(q):
    return q * [-1, -1, -1, 1]


def turn(q, v):
    return mul(mul(q, np.append(v, 0.0)), inv(q))[:3]


def between(a, b):
    """The shortest turn from one direction to another."""
    a, b = unit(np.asarray(a, float)), unit(np.asarray(b, float))
    d = a @ b
    if d < -0.9999:
        return quat(np.cross(a, [1, 0, 0]) if abs(a[0]) < 0.9 else np.cross(a, [0, 1, 0]), np.pi)
    q = np.append(np.cross(a, b), 1 + d)
    return q / np.linalg.norm(q)


def euler(x=0.0, y=0.0, z=0.0):
    """Nod, then look aside, then lean, in degrees."""
    r = np.radians
    return mul(quat([0, 1, 0], r(y)), mul(quat([1, 0, 0], r(x)), quat([0, 0, 1], r(z))))


LIMBS = {"upperarm": "lowerarm", "lowerarm": "hand", "hand": "middle_01", "thigh": "calf", "calf": "foot", "foot": "ball"}


class Poser:
    def __init__(self, rig):
        self.rig = rig
        # Parents come first.
        self.order, waiting = [], list(rig.names)
        while waiting:
            ready = [b for b in waiting if rig.bones[b]["parent"] in ("", *self.order)]
            self.order += ready
            waiting = [b for b in waiting if b not in ready]

    def head(self, bone):
        return self.rig.bones[bone]["head"]

    def solve(self, pose):
        """Local turns for every bone that the pose talks about, and where the pelvis is."""
        world, local, place = {}, {}, {}
        lift = np.asarray(pose.get("at", (0, 0, 0)), float)
        for bone in self.order:
            if bone.startswith(("scarf", "band", "eye")):
                continue
            parent = self.rig.bones[bone]["parent"]
            up = world.get(parent, np.array([0, 0, 0, 1.0]))
            here = place[parent] + turn(up, self.head(bone) - self.head(parent)) if parent else self.head(bone).copy()
            if bone == "pelvis":
                here = here + lift
            want = pose.get(bone)
            kind, side = bone[:-2], bone[-1]
            if want is None and bone.startswith(("index", "middle", "ring", "pinky")):
                curl = pose.get(f"fist_{side}", 0.35)
                part = int(bone.split("_")[1])
                across = unit(np.cross(self.head(f"middle_01_{side}") - self.head(f"hand_{side}"), self.head(f"pinky_01_{side}") - self.head(f"index_01_{side}")))
                hinge = unit(np.cross(across, self.head(f"middle_01_{side}") - self.head(f"hand_{side}")))
                spare = pose.get(f"point_{side}", False) and bone.startswith("index")
                turned = quat(hinge, (0.1 if spare else curl) * (1.25 if part > 1 else 1.0) * self.sign(side))
            elif want is None and bone.startswith("thumb"):
                turned = quat([0, 1, 0], 0.4 * pose.get(f"fist_{side}", 0.35) * (1 if side == "l" else -1))
            elif want is None:
                turned = np.array([0, 0, 0, 1.0])
            elif len(want) == 4:
                turned = np.asarray(want)
            else:
                rest = self.head(f"{LIMBS[kind]}_{side}") - self.head(bone)
                target = between(turn(up, rest), want)
                turned = mul(inv(up), mul(target, up))
            local[bone] = turned
            world[bone] = mul(up, turned)
            place[bone] = here
        self.place, self.world = place, world
        return local, self.head("pelvis") - self.head(self.rig.bones["pelvis"]["parent"]) + lift

    def sign(self, side):
        """Fingers have to curl towards the palm."""
        if not hasattr(self, "_signs"):
            self._signs = {}
            for s in "lr":
                hand, index, pinky, mid = (self.head(f"{b}_{s}") for b in ("hand", "index_01", "pinky_01", "middle_01"))
                across = unit(np.cross(mid - hand, pinky - index))
                hinge = unit(np.cross(across, mid - hand))
                tip = self.head(f"middle_03_{s}") - mid
                thumb = self.head(f"thumb_02_{s}") - hand
                moved = turn(quat(hinge, 0.3), tip) - tip
                palm = across * np.sign(across @ thumb)
                self._signs[s] = 1.0 if moved @ palm > 0 else -1.0
        return self._signs[side]

    def reach(self, pose, limb, side, goal, pole):
        """Bends an arm or a leg so that its end is at a goal. The pose so far decides where its root is."""
        a, b, c = (("upperarm", "lowerarm", "hand") if limb == "arm" else ("thigh", "calf", "foot"))
        self.solve(pose)
        root = self.place[f"{a}_{side}"]
        l1 = np.linalg.norm(self.head(f"{b}_{side}") - self.head(f"{a}_{side}"))
        l2 = np.linalg.norm(self.head(f"{c}_{side}") - self.head(f"{b}_{side}"))
        to = np.asarray(goal, float) - root
        d = np.clip(np.linalg.norm(to), 0.05, (l1 + l2) * 0.999)
        along = unit(to)
        pole = unit(np.asarray(pole, float) - along * (np.asarray(pole, float) @ along))
        f = np.arccos(np.clip((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d), -1, 1))
        knee = root + (along * np.cos(f) + pole * np.sin(f)) * l1
        pose[f"{a}_{side}"] = unit(knee - root)
        pose[f"{b}_{side}"] = unit(root + along * d - knee)
        return pose


def stand(breath=0.0, sway=0.0):
    return {
        "at": (0.012 * sway, -0.022 + 0.004 * breath, 0), "pelvis": euler(0, 0, 1.2 * sway), "spine_01": euler(2, 0, -1.0 * sway), "spine_02": euler(1 - 1.0 * breath, 0, -0.8 * sway), "spine_03": euler(-2 - 1.4 * breath, 0, 0),
        "neck_01": euler(3, 0, 0), "head": euler(-2 + 0.8 * breath, 0, 0),
        "upperarm_l": (0.34, -1, 0.02), "lowerarm_l": (0.16, -1, 0.34), "hand_l": (0.05, -1, 0.40), "upperarm_r": (-0.34, -1, 0.02), "lowerarm_r": (-0.16, -1, 0.34), "hand_r": (-0.05, -1, 0.40), "fist_l": 0.7, "fist_r": 0.7,
    }


def legs(poser, pose, l=(0.13, 0, 0.02), r=(-0.13, 0, -0.03), out=0.25):
    """Both feet stay where they are, whatever the hips do."""
    for side, (x, lift, z) in (("l", l), ("r", r)):
        foot = poser.head(f"foot_{side}")
        poser.reach(pose, "leg", side, (x, foot[1] + lift, z + foot[2]), (out * (1 if side == "l" else -1), 0, 1))
        pose[f"foot_{side}"] = (0.02 * (1 if side == "l" else -1), poser.head(f"ball_{side}")[1] - foot[1], poser.head(f"ball_{side}")[2] - foot[2])
    return pose


def wave(t, turns=1.0, shift=0.0):
    return np.sin(2 * np.pi * (t * turns + shift))


def idle(p, t):
    pose = stand(wave(t, 1), wave(t, 1, 0.3))
    pose["head"] = euler(-2 + 3 * wave(t, 2, 0.3), 9 * wave(t, 1, 0.1), 4 * wave(t, 1))
    return legs(p, pose)


def talk(p, t):
    pose = stand(wave(t, 2) * 0.6, wave(t, 1))
    pose["spine_03"] = euler(0, 5 * wave(t, 1), 0)
    pose["head"] = euler(-4 + 4 * wave(t, 3), 12 * wave(t, 1, 0.2), 6 * wave(t, 2, 0.1))
    a, b = 0.5 + 0.5 * wave(t, 2), 0.5 + 0.5 * wave(t, 2, 0.37)
    pose |= {"upperarm_l": (0.45, -1, 0.25 + 0.15 * a), "lowerarm_l": (0.10 + 0.5 * a, -0.35 + 0.7 * a, 1), "hand_l": (0.35 * a, 0.2 + 0.5 * a, 1), "fist_l": 0.25 + 0.2 * (1 - a)}
    pose |= {"upperarm_r": (-0.45, -1, 0.20 + 0.15 * b), "lowerarm_r": (-0.10 - 0.45 * b, -0.45 + 0.7 * b, 1), "hand_r": (-0.35 * b, 0.1 + 0.5 * b, 1), "fist_r": 0.2 + 0.25 * (1 - b)}
    return legs(p, pose)


def think(p, t):
    pose = stand(wave(t, 1) * 0.5, 0.6)
    pose["head"] = euler(-7 + 3 * wave(t, 2), 20 + 5 * wave(t, 1), -9)
    pose["fist_r"], pose["point_r"] = 0.9, True
    p.solve(pose)
    chin = p.place["head"] + np.array([-0.015, 0.045, 0.125])
    p.reach(pose, "arm", "r", chin + [-0.045, -0.235, 0.095], (-0.6, -1, 0.35))
    pose["hand_r"] = (0.25, 0.9, 0.15)
    pose |= {"upperarm_l": (0.22, -1, 0.12), "lowerarm_l": (-0.95, 0.10, 0.62), "hand_l": (-1, 0.05, 0.3), "fist_l": 0.3}
    return legs(p, pose)


def greet(p, t):
    up = smooth(t / 0.18) * smooth((1 - t) / 0.18)
    pose = stand(0, 0.5 * up)
    k = np.sin(2 * np.pi * t * 4) * 0.30
    rest_u, rest_l = np.array([-0.34, -1, 0.02]), np.array([-0.16, -1, 0.34])
    pose["upperarm_r"] = rest_u * (1 - up) + np.array([-1, 0.10, 0.22]) * up
    pose["lowerarm_r"] = rest_l * (1 - up) + np.array([-0.35 - k, 1.1, 0.25]) * up
    pose["hand_r"] = np.array([-0.05, -1, 0.40]) * (1 - up) + np.array([-0.2 - k * 1.3, 1, 0.15]) * up
    pose["fist_r"] = 0.7 * (1 - up) + 0.05 * up
    pose["head"] = euler(-3 - 5 * up, -18 * up, 12 * up)
    return legs(p, pose)


def jacks(p, t):
    u = 0.5 - 0.5 * np.cos(2 * np.pi * t)
    hop = 0.085 * np.abs(np.sin(2 * np.pi * t))
    pose = stand()
    pose["head"] = euler(4 - 16 * u, 10 * wave(t, 1), 0)
    pose["at"] = (0, hop - 0.03 - 0.03 * np.abs(np.cos(2 * np.pi * t)) ** 4, 0)
    a = np.radians(-72 + 148 * u)
    for s, x in (("l", 1), ("r", -1)):
        pose[f"upperarm_{s}"] = (x * np.cos(a), np.sin(a), 0.05)
        pose[f"lowerarm_{s}"] = (x * np.cos(a + 0.35 * u), np.sin(a + 0.35 * u), 0.12)
        pose[f"hand_{s}"] = pose[f"lowerarm_{s}"]
        pose[f"fist_{s}"] = 0.1
    w = 0.10 + 0.24 * u
    return legs(p, pose, (w, hop, 0), (-w, hop, 0), 0.5)


def pushups(p, t):
    u = 0.5 - 0.5 * np.cos(2 * np.pi * t)  # 1 is down
    high = 0.50 - 0.27 * u
    lean = np.radians(90 - np.degrees(np.arctan2(high - 0.13, 1.15)))
    pose = {"at": (0, 0, 0), "pelvis": quat([1, 0, 0], lean), "spine_01": euler(-2), "spine_02": euler(0), "spine_03": euler(2), "neck_01": euler(-14), "head": euler(-26 - 8 * u)}
    hips = np.array([0, 0.13 + (high - 0.13) * 0.62, 0.0])
    pose["at"] = hips - p.head("pelvis")
    for s, x in (("l", 1), ("r", -1)):
        pose[f"thigh_{s}"] = (x * 0.07, -np.cos(lean) * 1.0 - 0.02, -np.sin(lean))
        pose[f"calf_{s}"] = (x * 0.03, -np.cos(lean) * 1.0, -np.sin(lean))
        pose[f"foot_{s}"] = (0, -1, 0.10)
        p.solve(pose)
        shoulder = p.place["spine_03"]
        p.reach(pose, "arm", s, (x * 0.27, 0.055, shoulder[2] + 0.05), (x * 1.0, 0.25, -0.75))
        pose[f"hand_{s}"] = (x * 0.1, -0.12, 1)
        pose[f"fist_{s}"] = 0.05
    return pose


def spin(p, t):
    pose = stand(wave(t, 1), 0.4)
    pose["head"] = euler(9, -30 + 4 * wave(t, 1), 8 + 3 * wave(t, 1))
    pose |= {"upperarm_r": (-0.30, -1, 0.35), "lowerarm_r": (-0.10, 0.35 + 0.05 * wave(t, 2), 1), "hand_r": (-0.05, 0.75, 0.9), "fist_r": 0.85, "point_r": True, "star": quat([0, 0, 1], 2 * np.pi * t * 3)}
    pose |= {"upperarm_l": (0.55, -1, -0.15), "lowerarm_l": (-0.55, -0.60, 0.25), "hand_l": (-0.5, -0.8, 0.2), "fist_l": 1.0}
    return legs(p, pose)


def throw(p, t):
    back, out = smooth(t / 0.35) * smooth((0.55 - t) / 0.15), smooth((t - 0.42) / 0.14) * smooth((1 - t) / 0.3)
    pose = stand()
    pose["spine_02"] = euler(0, -28 * back + 24 * out)
    pose["spine_03"] = euler(4 * out, -22 * back + 20 * out)
    pose["head"] = euler(5 * back - 4 * out, 36 * back - 28 * out, -8 * back + 7 * out)
    rest_u, rest_l = np.array([-0.34, -1, 0.02]), np.array([-0.16, -1, 0.34])
    left = max(0, 1 - back - out)
    pose["upperarm_r"] = rest_u * left + np.array([0.15, -0.15, 1]) * back * 0.9 + np.array([-0.62, 0.05, 0.9]) * out
    pose["lowerarm_r"] = rest_l * left + np.array([1, 0.35, 0.1]) * back + np.array([-0.35, 0.05, 1]) * out
    pose["hand_r"] = rest_l * left + np.array([1, 0.3, -0.2]) * back + np.array([-0.2, 0.0, 1]) * out
    pose["fist_r"] = 0.8 - 0.7 * out
    pose["at"] = (0, -0.04 - 0.05 * out, 0.05 * out - 0.03 * back)
    return legs(p, pose, (0.15, 0, 0.16), (-0.15, 0, -0.16))


def run(p, t):
    pose = {"at": (0, -0.05 + 0.035 * abs(wave(t, 1)), 0), "pelvis": euler(10, 8 * wave(t, 1)), "spine_01": euler(6), "spine_02": euler(4, -8 * wave(t, 1)), "spine_03": euler(4, -8 * wave(t, 1)), "neck_01": euler(-8), "head": euler(-10, 14 + 5 * wave(t, 1), 5 * wave(t, 1))}
    for s, x, shift in (("l", 1, 0.0), ("r", -1, 0.5)):
        # The arms of a ninja stay behind him.
        k = wave(t, 1, shift + 0.5)
        pose[f"upperarm_{s}"] = (x * 0.40, -0.62 + 0.08 * k, -0.85)
        pose[f"lowerarm_{s}"] = (x * 0.22, -0.40 + 0.08 * k, -1)
        pose[f"hand_{s}"] = (x * 0.15, -0.3, -1)
        pose[f"fist_{s}"] = 0.3
        a = wave(t, 1, shift)
        lift = max(0.0, wave(t, 1, shift + 0.25))
        pose[f"thigh_{s}"] = (x * 0.05, -1 + 0.30 * abs(a), 0.90 * a + 0.15)
        pose[f"calf_{s}"] = (x * 0.03, -1 + 0.75 * lift, -0.25 + 0.55 * a - 1.05 * lift)
        pose[f"foot_{s}"] = (x * 0.05, -0.45 - 0.3 * lift, 1 - 0.8 * lift)
    return pose


def flip(p, t):
    up = np.sin(np.pi * np.clip((t - 0.12) / 0.76, 0, 1))
    tuck = smooth((t - 0.15) / 0.2) * smooth((0.85 - t) / 0.2)
    dip = 0.16 * (np.exp(-(((t - 0.06) / 0.06) ** 2)) + np.exp(-(((t - 0.94) / 0.05) ** 2)))
    pose = stand()
    pose["at"] = (0, 0.78 * up - dip, 0)
    pose["pelvis"] = quat([1, 0, 0], -2 * np.pi * smooth((t - 0.14) / 0.72))
    pose["spine_02"] = euler(20 * tuck)
    pose["spine_03"] = euler(16 * tuck)
    pose["head"] = euler(18 * tuck)
    solved, _ = p.solve({k: pose[k] for k in ("at", "pelvis")})
    world = pose["pelvis"]
    for s, x in (("l", 1), ("r", -1)):
        ease = lambda a, b: np.array(a, float) * (1 - tuck) + np.array(b, float) * tuck
        pose[f"thigh_{s}"] = turn(world, ease((x * 0.08, -1, 0.10 + 1.2 * dip * 5), (x * 0.12, 0.35, 1)))
        pose[f"calf_{s}"] = turn(world, ease((x * 0.03, -1, -0.08 - 1.5 * dip * 5), (x * 0.02, -1, -0.35)))
        pose[f"foot_{s}"] = turn(world, ease((x * 0.1, -0.5, 1), (0, -1, 0.4)))
        pose[f"upperarm_{s}"] = turn(world, ease((x * 0.5, -1 + 1.6 * up * (1 - tuck), 0.2), (x * 0.25, -0.7, 0.8)))
        pose[f"lowerarm_{s}"] = turn(world, ease((x * 0.3, -1 + 1.6 * up * (1 - tuck), 0.4), (-x * 0.3, -0.6, 0.6)))
        pose[f"hand_{s}"] = pose[f"lowerarm_{s}"]
    return pose


def hang(p, t):
    """From the edge of something above him."""
    k = wave(t, 1)
    pose = {"at": (0.02 * k, 0, 0), "pelvis": euler(4, 0, 5 * k), "spine_01": euler(0, 0, -2 * k), "spine_02": euler(-4), "spine_03": euler(-4, 0, -3 * k), "neck_01": euler(4), "head": euler(12 + 6 * wave(t, 1, 0.2), -24 * wave(t, 1, 0.1), 7 * wave(t, 1, 0.4))}
    for s, x in (("l", 1), ("r", -1)):
        p.reach(pose, "arm", s, (x * 0.22, 2.06, 0.14), (x * 1, -0.2, -0.4))
        pose[f"hand_{s}"] = (x * 0.05, 1, 0.35)
        pose[f"fist_{s}"] = 1.1
        pose[f"thigh_{s}"] = (x * 0.06 + 0.10 * k, -1, 0.16 + 0.1 * wave(t, 1, 0.5 * (x > 0)))
        pose[f"calf_{s}"] = (x * 0.02 + 0.12 * k, -1, -0.30 - 0.1 * wave(t, 1, 0.5 * (x > 0)))
        pose[f"foot_{s}"] = (0.05 * x, -1, 0.55)
    return pose


def zen(p, t):
    """Cross-legged, a hand's width above the ground."""
    b = wave(t, 1)
    pose = {"at": (0, -0.74 + 0.02 * b, 0), "pelvis": euler(-4), "spine_01": euler(4), "spine_02": euler(2 - b), "spine_03": euler(-b), "neck_01": euler(6), "head": euler(13 + 2 * b, 0, 5 * wave(t, 1, 0.3))}
    for s, x in (("l", 1), ("r", -1)):
        pose[f"thigh_{s}"] = (x * 0.82, -0.28, 0.75)
        pose[f"calf_{s}"] = (-x * 1.0, -0.22 - 0.06 * x, 0.22 + 0.10 * x)
        pose[f"foot_{s}"] = (-x * 0.9, -0.1, 0.45)
        p.solve(pose)
        knee = p.place[f"calf_{s}"]
        p.reach(pose, "arm", s, knee + [-x * 0.03, 0.085, -0.03], (x * 1, -0.5, -0.5))
        pose[f"hand_{s}"] = (x * 0.25, 0.25, 1)
        pose[f"fist_{s}"] = 0.45
    return pose


def dizzy(p, t):
    a = 2 * np.pi * t
    pose = stand()
    pose["at"] = (0.05 * np.sin(a), -0.07 + 0.02 * np.cos(2 * a), 0.03 * np.cos(a))
    pose["spine_01"], pose["spine_02"], pose["spine_03"] = (euler(6 * np.cos(a), 0, 6 * np.sin(a)) for _ in range(3))
    pose["neck_01"], pose["head"] = euler(12 * np.cos(a + 0.6), 0, 12 * np.sin(a + 0.6)), euler(12 * np.cos(a + 0.9), 0, 14 * np.sin(a + 0.9))
    for s, x in (("l", 1), ("r", -1)):
        pose[f"upperarm_{s}"] = (x * (0.55 + 0.2 * np.sin(a)), -1, 0.1 * np.cos(a))
        pose[f"lowerarm_{s}"] = (x * 0.35, -1, 0.3 + 0.2 * np.sin(a + x))
        pose[f"hand_{s}"] = (x * 0.1, -1, 0.2)
        pose[f"fist_{s}"] = 0.1
    return legs(p, pose, (0.19, 0, 0.03), (-0.19, 0, -0.03))


def bars(p, t):
    """Both hands on the bars of his cage."""
    pose = stand(wave(t, 2) * 0.5, 0.5 * wave(t, 1))
    pose["at"] = (0.012 * wave(t, 1), -0.03, 0.03)
    pose["spine_02"], pose["spine_03"] = euler(4), euler(3)
    pose["head"] = euler(1 + 6 * wave(t, 2), 30 * wave(t, 1), 10 * wave(t, 1, 0.25))
    for s, x in (("l", 1), ("r", -1)):
        p.reach(pose, "arm", s, (x * 0.20, 1.38 + 0.02 * wave(t, 2), 0.34), (x * 1, -1, -0.1))
        pose[f"hand_{s}"] = (-x * 0.10, 0.55, 1)
        pose[f"fist_{s}"] = 1.15
    return legs(p, pose)


def crouch(p, t):
    """Lands, and looks up."""
    d = smooth(t / 0.12) * smooth((1 - t) / 0.55)
    pose = stand()
    pose["at"] = (0, -0.022 - 0.50 * d, -0.06 * d)
    pose["pelvis"], pose["spine_02"], pose["spine_03"], pose["head"] = euler(22 * d), euler(16 * d), euler(10 * d), euler(-36 * d, 20 * d, -6 * d)
    ease = lambda a, b: np.array(a, float) * (1 - d) + np.array(b, float) * d
    pose["upperarm_r"], pose["lowerarm_r"], pose["hand_r"] = ease((-0.34, -1, 0.02), (-0.35, -0.9, 0.55)), ease((-0.16, -1, 0.34), (0.05, -1, 0.15)), ease((-0.05, -1, 0.4), (0, -0.7, 0.7))
    pose["upperarm_l"], pose["lowerarm_l"], pose["hand_l"] = ease((0.34, -1, 0.02), (0.75, -0.15, -0.65)), ease((0.16, -1, 0.34), (0.55, 0.35, -0.75)), ease((0.05, -1, 0.4), (0.5, 0.3, -0.7))
    return legs(p, pose, (0.13 + 0.10 * d, 0, 0.02 + 0.16 * d), (-0.13 - 0.08 * d, 0.04 * d, -0.03 - 0.16 * d), 0.5)


MOVES = {
    "Idle": (idle, 4.0), "Talk": (talk, 4.0), "Think": (think, 4.0), "Wave": (greet, 2.4), "Jacks": (jacks, 1.1), "Pushups": (pushups, 1.5), "Spin": (spin, 2.0), "Throw": (throw, 1.3),
    "Run": (run, 0.62), "Flip": (flip, 1.1), "Hang": (hang, 2.6), "Zen": (zen, 4.0), "Dizzy": (dizzy, 1.6), "Bars": (bars, 4.0), "Land": (crouch, 1.0),
}


def all_moves(rig):
    poser = Poser(rig)
    out = []
    for name, (pose, seconds) in MOVES.items():
        frames = max(8, int(round(seconds * FPS)))
        times = np.linspace(0, seconds, frames + 1)
        turns, places = {}, []
        for t in times / seconds:
            local, at = poser.solve(pose(poser, t))
            for bone, q in local.items():
                q = q / np.linalg.norm(q)
                last = turns.setdefault(bone, [])
                last.append(-q if last and last[-1] @ q < 0 else q)
            places.append(at)
        # Bones that never move need no track, but they have to come back from other moves.
        kept = {b: np.array(v if np.ptp(np.array(v), axis=0).max() > 1e-4 else [v[0]] * len(times)) for b, v in turns.items()}
        out.append((name, times, kept, {"pelvis": np.array(places)}))
    return out
