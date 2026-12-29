"""판타지 빌더의 사슴 3단계 .blend 원본을 처음 만듭니다. 저장소 루트에서 실행합니다.

    blender -b --factory-startup --python-exit-code 1 -P tools/fantasy-models/deer.py -- [--force]

만든 뒤에는 .blend가 원본입니다. 게임용 모델은 blend-to-bbmodel.mjs로 변환합니다.
단위는 1칸 = 1m = 16px, 앞은 -Y입니다. 네 뿔은 여명(노랑), 황혼(보라), 황금(금색), 암흑(빨강)입니다.
"""
import math
import os
import sys

from mathutils import Vector

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blend_model import Model, build

COATS = {
    1: dict(coat=("#b97a42", "#b0713a", "#c4864d"), deep=("#8d572b", "#835026"), belly=("#f4e3c0", "#ead5ab"),
            mane=("#6f9a45", "#7fae50", "#638b3c"), hoof=("#4b3020", "#40281a"), spot=("#fff0cf",), bark=("#7a5636", "#6d4b2e")),
    2: dict(coat=("#4d8fa8", "#46859e", "#579bb3"), deep=("#2d6079", "#28566d"), belly=("#d9f2ef", "#c3e6e5"),
            mane=("#8fe3e6", "#a9f0ee", "#79d3da"), hoof=("#1d3d50", "#183445"), spot=("#a8fbff",), bark=("#c9dcd6", "#b7cec8")),
    3: dict(coat=("#f3f1f0", "#eae7e8", "#fbfaf8"), deep=("#d3ced6", "#c8c2cc"), belly=("#ffffff", "#f6f4f4"),
            mane=("#ffffff", "#f1eff2", "#e6e3e8"), hoof=("#4a444c", "#3d3840"), spot=("#7df3ff", "#a5f8ff"), bark=("#2f2830", "#3a313b")),
}
# 뿔: (뼈, 왼쪽 -1 / 오른쪽 1, 앞쪽인지, 색)
HORNS = (
    ("horn_dawn", -1, True, ("#fff08a", "#fff6b8")),
    ("horn_dusk", 1, True, ("#a66bff", "#bd8dff")),
    ("horn_golden", -1, False, ("#ffb01f", "#ffc04a")),
    ("horn_dark", 1, False, ("#e8323c", "#ff4d52")),
)
DARK, WHITE, LEAF, PETAL = ("#1a1526",), ("#ffffff", "#f4f4ff"), ("#5f9c4a", "#6fb056"), ("#ffb4d6", "#ff9cc8")
METAL, METAL_DARK, METAL_LIGHT = ("#8b8489", "#9a9296", "#7b7479"), ("#544c53", "#484047"), ("#c9bfb6", "#bbb0a7")
# 아르고스의 뿔은 짙은 몸통에 같은 계열의 밝은 문양이 흐릅니다.
ARGOS_HORNS = {
    "horn_dawn": (("#f0d75c", "#e6ca48"), ("#fffbd2", "#ffffff")),
    "horn_dusk": (("#8c57ea", "#7d49da"), ("#d5b0ff", "#e4caff")),
    "horn_golden": (("#d98a12", "#c97b0a"), ("#ffd95e", "#ffe68c")),
    "horn_dark": (("#c5202f", "#b01826"), ("#ff7466", "#ff9484")),
}


def leg(m, bone, x, y, c, stage, front):
    m.on(bone)
    m.box((x, y, 11.4), (2.9, 3.6 if front else 4.4, 5.4), c["coat"])
    m.box((x, y + (0 if front else .7), 6.6), (2, 2.2, 6), c["coat"])
    m.box((x, y + (0 if front else .3), 2.9), (1.7, 1.9, 3.6), c["deep"])
    m.box((x, y - .2, .75), (2.2, 2.8, 1.5), c["hoof"])
    if stage >= 2:
        m.box((x, y + (0 if front else .4), 4.9), (2.5, 2.7, .8), c["mane"] if stage == 2 else METAL, glow=stage == 2)
    if stage == 3:
        m.box((x, y - (1.1 if front else .8), 3.2), (1.5, .8, 3.4), METAL_DARK)
        for side in (-1, 1):
            m.box((x + side * 1.3, y + .9, 1.9), (.8, 1.6, 2.4), c["mane"], rot=(12, 0, 0))


