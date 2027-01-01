"""Builds the ninja: python build.py <MPFB data folder> <MakeHuman system assets> <out.glb> [head]

The human under the cloth comes from MakeHuman (CC0). Everything he wears, and every picture on it but the skin and the eyes, is
computed here. See README.md.
"""
import os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from PIL import Image
import looks
from body import Body
from glb import Glb
from head import Head
from human import Human
from kit import joined, normals_of
from moves import all_moves

BUILD = {
    "macrodetails/asian-male-young": 0.55,
    "macrodetails/caucasian-male-young": 0.45,
    "macrodetails/universal-male-young-maxmuscle-averageweight": 0.70,
    "macrodetails/universal-male-young-averagemuscle-averageweight": 0.30,
    "macrodetails/proportions/male-young-maxmuscle-averageweight-idealproportions": 0.7,
    "macrodetails/height/male-young-maxmuscle-averageweight-maxheight": 0.25,
    "head/head-square": 0.35, "chin/chin-width-incr": 0.35, "chin/chin-bones-incr": 0.5, "chin/chin-prominent-incr": 0.35, "head/head-age-incr": 0.25,
    "forehead/forehead-nubian-incr": 0.2, "nose/nose-hump-incr": 0.25, "nose/nose-width2-incr": 0.2, "neck/neck-scale-horiz-incr": 0.3, "neck/neck-scale-depth-incr": 0.2,
    "cheek/l-cheek-bones-incr": 0.35, "cheek/r-cheek-bones-incr": 0.35, "cheek/l-cheek-volume-decr": 0.35, "cheek/r-cheek-volume-decr": 0.35,
}


class Rig:
    """Every bone points the same way at rest, so that a turn around x is always a nod."""

    def __init__(self, bones, names):
        self.bones, self.names = bones, names

    def add(self, name, parent, head, tail=None):
        self.bones[name] = dict(parent=parent, head=np.asarray(head, float), tail=np.asarray(head if tail is None else tail, float))
        self.names.append(name)


def srgb(image):
    a = np.asarray(image).astype(float) / 255
    return looks.picture(np.where(a <= 0.0031308, a * 12.92, 1.055 * np.maximum(a, 1e-9) ** (1 / 2.4) - 0.055))


