#!/usr/bin/env node
// 판타지 빌더의 밀랍비늘(녹아내리는 밀랍 용) Blockbench 모델을 만듭니다. 저장소 루트에서 실행합니다.
//   node tools/fantasy-models/waxscale.mjs
// 앞은 -z입니다. 뿔은 불 켜진 양초이고, drip 뼈는 대기 중에 촛농이 맺혔다가 흘러내립니다.
import { Rig } from './rig.mjs';

const WAX = ['#f2a83c', '#f7b64c', '#eea032'], SHADE = ['#d78526', '#cc7a1e'], PALE = ['#ffd987', '#ffe4a4'], CREAM = ['#fff0c4', '#ffe9b0'];
const FLAME = ['#ff8a1f', '#ffa52e'], CORE = ['#ffe27a', '#fff6c8'], WICK = ['#4a2a18'], DARK = ['#6b3410'], EYE = ['#fff9e0'];
const SIDES = [['l', -1], ['r', 1]];
/** 촛농이 맺히는 자리와 굵기. */
const DRIPS = [[-6.6, 15.4, -5.6, 1.2], [6.8, 14.6, -4.6, 1.1], [0, 21.6, -15.2, 1.1], [-14.4, 15.6, 3.6, 1.2], [15, 14.4, 3.6, 1.2],
    [-2.2, 10, -7.2, 1.3], [3, 8.4, -7.2, 1.1]];

const PIVOTS = {
    body: [0, 0, 0], neck: [0, 18, 0], jaw: [0, 21, -5], wing_l: [-3.4, 19, 3.4], wing_r: [3.4, 19, 3.4],
    arm_l: [-5.4, 16.4, -1.6], arm_r: [5.4, 16.4, -1.6], tail: [0, 4, 6],
    flame_l: [-3, 35.8, .6], flame_r: [3, 35.8, .6], flame_t: [-6.8, 9.6, 12.6],
    ...Object.fromEntries(DRIPS.map(([x, y, z], i) => [`drip_${i}`, [x, y, z]]))
};

const m = new Rig('fantasy_waxscale', PIVOTS, { jaw: 'neck', flame_l: 'neck', flame_r: 'neck', flame_t: 'tail', drip_2: 'neck' });
/** 아래로 흐르다 끝이 뭉친 촛농. */
const run = (x, y, z, length, width, colors) => m.box([x, y - length / 2, z], [width, length, width], colors)
    .box([x, y - length, z], [width * 1.35, width * 1.3, width * 1.35], colors);

// 발밑에 고인 밀랍
m.on('body').box([0, .5, 0], [17, 1, 14], WAX).box([0, .45, 0], [12, .9, 19], WAX).box([-7, .4, -5], [6, .8, 5], SHADE, { ry: 30 });
m.box([7.4, .4, 5], [7, .8, 5], SHADE, { ry: 24 }).box([5, .55, -7.4], [5, 1.1, 4], PALE, { ry: 14 }).box([-9.4, .35, 3], [3, .7, 3], PALE, { ry: 45 });

// 아래로 퍼진 몸통과 층층이 흘러내린 배
m.box([0, 4.6, 1], [13, 8, 12], WAX).box([0, 10.4, .6], [11.6, 7, 10.4], WAX).box([0, 16, .4], [10, 6.4, 8.6], WAX);
m.box([0, 2.6, .6], [14.6, 3.6, 13.4], SHADE).box([0, 19, .2], [7.4, 3, 6.8], SHADE);
[[4, 8.8], [7.4, 8.2], [10.8, 7.4], [14, 6.4]].forEach(([y, width], i) => m.box([0, y, -5.6 + i * .5], [width, 3, 1.8], i % 2 ? CREAM : PALE));
[[-4.4, 13.4, -5, 5, 1.3], [4.6, 12.4, -5.3, 6.4, 1.2], [-1.4, 5.8, -6.5, 3.4, 1.4], [6.4, 9, 1, 5.4, 1.5], [-6.4, 9.4, 2.4, 6, 1.5], [2.6, 14, 5.6, 8, 1.6], [-2.6, 16, 5.3, 7, 1.4]]
    .forEach(([x, y, z, length, width], i) => run(x, y, z, length, width, i % 2 ? PALE : WAX));
for (const [, s] of SIDES) {
    m.box([s * 5.6, 3, -4.6], [5.4, 5, 6.4], WAX).box([s * 6, 1.3, -8], [5, 2.4, 3.6], SHADE);
    for (const toe of [-1.5, 0, 1.5]) m.box([s * 6 + toe, .9, -10], [1.1, 1.5, 1.4], CREAM);
    m.box([s * 4.4, 18, -.4], [4.4, 3.6, 6], PALE, { rz: -s * 18 });
}
[[21, 3.6], [17, 5.4], [12.8, 6.8], [8.6, 7.4]].forEach(([y, z]) => m.box([0, y, z], [1.4, 4, 3], SHADE, { rx: 26 }));

