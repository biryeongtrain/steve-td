// 여러 뼈로 움직이는 판타지 빌더 모델이 함께 쓰는 큐브 배치와 .bbmodel 쓰기입니다.
import { mkdirSync, writeFileSync } from 'node:fs';
import { png, rgb, uid } from './lib.mjs';

const OUT = 'src/main/resources/model/semion-td/tower';
const UV = 128;
const PATCH = 16;
export const RAD = Math.PI / 180;

const hash = (a, b, c, d) => {
    const n = Math.sin(a * 127.1 + b * 311.7 + c * 74.7 + d * 19.19) * 43758.5453;
    return n - Math.floor(n);
};
export const round = v => +v.toFixed(3);
const mul = (a, b) => a.map(r => [0, 1, 2].map(j => r[0] * b[0][j] + r[1] * b[1][j] + r[2] * b[2][j]));
const rotX = a => [[1, 0, 0], [0, Math.cos(a), -Math.sin(a)], [0, Math.sin(a), Math.cos(a)]];
const rotY = a => [[Math.cos(a), 0, Math.sin(a)], [0, 1, 0], [-Math.sin(a), 0, Math.cos(a)]];
const rotZ = a => [[Math.cos(a), -Math.sin(a), 0], [Math.sin(a), Math.cos(a), 0], [0, 0, 1]];

/** 큐브를 뼈별로 모아 애니메이션과 함께 .bbmodel로 씁니다. 나머지 뼈는 body 아래, 또는 parents가 정한 뼈 아래에 달립니다. */
export class Rig {
    constructor(name, pivots, parents = {}) {
        this.parents = parents;
        this.name = name;
        this.pivots = pivots;
        this.boxes = [];
        this.bone = 'body';
        this.pixels = Buffer.alloc(UV * UV * 4);
        this.patches = new Map();
    }

    on(bone) {
        this.bone = bone;
        return this;
    }

    /** 같은 색 묶음은 얼룩무늬 하나를 나눠 씁니다. */
    patch(colors) {
        const key = colors.join();
        if (!this.patches.has(key)) {
            const index = this.patches.size, perRow = UV / PATCH;
            if (index >= perRow * perRow) throw new Error(`${this.name}: texture atlas is full`);
            const slot = [index % perRow * PATCH, Math.floor(index / perRow) * PATCH];
            for (let y = 0; y < PATCH; y++) {
                for (let x = 0; x < PATCH; x++) {
                    const color = colors[Math.floor(hash(x, y, index, 5) * colors.length)];
                    this.pixels.set([...rgb(color), 255], ((slot[1] + y) * UV + slot[0] + x) * 4);
                }
            }
            this.patches.set(key, slot);
        }
        return this.patches.get(key);
    }

    box(center, size, colors, { rx = 0, ry = 0, rz = 0, glow = false } = {}) {
        const matrix = mul(rotY(ry * RAD), mul(rotZ(rz * RAD), rotX(rx * RAD)));
        this.boxes.push({ center, size, matrix, glow, bone: this.bone, slot: this.patch(colors) });
        return this;
    }

    /** 두 점을 잇는 막대. ext만큼 더 길게 겹칩니다. */
    beam(p, q, width, depth, colors, { ext = 0, glow = false } = {}) {
        const v = q.map((x, i) => x - p[i]), length = Math.hypot(...v);
        return this.box(p.map((x, i) => (x + q[i]) / 2), [width, length + ext, depth], colors,
            { rx: Math.acos(v[1] / length) / RAD, ry: Math.atan2(v[0], v[2]) / RAD, glow });
    }

    /** 앞을 보는 평면 위에서 두 점을 잇는 판. */
    panel(p, q, z, width, depth, colors, glow = false) {
        const x = q[0] - p[0], y = q[1] - p[1];
        return this.box([(p[0] + q[0]) / 2, (p[1] + q[1]) / 2, z], [width, Math.hypot(x, y), depth], colors,
            { rz: Math.atan2(-x, y) / RAD, glow });
    }

    /** flat이 아니면 양끝이 가늘어지는 초승달이 됩니다. */
    arc([x, y, z], radius, from, to, steps, width, colors, { flat = false, depth = 1.2 } = {}) {
        // 닫힌 고리는 처음과 끝이 겹치므로 마지막 조각을 뺍니다.
        const count = Math.abs(to - from) >= 360 ? steps - 1 : steps;
        for (let i = 0; i <= count; i++) {
            const t = i / steps, a = from + (to - from) * t;
            const w = width * (flat ? 1 : Math.sin(Math.PI * (t * .9 + .05))) + .5;
            // 이웃한 조각의 앞면이 깜빡이지 않게 두께를 번갈아 달리합니다.
            this.box([x + Math.cos(a * RAD) * radius, y + Math.sin(a * RAD) * radius, z],
                [w, Math.abs(to - from) * RAD * radius / steps * 1.25, depth + (i % 2) * .06], colors, { rz: a, glow: true });
        }
        return this;
    }

    disc([x, y, z], radius, colors) {
        for (let i = -radius; i <= radius; i++) {
            this.box([x, y + i, z], [2 * Math.sqrt((radius + .4) ** 2 - i * i), 1, 1], colors, { glow: true });
        }
        return this;
    }