def materials(glb, system, skin_box):
    def add(name, base=None, bumps=None, orm=None, factor=(1, 1, 1, 1), metal=None, rough=None, light=None, strength=1.0, mode=None, both=False, tile=1.0):
        pbr = dict(baseColorFactor=list(factor))
        if base is not None:
            pbr["baseColorTexture"] = dict(index=glb.image(base))
        if orm is not None:
            index = glb.image(orm)
            pbr["metallicRoughnessTexture"] = dict(index=index)
        pbr["metallicFactor"] = metal if metal is not None else (1.0 if orm is not None else 0.0)
        pbr["roughnessFactor"] = rough if rough is not None else 1.0
        m = dict(name=name, pbrMetallicRoughness=pbr)
        if orm is not None:
            m["occlusionTexture"] = dict(index=index)
        if bumps is not None:
            m["normalTexture"] = dict(index=glb.image(bumps, 92))
        if light is not None:
            m["emissiveFactor"] = list(light)
        if mode:
            m["alphaMode"] = mode
        if both:
            m["doubleSided"] = True
        glb.json["materials"].append(m)
        return len(glb.json["materials"]) - 1

    ids = {}
    c, n, r = looks.cloth()
    ids["cloth"] = add("cloth", srgb(c), n, r, both=True)
    ids["wrap"] = len(glb.json["materials"])
    glb.json["materials"].append({**glb.json["materials"][ids["cloth"]], "name": "wrap", "pbrMetallicRoughness": {**glb.json["materials"][ids["cloth"]]["pbrMetallicRoughness"], "baseColorFactor": [1.0, 1.0, 1.0, 1]}})
    ids["glove"] = len(glb.json["materials"])
    glb.json["materials"].append({**glb.json["materials"][ids["cloth"]], "name": "glove", "pbrMetallicRoughness": {**glb.json["materials"][ids["cloth"]]["pbrMetallicRoughness"], "baseColorFactor": [0.35, 0.36, 0.4, 1]}})
    ids["leather"] = add("leather", factor=(0.012, 0.012, 0.014, 1), rough=0.42, both=True)
    c, n, r = looks.forged_carbon()
    ids["carbon"] = add("carbon", srgb(c), n, r, both=True)
    c, n, r = looks.steel()
    ids["steel"] = add("steel", srgb(c), n, r, both=True)
    ids["dark_steel"] = len(glb.json["materials"])
    glb.json["materials"].append({**glb.json["materials"][ids["steel"]], "name": "dark_steel", "pbrMetallicRoughness": {**glb.json["materials"][ids["steel"]]["pbrMetallicRoughness"], "baseColorFactor": [0.16, 0.17, 0.19, 1]}})
    c, n, r = looks.scarf()
    ids["scarf"] = add("scarf", srgb(c), n, r, both=True)
    c, n, r = looks.skin(os.path.join(system, "skins/middleage_asian_male/middleage_lightskinned_male_diffuse2.png"), skin_box)
    ids["skin"] = add("skin", c, n, r)
    ids["gums"] = add("gums", factor=(0.22, 0.03, 0.03, 1), rough=0.45, both=True)
    eye, glow = looks.eye(os.path.join(system, "eyes/materials/brown_eye.png"))
    ids["eye"] = add("eye", eye, rough=0.12, light=(0.15, 1.0, 0.45))
    glb.json["materials"][ids["eye"]]["emissiveTexture"] = dict(index=glb.image(glow))
    ids["teeth"] = add("teeth", Image.open(os.path.join(system, "teeth/teeth_shape01/teeth.png")).convert("RGB").resize((256, 256)), rough=0.28)
    ids["tongue"] = add("tongue", Image.open(os.path.join(system, "tongue/tongue01/tongue01_diffuse.png")).convert("RGB").resize((256, 256)), rough=0.4)
    ids["brows"] = add("brows", Image.open(os.path.join(system, "eyebrows/eyebrow012/eyebrow012.png")).convert("RGBA").resize((512, 512)), factor=(0.25, 0.2, 0.18, 1), rough=0.8, mode="BLEND", both=True)
    ids["lashes"] = add("lashes", Image.open(os.path.join(system, "eyelashes/eyelashes02/eyelashes02.png")).convert("RGBA").resize((512, 512)), factor=(0.1, 0.1, 0.1, 1), rough=0.8, mode="BLEND", both=True)
    ids["neon"] = add("neon", factor=(0.02, 0.05, 0.035, 1), rough=0.5, light=(0.18, 1.0, 0.45))
    return ids


