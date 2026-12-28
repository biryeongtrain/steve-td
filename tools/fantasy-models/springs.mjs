#!/usr/bin/env node
// 판타지 빌더의 샘 Blockbench 모델 7개를 만듭니다. 저장소 루트에서 실행합니다.
//   node tools/fantasy-models/springs.mjs
// 돌과 물은 base_fixed(타워가 돌아도 고정), 가운데 장식은 core, 도는 장식은 orbit 뼈에 넣습니다. 앞은 -z입니다.
import { mkdirSync, writeFileSync } from 'node:fs';
import { png, rgb, uid } from './lib.mjs';

const OUT = 'src/main/resources/model/semion-td/tower';
const WIDTH = 22.4; // 전체 폭 1.4칸
const UV = 64;
const WATER = 24; // 아틀라스 왼쪽 위에 두는 물 무늬 크기
const PATCH = 16;
const PATCH_SLOTS = [[24, 0], [40, 0], [24, 16], [40, 16], [0, 24], [24, 32], [40, 32], [0, 40], [24, 48], [40, 48]];
const RAD = Math.PI / 180;

const hash = (a, b, c, d) => {
    const n = Math.sin(a * 127.1 + b * 311.7 + c * 74.7 + d * 19.19) * 43758.5453;
    return n - Math.floor(n);
};
const round = v => +v.toFixed(3);
const mul = (a, b) => a.map(r => [0, 1, 2].map(j => r[0] * b[0][j] + r[1] * b[1][j] + r[2] * b[2][j]));
const rotX = a => [[1, 0, 0], [0, Math.cos(a), -Math.sin(a)], [0, Math.sin(a), Math.cos(a)]];
const rotY = a => [[Math.cos(a), 0, Math.sin(a)], [0, 1, 0], [-Math.sin(a), 0, Math.cos(a)]];
const rotZ = a => [[Math.cos(a), -Math.sin(a), 0], [Math.sin(a), Math.cos(a), 0], [0, 0, 1]];

class Spring {
    constructor(name) {
        this.name = name;
        this.boxes = [];
        this.bone = 'base_fixed';
        this.pixels = Buffer.alloc(UV * UV * 4);
        this.patches = new Map();
        this.maxRadius = 0;
    }

    set(x, y, color) {
        this.pixels.set([...rgb(color), 255], (y * UV + x) * 4);
    }

    /** 같은 색 묶음은 얼룩무늬 하나를 나눠 씁니다. */
    patch(colors) {
        const key = colors.join();
        if (!this.patches.has(key)) {
            const slot = PATCH_SLOTS[this.patches.size];
            if (!slot) throw new Error(`${this.name}: texture atlas is full`);
            for (let y = 0; y < PATCH; y++) {
                for (let x = 0; x < PATCH; x++) {
                    this.set(slot[0] + x, slot[1] + y, colors[Math.floor(hash(x, y, this.patches.size, 5) * colors.length)]);
                }
            }
            this.patches.set(key, slot);
        }
        return this.patches.get(key);
    }

    /** ry: 샘 둘레의 방향, rx: 바깥(-)이나 안쪽(+)으로 기울기, rz: 옆으로 기울기. */
    box(center, size, colors, { ry = 0, rx = 0, rz = 0, glow = false, water = false } = {}) {
        const matrix = mul(rotY(ry * RAD), mul(rotZ(rz * RAD), rotX(rx * RAD)));
        for (const sx of [-.5, .5]) for (const sy of [-.5, .5]) for (const sz of [-.5, .5]) {
            const p = matrix.map(r => r[0] * sx * size[0] + r[1] * sy * size[1] + r[2] * sz * size[2]);
            this.maxRadius = Math.max(this.maxRadius, Math.abs(center[0] + p[0]), Math.abs(center[2] + p[2]));
        }
        this.boxes.push({ center, size, matrix, glow, water, bone: this.bone, slot: this.patch(colors) });
        return this;
    }

