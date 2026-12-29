"""owls.py와 deer.py가 함께 쓰는 .blend 제작 도구. 상자, 뼈, 동작을 dump_blend.py의 규칙에 맞게 만듭니다."""
import math
import os
import sys

import bpy
from mathutils import Euler, Matrix, Vector

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "blend")
FPS = 20


def linear(hex_color):
    channels = [int(hex_color[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return [c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4 for c in channels] + [1]


class Model:
    def __init__(self, name, scale, pivots, parents=None):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        self.name, self.unit, self.bones, self.pivots, self.count = name, scale / 16, {}, pivots, 0
        self.bone = "body"
        for bone, pivot in pivots.items():
            empty = bpy.data.objects.new(bone, None)
            empty.empty_display_size = .12
            # 게임 모델의 회전 순서와 같아서, 각도가 그대로 옮겨집니다.
            empty.rotation_mode = "XZY"
            bpy.context.collection.objects.link(empty)
            self.bones[bone] = empty
            if bone != "body":
                parent = (parents or {}).get(bone, "body")
                empty.parent = self.bones[parent]
                empty.location = (Vector(pivot) - Vector(pivots[parent])) * self.unit
        self.rest = {bone: empty.location.copy() for bone, empty in self.bones.items()}

    def on(self, bone):
        self.bone = bone
        return self

    def material(self, colors, glow):
        name = "_".join(c.lstrip("#") for c in colors) + ("_glow" if glow else "")
        material = bpy.data.materials.get(name)
        if material is None:
            material = bpy.data.materials.new(name)
            material["palette"] = ",".join(colors)
            material["glow"] = glow
            material.diffuse_color = linear(colors[0])
            material.use_nodes = True
            shader = next(n for n in material.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
            shader.inputs["Base Color"].default_value = linear(colors[0])
            shader.inputs["Roughness"].default_value = 1
            if glow:
                shader.inputs["Emission Color"].default_value = linear(colors[0])
                shader.inputs["Emission Strength"].default_value = .6
        return material

    def box(self, center, size, colors, rot=(0, 0, 0), glow=False, matrix=None):
        w, d, h = .5, .5, .5
        mesh = bpy.data.meshes.new("cube")
        mesh.from_pydata([(x, y, z) for x in (-w, w) for y in (-d, d) for z in (-h, h)], [],
                         [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)])
        mesh.materials.append(self.material(tuple(colors), glow))
        cube = bpy.data.objects.new(f"{self.bone}_{self.count:03d}", mesh)
        self.count += 1
        bpy.context.collection.objects.link(cube)
        cube.parent = self.bones[self.bone]
        cube.location = (Vector(center) - Vector(self.pivots[self.bone])) * self.unit
        cube.rotation_euler = (matrix.to_euler() if matrix else Euler([math.radians(a) for a in rot]))
        cube.scale = [v * self.unit for v in size]
        return self

    def beam(self, p, q, width, depth, colors, ext=0.0, glow=False):
        """두 점을 잇는 막대. 긴 쪽이 Z축입니다."""
        p, q = Vector(p), Vector(q)
        v = q - p
        z = v.normalized()
        x = Vector((0, -1, 0)).cross(z)
        x = x.normalized() if x.length > 1e-4 else Vector((1, 0, 0))
        matrix = Matrix((x, z.cross(x), z)).transposed()
        return self.box((p + q) / 2, (width, depth, v.length + ext), colors, glow=glow, matrix=matrix)

    def key(self, bone, frame, pos=None, rot=None, scale=None):
        empty = self.bones.get(bone)
        if empty is None:
            return
        if pos is not None:
            empty.location = self.rest[bone] + Vector(pos) * self.unit
            empty.keyframe_insert("location", frame=frame)
        if rot is not None:
            empty.rotation_euler = [math.radians(a) for a in rot]
            empty.keyframe_insert("rotation_euler", frame=frame)
        if scale is not None:
            empty.scale = (scale,) * 3
            empty.keyframe_insert("scale", frame=frame)

    def clip(self, name, loop, start, length):
        bpy.context.scene.timeline_markers.new(f"{name}:{loop}", frame=start)
        bpy.context.scene.timeline_markers.new(f"{name}:end", frame=start + length)
        # 동작마다 기본자세에서 시작하고 끝나야 앞뒤 동작이 섞이지 않습니다.
        for bone in self.bones:
            for frame in (start, start + length):
                self.key(bone, frame, (0, 0, 0), (0, 0, 0), 1)

    def sway(self, bone, start, length, channel, value, cycles=1, phase=0.0):
        steps = 8 * cycles
        for i in range(steps + 1):
            wave = math.sin(2 * math.pi * (i / 8 + phase))
            self.key(bone, start + length * i / steps, **{channel: value(wave)})

    def save(self):
        scene = bpy.context.scene
        for bone in self.bones:
            self.key(bone, 0, (0, 0, 0), (0, 0, 0), 1)
        scene.render.fps, scene.frame_start, scene.frame_end = FPS, 0, 140
        scene.frame_set(0)
        scene["model"] = self.name
        os.makedirs(OUT, exist_ok=True)
        bpy.context.preferences.filepaths.save_version = 0
        bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, self.name + ".blend"), compress=True)
        print(self.name, self.count, "cubes,", len(self.bones), "bones")


def build(make, stages):
    """(모델 이름, 단계, 크기)마다 원본을 만듭니다. 이미 있는 원본은 --force 없이는 덮어쓰지 않습니다."""
    arguments = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    for name, stage, scale in stages:
        if os.path.exists(os.path.join(OUT, name + ".blend")) and "--force" not in arguments:
            print(name, "이미 있어 건너뜁니다. 다시 만들려면 --force를 붙입니다.")
            continue
        make(name, stage, scale)
