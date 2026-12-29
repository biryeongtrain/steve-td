"""판타지 빌더의 올빼미 3단계(낮밤 올빼미) .blend 원본을 처음 만듭니다. 저장소 루트에서 실행합니다.

    blender -b --factory-startup --python-exit-code 1 -P tools/fantasy-models/owls.py -- [--force]

만든 뒤에는 .blend가 원본입니다. Blender에서 고친 내용을 지우지 않도록, 이미 있는 파일은 --force 없이는 덮어쓰지 않습니다.
게임용 모델은 blend-to-bbmodel.mjs로 변환합니다. 단위는 1칸 = 1m = 16px, 앞은 -Y(정면 뷰), 왼쪽이 낮이고 오른쪽이 밤입니다.
"""
import math
import os
import sys

from mathutils import Vector

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from blend_model import Model, build

DAY, NIGHT = -1, 1

PALETTES = {
    DAY: dict(body=("#eebf62", "#e6b454", "#f3c974"), wing=("#d98f2e", "#cf8427", "#e29b3b"), deep=("#a8621c", "#9c5917"),
              face=("#fff1cf", "#fbe8bd"), chest=("#fff6de", "#f7dfa8"), glow=("#ffd24a", "#ffe07a"), eye=("#ff9d1f", "#ffb03a"),
              accent=("#ffffff", "#fff4c4")),
    NIGHT: dict(body=("#4b3d80", "#443674", "#54468d"), wing=("#332962", "#2d2458", "#3a2f6e"), deep=("#1f183f", "#251d4a"),
                face=("#a99bdc", "#9d8ed3"), chest=("#8272bd", "#6b5ba8"), glow=("#b98bff", "#cda9ff"), eye=("#c79bff", "#d7b6ff"),
                accent=("#e9dcff", "#ffffff")),
}
FRAME, FRAME_DARK = ("#f4ecd6", "#e8dcbd"), ("#c9b27a", "#bda56c")
GLASS, DARK, BEAK, FOOT = ("#cfe9ee", "#dcf2f5"), ("#1d1630",), ("#e08a24", "#d17c1a"), ("#c98a3a", "#b97b2f")


def hourglass(m, y, z, s):
    """배에 품은 모래시계. 위에는 낮의 모래, 아래에는 밤의 모래가 있습니다."""
    day, night = PALETTES[DAY], PALETTES[NIGHT]
    for side in (-1, 1):
        m.box((0, y, z + side * 5 * s), (8 * s, 3.6 * s, 1.1 * s), FRAME)
        m.box((0, y, z + side * 4.2 * s), (6.6 * s, 3 * s, .7 * s), FRAME_DARK)
        m.box((side * 3.3 * s, y, z), (.8 * s, 1 * s, 8.6 * s), FRAME)
    for i, width in enumerate((5.2, 4.4, 2.8, 1.4)):
        height = 3.35 - i * 1.0
        m.box((0, y, z + height * s), (width * s, 2.5 * s - i * .3, 1.02 * s), GLASS if i == 0 else day["glow"], glow=True)
        m.box((0, y, z - height * s), (width * s, 2.5 * s - i * .3, 1.02 * s), night["glow"] if i < 2 else GLASS, glow=True)
    m.box((0, y - .9 * s, z - 1.4 * s), (.5 * s, .9 * s, 2.6 * s), day["glow"], glow=True)


