"""Builds the ninja: python build.py <MPFB data folder> <MakeHuman system assets> <folder with the drawing> <out.glb>

His looks come from the drawing on his model sheet: see shell.py. Only his proportions and his hands come from MakeHuman (CC0).
See README.md.
"""
import os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from PIL import Image
from body import Body
from glb import Glb
from human import Human
from kit import ink, joined, normals_of, shade
from moves import all_moves
from shell import Shell, tuck

BUILD = {
    "macrodetails/asian-male-young": 1.0,
    "macrodetails/universal-male-young-averagemuscle-averageweight": 0.6,
    "macrodetails/universal-male-young-averagemuscle-minweight": 0.4,
    "macrodetails/proportions/male-young-averagemuscle-averageweight-idealproportions": 0.9,
    "macrodetails/height/male-young-averagemuscle-averageweight-maxheight": 0.2,
}

# The app replaces all of them with its own. The picture is only there so that the engine keeps the places in the picture.
MATERIALS = ("toon", "ink", "face", "led", "shell")


class Rig:
    """Every bone points the same way at rest, so that a turn around x is always a nod."""

    def __init__(self, bones, names):
        self.bones, self.names = bones, names

    def add(self, name, parent, head, tail=None):
        self.bones[name] = dict(parent=parent, head=np.asarray(head, float), tail=np.asarray(head if tail is None else tail, float))
        self.names.append(name)


def materials(glb):
    dot = glb.image(Image.new("RGBA", (4, 4), (255, 255, 255, 255)))
    for name in MATERIALS:
        pbr = dict(baseColorFactor=[1, 1, 1, 1], metallicFactor=0.0, roughnessFactor=1.0)
        if name in ("face", "led", "shell"):
            pbr["baseColorTexture"] = dict(index=dot)
        glb.json["materials"].append(dict(name=name, pbrMetallicRoughness=pbr, doubleSided=name != "ink", **(dict(alphaMode="BLEND") if name == "led" else {})))
    return {n: i for i, n in enumerate(MATERIALS)}


def write(path, rig, groups, animations=()):
    glb = Glb("Omni Ninja model builder")
    ids = materials(glb)
    joints = {}
    for name in rig.names:
        bone = rig.bones[name]
        parent = bone["parent"]
        joints[name] = glb.node(name=name, translation=[float(x) for x in bone["head"] - (rig.bones[parent]["head"] if parent else 0)])
    for name in rig.names:
        parent = rig.bones[name]["parent"]
        if parent:
            glb.json["nodes"][joints[parent]].setdefault("children", []).append(joints[name])
    inverse = np.stack([np.concatenate([np.eye(4)[:3], [[*(-rig.bones[n]["head"]), 1]]]) for n in rig.names])
    glb.json["skins"].append(dict(name="ninja", joints=[joints[n] for n in rig.names], inverseBindMatrices=glb.accessor(inverse, "MAT4", "f4"), skeleton=joints[rig.names[0]]))
    roots = [joints[n] for n in rig.names if not rig.bones[n]["parent"]]
    counts = {}
    for group, parts in groups.items():
        parts = parts + [line for p in parts for line in ink(p)]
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
                JOINTS_0=glb.accessor(top, "VEC4", "u1", 34962), WEIGHTS_0=glb.accessor(share, "VEC4", "f4", 34962),
            )
            if material in ("toon", "shell"):
                attributes["COLOR_0"] = glb.accessor(np.round(np.clip(p.color, 0, 1) * 65535), "VEC4", "u2", 34962, normalized=True)
            if material in ("shell", "face", "led"):
                attributes["TEXCOORD_0"] = glb.accessor(p.uv, "VEC2", "f4", 34962)
            primitive = dict(attributes=attributes, indices=glb.accessor(p.tris.ravel(), "SCALAR", "u2" if len(p.pos) < 65535 else "u4", 34963), material=ids[material])
            if targets:
                primitive["targets"] = []
                for t in targets:
                    change = p.morphs.get(t, np.zeros_like(p.pos))
                    turn = normals_of(p.pos + change, p.tris) - normals_of(p.pos, p.tris) if np.abs(change).max() > 1e-6 else np.zeros_like(p.pos)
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
    if "-v" in sys.argv:
        print({p.name: sum(len(q.tris) for q in parts if q.name == p.name) for parts in groups.values() for p in parts})
    print("triangles", counts, sum(counts.values()), "| file", os.path.getsize(path) // 1024, "KB")


def ninja(data, system, art):
    """The bones and every piece of him."""
    human = Human(data, system)
    human.shape(BUILD)
    bones, names, matrix = human.skeleton()
    rig = Rig(bones, names)
    body = Body(human, rig, matrix)
    groups = {}
    groups["body"] = body.hands() + body.boots()
    groups["scarf"] = body.tails() + body.band_ends()
    groups["sword"] = body.sword()
    groups["star"] = body.throwing_star()
    shell = Shell(rig, os.path.join(art, "atlas.json"), os.path.join(art, "masks.npz"))
    groups["shell"] = shell.body() + shell.body(under=True) + shell.body(behind=True) + shell.heads()
    tuck([p for p in groups["body"] if p.name in ("boots", "shaft")], [p for p in groups["shell"] if p.name in ("shell", "shell_head")])
    shade(groups["sword"])
    for part in (p for parts in groups.values() for p in parts):
        part.weights = np.concatenate([part.weights, np.zeros((len(part.weights), len(rig.names) - part.weights.shape[1]))], 1)
    return rig, groups


def main(data, system, art, out):
    rig, groups = ninja(data, system, art)
    write(out, rig, groups, all_moves(rig))


if __name__ == "__main__":
    main(*sys.argv[1:5])
