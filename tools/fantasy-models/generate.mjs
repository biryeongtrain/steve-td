#!/usr/bin/env node
// 판타지 빌더의 결정 정령 Blockbench 모델을 만듭니다. 저장소 루트에서 실행합니다.
//   node tools/fantasy-models/generate.mjs
// 모델은 -z(Blockbench north)를 바라보며, 움직이는 부분마다 그룹(뼈) 하나를 씁니다.
import { createHash } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import { deflateSync } from 'node:zlib';

const OUT = 'src/main/resources/model/semion-td/tower';
const UV = 64; // UV 공간
const DENS = 2; // 모델 1픽셀에 텍셀 2×2
const TEX = UV * DENS;

const uid = (...parts) => {
    const h = createHash('md5').update(parts.join('/')).digest('hex');
    return `${h.slice(0, 8)}-${h.slice(8, 12)}-3${h.slice(13, 16)}-8${h.slice(17, 20)}-${h.slice(20, 32)}`;
};
const rgb = hex => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));

function png(pixels, size) {
    const crcOf = buffer => {
        let c = ~0;
        for (const b of buffer) {
            c ^= b;
            for (let k = 0; k < 8; k++) c = c & 1 ? (c >>> 1) ^ 0xedb88320 : c >>> 1;
        }
        return ~c >>> 0;
    };
    const chunk = (type, data) => {
        const body = Buffer.concat([Buffer.from(type), data]);
        const out = Buffer.alloc(body.length + 8);
        out.writeUInt32BE(data.length, 0);
        body.copy(out, 4);
        out.writeUInt32BE(crcOf(body), body.length + 4);
        return out;
    };
    const header = Buffer.alloc(13);
    header.writeUInt32BE(size, 0);
    header.writeUInt32BE(size, 4);
    header.set([8, 6, 0, 0, 0], 8);
    const raw = Buffer.alloc(size * (size * 4 + 1));
    for (let y = 0; y < size; y++) pixels.copy(raw, y * (size * 4 + 1) + 1, y * size * 4, (y + 1) * size * 4);
    return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
        chunk('IHDR', header), chunk('IDAT', deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

/** 넓은 띠의 아래·위 높이. 위는 밝은 윗면, 아래는 어두운 아랫면입니다. */
const BELT = [10, 14];

/** 깎인 보석처럼 윗면·띠·아랫면을 나누고, 면마다 가운데 모서리에서 밝기를 꺾습니다. */
function crystalLevel(face, x, y, z) {
    const zone = y > BELT[1] ? 3 : y < BELT[0] ? 1 : 2;
    if (face === 'up') return zone;
    if (face === 'down') return zone - 1;
    const side = { north: -x, south: x, east: -z, west: z }[face];
    return zone + (side > 0 ? 1 : 0) + (face === 'north' || face === 'east' ? 0 : -1) + (zone === 3 ? 1 : 0);
}

/**
 * shards: 주위를 도는 조각 수, sparks: 위아래 빛 장식 여부.
 * 빛 장식이 땅에 묻히지 않도록 그만큼 전체를 띄웁니다.
 */
function build(name, palette, { shards = 0, sparks = false } = {}) {
    const lift = sparks ? 4 : 0;
    const pixels = Buffer.alloc(TEX * TEX * 4);
    const elements = [];
    let penX = 0, penY = 0, rowH = 0;

    const cube = (id, from, to, paint) => {
        const [w, h, d] = [0, 1, 2].map(i => to[i] - from[i]);
        const sizes = { north: [w, h], south: [w, h], east: [d, h], west: [d, h], up: [w, d], down: [w, d] };
        const faces = {};
        for (const [face, [fw, fh]] of Object.entries(sizes)) {
            // 윗면·아랫면은 단색이라 텍셀 하나만 씁니다.
            const flat = face === 'up' || face === 'down';
            const uw = flat ? 1 / DENS : fw, uh = flat ? 1 / DENS : fh;
            const cw = Math.ceil(uw * DENS) / DENS, ch = Math.ceil(uh * DENS) / DENS;
            if (penX + cw > UV) { penX = 0; penY += rowH; rowH = 0; }
            if (penY + ch > UV) throw new Error('texture atlas is full');
            for (let py = 0; py < ch * DENS; py++) {
                for (let px = 0; px < cw * DENS; px++) {
                    const s = (px + .5) / DENS, t = (py + .5) / DENS;
                    const point = {
                        north: [to[0] - s, to[1] - t, from[2]], south: [from[0] + s, to[1] - t, to[2]],
                        east: [to[0], to[1] - t, to[2] - s], west: [from[0], to[1] - t, from[2] + s],
                        up: [from[0] + s, to[1], from[2] + t], down: [from[0] + s, from[1], to[2] - t]
                    }[face];
                    const color = rgb(paint(face, ...point));
                    pixels.set([...color, 255], ((penY * DENS + py) * TEX + penX * DENS + px) * 4);
                }
            }
            faces[face] = { uv: [penX, penY, penX + uw, penY + uh], texture: 0 };
            penX += cw;
            rowH = Math.max(rowH, ch);
        }
        const uuid = uid(name, 'cube', id);
        elements.push({
            name: id, box_uv: false, rescale: false, locked: false, render_order: 'default',
            allow_mirror_modeling: true,
            from: [from[0], from[1] + lift, from[2]], to: [to[0], to[1] + lift, to[2]], autouv: 0, color: 0, origin: [0, 0, 0], faces, type: 'cube', uuid
        });
        return uuid;
    };

    const crystal = (face, x, y, z) => {
        // 앞면의 눈: 짙은 두 칸과 흰 반사점.
        if (face === 'north' && z <= -4 && y > 11 && y < 13 && Math.abs(x) > 1 && Math.abs(x) < 2) {
            return y > 12.5 && (x > 0 ? x > 1.5 : x > -1.5) ? palette.shine : palette.eye;
        }
        // 윗면 왼쪽 모서리의 반사광.
        if (face === 'north' && x > 1 && x < 1.5 && y > 14.5 && y < 17) return palette.shine;
        return palette.ramp[Math.max(0, Math.min(5, crystalLevel(face, x, y, z)))];
    };

    // 1픽셀 층을 쌓아 양끝을 뾰족하게 만듭니다. [아래, 위, 반너비]
    const layers = [];
    for (let y = 2; y < BELT[0]; y++) layers.push([y, y + 1, .5 + (y - 2) * .43]);
    layers.push([10, 11, 3.7], [11, 13, 4], [13, 14, 3.8]);
    for (let y = BELT[1]; y < 23; y++) layers.push([y, y + 1, 3.5 - (y - BELT[1]) * .37]);
    const body = [];
    layers.forEach(([y0, y1, half], i) => {
        // 상자 두 개를 십자로 겹쳐 모서리를 깎습니다. 겹친 면이 깜빡이지 않도록 하나는 살짝 줄입니다.
        const a = +half.toFixed(2), b = +(half * .62).toFixed(2);
        body.push(cube(`crystal_${i}_a`, [-b, y0, -a], [b, y1, a], crystal));
        if (half >= 1) body.push(cube(`crystal_${i}_b`, [-a, y0 + .02, -b], [a, y1 - .02, b], crystal));
    });

    const group = (id, origin, children) => ({
        name: id, origin, color: 0, uuid: uid(name, 'group', id), export: true, mirror_uv: false,
        isOpen: true, locked: false, visibility: true, autouv: 0, children
    });

    // 작은 마름모. 중심에서 멀어질수록 가늘어지는 층을 쌓습니다.
    const gem = (id, cx, cy, cz, halves, paint) => halves.map((half, i) => {
        const y = cy - halves.length / 2 + i;
        return cube(`${id}_${i}${paint === glow ? '_glow' : ''}`, [cx - half, y, cz - half], [cx + half, y + 1, cz + half],
            (face, x, py, z) => paint(face, x - cx, py - cy, z - cz));
    });
    const shard = (face, x, y, z) => {
        const side = { north: -x, south: x, east: -z, west: z, up: 1, down: -1 }[face];
        return palette.shard[Math.max(0, Math.min(3, (y > 0 ? 2 : 1) + (side > 0 ? 1 : 0) - (face === 'down' ? 1 : 0)))];
    };
    const glow = () => palette.spark;

    const orbit = [];
    for (let i = 0; i < shards; i++) {
        const angle = 2 * Math.PI * i / shards + (shards > 2 ? Math.PI / 4 : 0);
        const x = +(Math.cos(angle) * 8.5).toFixed(3), z = +(Math.sin(angle) * 8.5).toFixed(3);
        // 네 조각이면 높이를 번갈아 둡니다.
        const y = 12 + (shards > 2 ? (i % 2 ? 2.5 : -2.5) : 0);
        orbit.push(...gem(`shard_${i}`, x, y, z, [.4, .8, 1.2, 1.4, 1.2, .8, .4], shard));
    }
    if (sparks) {
        body.push(...gem('spark_top', 0, 26, 0, [.5, 1.1, 1.1, .5], glow));
        body.push(...gem('spark_bottom', 0, -1, 0, [.5, 1.1, 1.1, .5], glow));
    }
    const bones = [group('crystal', [0, 12 + lift, 0], body)];
    if (shards) bones.push(group('orbit', [0, 12 + lift, 0], orbit));
    const outliner = [group('root', [0, 0, 0], bones)];

    const animation = (id, loop, length, channels) => ({
        uuid: uid(name, 'animation', id), name: id, loop, override: false, length, snapping: 20, selected: false,
        anim_time_update: '', blend_weight: '', start_delay: '', loop_delay: '',
        animators: Object.fromEntries(Object.entries(channels).filter(([bone]) => bone !== 'orbit' || shards).map(([bone, tracks]) =>
            [uid(name, 'group', bone), {
                name: bone, type: 'bone',
                keyframes: Object.entries(tracks).flatMap(([channel, frames]) => frames.map(([time, x, y, z]) => ({
                    channel, data_points: [{ x: `${x}`, y: `${y}`, z: `${z}` }],
                    uuid: uid(name, id, ...(bone === 'crystal' ? [] : [bone]), channel, time), time, color: -1, interpolation: 'linear',
                    bezier_linked: true, bezier_left_time: [-.1, -.1, -.1], bezier_left_value: [0, 0, 0],
                    bezier_right_time: [.1, .1, .1], bezier_right_value: [0, 0, 0]
                })))
            }]))
    });
    // 조각은 두 개든 네 개든 반 바퀴마다 같은 모양이라, 한 동작에 반 바퀴씩 돌면 이음매가 없습니다.
    const orbitTurn = (length, degrees) => Array.from({ length: 5 }, (_, i) =>
        [+(length * i / 4).toFixed(3), 0, degrees * i / 4, 0]);
    const wave = (length, steps, height) => Array.from({ length: steps + 1 }, (_, i) =>
        [+(length * i / steps).toFixed(3), 0, +(Math.sin(2 * Math.PI * i / steps) * height).toFixed(3), 0]);

    const model = {
        meta: { format_version: '4.5', model_format: 'free', box_uv: false },
        name, model_identifier: `semion_td_tower_${name}`, visible_box: [2, 2, 0],
        variable_placeholders: '', variable_placeholder_buttons: [], timeline_setups: [], unhandled_root_fields: {},
        resolution: { width: UV, height: UV }, elements, outliner,
        textures: [{
            path: '', name: `${name}_texture.png`, folder: 'block', namespace: '', id: '0', particle: false,
            render_mode: 'default', render_sides: 'auto', frame_time: 1, frame_order_type: 'loop', frame_order: '',
            frame_interpolate: false, visible: true, mode: 'bitmap', saved: false, uuid: uid(name, 'texture'),
            relative_path: '', source: `data:image/png;base64,${png(pixels, TEX).toString('base64')}`
        }],
        animations: [
            animation('idle', 'loop', 3.2, {
                crystal: {
                    position: wave(3.2, 16, 1.2),
                    rotation: [[0, 0, 0, 0], [.8, 0, 9, 3], [1.6, 0, 0, 0], [2.4, 0, -9, -3], [3.2, 0, 0, 0]]
                },
                orbit: { rotation: orbitTurn(3.2, 180) }
            }),
            animation('walk', 'loop', 1.2, {
                crystal: {
                    position: wave(1.2, 8, .8),
                    rotation: [[0, 12, 0, 0], [.3, 12, 0, 5], [.6, 12, 0, 0], [.9, 12, 0, -5], [1.2, 12, 0, 0]]
                },
                orbit: { rotation: orbitTurn(1.2, 180) }
            }),
            // 한 바퀴 돌며 앞으로 튕깁니다. 조각도 빠르게 돕니다.
            animation('attack', 'once', .5, {
                crystal: {
                    position: [[0, 0, 0, 0], [.1, 0, .5, 1.5], [.25, 0, 0, -3.5], [.5, 0, 0, 0]],
                    rotation: [[0, 0, 0, 0], [.1, 0, -20, 0], [.2, 0, 100, 0], [.3, 0, 220, 0], [.4, 0, 320, 0], [.5, 0, 360, 0]]
                },
                orbit: { rotation: orbitTurn(.5, 360) }
            })
        ]
    };
    mkdirSync(OUT, { recursive: true });
    writeFileSync(`${OUT}/${name}.bbmodel`, JSON.stringify(model));
    console.log(name, elements.length, 'cubes', `atlas ${penY + rowH}/${UV}`);
}

// 어두운 색에서 밝은 색 순서입니다.
build('fantasy_colorless_crystal', {
    ramp: ['#8792ae', '#a3aec8', '#bcc6dc', '#d3dbeb', '#e8edf7', '#ffffff'],
    eye: '#39425f', shine: '#ffffff'
});
build('fantasy_spring_crystal', {
    ramp: ['#2f7fae', '#429bc6', '#5db6d8', '#82cfe6', '#ade4f1', '#d8f6fb'],
    eye: '#163f63', shine: '#ffffff', shard: ['#429bc6', '#82cfe6', '#ade4f1', '#e6fafd']
}, { shards: 2 });
build('fantasy_radiant_spring_crystal', {
    ramp: ['#c07a1e', '#d9962b', '#edb03c', '#f8c95a', '#ffdf86', '#fff2bd'],
    eye: '#5c3510', shine: '#ffffff', shard: ['#2f9fc8', '#4fc0e0', '#86dcef', '#d0f5fb'], spark: '#9deeff'
}, { shards: 4, sparks: true });
build('fantasy_star_crystal', {
    ramp: ['#6a57b5', '#806dca', '#9886dc', '#b1a1ea', '#cbbff5', '#e8e1ff'],
    eye: '#2b1f5c', shine: '#ffe98f', shard: ['#806dca', '#b1a1ea', '#cbbff5', '#f2edff']
}, { shards: 2 });
build('fantasy_dusk_star_crystal', {
    ramp: ['#251a55', '#33246f', '#44308a', '#5840a3', '#7055bb', '#9075d2'],
    eye: '#ffd6ec', shine: '#ffffff', shard: ['#a8457f', '#d4659f', '#ee8fbf', '#ffc6e0'], spark: '#ffb0dc'
}, { shards: 4, sparks: true });