def write(path, rig, groups, system, skin_box, animations=()):
    glb = Glb("Omni Ninja model builder")
    ids = materials(glb, system, skin_box)
    joints = {}
    for name in rig.names:
        bone = rig.bones[name]
        parent = bone["parent"]
        at = bone["head"] - (rig.bones[parent]["head"] if parent else 0)
        joints[name] = glb.node(name=name, translation=[float(x) for x in at])
    for name in rig.names:
        parent = rig.bones[name]["parent"]
        if parent:
            glb.json["nodes"][joints[parent]].setdefault("children", []).append(joints[name])
    inverse = np.stack([np.concatenate([np.eye(4)[:3], [[*(-rig.bones[n]["head"]), 1]]]) for n in rig.names])
    glb.json["skins"].append(dict(name="ninja", joints=[joints[n] for n in rig.names], inverseBindMatrices=glb.accessor(inverse, "MAT4", "f4"), skeleton=joints[rig.names[0]]))
    roots = [joints[n] for n in rig.names if not rig.bones[n]["parent"]]
    counts = {}
    for group, parts in groups.items():
        primitives, targets = [], sorted({k for p in parts for k in p.morphs})
        for material in dict.fromkeys(p.material for p in parts):
            p = joined(group, material, [x for x in parts if x.material == material])
            counts[group] = counts.get(group, 0) + len(p.tris)
            weights = p.weights / np.maximum(p.weights.sum(1, keepdims=True), 1e-9)
            top = np.argsort(-weights, axis=1)[:, :4]
            share = np.take_along_axis(weights, top, 1)
            share = share / share.sum(1, keepdims=True)
            attributes = dict(
                POSITION=glb.accessor(p.pos, "VEC3", "f4", 34962, bounds=True), NORMAL=glb.accessor(p.normals, "VEC3", "f4", 34962),
                TEXCOORD_0=glb.accessor(p.uv, "VEC2", "f4", 34962), JOINTS_0=glb.accessor(top, "VEC4", "u1", 34962), WEIGHTS_0=glb.accessor(share, "VEC4", "f4", 34962),
            )
            primitive = dict(attributes=attributes, indices=glb.accessor(p.tris.ravel(), "SCALAR", "u2" if len(p.pos) < 65535 else "u4", 34963), material=ids[material])
            if targets:
                primitive["targets"] = []
                for t in targets:
                    change = p.morphs.get(t, np.zeros_like(p.pos))
                    turn = normals_of(p.pos + change, p.tris) - p.normals if np.abs(change).max() > 1e-6 else np.zeros_like(p.pos)
                    primitive["targets"].append(dict(POSITION=glb.accessor(change, "VEC3", "f4", 34962, bounds=True), NORMAL=glb.accessor(turn, "VEC3", "f4", 34962)))
            primitives.append(primitive)
        mesh = dict(name=group, primitives=primitives)
        if targets:
            mesh["weights"], mesh["extras"] = [0.0] * len(targets), dict(targetNames=targets)
        glb.json["meshes"].append(mesh)
        roots.append(glb.node(name=group, mesh=len(glb.json["meshes"]) - 1, skin=0))
    for name, times, turns, moves in animations:
        channels, samplers, clock = [], [], glb.accessor(times, "SCALAR", "f4", bounds=True)
        for bone, values in turns.items():
            samplers.append(dict(input=clock, output=glb.accessor(values, "VEC4", "f4"), interpolation="LINEAR"))
            channels.append(dict(sampler=len(samplers) - 1, target=dict(node=joints[bone], path="rotation")))
        for bone, values in moves.items():
            samplers.append(dict(input=clock, output=glb.accessor(values, "VEC3", "f4"), interpolation="LINEAR"))
            channels.append(dict(sampler=len(samplers) - 1, target=dict(node=joints[bone], path="translation")))
        glb.json["animations"].append(dict(name=name, channels=channels, samplers=samplers))
    glb.json["scenes"][0]["nodes"] = roots
    glb.save(path)
    print("triangles", counts, sum(counts.values()), "| file", os.path.getsize(path) // 1024, "KB")


def ninja(data, system, only=None):
    """The bones and every piece of him."""
    human = Human(data, system)
    human.shape(BUILD)
    bones, names, matrix = human.skeleton()
    rig = Rig(bones, names)
    for side, letter in ((1, "l"), (-1, "r")):
        ids = sorted({c[0] for f in human.groups[f"helper-{letter}-eye"] for c in f})
        rig.add(f"eye_{letter}", "head", human.verts[ids].mean(0))
    matrix = np.concatenate([matrix, np.zeros((len(matrix), len(rig.names) - matrix.shape[1]))], 1)
    head = Head(human, rig, matrix)
    face = head.face() + head.eyes() + head.mouth_parts() + head.hair()
    hood = head.hood()
    mask, seam = head.mask()
    band, plate = head.headband()
    groups = dict(face=face, hood=hood + band + plate, mask_up=mask + seam)
    if only != "head":
        body = Body(human, rig, matrix, head)
        guards, lights = body.guards()
        sash, pouches = body.belt()
        armour = body.chest() + body.shoulders() + guards
        groups["body"] = body.suit() + body.wraps() + body.jacket() + sash + pouches + body.boots() + armour + lights + body.sword()
        groups["scarf"] = body.scarf() + body.band_ends()
        groups["mask_down"] = body.bunched_mask()
        groups["star"] = body.throwing_star()
        for part in (p for parts in groups.values() for p in parts):
            part.weights = np.concatenate([part.weights, np.zeros((len(part.weights), len(rig.names) - part.weights.shape[1]))], 1)
    return rig, groups, head.skin_box


def main(data, system, out, only=None):
    rig, groups, skin_box = ninja(data, system, only)
    write(out, rig, groups, system, skin_box, all_moves(rig) if only != "head" else ())


if __name__ == "__main__":
    main(*sys.argv[1:])
