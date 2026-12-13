#!/usr/bin/env python3
"""Build three local BetterModel variants from the converted 大肥鱼 V1.1 tower."""
import argparse
import base64
import io
import itertools
import struct
import subprocess
import hashlib
import json
import math
from pathlib import Path

SOURCE = "0dc13841e8d7814a8b0fd2b67aad62dc860d0caf88c413192e3544e852bf28c2"
JOINTS = {"Upbody", "UpperBody", "Head", "LeftArm", "RightArm", "LeftLeg", "RightLeg", "weiba"}


def rotation(v):
    x, y, z = map(math.radians, v)
    cx, cy, cz = map(math.cos, (x, y, z))
    sx, sy, sz = map(math.sin, (x, y, z))
    return [[cy*cz, sx*sy*cz-cx*sz, cx*sy*cz+sx*sz],
            [cy*sz, sx*sy*sz+cx*cz, cx*sy*sz-sx*cz],
            [-sy, sx*cy, cx*cy]]


def dot(a, b):
    return sum(x*y for x, y in zip(a, b))


def fold(cube, group):
    """Move a static cube into its parent without changing its world-space bind pose."""
    matrix = rotation(group["rotation"])
    delta = [a-b for a, b in zip(cube["origin"], group["origin"])]
    shift = [dot(row, delta)-offset for row, offset in zip(matrix, delta)]
    for key in ("from", "to", "origin"):
        cube[key] = [round(a+b, 7) for a, b in zip(cube[key], shift)]
    r = [[dot(row, col) for col in zip(*rotation(cube["rotation"]))] for row in matrix]
    y = math.atan2(-r[2][0], math.hypot(r[0][0], r[1][0]))
    x, z = math.atan2(r[2][1], r[2][2]), math.atan2(r[1][0], r[0][0])
    if abs(math.cos(y)) <= 1e-8:
        x, z = math.atan2(-r[1][2], r[1][1]), 0
    cube["rotation"] = [round(math.degrees(t), 7) for t in (x, y, z)]


# Blockbench UV order: top left, top right, bottom left on each outside face.
FACES = {
    "north": (6, 2, 4), "east": (7, 6, 5), "south": (3, 7, 1),
    "west": (2, 3, 0), "up": (2, 6, 3), "down": (1, 5, 0),
}