    /** 바로 앞에 놓은 기둥의 바깥 면에 빛줄기를 붙입니다. at은 기둥 중심에서 위로 올린 비율입니다. */
    stripe(at, length, color) {
        const { center, size, matrix } = this.boxes[this.boxes.length - 1];
        const offset = [0, size[1] * at, -size[2] / 2 - .1];
        this.boxes.push({
            center: center.map((v, i) => v + matrix[i][0] * offset[0] + matrix[i][1] * offset[1] + matrix[i][2] * offset[2]),
            size: [1, length, .8], matrix, glow: true, water: false, bone: this.bone, slot: this.patch([color])
        });
        return this;
    }

    ring(count, radius, place) {
        for (let i = 0; i < count; i++) {
            const a = 360 * i / count + 11;
            place(Math.sin(a * RAD) * radius, -Math.cos(a * RAD) * radius, a, i);
        }
        return this;
    }

    /** 바위 하나는 어긋난 상자 두 개입니다. 아홉 개를 둘러 물을 가둡니다. */
    rocks(colors, height = 1, moss = null) {
        this.disc(9, .5, colors);
        return this.ring(9, 8.6, (x, z, a, i) => {
            const v = hash(i, 3, 1, 1), h = (4 + hash(i, 7, 2, 1) * 3.2) * height, ry = -a + v * 20 - 10;
            this.box([x, h / 2, z], [5 + v * 1.6, h, 4.4 + v], colors, { ry });
            this.box([x, h * .42, z], [(5 + v * 1.6) * 1.18, h * .6, (4.4 + v) * .82], colors, { ry: ry + 9 });
            if (moss && i % 3 === 0) this.box([x, h + .3, z], [4, 1, 3.4], moss, { ry: -a });
        });
    }

    /** 상자 세 개를 겹친 팔각판. 겹친 면이 깜빡이지 않게 높이를 조금씩 달리합니다. */
    disc(r, y, colors, options = {}) {
        this.box([0, y, 0], [r * 2, 1, r * .84], colors, options);
        this.box([0, y - .04, 0], [r * .84, 1, r * 2], colors, options);
        return this.box([0, y - .08, 0], [r * 1.56, 1, r * 1.56], colors, options);
    }

    water(colors) {
        for (let y = 0; y < WATER; y++) {
            for (let x = 0; x < WATER; x++) {
                const distance = Math.hypot(x + .5 - WATER / 2, y + .5 - WATER / 2) / 7 + hash(x, y, 1, 3) * .22;
                this.set(x, y, colors[Math.min(colors.length - 1, Math.floor(distance * colors.length))]);
            }
        }
        return this.disc(7, 3, [colors[colors.length - 1]], { glow: true, water: true });
    }

    /** 층마다 색이 바뀌는 떠 있는 보석. */
    gem(y, r, colors, step = 1) {
        for (let i = -r; i <= r; i++) {
            const w = (r + .6 - Math.abs(i)) * 1.25 * step;
            const color = colors[Math.min(colors.length - 1, Math.floor((i + r) / (2 * r + 1) * colors.length))];
            this.box([0, y + i * step, 0], [w, step, w], [color], { ry: 45, glow: true });
        }
        return this;
    }

    on(bone) {
        this.bone = bone;
        return this;
    }

