"""Writes the finished ninja as one binary glTF file."""
import io, json, struct
import numpy as np


class Glb:
    def __init__(self, generator):
        self.json = dict(asset=dict(version="2.0", generator=generator), scene=0, scenes=[dict(nodes=[])], nodes=[], meshes=[], materials=[],
                         accessors=[], bufferViews=[], buffers=[], skins=[], animations=[], textures=[], images=[], samplers=[dict(magFilter=9729, minFilter=9987, wrapS=10497, wrapT=10497)])
        self.data = bytearray()

    def view(self, raw, target=None):
        while len(self.data) % 4:
            self.data.append(0)
        v = dict(buffer=0, byteOffset=len(self.data), byteLength=len(raw))
        if target:
            v["target"] = target
        self.data += raw
        self.json["bufferViews"].append(v)
        return len(self.json["bufferViews"]) - 1

    def accessor(self, array, kind, dtype, target=None, bounds=False, normalized=False):
        array = np.asarray(array).astype(dtype)
        code = {np.dtype("f4"): 5126, np.dtype("u2"): 5123, np.dtype("u4"): 5125, np.dtype("u1"): 5121, np.dtype("i2"): 5122, np.dtype("i1"): 5120}[np.dtype(dtype)]
        a = dict(bufferView=self.view(array.tobytes(), target), componentType=code, count=len(array), type=kind)
        if normalized:
            a["normalized"] = True
        if bounds:
            flat = array.reshape(len(array), -1)
            a["min"], a["max"] = [float(x) for x in flat.min(0)], [float(x) for x in flat.max(0)]
        self.json["accessors"].append(a)
        return len(self.json["accessors"]) - 1

    def image(self, picture, quality=88):
        buf = io.BytesIO()
        has_alpha = picture.mode == "RGBA"
        picture.save(buf, "PNG", optimize=True) if has_alpha else picture.convert("RGB").save(buf, "JPEG", quality=quality)
        self.json["images"].append(dict(bufferView=self.view(buf.getvalue()), mimeType="image/png" if has_alpha else "image/jpeg"))
        self.json["textures"].append(dict(source=len(self.json["images"]) - 1, sampler=0))
        return len(self.json["textures"]) - 1

    def node(self, **what):
        self.json["nodes"].append(what)
        return len(self.json["nodes"]) - 1

    def save(self, path):
        doc = {k: v for k, v in self.json.items() if v not in ([], {})}
        doc["buffers"] = [dict(byteLength=len(self.data))]
        text = json.dumps(doc, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        data = bytes(self.data) + b"\0" * (-len(self.data) % 4)
        with open(path, "wb") as f:
            f.write(struct.pack("<III", 0x46546C67, 2, 12 + 8 + len(text) + 8 + len(data)))
            f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
            f.write(struct.pack("<II", len(data), 0x004E4942) + data)