def horn(m, bone, side, front, colors, stage, c):
    m.on(bone)
    at = lambda x, y, z: Vector((side * x, y, z))
    if stage == 3:
        return argos_horn(m, at, front, *ARGOS_HORNS[bone], c["bark"])
    root = at(1.5, -12.6, 32) if front else at(1.9, -10.3, 32)
    if stage == 1:
        points = [root, at(2.5, -13.4, 35), at(3.5, -14.2, 37.6)] if front else [root, at(3.6, -9, 34.6), at(5.4, -7.8, 36.6)]
        tines = []
    else:
        points = ([root, at(3.4, -14.2, 35.6), at(5.2, -15.6, 39.6), at(4.7, -16.4, 43.4)] if front
                  else [root, at(5, -8.8, 35), at(9.4, -6.8, 38.6), at(10.8, -6, 44)])
        tines = [(1, at(5.8, -16.6, 36.6)), (2, at(7.4, -16.2, 42))] if front else [(1, at(6.2, -6.4, 39.2)), (2, at(12.8, -5.6, 40.4)), (2, at(8.6, -4.8, 43))]
    thick = (1.5, 1.9)[stage - 1]
    for i, (p, q) in enumerate(zip(points, points[1:])):
        width = thick * (1 - .16 * i)
        m.beam(p, q, width, width * .96, c["bark"] if i == 0 else colors, ext=.6, glow=i > 0)
    for index, tip in tines:
        m.beam(points[index], tip, thick * .6, thick * .56, colors, ext=.3, glow=True)
    m.box(points[-1], (thick * .95, thick * .9, thick * .95), colors, rot=(0, 45, 0), glow=True)


def curve(m, points, widths, colors, root=None):
    """갈수록 가늘어지는 뿔 줄기. 처음 한 마디는 짙은 뿌리입니다."""
    for i, (p, q) in enumerate(zip(points, points[1:])):
        w = widths[i]
        m.beam(p, q, w, w * .8 + .03 * i, root if root and i == 0 else colors, ext=w * .42)


def argos_horn(m, at, front, colors, rune, bark):
    if front:
        # 이마에서 곧게 솟는 안쪽 뿔
        points = [at(1.5, -12.3, 32.6), at(4, -12.7, 36), at(5.7, -12.8, 40.2), at(4.7, -12.7, 44.8), at(5.9, -12.5, 49)]
        curve(m, points, (2.8, 2.5, 2, 1.3), colors, bark)
        for p, q in zip(points[1:], points[2:]):
            m.beam(p + Vector((0, -1.05, 0)), q + Vector((0, -.8, 0)), .7, .6, rune, glow=True)
        return
    # 옆으로 길게 뻗다가 위로 말려 올라가는 큰 뿔
    main = [at(2, -10.6, 32.6), at(6.4, -10.5, 35), at(11.4, -10.4, 34.8), at(16.6, -10.2, 35.8), at(20.4, -10, 39),
            at(21.6, -9.9, 43.6), at(19.8, -9.8, 48), at(20.2, -9.7, 52), at(22.4, -9.6, 55.2)]
    curve(m, main, (4.4, 4.8, 4.8, 4.3, 3.6, 2.9, 2.1, 1.3), colors, bark)
    # 아래로 흘러내리는 갈래와 바깥으로 뻗은 가시
    curve(m, [at(8.6, -10, 33.6), at(12.6, -9.6, 30.8), at(16.4, -9.3, 30.6), at(19, -9.2, 32)], (2.7, 2.1, 1.2), colors, bark)
    curve(m, [at(15.4, -9.8, 34.4), at(20.4, -9.4, 33.6), at(24.8, -9.2, 35), at(27.2, -9.1, 37.4)], (2.6, 1.9, 1.1), colors)
    curve(m, [at(21.4, -9.7, 42), at(24.4, -9.5, 44.4), at(25.2, -9.4, 47.6)], (1.7, 1), colors)
    # 안쪽으로 감기는 소용돌이
    swirl = [at(16.4, -10.3, 37.2), at(14.7, -10.4, 40), at(15.4, -10.5, 43), at(17.8, -10.5, 43.2), at(18.4, -10.5, 41), at(17, -10.5, 40.2)]
    curve(m, swirl, (2.4, 2, 1.6, 1.2, .9), colors)
    # 앞면을 따라 흐르는 문양
    for i, (p, q) in enumerate(zip(main[1:7], main[2:8])):
        lift = Vector((0, -(4.8, 4.8, 4.3, 3.6, 2.9, 2.1)[i] * .4 - .25, 0))
        m.beam(p + lift, q + lift, .75, .6, rune, ext=.15, glow=True)
    for p, q in zip(swirl, swirl[1:]):
        m.beam(p + Vector((0, -1.05, 0)), q + Vector((0, -.95, 0)), .6, .6, rune, glow=True)
    for x, z in ((8.4, 36.2), (10.4, 33.6), (13.4, 36.3)):
        m.box(at(x, -12.45, z), (1.8, .5, .6), rune, rot=(0, 40 if x > 9 else -30, 0), glow=True)