// 늘어진 팔과 손가락 끝의 촛농
for (const [side, s] of SIDES) {
    m.on(`arm_${side}`).beam([s * 5.4, 16.6, -1.6], [s * 8, 11.4, -4], 3.4, 3.4, WAX, { ext: 1 }).beam([s * 8, 11.4, -4], [s * 6.4, 10.4, -8.4], 2.8, 2.8, SHADE, { ext: 1 });
    m.box([s * 6.2, 10.2, -9.2], [3.6, 2.4, 2.6], WAX);
    [-1.2, 0, 1.2].forEach((finger, i) => run(s * 6.2 + finger, 9.6, -10, 1.6 + i * .7, .8, i % 2 ? CREAM : PALE));
    run(s * 8.4, 11, -3.4, 3, 1.3, PALE);
}

// 처진 이마와 앞으로 길게 뻗어 끝이 늘어진 주둥이
m.on('neck').beam([0, 17, .6], [0, 25, -2], 6, 6.4, WAX, { ext: 1 }).box([0, 27.4, -2.6], [8.2, 6.6, 7.6], WAX);
m.box([0, 25, -8.4], [5.8, 3.2, 6.4], WAX).box([0, 24.9, -12.6], [4.8, 3, 3.4], PALE).box([0, 23.6, -14.2], [3.6, 3, 1.8], PALE);
m.box([0, 26.7, -8.6], [2.2, .9, 7], PALE, { rx: 8 }).box([0, 31, -2.4], [6.6, 1.2, 5.8], PALE).box([0, 23.2, -9.4], [4.8, .6, 7], DARK);
for (const [side, s] of SIDES) {
    m.box([s * 1.6, 26.5, -12.8], [1.2, .7, 1.6], WAX).box([s * 1.6, 26, -14.4], [.8, .8, .3], DARK);
    // 졸린 눈: 녹아 흘러내린 눈꺼풀이 바깥쪽을 덮습니다.
    m.box([s * 2.5, 28.3, -6.5], [2.8, 2.4, .6], EYE, { glow: true }).box([s * 2.2, 28, -6.85], [.8, 1.8, .3], DARK);
    m.box([s * 2.8, 29.7, -6.6], [4, 1.3, 1.7], SHADE, { rz: -s * 16 });
    run(s * 4.4, 29, -5.8, 4.4, 1.2, PALE);
    run(s * 2.7, 24, -10.4, 2.2, .8, s > 0 ? PALE : WAX);
    // 송곳니와 뺨 지느러미
    m.box([s * 1.8, 22.8, -13], [.7, 1.4, .7], CREAM).box([s * 5.4, 27, .2], [3.6, 2.6, .9], SHADE, { rz: s * 26, ry: -s * 30 }).box([s * 5, 24.6, .4], [2.8, 2, .8], WAX, { rz: s * 4, ry: -s * 30 });
    // 양초 뿔
    m.box([s * 3, 32.4, .6], [2.4, 6, 2.4], CREAM).box([s * 3, 31, .6], [3.4, 1.6, 3.4], PALE).box([s * 3, 35.6, .6], [.5, 1, .5], WICK);
    run(s * 4.1, 34.6, 0, 2.4, .7, PALE);
    m.on(`flame_${side}`).box([s * 3, 37, .6], [1.8, 2.4, 1.8], FLAME, { ry: 45, glow: true }).box([s * 3, 38.6, .6], [1.1, 1.6, 1.1], CORE, { ry: 45, glow: true });
    m.on('neck');
}
m.on('jaw').box([0, 22, -8.8], [4.6, 1.6, 7.4], SHADE).box([0, 21.2, -9.8], [3, 1, 4], PALE);
for (const [, s] of SIDES) m.box([s * 1.7, 23, -11.6], [.6, 1, .6], CREAM);

// 막이 녹아 늘어진 날개
for (const [side, s] of SIDES) {
    const at = (x, y) => [s * x, y], z = 3.8, elbow = at(10, 29);
    m.on(`wing_${side}`).panel(at(3, 18), elbow, z, 2.8, 2.4, WAX).panel(elbow, at(18.4, 25), z, 2.2, 2, WAX);
    m.box([s * 10, 30.2, z], [2, 3.6, 2], CREAM, { rz: s * 14 }).box([s * 18.6, 24.6, z], [1.8, 1.8, 1.8], PALE, { rz: 45 });
    [[5.4, 21.4, 7, 3.4], [8.2, 27, 13, 3.4], [11.4, 28, 13.4, 3.4], [14.6, 26.6, 11, 3.2], [17.4, 25, 7, 2.2]].forEach(([x, y, length, width], i) => {
        m.box([s * x, y - length / 2, z + .3 + i % 2 * .2], [width, length, .9], i % 2 ? WAX : SHADE);
        run(s * (x + .4), y - length + .8, z + .3, 2 + i % 3 * 1.2, 1.1, i % 2 ? PALE : WAX);
    });
}

