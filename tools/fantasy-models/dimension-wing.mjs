#!/usr/bin/env node
// 판타지 빌더의 차원날개(나비 날개를 단 요정용) Blockbench 모델을 만듭니다. 저장소 루트에서 실행합니다.
//   node tools/fantasy-models/dimension-wing.mjs
// 앞은 -z입니다. 불타는 가지에 매달려 떠 있고, spark 뼈는 대기 중에도 차례로 반짝입니다.
import { RAD, Rig } from './rig.mjs';

const SKIN = ['#1f9c93', '#28aea2', '#23a49a'], SHADE = ['#14716f', '#187f7b'], BELLY = ['#f0b04a', '#ffc766'];
const WING = ['#b3202a', '#c42b30', '#a81a28'], VEIN = ['#5a0f1f', '#6b1424'], SPOT = ['#ffb22e', '#ffd257'];
const PINK = ['#ff5fb0', '#ff86c6'], BARK = ['#c2461a', '#e0641f', '#8f2f14'], EMBER = ['#ff9a2a', '#ffc84a'];
const CRYSTAL = ['#b44cff', '#cf7bff'], CORE = ['#f0c8ff', '#ffffff'];
const MOUTH = ['#3a0f2a'], FANG = ['#ffffff', '#f4f0e0'];
const SIDES = [['l', -1], ['r', 1]];
/** 반짝임의 자리와 크기. 앞뒤로 흩어 두어 어느 쪽에서 봐도 몇 개는 보입니다. */
const SPARKS = [[-11, 25, -3, 1], [12, 27, 1, .8], [-14, 10, 5, .8], [13.5, 9, -4, 1], [4, 33, -4, .7],
    [-6, 4, -8, .7], [7, 17, -10, .9], [-3, 20, 9, 1]];
const STAR = ['#fff3b0', '#f3c4ff', '#b8f7ff'];

const PIVOTS = {
    body: [0, 0, 0], neck: [0, 15, -1], wing_l: [-1.6, 14.5, 3], wing_r: [1.6, 14.5, 3], tail: [0, 7.5, 2.5],
    horn_l: [-1.8, 26, -3.4], horn_r: [1.8, 26, -3.4],
    ...Object.fromEntries(SPARKS.map(([x, y, z], i) => [`spark_${i}`, [x, y, z]]))
};

const m = new Rig('fantasy_dimension_wing', PIVOTS);

// 불타는 가지와 그 끝에 자란 보라 수정
m.on('body').beam([-5.4, 1.4, -1.5], [1.4, 7, -5], 3.2, 3.2, BARK, { ext: 1 }).beam([1.4, 7, -5], [6.6, 14, -6], 2.6, 2.6, BARK, { ext: 1 });
m.beam([-1.4, 4.6, -3.6], [-4.4, 8, -5.4], 1.4, 1.4, BARK).box([-4.7, 8.6, -5.6], [1.8, 1.8, 1.8], EMBER, { ry: 45, glow: true });
[[-4.6, 2.8, -3], [-1.6, 5, -5], [2, 8.4, -6.6], [4.6, 11.2, -7]].forEach(([x, y, z], i) =>
    m.box([x, y, z], [1, 2.2, .7], EMBER, { rz: -38 + i * 6, glow: true }));
[[6.8, 16.6, -6.2, 2.4, 6, 0, 0], [8.8, 15.4, -5.6, 1.7, 4.6, -32, 0], [5, 16, -7, 1.6, 4.2, 26, 0], [6.8, 15, -8.2, 1.5, 3.8, 0, -34],
    [7.4, 15, -4.2, 1.5, 3.6, -8, 34]].forEach(([x, y, z, w, h, rz, rx], i) =>
    m.box([x, y, z], [w, h, w], i % 2 ? CORE : CRYSTAL, { rz, rx, ry: 0, glow: true }));

// 몸과 팔다리
m.beam([0, 7, 2], [0, 15.5, -.6], 6.4, 6, SKIN, { ext: 2 }).box([0, 7.4, 1.8], [7, 5, 6.2], SHADE);
for (let i = 0; i < 4; i++) m.box([0, 7.4 + i * 2.4, -1.6 - i * .55], [4.4 - Math.abs(i - 1) * .3, 2.6, 1.4], [BELLY[i % 2]], { rx: -14 });
for (const [, s] of SIDES) {
    m.beam([s * 2.8, 13.4, -1.6], [s > 0 ? 4.2 : -.4, 11.2, -5.2], 1.9, 1.9, SKIN, { ext: .8 });
    m.box([s > 0 ? 4.4 : -.2, 11, -6], [2.2, 1.6, 2], SHADE);
    m.beam([s * 2.8, 7, .4], [s * 3.2 - .6, 4.6, -4], 2.3, 2.3, SKIN, { ext: .8 }).box([s * 3.2 - .6, 4.6, -5], [2.4, 1.6, 2.6], SHADE);
}
[[14.6, 3.4], [11.4, 4.8], [8.2, 5.4]].forEach(([y, z]) => m.box([0, y, z], [.9, 2.2, 1.6], PINK, { rx: 30, glow: true }));