    write(coreHeight) {
        const { name } = this;
        const k = WIDTH / 2 / this.maxRadius;
        const elements = [], children = { base_fixed: [], core: [], orbit: [] };
        this.boxes.forEach((box, index) => {
            const center = box.center.map(v => v * k), half = box.size.map(v => v * k / 2);
            const m = box.matrix;
            // 마인크래프트와 Blockbench는 X, Y, Z 순서로 돌립니다.
            const rotation = [Math.atan2(m[2][1], m[2][2]), Math.asin(Math.max(-1, Math.min(1, -m[2][0]))),
                Math.atan2(m[1][0], m[0][0])].map(v => round(v / RAD));
            const uuid = uid(name, 'cube', index);
            elements.push({
                name: `${box.bone}_${index}${box.glow ? '_glow' : ''}`, box_uv: false, rescale: false, locked: false,
                render_order: 'default', allow_mirror_modeling: true,
                from: center.map((v, i) => round(v - half[i])), to: center.map((v, i) => round(v + half[i])),
                autouv: 0, color: 0, rotation, origin: center.map(round), faces: this.faces(box, index), type: 'cube', uuid
            });
            children[box.bone].push(uuid);
        });

        const group = (id, origin, content) => ({
            name: id, origin, color: 0, uuid: uid(name, 'group', id), export: true, mirror_uv: false,
            isOpen: true, locked: false, visibility: true, autouv: 0, children: content
        });
        const pivot = [0, round(coreHeight * k), 0];
        const bones = [group('base_fixed', [0, 0, 0], children.base_fixed), group('core', pivot, children.core)];
        if (children.orbit.length) bones.push(group('orbit', pivot, children.orbit));

        const animation = (id, loop, length, channels) => ({
            uuid: uid(name, 'animation', id), name: id, loop, override: false, length, snapping: 20, selected: false,
            anim_time_update: '', blend_weight: '', start_delay: '', loop_delay: '',
            animators: Object.fromEntries(Object.entries(channels).filter(([bone]) => children[bone].length)
                .map(([bone, tracks]) => [uid(name, 'group', bone), {
                    name: bone, type: 'bone',
                    keyframes: Object.entries(tracks).flatMap(([channel, frames]) => frames.map(([time, x, y, z]) => ({
                        channel, data_points: [{ x: `${x}`, y: `${y}`, z: `${z}` }],
                        uuid: uid(name, id, bone, channel, time), time, color: -1, interpolation: 'linear',
                        bezier_linked: true, bezier_left_time: [-.1, -.1, -.1], bezier_left_value: [0, 0, 0],
                        bezier_right_time: [.1, .1, .1], bezier_right_value: [0, 0, 0]
                    })))
                }]))
        });
        const turn = (length, degrees) => Array.from({ length: 9 }, (_, i) =>
            [round(length * i / 8), 0, degrees * i / 8, 0]);
        const float = (length, height) => Array.from({ length: 17 }, (_, i) =>
            [round(length * i / 16), 0, round(Math.sin(2 * Math.PI * i / 16) * height), 0]);
        const calm = () => ({
            core: { position: float(4, .8), rotation: [[0, 0, 0, 0], [1, 0, 7, 0], [2, 0, 0, 0], [3, 0, -7, 0], [4, 0, 0, 0]] },
            orbit: { rotation: turn(4, 360) }
        });

        const model = {
            meta: { format_version: '4.5', model_format: 'free', box_uv: false },
            name, model_identifier: `semion_td_tower_${name}`, visible_box: [2, 2, 0],
            variable_placeholders: '', variable_placeholder_buttons: [], timeline_setups: [], unhandled_root_fields: {},
            resolution: { width: UV, height: UV }, elements, outliner: [group('root', [0, 0, 0], bones)],
            textures: [{
                path: '', name: `${name}_texture.png`, folder: 'block', namespace: '', id: '0', particle: false,
                render_mode: 'default', render_sides: 'auto', frame_time: 1, frame_order_type: 'loop', frame_order: '',
                frame_interpolate: false, visible: true, mode: 'bitmap', saved: false, uuid: uid(name, 'texture'),
                relative_path: '', source: `data:image/png;base64,${png(this.pixels, UV).toString('base64')}`
            }],
            animations: [
                animation('idle', 'loop', 4, calm()),
                // 샘은 움직이지 않으므로 대기 동작을 그대로 씁니다.
                animation('walk', 'loop', 4, calm()),
                animation('attack', 'once', .5, {
                    core: {
                        position: [[0, 0, 0, 0], [.1, 0, -1.2, 0], [.2, 0, 3.6, 0], [.35, 0, 1, 0], [.5, 0, 0, 0]],
                        scale: [[0, 1, 1, 1], [.1, .85, .85, .85], [.2, 1.3, 1.3, 1.3], [.5, 1, 1, 1]]
                    },
                    orbit: { rotation: turn(.5, 360) }
                })
            ]
        };
        mkdirSync(OUT, { recursive: true });
        writeFileSync(`${OUT}/${name}.bbmodel`, JSON.stringify(model));
        console.log(name, elements.length, 'cubes, scale', k.toFixed(2));
    }