def owl(name, stage, scale):
    pivots = dict(body=(0, 0, 0), head=(0, 0, 14.5), wing_day=(-5.4, .4, 13.6), wing_night=(5.4, .4, 13.6), tail=(0, 4, 5))
    if stage >= 2:
        pivots["glass"] = (0, -5.8, 8.4)
    if stage >= 3:
        pivots.update(halo=(0, 5.6, 21), sun=(-13.5, 2.5, 31), moon=(13.5, 2.5, 31), orbit=(0, 0, 4))
    m = Model(name, scale, pivots)

    for side in (DAY, NIGHT):
        c = PALETTES[side]
        at = lambda x, y, z: (side * x, y, z)
        # 몸통: 겹친 상자로 둥근 배와 어깨를 만듭니다.
        m.on("body").box(at(2.6, .2, 9), (5.2, 8.6, 11.6), c["body"]).box(at(2.95, .1, 7.4), (5.9, 9.6, 7), c["body"])
        m.box(at(2.2, .4, 2.9), (4.2, 7, 1.8), c["deep"]).box(at(2.4, .6, 14.6), (4.6, 7.2, 1.6), c["wing"])
        # 가슴 깃: 아래로 갈수록 좁아지는 비늘무늬
        for row in range(4 if stage == 1 else 5):
            for col in range(2):
                x = 1 + col * 1.9 + (.45 if row % 2 else 0)
                if x < 3.8:
                    m.box(at(x, -4.65 - .12 * (row % 2) - .1 * (1 - col), 12.6 - row * 2.1), (1.7, .7, 2), (c["chest"][(row + col) % 2],), rot=(-10, 0, 0))
        # 등의 겹친 깃
        for row in range(3):
            m.box(at(1.5 + .3 * row, 4.7 + .12 * row, 12.4 - row * 3), (2.7, .8, 3.6), c["wing"] if row % 2 else c["deep"], rot=(8, 0, 0))
        # 다리와 발톱
        m.box(at(2.4, -.6, 1.6), (2.2, 2.4, 2), c["face"])
        for toe in (-1, 0, 1):
            m.box(at(2.4 + toe * .95, -2.4, .5), (.75, 2.8, 1), FOOT, rot=(0, 0, side * toe * -12))
        m.box(at(2.4, .9, .45), (.8, 1.6, .9), FOOT)

        # 머리와 얼굴판
        m.on("head").box(at(3, .1, 19), (6, 8.8, 8.4), c["body"]).box(at(2.5, .2, 23.5), (4.9, 7, 1.2), c["wing"])
        m.box(at(6.1, .4, 18.4), (.9, 6, 5.6), c["wing"]).box(at(2.6, 4.7, 19), (4.6, .9, 6.2), c["wing"])
        m.box(at(3.05, -4.55, 18.9), (5.5, .9, 6.4), c["deep"]).box(at(3, -4.95, 18.9), (4.7, .9, 5.6), c["face"])
        m.box(at(3, -5.35, 19.1), (3.5, .7, 3.5), c["accent"]).box(at(3, -5.6, 19.1), (2.9, .6, 2.9), c["eye"], glow=True)
        if side == DAY:
            # 낮의 눈: 둥근 동공과 해살 속눈썹
            m.box(at(2.8, -5.85, 19.1), (1.4, .5, 1.6), DARK).box(at(3.25, -6.05, 19.6), (.55, .3, .55), c["accent"], glow=True)
            for angle in (20, 60, 100):
                a = math.radians(angle)
                m.box((-3 - math.cos(a) * 2.75, -5.4, 19.1 + math.sin(a) * 2.75), (1, .4, .55), c["glow"], rot=(0, angle, 0), glow=True)
        else:
            # 밤의 눈: 초승달 동공
            m.box(at(2.8, -5.85, 19.1), (1.5, .5, 1.8), DARK).box(at(3.3, -6, 19.45), (.9, .4, 1.1), c["eye"], glow=True)
            for x, z in ((5.1, 21.2), (5.3, 17.2), (1.2, 16.7)):
                m.box((x, -5.45, z), (.55, .4, .55), c["accent"], rot=(0, 45, 0), glow=True)
        # 눈썹에서 귀깃으로 이어지는 V자
        m.beam(at(.7, -5.5, 20.9), at(4.6, -5.1, 23), 1.3, 1.3, c["wing"], ext=.4)
        m.beam(at(4.2, -4.4, 22.8), at(6.6, -2, 25 + stage * .3), 2.8, 2, c["wing"], ext=.6)
        m.beam(at(6.2, -2.4, 24.6 + stage * .3), at(7.3, -1.2, 26.4 + stage * .4), 1.6, 1.3, c["glow"], ext=.2, glow=True)
        m.beam(at(3.4, -3.4, 23), at(5.1, -1, 25), 2, 1.5, c["deep"], ext=.4)

        # 날개: 어깨 덮개와 겹친 긴 깃
        wing = "wing_day" if side == DAY else "wing_night"
        m.on(wing).box(at(6.3, .4, 11.9), (2.2, 6.6, 5), c["wing"])
        if stage < 3:
            feathers = 4 if stage == 1 else 5
            for i in range(feathers):
                y, drop = -2 + i * (5.6 / (feathers - 1)), 5.4 - i * .75 - (stage - 1) * .7
                m.beam(at(6.5 + i * .12, y, 12), at(7.6 + (stage - 1) * .7 + i * .12, y + 1.3, drop), 1.1 + .1 * (i % 2), 1.9, c["deep"] if i % 2 else c["wing"], ext=.5)
                if stage == 2:
                    m.box(at(8.35 + i * .12, y + 1.35, drop - .1), (1.3, 1.5, 1.1), c["glow"], glow=True)
            for i in range(3):
                m.box(at(7.55, -1.7 + i * 1.9, 11.4 - (i % 2) * .7), (.6, 1.5, 2.6), c["body"])
        else:
            # 펼친 날개: 부채꼴 깃 일곱 장과 덮깃
            for i in range(7):
                a = math.radians(48 - i * 20)
                length = (13.5, 14.5, 14.5, 13.5, 11.8, 10, 8.4)[i]
                root = Vector((6.2, .8 + i * .16, 13.2))
                tip = root + Vector((math.cos(a), .12, math.sin(a))) * length
                m.beam(at(*root), at(*tip), 2.9, .8 + (i % 2) * .1, c["wing"] if i % 2 else c["deep"], ext=.4)
                m.box(at(tip.x, tip.y, tip.z), (1.7, 1.1, 1.7), c["glow"], rot=(0, side * (45 - math.degrees(a)), 0), glow=True)
            for i in range(5):
                a = math.radians(44 - i * 24)
                root = Vector((6, -.1 - i * .1, 13.2))
                m.beam(at(*root), at(*(root + Vector((math.cos(a), 0, math.sin(a))) * 7)), 2.8, .8, c["body"], ext=.3)

        # 꼬리
        m.on("tail")
        for i in range(2 if stage == 1 else 3):
            m.beam(at(.9 + i * 1.3, 4, 5.4), at(1.1 + i * 1.9, 7.6 + stage * .8 - i * .6, 1.6 + i * .3), 1.8, .8 + .1 * i, c["deep"] if i % 2 else c["wing"], ext=.4)

    m.on("head").box((0, -6, 17.7), (1.5, 1.9, 1.7), BEAK, rot=(-18, 0, 0)).box((0, -6.5, 16.6), (1, 1, 1.3), BEAK, rot=(-10, 0, 0))

    if stage >= 2:
        # 가슴띠에 매단 모래시계
        m.on("body").box((-2.8, .1, 14.1), (5.9, 9.9, .8), FRAME).box((2.8, .1, 14.1), (5.9, 9.9, .8), FRAME_DARK)
        hourglass(m.on("glass"), -5.8, 8.4, .92)
    if stage >= 3:
        architect(m)
    animate(m, stage)
    m.save()