def argos_body(m, c):
    """은빛 갑옷과 칼날 견갑, 몸에 흐르는 푸른 문양."""
    m.on("body")
    for side in (-1, 1):
        at = lambda x, y, z: Vector((side * x, y, z))
        # 어깨와 엉덩이의 문양
        for (y, z), (v, w) in (((5, 18.8), (7.6, 17.8)), ((7.6, 17.8), (8, 15.4)), ((8, 15.4), (5.8, 14.4)), ((5.8, 14.4), (4.8, 16.2)), ((4.8, 16.2), (6.2, 16.8)),
                               ((3.4, 19), (3.8, 14.2))):
            m.beam(at(4.2, y, z), at(4.2, v, w), .5, .6, c["spot"], ext=.3, glow=True)
        for (y, z), (v, w) in (((1.6, 18.2), (-.4, 16.6)), ((-.4, 16.6), (1.4, 14.6))):
            m.beam(at(3.62, y, z), at(3.62, v, w), .5, .5, c["spot"], ext=.3, glow=True)
        # 견갑과 뒤로 뻗은 칼날
        m.box(at(4.5, -5.2, 18), (1.6, 6, 5.4), METAL).box(at(5.1, -5.2, 18.6), (1.2, 4.2, 3.4), METAL_DARK)
        m.box(at(3.4, -5.4, 20.9), (3, 5.6, 1.2), METAL_LIGHT, rot=(0, side * 20, 0))
        m.box(at(5.8, -5.4, 18.8), (.6, 1.8, 1.8), c["spot"], rot=(45, 0, 0), glow=True)
        for i, (tip, width) in enumerate((((9.8, 10.6, 30), 5), ((10.8, 10, 23.8), 4.2), ((9.2, 9, 17.8), 3.4))):
            root = at(5, -3.6 + i * .3, 20.4 - i * 1.7)
            end = at(*tip)
            middle = root + (end - root) * .55 + Vector((side * 1.4, 0, -.8))
            m.beam(root, middle, .9, width, METAL if i % 2 == 0 else METAL_DARK, ext=.8)
            m.beam(middle, end, .7, width * .6, METAL_LIGHT if i % 2 == 0 else METAL, ext=.4)
        m.box(at(2.7, -9.9, 15.4), (2.6, 1.6, 5.6), METAL, rot=(8, 0, side * 24))
        m.box(at(3.9, -8.8, 12.8), (1.4, 3.2, 2.4), METAL_DARK, rot=(20, 0, 0))
    # 보석이 박힌 가슴 갑옷
    m.box((0, -10.4, 15.6), (3.6, 1.8, 7.4), METAL_LIGHT).box((0, -10.9, 12), (2.2, 1.4, 2.4), METAL, rot=(0, 45, 0))
    m.box((0, -11.5, 16.4), (2.1, 1, 2.1), c["spot"], rot=(0, 45, 0), glow=True).box((0, -11.3, 13.6), (1.1, .8, 1.1), c["spot"], rot=(0, 45, 0), glow=True)


def argos_ruff(m, c):
    """목을 겹겹이 감싸는 흰 갈기."""
    m.on("neck")
    for row in range(5):
        t = row / 4
        y, z, reach = -6.4 - 3.2 * t, 19.2 + 7.4 * t, 4.6 - 1.1 * t
        for i in range(8):
            a = 2 * math.pi * (i + .5 * (row % 2)) / 8
            x, d = math.cos(a) * reach, math.sin(a) * reach
            if d < -1 and abs(x) < 1.2:
                continue
            m.beam((x * .72, y + d * .72, z + 1.6), (x * 1.2, y + d * 1.2, z - 2.1), 2.7, 1.2 + .04 * i, c["mane"], ext=.3)
    # 목을 타고 내려오는 빛줄기
    m.beam((0, -14.2, 25.4), (0, -11.9, 18.6), 1, .8, c["spot"], ext=.3, glow=True)
    m.beam((0, -13.5, 25.2), (0, -11.1, 18.4), 2.8, 1.2, c["belly"], ext=.6)