    faces(box, index) {
        const [w, h, d] = box.size;
        const sizes = { north: [w, h], south: [w, h], east: [d, h], west: [d, h], up: [w, d], down: [w, d] };
        return Object.fromEntries(Object.entries(sizes).map(([face, size], i) => {
            if (box.water && face === 'up') {
                return [face, { uv: [(WATER - w) / 2, (WATER - d) / 2, (WATER + w) / 2, (WATER + d) / 2].map(round), texture: 0 }];
            }
            const [fw, fh] = size.map(v => Math.min(PATCH, v));
            const u = box.slot[0] + Math.floor(hash(index, i, 1, 2) * (PATCH - Math.ceil(fw) + 1));
            const v = box.slot[1] + Math.floor(hash(index, i, 3, 4) * (PATCH - Math.ceil(fh) + 1));
            return [face, { uv: [u, v, u + fw, v + fh].map(round), texture: 0 }];
        }));
    }
}

const MOSS = ['#5f8f4e', '#6a9b57', '#75a75e'];
const CLEAR = ['#eafcff', '#b4f0f7', '#6fd6ea', '#3fb1d6', '#2b8dbd'];

{ // 생명의 샘: 이끼 낀 바위와 물방울
    const m = new Spring('fantasy_life_spring').rocks(['#6d7480', '#7d8591', '#8e96a2'], 1, MOSS).water(CLEAR);
    m.on('core').gem(8.5, 1, ['#7fdcf0', '#b4f0f7', '#eafcff'], 1.3).write(8.5);
}
{ // 보호의 샘: 금테 두른 방패 벽
    const gold = ['#d8b45a', '#e6c670'];
    const m = new Spring('fantasy_guardian_spring').rocks(['#8a8f95', '#9da3a8', '#b3b8bb'], 1.05, MOSS).water(CLEAR);
    m.ring(4, 9.6, (x, z, a) => {
        m.box([x, 6, z], [6.4, 12, 2.6], ['#a3a8ab', '#b7bbbc', '#c9cccb'], { ry: -a });
        m.box([x, 12.4, z], [7.2, 1.2, 3.4], gold, { ry: -a });
        m.box([x * 1.12, 6.9, z * 1.12], [1.6, 5.4, 1], ['#ffd76a'], { ry: -a, glow: true });
        m.box([x * 1.12, 7.7, z * 1.12], [4.2, 1.5, .9], ['#ffd76a'], { ry: -a, glow: true });
    });
    m.on('core').gem(9.5, 2, ['#4fc3e2', '#8fe6f3', '#e4fcff']).write(9.5);
}
{ // 태양이 깃든 샘: 사암 기둥과 떠오른 태양
    const sand = ['#c9b48a', '#d9c79e', '#e8dab6'];
    const m = new Spring('fantasy_sun_spring').rocks(sand, 1.05, ['#f0c04a', '#ffd76a'])
        .water(['#fffbe0', '#ffee9e', '#ffd658', '#f5ad36', '#dd8b28']);
    m.ring(6, 9.6, (x, z, a) => {
        m.box([x, 6.5, z], [4.4, 13, 2.6], sand, { ry: -a });
        m.box([x, 13.5, z], [5.2, 1.4, 3.2], ['#f0b93c', '#ffd35c'], { ry: -a });
        m.box([x * 1.12, 7.2, z * 1.12], [1.5, 6.4, 1], ['#fff0a0'], { ry: -a, glow: true });
    });
    m.on('core').gem(18, 3, ['#f5a62e', '#ffc94a', '#ffe58a', '#fffbe0']);
    m.on('orbit');
    // 햇살은 샘을 둘러 돌도록 눕혀 둡니다.
    for (let i = 0; i < 8; i++) {
        const a = i * 45;
        m.box([Math.sin(a * RAD) * 6.6, 18, -Math.cos(a * RAD) * 6.6], [1.2, 1.2, i % 2 ? 2 : 4], ['#ffd658'], { ry: -a, glow: true });
    }
    m.write(18);
}