def architect(m):
    day, night = PALETTES[DAY], PALETTES[NIGHT]
    # 머리 뒤 고리: 왼쪽은 햇살, 오른쪽은 별
    m.on("halo")
    for i in range(24):
        a = 2 * math.pi * (i + .5) / 24
        x, z = math.cos(a) * 12, 21 + math.sin(a) * 12
        c = day if x < 0 else night
        m.box((x, 5.6 + (i % 2) * .06, z), (1.1, 1, 3.4), c["glow"], rot=(0, -math.degrees(a), 0), glow=True)
        if i % 3 == 1:
            reach = 14
            p = (math.cos(a) * reach, 5.6, 21 + math.sin(a) * reach)
            if x < 0:
                m.box(p, (3, .8, 1.2), day["eye"], rot=(0, -math.degrees(a), 0), glow=True)
            else:
                m.box(p, (1.5, .9, 1.5), night["accent"], rot=(0, 45, 0), glow=True)
    # 이마 왕관
    m.on("head").box((0, -4.6, 24.6), (3, 1.4, 1), FRAME).box((0, -4.7, 26.2), (1.7, 1.5, 1.7), ("#ffffff", "#fff4d6"), rot=(0, 45, 0), glow=True)
    for side, c in ((DAY, day), (NIGHT, night)):
        m.box((side * 2.3, -4.4, 24.9), (1.6, 1.2, 1.4), c["glow"], rot=(0, side * 20, 0), glow=True)
    # 떠 있는 해와 초승달
    m.on("sun").box((-13.5, 2.5, 31), (3.6, 2, 3.6), day["glow"], glow=True).box((-13.5, 2.5, 31), (3.6, 1.9, 3.6), day["glow"], rot=(0, 45, 0), glow=True)
    for i in range(8):
        a = math.pi * i / 4
        m.box((-13.5 + math.cos(a) * 3.7, 2.5, 31 + math.sin(a) * 3.7), (1.5, 1, .9), day["eye"], rot=(0, -45 * i, 0), glow=True)
    m.on("moon")
    for i in range(7):
        a = math.radians(-125 + i * 41)
        m.box((13.5 + math.cos(a) * 2.8, 2.5, 31 + math.sin(a) * 2.8), (.7 + 1.5 * math.sin(math.pi * (i + .5) / 7), 1.5 + (i % 2) * .08, 2.3),
              night["glow"], rot=(0, -math.degrees(a), 0), glow=True)
    m.box((11.9, 2.5, 31.4), (1, 1, 1), night["accent"], rot=(0, 45, 0), glow=True)
    # 발밑을 도는 설계 조각
    m.on("orbit")
    for i in range(6):
        a = math.pi * i / 3
        c = day if i % 2 else night
        x, y = math.cos(a) * 11, math.sin(a) * 11
        m.box((x, y, 4 + (i % 3) * .8), (2, 2, 2), c["glow"], rot=(35, 35, 0), glow=True).box((x, y, 4 + (i % 3) * .8), (1.1, 1.1, 3.6), FRAME)