    rays([x, y, z], radius, count, length, colors) {
        for (let i = 0; i < count; i++) {
            const a = i * 360 / count;
            this.box([x + Math.cos(a * RAD) * radius, y + Math.sin(a * RAD) * radius, z],
                [i % 2 ? length * .6 : length, 1.2, .9], colors, { rz: a, glow: true });
        }
        return this;
    }

    /** 모델을 k배로 줄여 씁니다. clips(sway)는 { 이름: [loop, 길이, 뼈별 키프레임] }을 돌려줍니다. */
    write(k, clips) {
        const { name, pivots, parents } = this;
        const elements = [], cubes = Object.fromEntries(Object.keys(pivots).map(bone => [bone, []]));
        this.boxes.forEach((box, index) => {
            const center = box.center.map(v => v * k), half = box.size.map(v => v * k / 2), m = box.matrix;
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
            cubes[box.bone].push(uuid);
        });

        const group = (id, children) => ({
            name: id, origin: (pivots[id] ?? [0, 0, 0]).map(v => round(v * k)), color: 0, uuid: uid(name, 'group', id),
            export: true, mirror_uv: false, isOpen: true, locked: false, visibility: true, autouv: 0, children
        });
        const parts = Object.keys(pivots).filter(bone => bone !== 'body' && cubes[bone].length);
        const branch = bone => group(bone, [...cubes[bone], ...parts.filter(part => (parents[part] ?? 'body') === bone).map(branch)]);
        const body = branch('body');

        // 각도는 오른손 방향으로 적습니다. Blockbench 애니메이션은 X·Y 회전과 X 이동의 부호가 반대입니다.
        const keyframe = (id, bone, channel, [time, x, y, z]) => {
            const flip = channel === 'rotation' ? [-1, -1, 1] : channel === 'position' ? [-1, 1, 1] : [1, 1, 1];
            const [px, py, pz] = [x, y, z].map((v, i) => `${round(v * flip[i] * (channel === 'position' ? k : 1)) + 0}`);
            return {
                channel, data_points: [{ x: px, y: py, z: pz }], uuid: uid(name, id, bone, channel, time), time,
                color: -1, interpolation: 'linear', bezier_linked: true,
                bezier_left_time: [-.1, -.1, -.1], bezier_left_value: [0, 0, 0],
                bezier_right_time: [.1, .1, .1], bezier_right_value: [0, 0, 0]
            };
        };
        const animation = (id, loop, length, channels) => ({
            uuid: uid(name, 'animation', id), name: id, loop, override: false, length, snapping: 20, selected: false,
            anim_time_update: '', blend_weight: '', start_delay: '', loop_delay: '',
            animators: Object.fromEntries(Object.entries(channels).filter(([bone]) => cubes[bone].length)
                .map(([bone, tracks]) => [uid(name, 'group', bone), {
                    name: bone, type: 'bone', keyframes: Object.entries(tracks).flatMap(([channel, frames]) =>
                        frames.map(frame => keyframe(id, bone, channel, frame)))
                }]))
        });
        // 부드럽게 한 바퀴 도는 흔들림. value는 -1~1을 받아 [x, y, z]를 돌려줍니다.
        const sway = (length, value, phase = 0) => Array.from({ length: 17 }, (_, i) =>
            [round(length * i / 16), ...value(Math.sin(2 * Math.PI * (i / 16 + phase)))]);
        const animations = Object.entries(clips(sway)).map(([id, [loop, length, channels]]) =>
            animation(id, loop, length, channels));

        const model = {
            meta: { format_version: '4.5', model_format: 'free', box_uv: false },
            name, model_identifier: `semion_td_tower_${name}`, visible_box: [3, 3, 0],
            variable_placeholders: '', variable_placeholder_buttons: [], timeline_setups: [], unhandled_root_fields: {},
            resolution: { width: UV, height: UV }, elements, outliner: [group('root', [body])],
            textures: [{
                path: '', name: `${name}_texture.png`, folder: 'block', namespace: '', id: '0', particle: false,
                render_mode: 'default', render_sides: 'auto', frame_time: 1, frame_order_type: 'loop', frame_order: '',
                frame_interpolate: false, visible: true, mode: 'bitmap', saved: false, uuid: uid(name, 'texture'),
                relative_path: '', source: `data:image/png;base64,${png(this.pixels, UV).toString('base64')}`
            }],
            animations
        };
        mkdirSync(OUT, { recursive: true });
        writeFileSync(`${OUT}/${name}.bbmodel`, JSON.stringify(model));
        console.log(name, elements.length, 'cubes,', parts.length + 1, 'bones');
    }

    faces(box, index) {
        const [w, h, d] = box.size;
        const sizes = { north: [w, h], south: [w, h], east: [d, h], west: [d, h], up: [w, d], down: [w, d] };
        return Object.fromEntries(Object.entries(sizes).map(([face, size], i) => {
            const [fw, fh] = size.map(v => Math.min(PATCH, v));
            const u = box.slot[0] + Math.floor(hash(index, i, 1, 2) * (PATCH - Math.ceil(fw) + 1));
            const v = box.slot[1] + Math.floor(hash(index, i, 3, 4) * (PATCH - Math.ceil(fh) + 1));
            return [face, { uv: [u, v, u + fw, v + fh].map(round), texture: 0 }];
        }));
    }
}