/** 물에서 감아 오르는 소용돌이. */
function swirl(m, count, step, lift, grow, size, colors) {
    for (let i = 0; i < count; i++) {
        const a = i * step, r = 1.2 + i * grow;
        m.box([Math.sin(a * RAD) * r, 4 + i * lift, -Math.cos(a * RAD) * r], size, [colors[i % colors.length]], { ry: -a, glow: true });
    }
    return m;
}
{ // 폭풍의 샘: 청회색 돌과 보랏빛 소용돌이
    const slate = ['#474d66', '#565d79', '#676f8d'];
    const m = new Spring('fantasy_storm_spring').rocks(slate).water(['#f3e6ff', '#d0a9ff', '#9f73ea', '#7450c4', '#54379b']);
    m.ring(5, 9, (x, z, a, i) => {
        const h = 9 + hash(i, 9, 1, 1) * 4;
        m.box([x, h / 2, z], [3.4, h, 2.8], slate, { ry: -a, rx: 10 });
        m.stripe(.22, h * .36, '#c99cff');
    });
    swirl(m.on('orbit'), 24, 36, .52, .16, [2.4, 1, 1.3], ['#a878ee', '#c9a4fa', '#e6d2ff']);
    m.on('core').gem(18, 1, ['#9f73ea', '#d0a9ff', '#f3e6ff'], 1.4).write(18);
}
{ // 라그나로크의 샘: 갈라져 솟은 바위와 불꽃 회오리
    const ash = ['#332b40', '#40354f', '#50425f'];
    const m = new Spring('fantasy_ragnarok_spring').rocks(ash, 1.1).water(['#fff0d8', '#ffb978', '#ff6f5e', '#d63c6c', '#8f2468']);
    m.ring(8, 9, (x, z, a, i) => {
        const h = i % 2 ? 17 : 10;
        m.box([x, h * .34, z], [4.4, h * .7, 3.4], ash, { ry: -a, rx: 12 });
        m.box([x * 1.12, h * .78, z * 1.12], [2.6, h * .5, 2.2], ash, { ry: -a, rx: 16 });
        m.stripe(.06, h * .3, '#ff8a60');
    });
    swirl(m.on('orbit'), 32, 33, .5, .13, [2.5, 1.1, 1.5], ['#e0457a', '#ff7a5a', '#ffc078']);
    m.on('core').gem(22.5, 2, ['#d63c6c', '#ff6f5e', '#ffd9a0']).write(22.5);
}
{ // 칠흑의 샘: 검은 물. 어두운 맵에서도 보이도록 돌 윗단에 보랏빛 테를 둡니다.
    const dark = ['#2f2c3b', '#3d3a4c', '#4e4a60'];
    const m = new Spring('fantasy_pitch_black_spring').rocks(dark, 1, ['#6f6590', '#8579a8'])
        .water(['#5b4a85', '#3a2f58', '#211a35', '#161224', '#0f0c18']);
    m.ring(5, 9.2, (x, z, a, i) => {
        const h = 9 + hash(i, 5, 2, 1) * 4;
        m.box([x, h / 2, z], [3, h, 2.6], dark, { ry: -a + 16, rz: 8 });
        m.stripe(.28, 2.6, '#c2405c');
    });
    m.on('core').gem(9, 2, ['#1a1428', '#3a2f58', '#7a63b0']).write(9);
}
{ // 혼돈의 샘: 떠오른 바위 조각과 붉은 눈
    const dark = ['#25202e', '#332c3e', '#443a50'];
    const m = new Spring('fantasy_chaos_spring').rocks(dark, .9).water(['#ff7a6a', '#d02c48', '#6a1a3a', '#2c1226', '#160a14']);
    m.ring(6, 9.2, (x, z, a, i) => {
        const h = 6 + hash(i, 1, 8, 1) * 6, y = 3 + hash(i, 6, 3, 1) * 6 + h / 2, rz = hash(i, 4, 4, 1) * 36 - 18;
        m.box([x, y, z], [3.8, h, 2.8], dark, { ry: -a + i * 7, rz, rx: 8 });
        m.stripe(.05, h * .6, '#ff4552');
    });
    m.on('orbit').ring(14, 7, (x, z, a, i) =>
        m.box([x, 18, z], [2.6, .9, 1], [i % 2 ? '#ff4552' : '#8f1c40'], { ry: -a, glow: true }));
    m.on('core').gem(18, 4, ['#1c0f24', '#2c1636', '#3a1c40', '#2c1636']);
    m.box([0, 18, -3.4], [5, 2.6, 1], ['#ff4552'], { glow: true });
    m.box([0, 18, -3.7], [1.2, 3.4, 1], ['#ffe3b0'], { glow: true });
    m.write(18);
}