def deer(name, stage, scale):
    c = COATS[stage]
    pivots = dict(body=(0, 0, 0), neck=(0, -7, 18), head=(0, -10.4, 27.4), tail=(0, 9, 18.6),
                  leg_fl=(-2.6, -5.8, 13), leg_fr=(2.6, -5.8, 13), leg_bl=(-2.7, 6.4, 13), leg_br=(2.7, 6.4, 13),
                  ear_l=(-2.6, -10.8, 31), ear_r=(2.6, -10.8, 31))
    parents = dict(head="neck", ear_l="head", ear_r="head")
    for bone, side, front, _ in HORNS:
        pivots[bone] = (side * 1.7, -11.6, 32)
        parents[bone] = "head"
    if stage == 2:
        pivots["ripple"] = (0, 0, .4)
    if stage == 3:
        pivots["gaze"] = (0, -11.4, 43)
        parents["gaze"] = "head"
    m = Model(name, scale, pivots, parents)

    # 몸통: 가슴과 엉덩이는 두툼하고 허리는 가늡니다.
    m.on("body").box((0, .4, 16), (7, 15, 6.6), c["coat"]).box((0, -4.8, 16.4), (8, 6.6, 8), c["coat"])
    m.box((0, 6, 16.3), (8.2, 6.4, 7.6), c["coat"]).box((0, .6, 12.9), (5.6, 12.6, 1.4), c["belly"])
    m.box((0, -8.3, 16.2), (5.6, 1.2, 6.2), c["belly"]).box((0, .8, 19.55), (4.4, 14.6, 1), c["deep"])
    m.box((0, 9.4, 16.6), (5.4, 1, 5), c["belly"])
    for side in (-1, 1):
        # 옆구리의 점무늬
        if stage < 3:
            for i, (y, z) in enumerate(((4.2, 18.6), (6.8, 17), (1.6, 17.6), (-1, 18.8), (-3.8, 18.4), (-1.2, 16), (3.6, 15.6))):
                x = 4.15 if y > 2.8 or y < -1.5 else 3.55
                m.box((side * x, y, z), (.4, 1.3, 1.3), c["spot"], rot=(45, 0, 0), glow=stage == 2)
    if stage == 3:
        argos_body(m, c)

    # 목과 갈기
    m.on("neck").beam((0, -6.4, 17.6), (0, -10.2, 27.6), 5, 5.4, c["coat"], ext=1)
    m.beam((0, -8.4, 17), (0, -12.2, 25.4), 3.6, 3.4, c["belly"], ext=.6)
    for i in range(5):
        t = i / 5
        y, z = -3.4 - 3.8 * t, 18.6 + 10 * t
        m.box((0, y, z), (2 + .2 * (i % 2), 1.8 + stage * .5, 2.9), c["mane"], rot=(-24, 0, 0), glow=stage == 2)
    if stage == 2:
        # 가슴에 늘어진 물결 갈기와 연꽃
        for i in range(3):
            m.box((0, -10.4 - i * .55, 17.2 + i * 2.4), (4.6 - i * .5, 1.6, 2.6), c["mane"], rot=(20, 0, 0), glow=True)
    if stage == 3:
        argos_ruff(m, c)

    # 머리
    m.on("head").box((0, -11.8, 29.4), (5.8, 6.6, 5.6), c["coat"]).box((0, -12.2, 32.1), (4.6, 5, .8), c["deep"])
    m.box((0, -16.1, 28.3), (3.8, 3.4, 3.4), c["coat"]).box((0, -16.3, 27.1), (3.2, 3.6, 1.7), c["belly"])
    m.box((0, -17.85, 29.35), (1.4, .7, .9), c["deep"] if stage < 3 else ("#e9a9b4",)).box((0, -15.2, 30.35), (1.7, 3.2, .8), c["belly"])
    for side in (-1, 1):
        # 앞과 옆에서 모두 보이도록 얼굴 모서리에 둡니다.
        if stage < 3:
            m.box((side * 2.45, -14.4, 30.2), (1.7, 2.2, 2.3), DARK).box((side * 2.85, -15.05, 30.8), (1.1, 1.1, .9), WHITE, glow=True)
        else:
            # 은빛 가면과 빛나는 눈
            m.box((side * 2.4, -14.3, 30.4), (1.9, 2.5, 3), METAL_DARK).box((side * 2.6, -14.7, 30.3), (1.7, 2.2, 1.1), c["spot"], rot=(0, side * -18, 0), glow=True)
            m.beam((side * 1.2, -15.6, 31.4), (side * 3.5, -13.4, 34.4), 1.5, .9, METAL, ext=.4)
            m.beam((side * 2.5, -15.3, 29), (side * 3, -14.6, 25.8), 1.1, .8, METAL, ext=.3)
        m.box((side * 2.75, -13.9, 28.4), (.7, 2.2, .6), c["belly"])
        m.on("ear_l" if side < 0 else "ear_r")
        m.beam((side * 2.4, -10.6, 30.8), (side * 6.6, -9.6, 32.2), 2.6, 1.2, c["coat"], ext=.4)
        m.beam((side * 3, -11.3, 30.9), (side * 5.8, -10.5, 31.9), 1.5, .5, c["belly"] if stage < 3 else ("#f0b3bd", "#e8a5b1"))
        m.on("head")
    if stage < 3:
        m.box((0, -14.95, 31.4), (1.3, .7, 1.3), LEAF if stage == 1 else c["mane"], rot=(0, 45, 0), glow=stage == 2)
    else:
        m.box((0, -15.2, 31.4), (2, 1, 3.4), METAL).box((0, -16.6, 30.3), (1.5, 2.6, .7), METAL_LIGHT, rot=(-8, 0, 0))
        m.box((0, -15.75, 32), (1.2, .7, 1.2), c["spot"], rot=(0, 45, 0), glow=True)

    for bone, side, front, colors in HORNS:
        horn(m, bone, side, front, colors, stage, c)

    if stage == 1:
        # 뿔 사이와 등에 돋은 새잎
        m.on("head")
        for side in (-1, 1):
            m.box((side * 1, -12.4, 33.1), (1.7, 2.4, .5), LEAF, rot=(0, side * -24, side * 30))
        m.on("body")
        for x, y, turn in ((-1.4, 3.4, 30), (1.3, 1, -35), (-1, -1.8, 10), (1.2, 5.4, 60)):
            m.box((x, y, 20.3), (1.7, 2.8, .5), LEAF, rot=(8, x * 9, turn))
        m.box((-.2, 2.2, 20.6), (1.3, 1.3, 1), PETAL, rot=(0, 0, 45)).box((-.2, 2.2, 21.1), (.7, .7, .6), HORNS[0][3], glow=True)
    if stage == 2:
        # 등에 핀 연꽃과 연잎
        m.on("body").box((0, 3.6, 20.3), (6.4, 6.4, .5), LEAF, rot=(0, 0, 20)).box((0, -1.6, 20.35), (4.4, 4.4, .5), LEAF, rot=(0, 0, 50))
        for ring, count, reach, tilt in ((0, 6, 1.9, 38), (1, 5, 1, 66)):
            for i in range(count):
                a = 2 * math.pi * i / count + ring * .5
                m.beam((math.cos(a) * .6, 3.6 + math.sin(a) * .6, 20.8 + ring * .3),
                       (math.cos(a) * (reach + .9), 3.6 + math.sin(a) * (reach + .9), 22.4 + ring * 1.2), 1.5, .6 + .05 * (i % 2), PETAL, ext=.2)
        m.box((0, 3.6, 22), (1.4, 1.4, 1.6), HORNS[2][3], glow=True)
        # 발밑의 잔물결
        m.on("ripple")
        for i in range(16):
            a = 2 * math.pi * i / 16
            m.box((math.cos(a) * 9.6, math.sin(a) * 11.6, .35), (.9, 3.4, .5), c["spot"] if i % 2 else c["mane"],
                  rot=(0, 0, math.degrees(math.atan2(math.sin(a) * 11.6, math.cos(a) * 9.6))), glow=True)

    # 꼬리
    m.on("tail")
    if stage < 3:
        m.beam((0, 9, 18.8), (0, 11.8, 16.8 + stage * .4), 2.8, 2, c["coat"], ext=.6).beam((0, 9.6, 17.8), (0, 12, 15.8 + stage * .4), 2, 1.4, c["belly"], ext=.4)
        if stage == 2:
            m.beam((0, 11.4, 17.6), (0, 14.8, 13.4), 2.2, 1.4, c["mane"], ext=.4, glow=True).beam((0, 14.4, 13.8), (0, 15.8, 9.6), 1.5, 1, c["mane"], ext=.4, glow=True)
    else:
        for i, (y, z, w) in enumerate(((10.6, 18.4, 3.4), (12.6, 16.8, 4.2), (13.8, 14.2, 4), (14.4, 11.4, 3), (14.8, 9, 1.8))):
            m.box((0, y, z), (w, w * .8, 3.4), c["mane"], rot=(-38 + i * 8, 0, 0))
        # 뿔 사이에 떠 있는 고리
        m.on("gaze")
        for i in range(12):
            a = math.pi * (i + .5) / 6
            m.box((math.cos(a) * 3.7, -11.4 + (i % 2) * .05, 43 + math.sin(a) * 3.7), (.6, .8, 2.05), ("#ffe9a8", "#fff3c9"), rot=(0, -math.degrees(a), 0), glow=True)

    for bone, x, y, front in (("leg_fl", -2.6, -5.8, True), ("leg_fr", 2.6, -5.8, True), ("leg_bl", -2.7, 6.4, False), ("leg_br", 2.7, 6.4, False)):
        leg(m, bone, x, y, c, stage, front)
    animate(m, stage)
    m.save()