def bake_part(elements, parts, region):
    # Rasterize the source cubes including their original pivots and alpha-tested UVs.
    faces, vertices = [], []
    for cube in elements:
        offset, matrix = cube["origin"], rotation(cube["rotation"])
        corners = []
        for vertex in itertools.product(*zip(cube["from"], cube["to"])):
            local = [a-b for a, b in zip(vertex, offset)]
            corners.append(tuple(dot(row, local)+b for row, b in zip(matrix, offset)))
        vertices.extend(corners)
        for side, indices in FACES.items():
            uv = cube["faces"][side]["uv"]
            faces.append(([corners[i] for i in indices], [v/512 for v in uv]))

    lo = [min(axis) for axis in zip(*vertices)]
    hi = [max(axis) for axis in zip(*vertices)]
    parts.write(struct.pack(">I", len(faces)))
    for points, uv in faces:
        normalized = [(c-a)/max(.00001, b-a) for p in points for c, a, b in zip(p, lo, hi)]
        parts.write(struct.pack(">13d", *normalized, *uv))

    result = elements[0]
    result.update(rotation=[0, 0, 0], origin=[(x+y)/2 for x, y in zip(lo, hi)], to=hi)
    result["from"] = lo
    result["inflate"] = 0
    for i, side in enumerate(FACES):
        tile = 6*region+i
        u, v = (tile % 32)*64+2, (tile // 32)*64+2
        result["faces"][side] = dict(uv=[u, v, u+60, v+60], texture=0)
    return result


def sections_for(ids, cubes, name, low):
    # Split along the longest axis of the centres. Short pieces avoid projecting an
    # entire curved lock of hair onto the sides of one oversized rectangular volume.
    budgets = {"mawei": 5, "Head": 4, "UpperBody": 3, "Upbody": 2, "FrontSkirt": 3,
               "weiba6": 3, "RightForeArm": 2, "LeftForeArm": 2}
    limit = budgets.get(name, 1) if low else min(18, math.ceil(len(ids) / 12))
    centres = {k: [(x+y)/2 for x, y in zip(cubes[k]["from"], cubes[k]["to"])] for k in ids}

    def split(group, count):
        if count < 2 or len(group) < 4:
            yield group
            return
        spans = [max(axis)-min(axis) for axis in zip(*(centres[k] for k in group))]
        axis = spans.index(max(spans))
        ordered = sorted(group, key=lambda k: centres[k][axis])
        left = count // 2
        at = round(len(ordered) * left / count)
        yield from split(ordered[:at], left)
        yield from split(ordered[at:], count-left)

    yield from split(ids, limit)


def reduce_geometry(model, low):
    cubes = {e["uuid"]: e for e in model["elements"]}
    kept = set()
    regions = []
    parts = io.BytesIO()

    def visit(group):
        ids = [c for c in group["children"] if isinstance(c, str)]
        selected = []
        for child in group["children"]:
            if isinstance(child, dict):
                if child["name"] in {"EyesBlink", "LeftUpperLashRotation", "RightUpperLashRotation"}:
                    for ref in child["children"]:
                        fold(cubes[ref], child)
                        ids.append(ref)
                else:
                    selected.extend(visit(child))
        if ids:
            for section in sections_for(ids, cubes, group["name"], low):
                if section:
                    block = bake_part([cubes[k] for k in section], parts, len(regions))
                    regions.append(block)
                    selected.append(block["uuid"])
        if group["name"] == "Root" or not low and group["name"] in JOINTS:
            group["children"] = selected
            kept.add(group["uuid"])
            return [group]
        pivots = [ref for ref in selected if isinstance(ref, dict)]
        direct = [ref for ref in selected if isinstance(ref, str)]
        for ref in direct:
            fold(cubes[ref], group)
        if pivots:
            group["children"] = pivots
            direct.append(group)
        return direct

    visit(model["outliner"][0])
    atlas = model["textures"][0]
    image = base64.b64decode(atlas["source"].split(",")[1])
    data = struct.pack(">I", len(image)) + image + struct.pack(">I", len(regions)) + parts.getvalue()
    helper = Path(__file__).with_name("YsmFaceBaker.java")
    png = subprocess.run(["java", "-Djava.awt.headless=true", str(helper)],
                         input=data, stdout=subprocess.PIPE, check=True).stdout
    atlas.update(source="data:image/png;base64," + base64.b64encode(png).decode(),
                 width=2048, height=2048, uv_width=2048, uv_height=2048)
    model["resolution"] = dict(width=2048, height=2048)
    model["elements"] = regions
    model["animations"] = [a for a in model["animations"] if a["name"] != "idle"]
    for clip in model["animations"]:
        clip["animators"] = {k: v for k, v in clip["animators"].items() if k in kept}
    if low:
        root = model["outliner"][0]
        model["animations"] = [a for a in model["animations"] if a["name"] != "walk"]
        for clip in model["animations"]:
            tilt = {"attack": -9, "heal": 5, "skill": -14}[clip["name"]]
            clip["length"] = .35
            frames = keys([(0, 0), (.10, tilt), (.35, 0)])
            clip["animators"] = {root["uuid"]: dict(name="Root", type="bone", keyframes=frames)}


def keys(times):
    return [dict(channel="rotation", time=time, interpolation="linear",
                 data_points=[dict(x=x, y=0, z=0)]) for time, x in times]


def pulse(model):
    idle = next(a for a in model["animations"] if a["name"] == "idle")
    idle.update(loop="once", length=.8)
    tracks = {}
    for key, track in idle["animators"].items():
        name = track["name"]
        if name in {"EyesBlink", "LeftUpperLashRotation", "RightUpperLashRotation"}:
            track["keyframes"] = [f for f in track["keyframes"] if f["time"] <= .25]
        elif name in {"left_ears", "right_ears", "weiba"}:
            angle = 5 if name == "weiba" else -9
            track["keyframes"] = keys([(0, 0), (.2, angle), (.4, -angle/3), (.8, 0)])
        else:
            continue
        tracks[key] = track
    idle["animators"] = tracks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    raw = args.source.read_bytes()
    if hashlib.sha256(raw).hexdigest() != SOURCE:
        parser.error("This joint map requires the converted dafeiyu.bbmodel from the 26.3 test.")
    args.destination.mkdir(parents=True, exist_ok=True)
    for tier, limit in (("h", 1456), ("m", 280), ("l", 60)):
        model = json.loads(raw)
        if tier == "h":
            pulse(model)
        else:
            reduce_geometry(model, tier == "l")
        name = "dafeiyu_" + tier
        model["name"] = model["model_identifier"] = name
        model["credit"] += " Semion TD LOD " + tier + ", reduced idle, geometry and animation tracks."
        count = len(model["elements"])
        if not 0 < count <= limit:
            raise ValueError(f"{name}: {count} > {limit}")
        path = args.destination / (name + ".bbmodel")
        path.write_text(json.dumps(model, ensure_ascii=False, allow_nan=False, separators=(",", ":")), encoding="utf-8")
        print(path.name, count, "cubes")


if __name__ == "__main__":
    main()
