"""The human under the ninja: MakeHuman's base mesh (CC0), its shapes, its skeleton and the things in its mouth."""
import gzip, json, os
import numpy as np


class Human:
    """Positions are in metres, y is up and the face looks along z. The ninja's left is on the side of +x."""

    def __init__(self, data, system):
        self.data, self.system = data, system
        self.verts, self.uvs, self.groups = self._obj(os.path.join(data, "3dobjs/base.obj"))
        self.raw = self.verts.copy()

    @staticmethod
    def _obj(path):
        verts, uvs, groups, now = [], [], {}, "all"
        for line in open(path):
            part = line.split()
            if not part:
                continue
            if part[0] == "v":
                verts.append([float(x) for x in part[1:4]])
            elif part[0] == "vt":
                uvs.append([float(x) for x in part[1:3]])
            elif part[0] == "g":
                now = part[1]
            elif part[0] == "f":
                corners = [tuple(int(x) - 1 if x else -1 for x in (c.split("/") + [""])[:2]) for c in part[1:]]
                groups.setdefault(now, []).append(corners)
        return np.array(verts), np.array(uvs), groups

    def target(self, name):
        """The change of every vertex for one of MakeHuman's shapes, in its own unit of ten centimetres."""
        out = np.zeros_like(self.raw)
        with gzip.open(os.path.join(self.data, "targets", name + ".target.gz"), "rt") as f:
            for line in f:
                part = line.split()
                if len(part) == 4 and part[0][0] != "#":
                    out[int(part[0])] = [float(x) for x in part[1:]]
        return out

    def shape(self, mix):
        for name, weight in mix.items():
            self.raw = self.raw + weight * self.target(name)
        self.height = self.raw[:, 1]
        body = sorted({c[0] for f in self.groups["body"] for c in f})
        self.floor = self.raw[body, 1].min()
        self.verts = self.metres(self.raw)

    def metres(self, raw):
        return (raw - [0, self.floor, 0]) * 0.1

    def expression(self, mix, race):
        """A face, as the change of every vertex in metres."""
        out = np.zeros_like(self.raw)
        for name, weight in mix.items():
            for kind, share in race.items():
                out += weight * share * self.target(f"expression/units/{kind}/{name}")
        return out * 0.1

    def joint(self, name):
        return self.verts[sorted({c[0] for f in self.groups[name] for c in f})].mean(axis=0)

    def skeleton(self, name="game_engine"):
        """Bones with their heads, and how much each bone moves each vertex."""
        rig = json.load(open(os.path.join(self.data, f"rigs/standard/rig.{name}.json")))
        rig = rig.get("bones", rig)
        weights = json.load(open(os.path.join(self.data, f"rigs/standard/weights.{name}.json")))["weights"]

        def place(end):
            if end["strategy"] == "CUBE":
                return self.joint(end["cube_name"])
            picks = end.get("vertex_indices") or [end["vertex_index"]]
            return self.verts[picks].mean(axis=0)

        bones = {k: dict(parent=b["parent"], head=place(b["head"]), tail=place(b["tail"])) for k, b in rig.items()}
        names = list(bones)
        matrix = np.zeros((len(self.raw), len(names)))
        for bone, pairs in weights.items():
            if bone in bones:
                for vertex, weight in pairs:
                    matrix[vertex, names.index(bone)] = weight
        return bones, names, matrix

    def worn(self, kind, name):
        """Something from MakeHuman's wardrobe, such as the teeth, and the rule by which it follows the body."""
        folder = os.path.join(self.system, kind, name)
        rule = next(f for f in os.listdir(folder) if f.endswith(".mhclo"))
        scale, rows, obj, on = [None] * 3, [], None, False
        for line in open(os.path.join(folder, rule)):
            part = line.split()
            if not part:
                continue
            if part[0] == "obj_file":
                obj = part[1]
            elif part[0] in ("x_scale", "y_scale", "z_scale"):
                scale["xyz".index(part[0][0])] = (int(part[1]), int(part[2]), float(part[3]))
            elif part[0] == "verts":
                on = True
            elif on and part[0][0].isdigit():
                rows.append([float(x) for x in part])
            elif on and not part[0][0].isdigit() and rows:
                break
        verts, uvs, groups = self._obj(os.path.join(folder, obj))
        faces = [f for g in groups.values() for f in g]
        rows = [r if len(r) == 9 else [r[0], r[0], r[0], 1, 0, 0, 0, 0, 0] for r in rows]
        return dict(rows=np.array(rows), scale=scale, uvs=uvs, faces=faces)

    def wear(self, thing, raw):
        rows, scale = thing["rows"], thing["scale"]
        size = np.array([abs(raw[a, i] - raw[b, i]) / d for i, (a, b, d) in enumerate(scale)])
        picks = rows[:, :3].astype(int)
        place = sum(raw[picks[:, k]] * rows[:, 3 + k : 4 + k] for k in range(3))
        return self.metres(place + rows[:, 6:9] * size)