// 촛불이 켜진 꼬리
const tail = [[0, 4, 6], [-1, 2.6, 10.4], [-4, 2.4, 13], [-6.8, 5, 12.6]];
m.on('tail');
tail.slice(1).forEach((point, i) => m.beam(tail[i], point, 5 - i * 1.2, 5 - i * 1.2, i % 2 ? SHADE : WAX, { ext: 1.4 }));
m.box([-6.8, 7.4, 12.6], [2.2, 4, 2.2], CREAM).box([-6.8, 9.6, 12.6], [.5, .9, .5], WICK);
run(-1.6, 3.4, 12, 2, 1.5, PALE);
m.on('flame_t').box([-6.8, 11, 12.6], [1.6, 2.2, 1.6], FLAME, { ry: 45, glow: true }).box([-6.8, 12.4, 12.6], [.8, 1.4, .8], CORE, { ry: 45, glow: true });

DRIPS.forEach(([x, y, z, width], i) => m.on(`drip_${i}`).box([x, y, z], [width, width * 1.5, width], CREAM, { glow: true })
    .box([x, y - width * .8, z], [width * 1.3, width, width * 1.3], CREAM, { glow: true }));

/** 불꽃은 저마다 다른 박자로 일렁입니다. */
const flicker = length => Object.fromEntries(['flame_l', 'flame_r', 'flame_t'].map((bone, i) => [bone, {
    scale: Array.from({ length: 17 }, (_, step) => {
        const wave = Math.sin(2 * Math.PI * (step / 16 * (3 + i % 2) + i * .3));
        return [length * step / 16, 1 - wave * .1, 1 + wave * .22, 1 - wave * .1].map(v => +v.toFixed(3));
    })
}]));
/** 맺혀서 커진 뒤 떨어지고, 작아져 처음 자리로 돌아갑니다. */
const melt = length => Object.fromEntries(DRIPS.map(([, y], i) => {
    const samples = Array.from({ length: 33 }, (_, step) => {
        const phase = (step / 32 + i * .37) % 1;
        const fall = phase < .6 ? 0 : Math.min(1, (phase - .6) / .32) ** 2;
        const size = phase < .6 ? .05 + phase / .6 * .95 : phase < .92 ? 1 : .02;
        return [+(length * step / 32).toFixed(3), -(phase < .92 ? fall * (y - 1.5) : 0), size];
    });
    return [`drip_${i}`, { position: samples.map(([time, down]) => [time, 0, down, 0]), scale: samples.map(([time, , size]) => [time, size, size, size]) }];
}));

m.write(1.204, sway => {
    const sides = (name, build) => Object.fromEntries(SIDES.map(([side, s]) => [`${name}_${side}`, build(s)]));
    return {
        idle: ['loop', 5, {
            body: { scale: sway(5, v => [1 + v * .012, 1 - v * .018, 1 + v * .012]) },
            neck: { rotation: sway(5, v => [2 + v * 3, v * 5, 0], .1) },
            jaw: { rotation: sway(5, v => [-3 - v * 3, 0, 0], .3) },
            tail: { rotation: sway(5, v => [0, v * 5, 0], .3) },
            ...sides('wing', s => ({ rotation: sway(5, v => [0, 0, s * v * 3], .15) })),
            ...sides('arm', s => ({ rotation: sway(5, v => [v * 3, 0, s * v * 2], .2) })), ...flicker(5), ...melt(5)
        }],
        // 뒤뚱거리며 미끄러집니다.
        walk: ['loop', .8, {
            body: { rotation: sway(.8, v => [0, 0, v * 4]), scale: sway(.4, v => [1 + v * .02, 1 - v * .03, 1 + v * .02]).map(([t, ...v]) => [t * 2, ...v]) },
            neck: { rotation: sway(.8, v => [-4, 0, -v * 4], .1) }, tail: { rotation: sway(.8, v => [0, v * 10, 0], .2) },
            ...sides('arm', s => ({ rotation: sway(.8, v => [s * v * 14, 0, 0]) })), ...flicker(.8)
        }],
        // 몸을 젖혔다가 입을 벌려 밀랍을 뱉습니다.
        attack: ['once', .5, {
            body: { position: [[0, 0, 0, 0], [.1, 0, 0, 1], [.2, 0, 0, -1.2], [.5, 0, 0, 0]] },
            neck: { rotation: [[0, 0, 0, 0], [.1, 14, 0, 0], [.2, -14, 0, 0], [.35, -8, 0, 0], [.5, 0, 0, 0]] },
            jaw: { rotation: [[0, 0, 0, 0], [.1, -8, 0, 0], [.2, -34, 0, 0], [.35, -20, 0, 0], [.5, 0, 0, 0]] },
            ...sides('wing', s => ({ rotation: [[0, 0, 0, 0], [.1, 0, 0, -s * 8], [.2, 0, 0, s * 12], [.5, 0, 0, 0]] })),
            ...sides('flame', () => ({ scale: [[0, 1, 1, 1], [.2, 1.4, 1.7, 1.4], [.5, 1, 1, 1]] }))
        }]
    };
});
