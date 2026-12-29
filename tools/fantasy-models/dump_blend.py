"""blend-to-bbmodel.mjs가 Blender 안에서 실행하는 부분. .blend의 상자, 뼈, 동작을 JSON으로 씁니다.

    규칙: 모델은 상자(점 8개)로만 만들고, 뼈는 Empty이며 맨 위 뼈의 이름은 body입니다.
    동작은 타임라인 마커 "이름:loop"(또는 once)와 "이름:end" 사이이고, 0프레임은 기본자세입니다.
"""
import json
import math
import sys

import bpy
from mathutils import Matrix, Vector

PX = 16
# 게임 축 (x, y, z) = Blender 축 (-X, Z, Y). 자기 자신이 역행렬입니다.
AXES = Matrix(((-1, 0, 0), (0, 0, 1), (0, 1, 0)))
scene = bpy.context.scene


def fail(message):
    print("모델 오류:", message)
    sys.exit(1)


def to_game(vector):
    return [v * PX for v in AXES @ Vector(vector)]


def hex_color(color):
    encode = lambda c: 12.92 * c if c <= .0031308 else 1.055 * c ** (1 / 2.4) - .055
    return "#" + "".join(f"{round(max(0, min(1, encode(c))) * 255):02x}" for c in color[:3])


def surface(cube):
    """팔레트를 적지 않은 재질은 기본 색 하나로 씁니다."""
    material = cube.active_material
    if material is None:
        fail(f"{cube.name}에 재질이 없습니다.")
    shader = next((n for n in material.node_tree.nodes if n.type == "BSDF_PRINCIPLED"), None) if material.node_tree else None
    color = shader.inputs["Base Color"].default_value if shader else material.diffuse_color
    base = hex_color(color)
    palette = material.get("palette", "").split(",") if material.get("palette") else [base]
    # Blender에서 색을 바꿨다면 바꾼 색이 우선입니다.
    if palette[0].lower() != base:
        palette = [base]
    glow = bool(shader and shader.inputs["Emission Strength"].default_value > 0) or bool(material.get("glow", False) and not shader)
    return palette, glow


def evaluate(frame):
    scene.frame_set(int(frame), subframe=frame - int(frame))
    bpy.context.view_layer.update()


evaluate(0)
bones = [o for o in scene.objects if o.type == "EMPTY"]
names = {o.name for o in bones}
if "body" not in names:
    fail("body라는 Empty가 없습니다.")
for bone in bones:
    if bone.rotation_mode != "XZY":
        fail(f"{bone.name}의 회전 순서가 XZY가 아닙니다.")
    if max(abs(a) for a in bone.rotation_euler) > 1e-4 or max(abs(s - 1) for s in bone.scale) > 1e-4:
        fail(f"{bone.name}은 0프레임에서 회전 0, 크기 1이어야 합니다.")
rest = {bone.name: bone.location.copy() for bone in bones}

boxes = []
for cube in sorted((o for o in scene.objects if o.type == "MESH" and not o.hide_render), key=lambda o: o.name):
    if len(cube.data.vertices) != 8:
        fail(f"{cube.name}은 상자가 아닙니다. 점이 {len(cube.data.vertices)}개입니다.")
    if cube.parent is None or cube.parent.name not in names:
        fail(f"{cube.name}이 뼈(Empty) 아래에 있지 않습니다.")
    corners = [Vector(c) for c in cube.bound_box]
    low, high = Vector([min(c[i] for c in corners) for i in range(3)]), Vector([max(c[i] for c in corners) for i in range(3)])
    rotation, scale = cube.matrix_world.to_quaternion().to_matrix(), cube.matrix_world.to_scale()
    size = [abs((high[i] - low[i]) * scale[i]) * PX for i in range(3)]
    palette, glow = surface(cube)
    boxes.append(dict(center=to_game(cube.matrix_world @ ((low + high) / 2)), size=[size[0], size[2], size[1]],
                      matrix=[list(row) for row in AXES @ rotation @ AXES], bone=cube.parent.name, colors=palette, glow=glow))


def simplify(frames):
    """앞뒤를 직선으로 이어도 같은 중간 값은 뺍니다."""
    kept = [frames[0]]
    for index in range(1, len(frames) - 1):
        a, b, c = kept[-1], frames[index], frames[index + 1]
        part = (b[0] - a[0]) / (c[0] - a[0])
        if any(abs(a[i] + (c[i] - a[i]) * part - b[i]) > .012 for i in (1, 2, 3)):
            kept.append(b)
    return kept + [frames[-1]]


markers = {m.name: m.frame for m in scene.timeline_markers}
clips = {}
for marker, start in sorted(markers.items(), key=lambda item: item[1]):
    name, kind = marker.rsplit(":", 1)
    if kind == "end":
        continue
    if f"{name}:end" not in markers:
        fail(f"{name} 동작의 끝 마커가 없습니다.")
    end = markers[f"{name}:end"]
    tracks = {bone.name: dict(rotation=[], position=[], scale=[]) for bone in bones}
    for frame in range(start, end + 1):
        evaluate(frame)
        time = (frame - start) / scene.render.fps
        for bone in bones:
            rx, ry, rz = (math.degrees(a) for a in bone.rotation_euler)
            tracks[bone.name]["rotation"].append([time, -rx, rz, ry])
            tracks[bone.name]["position"].append([time, *to_game(bone.location - rest[bone.name])])
            tracks[bone.name]["scale"].append([time, bone.scale[0], bone.scale[2], bone.scale[1]])
    idle = dict(rotation=0, position=0, scale=1)
    moving = {bone: {channel: simplify(frames) for channel, frames in channels.items()
                     if any(abs(v - idle[channel]) > 1e-3 for f in frames for v in f[1:])} for bone, channels in tracks.items()}
    clips[name] = [kind, (end - start) / scene.render.fps, {bone: channels for bone, channels in moving.items() if channels}]

evaluate(0)
model = dict(name=scene.get("model") or bpy.path.basename(bpy.data.filepath).removesuffix(".blend"), boxes=boxes, clips=clips,
             pivots={"body": to_game(next(b for b in bones if b.name == "body").matrix_world.translation),
                     **{b.name: to_game(b.matrix_world.translation) for b in bones if b.name != "body"}},
             parents={b.name: b.parent.name for b in bones if b.parent})
with open(sys.argv[sys.argv.index("--") + 1], "w", encoding="utf-8") as file:
    json.dump(model, file)