def animate(m, stage):
    horns = [h[0] for h in HORNS]
    m.clip("idle", "loop", 10, 80)
    m.sway("neck", 10, 80, "rot", lambda v: (v * 1.6, 0, 0), 2, -.25)
    for frame, nod, turn in ((10, 0, 0), (24, 0, -18), (36, 4, -18), (48, 0, 0), (62, 0, 20), (74, 5, 20), (90, 0, 0)):
        m.key("head", frame, rot=(nod, 0, turn))
    for frame, flick in ((10, 0), (27, 0), (29, 22), (32, 0), (64, 0), (66, 22), (69, 0), (90, 0)):
        m.key("ear_l", frame, rot=(0, flick, 0))
        m.key("ear_r", frame, rot=(0, -flick, 0))
    m.sway("tail", 10, 80, "rot", lambda v: (0, v * 9, 0), 2)
    # 네 뿔이 차례로 빛나듯 부풉니다.
    for i, bone in enumerate(horns):
        start = 12 + i * 19
        for frame, size in ((start, 1), (start + 8, 1.1), (start + 17, 1)):
            m.key(bone, frame, scale=size)
    m.sway("ripple", 10, 80, "scale", lambda v: 1 + v * .07, 2)
    m.sway("gaze", 10, 80, "pos", lambda v: (0, 0, v * .5), 2)

    # 대각선 다리가 짝을 이루는 속보
    m.clip("walk", "loop", 100, 12)
    for bone, s in (("leg_fl", 1), ("leg_br", 1), ("leg_fr", -1), ("leg_bl", -1)):
        m.sway(bone, 100, 12, "rot", lambda v, s=s: (s * v * 27, 0, 0))
    m.sway("body", 100, 12, "pos", lambda v: (0, 0, .5 + .5 * v), 2, -.25)
    m.sway("neck", 100, 12, "rot", lambda v: (4 + v * 4, 0, 0), 2)
    m.sway("tail", 100, 12, "rot", lambda v: (v * 6, 0, 0), 2)

    # 앞발을 들었다가 뿔로 들이받으며, 네 뿔이 번쩍입니다.
    m.clip("attack", "once", 120, 12)
    m.key("body", 123, (0, 1.4, 1.4), (-13, 0, 0))
    m.key("body", 126, (0, -2.6, 0), (5, 0, 0))
    m.key("neck", 123, rot=(-12, 0, 0))
    m.key("neck", 126, rot=(30, 0, 0))
    m.key("head", 123, rot=(-6, 0, 0))
    m.key("head", 126, rot=(22, 0, 0))
    for bone in ("leg_fl", "leg_fr"):
        m.key(bone, 123, rot=(-46, 0, 0))
        m.key(bone, 126, rot=(-8, 0, 0))
    for bone in ("leg_bl", "leg_br"):
        m.key(bone, 123, rot=(13, 0, 0))
        m.key(bone, 126, rot=(-5, 0, 0))
    for bone in horns:
        m.key(bone, 123, scale=1)
        m.key(bone, 126, scale=1.2)
    m.key("tail", 126, rot=(-10, 0, 0))
    m.key("gaze", 126, scale=1.2)
    # 물결은 몸이 기울어도 바닥에 붙어 있습니다.
    m.key("ripple", 123, (0, -1.4, -1.4), (13, 0, 0))
    m.key("ripple", 126, (0, 2.6, 0), (-5, 0, 0), 1.3)


build(deer, (("fantasy_nature_deer", 1, .74), ("fantasy_lake_deer", 2, .9), ("fantasy_argos", 3, .9)))