def animate(m, stage):
    wings = (("wing_day", 1), ("wing_night", -1))
    spread = 5 if stage == 3 else 4

    m.clip("idle", "loop", 10, 80)
    m.sway("body", 10, 80, "pos", lambda v: (0, 0, .35 + .35 * v), 2, -.25)
    for frame, turn, tilt in ((10, 0, 0), (22, -16, 0), (34, -16, 6), (46, 0, 0), (58, 18, 0), (72, 18, -8), (90, 0, 0)):
        m.key("head", frame, rot=(0, tilt, turn))
    for wing, s in wings:
        m.sway(wing, 10, 80, "rot", lambda v, s=s: (0, s * spread * (.5 + .5 * v), 0), 2, -.25)
    m.sway("tail", 10, 80, "rot", lambda v: (v * 4, 0, 0), 2)
    m.sway("glass", 10, 80, "rot", lambda v: (0, v * 5, 0), 2)
    m.sway("halo", 10, 80, "rot", lambda v: (0, v * 7, 0))
    m.sway("sun", 10, 80, "pos", lambda v: (0, 0, v * 1.1), 1)
    m.sway("moon", 10, 80, "pos", lambda v: (0, 0, -v * 1.1), 1)
    for i in range(5):
        m.key("orbit", 10 + 20 * i, rot=(0, 0, 90 * i))

    m.clip("walk", "loop", 100, 12)
    m.sway("body", 100, 12, "pos", lambda v: (0, 0, 1.6 + v), 1, -.25)
    for frame in (100, 112):
        m.key("body", frame, rot=(10, 0, 0))
        m.key("head", frame, rot=(-8, 0, 0))
    flap = 26 if stage < 3 else 20
    for wing, s in wings:
        m.sway(wing, 100, 12, "rot", lambda v, s=s: (0, s * (flap * .8 + v * flap), 0))
    m.sway("tail", 100, 12, "rot", lambda v: (v * 8, 0, 0))
    m.key("orbit", 112, rot=(0, 0, 120))

    # 빠르게 덮치며 날개를 치고, 모래시계가 한 바퀴 뒤집힙니다.
    m.clip("attack", "once", 120, 8)
    m.key("body", 122, (0, 1, .6), (-8, 0, 0))
    m.key("body", 124, (0, -2.4, 1), (14, 0, 0))
    m.key("head", 122, rot=(-12, 0, 0))
    m.key("head", 124, rot=(12, 0, 0))
    for wing, s in wings:
        m.key(wing, 122, rot=(0, s * (48 if stage < 3 else 30), 0))
        m.key(wing, 124, rot=(0, s * -6, 0))
    m.key("glass", 128, rot=(0, 360, 0))
    m.key("halo", 124, rot=(0, 24, 0), scale=1.12)
    m.key("sun", 124, scale=1.35)
    m.key("moon", 124, scale=1.35)
    m.key("orbit", 128, rot=(0, 0, 60))


build(owl, (("fantasy_owl", 1, .74), ("fantasy_hourglass_owl", 2, .92), ("fantasy_architect", 3, 1.0)))