// 큰 머리와 눈
m.on('neck').beam([0, 14.6, -1], [0, 19.6, -2.4], 4, 4.2, SKIN, { ext: 1 });
m.box([0, 22.8, -3.4], [9.2, 7, 7.4], SKIN).box([0, 20.9, -7.6], [5.8, 2.8, 2.2], SKIN).box([0, 19.3, -6.4], [5, .9, 4], BELLY);
m.box([0, 26.5, -3.2], [6, 1, 5], SHADE);
for (const [, s] of SIDES) {
    m.box([s * .8, 22, -8.75], [.5, .4, .3], ['#0f5553']);
    // 반쯤 감은 눈: 바깥이 살짝 올라간 얇은 눈꺼풀 아래로 세로 동공이 보입니다.
    m.box([s * 2.8, 23.7, -7], [3.4, 1.8, .6], ['#ffe04a', '#fff08a'], { glow: true, rz: s * 6 });
    m.box([s * 2.5, 23.6, -7.35], [.8, 1.7, .3], ['#2a1030']).box([s * 2.5 + .3, 24, -7.5], [.4, .4, .2], ['#ffffff'], { glow: true });
    m.box([s * 2.9, 24.7, -7.1], [3.9, .8, 1.1], SHADE, { rz: s * 10 }).box([s * 4.8, 25.3, -6.9], [1.1, .6, .8], SHADE, { rz: s * 34 });
    m.box([s * 3.7, 21.6, -7.15], [1.5, .8, .3], PINK);
    // 한껏 올라간 입꼬리와 삐져나온 작은 송곳니
    m.box([s * .8, 20.2, -8.75], [1.7, .45, .3], MOUTH, { rz: s * 4 }).box([s * 2.25, 20.7, -8.75], [1.5, .45, .3], MOUTH, { rz: s * 36 });
    m.box([s * 1.5, 19.85, -8.85], [.75, .8, .4], FANG).box([s * 1.5, 19.3, -8.85], [.38, .5, .3], FANG);
    // 귀 지느러미
    m.box([s * 5.6, 22.8, -1.4], [3.8, 2.8, .8], PINK, { rz: s * 22, ry: s * 24 }).box([s * 5.3, 21, -1.2], [2.6, 1.8, .7], WING, { rz: -s * 10, ry: s * 24 });
}

// 끝이 말린 더듬이
for (const [side, s] of SIDES) {
    const curl = [[1.8, 26, -3.4], [3, 29.4, -3.6], [5.2, 31.8, -4.4], [7.6, 31.8, -5.2], [8.4, 29.8, -5.4]].map(([x, y, z]) => [s * x, y, z]);
    m.on(`horn_${side}`);
    curl.slice(1).forEach((point, i) => m.beam(curl[i], point, 1.4 - i * .15, 1.4 - i * .15, PINK, { ext: .6 }));
    m.box(curl[4], [1.9, 1.9, 1.9], ['#ffd0ea', '#ffffff'], { ry: 45, glow: true });
}

// 나비 날개: 위아래 두 장, 어두운 테두리와 빛나는 무늬
for (const [side, s] of SIDES) {
    const at = (x, y) => [s * x, y], z = 3.6, root = at(1.6, 14.5);
    m.on(`wing_${side}`);
    const upper = [[7.6, 27.6], [12.4, 27.8], [16.4, 25], [17, 20.4], [13.6, 16.4]], lower = [[13.4, 12.6], [12.6, 7.6], [8.6, 4.6], [5, 6.6]];
    upper.forEach((tip, i) => m.panel(root, at(...tip), z + i * .13, [3.8, 5, 5.6, 5.6, 4.6][i], .6, [WING[i % 3]]));
    lower.forEach((tip, i) => m.panel(root, at(...tip), z + .8 + i * .13, [4.4, 4.8, 4.6, 3.2][i], .6, [WING[(i + 1) % 3]]));
    for (const [tips, base] of [[upper, z + .3], [lower, z + 1]]) {
        tips.forEach((tip, i) => {
            m.panel(root, at(...tip), base, .7, 1.3, VEIN);
            if (i) m.panel(at(...tips[i - 1]), at(...tip), base, 1.5, 1.24, VEIN);
            m.box([...at(...tip), base], i % 2 ? [1.9, 1.9, 1.5] : [1.4, 1.4, 1.45], i % 2 ? SPOT : PINK, { rz: 45, glow: true });
        });
    }
    [[8, 23.6, 2.2], [12.4, 23.8, 2.6], [13.4, 20.2, 2], [8.8, 19.4, 1.5], [10.4, 10.4, 2.3], [7.4, 8.2, 1.6], [6.6, 12, 1.2]].forEach(([x, y, size], i) =>
        m.box([...at(x, y), z + (i > 3 ? 1 : .3)], [size, size, 1.7], SPOT, { rz: i * 30, glow: true }));
}

// 가지 아래로 말리는 꼬리
const tail = [[0, 7.5, 2.5], [-2.4, 3.6, 5.6], [-6.4, 1.8, 5.4], [-9.2, 2.6, 2], [-9.4, 5.6, -.8], [-7.4, 7.6, -1.6]];
m.on('tail');
tail.slice(1).forEach((point, i) => m.beam(tail[i], point, 3.6 - i * .5, 3.6 - i * .5, i % 2 ? SHADE : SKIN, { ext: 1 }));
m.box(tail[5], [2.6, 2.6, 2.6], PINK, { ry: 45, rz: 45, glow: true });

SPARKS.forEach(([x, y, z, size], i) => {
    const color = [STAR[i % 3]];
    m.on(`spark_${i}`).box([x, y, z], [.5 * size, 4.2 * size, .5 * size], color, { glow: true });
    m.box([x, y, z], [4.2 * size, .5 * size, .5 * size], color, { glow: true }).box([x, y, z], [.5 * size, .5 * size, 4.2 * size], color, { glow: true });
    m.box([x, y, z], [1.2 * size, 1.2 * size, 1.2 * size], ['#ffffff'], { ry: 45, glow: true });
});

/** 한 바퀴(length초) 동안 자리마다 두 번씩, 서로 어긋나게 커졌다 사라집니다. */
const twinkle = length => Object.fromEntries(SPARKS.map((_, i) => [`spark_${i}`, {
    scale: Array.from({ length: 33 }, (__, step) => {
        const wave = Math.sin(2 * Math.PI * (step / 32 * 2 + i * 3 / SPARKS.length));
        const size = Math.max(.02, wave) ** 1.5 || .02;
        return [length * step / 32, size, size, size].map(v => Math.max(0, +v.toFixed(3)));
    })
}]));

m.write(.92, sway => {
    const wings = (length, angle, phase = 0) => Object.fromEntries(SIDES.map(([side, s]) =>
        [`wing_${side}`, { rotation: sway(length, v => [0, -s * (10 + v * angle), 0], phase) }]));
    const horns = (length, angle) => Object.fromEntries(SIDES.map(([side, s]) =>
        [`horn_${side}`, { rotation: sway(length, v => [v * angle, 0, -s * v * angle * .6], .15) }]));
    const jab = i => [[.03 + i * .15, 6], [.1 + i * .15, -16]];
    return {
        idle: ['loop', 4, {
            body: { position: sway(4, v => [0, 1 + v * .7, 0]) },
            // 고개를 갸웃한 채 두리번거립니다.
            neck: { rotation: sway(4, v => [v * 2, v * 7, 7 + v * 3], .2) },
            tail: { rotation: sway(4, v => [0, v * 7, 0], .3) },
            ...wings(4, 16, .1), ...horns(4, 5), ...twinkle(4)
        }],
        walk: ['loop', .6, {
            body: { position: sway(.6, v => [0, 1.4 + v, 0]), rotation: [[0, -8, 0, 0], [.6, -8, 0, 0]] },
            tail: { rotation: sway(.6, v => [v * 8, 0, 0], .3) },
            ...wings(.6, 34), ...horns(.6, 6), ...twinkle(2.4)
        }],
        // 세 번 연달아 쪼며 날개를 칩니다.
        attack: ['once', .5, {
            body: { position: [[0, 0, 1, 0], [.1, 0, 1.4, -1.6], [.17, 0, 1, -.4], [.25, 0, 1.4, -1.6], [.32, 0, 1, -.4], [.4, 0, 1.4, -1.6], [.5, 0, 1, 0]] },
            neck: { rotation: [[0, 0, 0, 0], ...[0, 1, 2].flatMap(jab).map(([time, angle]) => [time, angle, 0, 0]), [.5, 0, 0, 0]] },
            ...Object.fromEntries(SIDES.map(([side, s]) => [`wing_${side}`, { rotation: [[0, 0, -s * 10, 0], [.1, 0, -s * 44, 0],
                [.17, 0, s * 6, 0], [.25, 0, -s * 44, 0], [.32, 0, s * 6, 0], [.4, 0, -s * 44, 0], [.5, 0, -s * 10, 0]] }]))
        }]
    };
});
