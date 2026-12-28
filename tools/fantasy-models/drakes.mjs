#!/usr/bin/env node
// 판타지 빌더의 비늘 수호자 계열(비늘 용) Blockbench 모델 8개를 만듭니다. 저장소 루트에서 실행합니다.
//   node tools/fantasy-models/drakes.mjs
// 앞은 -z입니다. body 아래에 neck, wing_l, wing_r, paw_l, paw_r, tail, halo 뼈가 달립니다.
import { RAD, Rig } from './rig.mjs';

const PIVOTS = {
    body: [0, 0, 0], neck: [0, 13, -1], wing_l: [-3, 14, 3.7], wing_r: [3, 14, 3.7],
    paw_l: [-3.8, 11, -1.6], paw_r: [3.8, 11, -1.6], tail: [0, 3, 9], halo: [0, 23.5, 2]
};

const clips = ({ spin = 0, tailSide = 1 } = {}) => sway => {
    const halo = length => ({
        position: sway(length, s => [0, s * .4, 0]),
        ...(spin ? { rotation: [[0, 0, 0, 0], [length, 0, 0, spin]] } : {})
    });

    const idle = ['loop', 4, {
        neck: { rotation: sway(4, s => [s * 2, s * 5, 0]) },
        wing_r: { rotation: sway(4, s => [0, 0, s * 4], .1) },
        wing_l: { rotation: sway(4, s => [0, 0, -s * 4], .1) },
        tail: { rotation: sway(4, s => [0, s * 6, 0], .3) },
        halo: halo(4)
    }];
    // 앉은 자세 그대로 앞발을 구르며 통통 뜁니다.
    const step = angle => [[0, 0, 0, 0], [.1, -angle * .3, 0, 0], [.3, angle, 0, 0], [.5, 0, 0, 0], [.6, 0, 0, 0]];
    const flap = side => [[0, 0, 0, 0], [.1, 0, 0, side * 14], [.3, 0, 0, -side * 12], [.6, 0, 0, 0]];
    const walk = ['loop', .6, {
        body: {
            position: [[0, 0, 0, 0], [.1, 0, 0, 0], [.2, 0, 2, 0], [.3, 0, 2.8, 0], [.4, 0, 2, 0], [.5, 0, 0, 0], [.6, 0, 0, 0]],
            rotation: [[0, 0, 0, 0], [.2, 4, 0, 0], [.5, -3, 0, 0], [.6, 0, 0, 0]]
        },
        neck: { rotation: [[0, 0, 0, 0], [.3, -5, 0, 0], [.6, 0, 0, 0]] },
        paw_r: { rotation: step(26) }, paw_l: { rotation: step(20) },
        wing_r: { rotation: flap(1) }, wing_l: { rotation: flap(-1) },
        tail: { rotation: [[0, 0, 0, 0], [.3, 8, 0, 0], [.6, 0, 0, 0]] }
    }];
    // 꼬리를 뒤로 뺐다가 앞으로 휘두르며 머리를 내밉니다.
    const lash = tailSide * (tailSide > 0 ? 30 : 16);
    const attack = ['once', .5, {
        body: { position: [[0, 0, 0, 0], [.1, 0, 0, .8], [.2, 0, .6, -1.6], [.5, 0, 0, 0]] },
        neck: { rotation: [[0, 0, 0, 0], [.1, 10, 0, 0], [.2, -18, 0, 0], [.35, -8, 0, 0], [.5, 0, 0, 0]] },
        wing_r: { rotation: [[0, 0, 0, 0], [.1, 0, 0, -8], [.2, 0, 0, 18], [.5, 0, 0, 0]] },
        wing_l: { rotation: [[0, 0, 0, 0], [.1, 0, 0, 8], [.2, 0, 0, -18], [.5, 0, 0, 0]] },
        tail: { rotation: [[0, 0, 0, 0], [.1, 0, -lash * .7, 0], [.2, 0, lash, 0], [.35, 0, lash * .4, 0], [.5, 0, 0, 0]] },
        halo: { scale: [[0, 1, 1, 1], [.2, 1.12, 1.12, 1.12], [.5, 1, 1, 1]] }
    }];
    return { idle, walk, attack };
};

const SIDES = [['l', -1], ['r', 1]];
const FLAME = ['#ff7a1f', '#ff9d30', '#ffc64a'];

/**
 * 앉아 있는 용. rank가 오를수록 어깨 갑옷(2)과 발목 갑옷(3)을 더합니다.
 * raisedTail이면 꼬리를 옆으로 들어 끝장식(tip)을 달 자리를 만듭니다.
 */
function drake(name, { skin, shade, belly, trim, horn, wing, eye, gem, rank = 0, horns = 'small', span = 1,
    raisedTail = false, spine = trim, spineGlow = false, fin = 1, wingGlow = false, wingTip = null }) {
    const m = new Rig(`fantasy_${name}`, PIVOTS);

    m.on('body').beam([0, 4, 6], [0, 14, -.6], 8.6, 8, skin, { ext: 3 }).box([0, 5, 6], [9.4, 7, 8], shade);
    for (let r = 0; r < 5; r++) {
        m.box([0, 3.8 + r * 2.5, -3.7 + Math.abs(r - 2) * .3 + (r < 2 ? .9 - r * .4 : 0)], [r === 4 ? 4.6 : 5.6, 2.8, 1.6],
            [belly[r % 2]], { rx: -12 });
    }
    for (const [side, s] of SIDES) {
        m.on('body').box([s * 4.9, 4.6, 5], [3.8, 7.2, 7.4], shade, { rx: -10 }).box([s * 5.1, 1.2, .8], [3.8, 2.4, 6.4], skin);
        m.box([s * 3.9, 11.4, -1], [3.8, 5, 5], shade, { rx: -12 });
        if (rank > 1) m.box([s * 4.5, 13.6, -1.4], [4.2, 1.4, 5], trim, { rz: -s * 16 });
        m.on(`paw_${side}`).beam([s * 3.8, 11, -1.6], [s * 3.8, 1.5, -4], 3, 3.2, skin).box([s * 3.8, 1, -5.2], [3.8, 2, 4.2], shade);
        for (const toe of [-1.2, 0, 1.2]) m.box([s * 3.8 + toe, .6, -7.5], [.8, 1.1, 1.2], horn);
        if (rank > 2) m.box([s * 3.8, 3.6, -3.9], [3.7, 2, 3.8], trim);
    }

    m.on('neck').beam([0, 13, -1], [0, 21, -3], 5.2, 5.6, skin, { ext: 1 });
    for (let r = 0; r < 3; r++) m.box([0, 14.8 + r * 2.3, -4.5 - r * .5], [4, 2.5, 1.2], [belly[(r + 1) % 2]], { rx: -10 });
    if (gem) m.box([0, 16, -2], [6.6, 1.8, 7], trim, { rx: 12 }).box([0, 15.4, -6], [2.6, 2.6, 1], [gem], { rz: 45, glow: true });
    m.box([0, 23, -4.4], [6.6, 5.2, 6.6], skin).box([0, 22.6, -9], [4.8, 2.6, 4.4], skin);
    m.box([0, 20.7, -8.4], [4.2, 1.3, 4.6], belly).box([0, 24.1, -10], [3.6, .8, 2], shade);
    for (const [, s] of SIDES) {
        m.box([s * 1.3, 24.2, -10.9], [.7, .6, .6], shade);
        m.box([s * 2.2, 24.6, -7.6], [1.9, 1.5, .8], [eye], { glow: true }).box([s * 3.2, 24.6, -6.8], [.6, 1.5, 1.8], [eye], { glow: true });
        m.box([s * 2.3, 25.9, -6.6], [2.5, .9, 3.4], shade, { rz: s * 12 }).box([s * 4.4, 22.4, -2.6], [2.4, 1, 2.6], wing, { rz: s * 24 });
        if (horns === 'big') {
            m.beam([s * 2.4, 25, -2.6], [s * 4.6, 28.6, .4], 1.8, 1.8, horn).beam([s * 4.6, 28.6, .4], [s * 4.4, 32.4, 2], 1.2, 1.2, horn);
        } else if (horns === 'moon') {
            m.beam([s * 2.4, 25, -3], [s * 5.4, 27.4, -2.6], 1.9, 1.9, horn, { glow: true });
            m.beam([s * 5.4, 27.4, -2.6], [s * 6, 31, -3], 1.5, 1.5, horn, { glow: true });
            m.beam([s * 6, 31, -3], [s * 4.4, 33.6, -3.4], 1, 1, horn, { glow: true });
        } else {
            m.beam([s * 2.4, 25, -2.6], [s * 3.4, 28.4, 1], 1.5, 1.5, horn);
        }
    }

    const flame = spine === FLAME;
    [[25.8, -3, 2], [23, .4, 2.4], [19.4, 1.4, 2.6], [16.2, 3.6, 2.8], [12.6, 6.6, 2.8], [9.4, 9.4, 2.4]].forEach(([y, z, height], i) => {
        m.on(i < 3 ? 'neck' : 'body').box([0, y, z], [1.1, height * fin + (flame ? 1.6 : 0), 2.4],
            flame ? [FLAME[i % 3]] : spine, { rx: 32, glow: flame || spineGlow });
    });

    for (const [side, s] of SIDES) {
        const at = (x, y) => [s * x, y], z = 4.2;
        const elbow = at(4 + 4.4 * span, 15 + 7.4 * span);
        const tips = [[10.2, 9.6], [10.6, 3.4], [7.6, -1.4], [3.4, -2.6]].map(([x, y]) => at(4 + x * span, 15 + y * span));
        m.on(`wing_${side}`);
        tips.forEach((tip, i) => {
            m.panel(elbow, tip, z + .25 * i, [2.6, 3.6, 3.8, 3.6][i] * span, .8, [wing[i % wing.length]], wingGlow && i % 2 === 0);
            m.panel(elbow, tip, z - .5 + .25 * i, .9, .8, shade);
        });
        m.panel(at(3, 14), elbow, z - .5, 1.9, 1.8, skin).box([elbow[0], elbow[1] + .8, z - .5], [1.4, 2.4, 1.4], horn, { rz: -s * 20 });
        if (wingTip) tips.slice(0, 3).forEach(tip => m.box([...tip, z], [1.7, 1.7, 1.1], [wingTip], { rz: 45, glow: true }));
    }

    const tail = raisedTail ? [[0, 3, 9], [4, 2.2, 12.4], [9.4, 2.2, 10.4], [12.4, 3.4, 6], [12.8, 6.6, 2.6], [12.2, 10, 1.4]]
        : [[0, 3, 9], [-4, 2, 12], [-8.6, 1.7, 10], [-10, 1.6, 5], [-8.6, 1.4, .6]];
    m.on('tail');
    for (let i = 1; i < tail.length; i++) m.beam(tail[i - 1], tail[i], 4.4 - i * .55, 4 - i * .5, i % 2 ? shade : skin, { ext: 1.2 });
    const end = tail[tail.length - 1];
    m.tip = (x, y, z = 0) => [end[0] + x, end[1] + y, end[2] + z];
    return m;
}

{ // 비늘 수호자
    const m = drake('scale_guardian', { skin: ['#5f7d55', '#6f8f61'], shade: ['#4b6647', '#577451'], belly: ['#cdbd8b', '#dccd9c'],
        trim: ['#b98f4a', '#caa058'], horn: ['#d9cfb4', '#c7bb9b'], wing: ['#7b9b69', '#8aac75'], eye: '#c8f07a', span: .72 });
    m.box([-8.2, 1.8, -1], [1.2, 3, 3], ['#b98f4a'], { ry: 20 }).write(.78, clips({ tailSide: -1 }));
}
{ // 푸른비늘 수호자: 큰 등지느러미와 물고기 꼬리
    const m = drake('blue_scale_guardian', { rank: 2, skin: ['#2f6f9e', '#3d86b5'], shade: ['#24547f', '#2e6592'], belly: ['#bcd9e0', '#d3e8ec'],
        trim: ['#c9d6dc', '#dbe6ea'], horn: ['#bfeaf2', '#9ad3e2'], wing: ['#58b6d6', '#7fd4e6'], eye: '#9ffaff', gem: '#7ff2ff',
        spine: ['#58c6dc', '#7fe0ec'], fin: 1.7, horns: 'big', span: .92 });
    for (const a of [-30, 0, 30]) m.box(m.tip(Math.sin(a * RAD) * 2.6, .8 + a * .002, -1.6 - Math.cos(a * RAD) * 1.6), [1.4, 1, 5], ['#7fe0ec'], { ry: -a });
    m.write(.92, clips({ tailSide: -1 }));
}
{ // 태양 문지기: 꼬리 끝 불꽃
    const m = drake('sun_gatekeeper', { rank: 1, raisedTail: true, skin: ['#d8a852', '#e4b862'], shade: ['#b5803a', '#c48e44'],
        belly: ['#f3e6c0', '#fff3d2'], trim: ['#c2512a', '#d4622f'], horn: ['#fff3d2', '#efe0b6'], wing: ['#e2853a', '#ee9a48'],
        eye: '#fff08a', gem: '#ffc23a', span: .76 });
    m.box(m.tip(0, 2), [3.4, 3.4, 3.4], ['#ff8426', '#ff9d30'], { glow: true });
    m.box(m.tip(0, 4.6), [2.2, 2.6, 2.2], ['#ffd358'], { ry: 45, glow: true }).write(.84, clips());
}
{ // 찬란한 문지기: 햇살 고리
    const m = drake('radiant_gatekeeper', { rank: 2, raisedTail: true, skin: ['#e9c65c', '#f4d672'], shade: ['#cf9c3a', '#dcab48'],
        belly: ['#fff6da', '#ffeebc'], trim: ['#c9472a', '#d95a34'], horn: ['#fffaf0', '#ffeebc'], wing: ['#f2a63c', '#ffc04e'],
        eye: '#fffbd0', gem: '#ffdf62', wingTip: '#ffe98a', horns: 'big', span: .92 });
    m.box(m.tip(0, 2.2), [4, 4, 4], ['#ff7a1f', '#ff9d30'], { glow: true }).box(m.tip(.4, 5.4), [3, 3, 3], ['#ffc64a'], { ry: 30, glow: true });
    m.box(m.tip(0, 7.8), [1.6, 2.4, 1.6], ['#fff0a0'], { ry: 45, glow: true });
    m.on('halo').arc([0, 23.5, 1.6], 7.6, 0, 360, 22, 1, ['#ffcb3a'], { flat: true, depth: .9 }).rays([0, 23.5, 1.6], 9.8, 12, 3, ['#ffe98a']);
    m.write(.9, clips({ spin: 60 }));
}
{ // 심판자: 불의 검 꼬리, 저울, 이중 햇살 고리, 불꽃 갈기
    const m = drake('judge', { rank: 3, raisedTail: true, skin: ['#f3e3b4', '#fff3cf'], shade: ['#e0b850', '#ecc865'], belly: ['#ffcf4a', '#ffdc6c'],
        trim: ['#b8351f', '#cc4728'], horn: ['#ffcf4a', '#ffe07a'], wing: ['#ff8f2a', '#ffb12e', '#ffc846', '#ffe07a'], eye: '#ff6a1c',
        gem: '#ff7a2a', wingTip: '#fff0a0', wingGlow: true, spine: FLAME, horns: 'big', span: .98 });
    [['#ff6a1c', 4.4, 2], ['#ff8f2a', 4, 5], ['#ffb63c', 3, 8], ['#ffe07a', 2, 10.6], ['#fff6c0', 1, 12.6]].forEach(([color, w, y], i) =>
        m.box(m.tip(i % 2 ? .6 : -.3, y), [w, 3.2, w], [color], { ry: i * 22, glow: true }));
    m.on('body').box([0, 17.6, -7.4], [17, 1, 1], ['#b8351f']);
    for (const [, s] of SIDES) {
        m.box([s * 8, 14.6, -7.4], [.6, 5.4, .6], ['#ffdc6c']).box([s * 8, 11.6, -7.4], [5, 1.1, 5], ['#ffcf4a', '#e0b850']);
        m.box([s * 8, 13.2, -7.4], [2.4, 2, 2.4], [s > 0 ? '#ff7a1f' : '#ffe07a'], { ry: 45, glow: true });
    }
    m.on('halo').arc([0, 23.5, 2.4], 9, 0, 360, 26, 1.3, ['#ffd84a'], { flat: true, depth: .9 });
    m.arc([0, 23.5, 2.4], 6.6, 0, 360, 20, .6, ['#fff0a0'], { flat: true, depth: .8 }).rays([0, 23.5, 2.4], 11.2, 16, 2.8, ['#fff0a0']);
    m.write(.98, clips({ spin: 45 }));
}
{ // 달빛 문지기: 꼬리 끝 초승달
    const m = drake('moonlight_gatekeeper', { rank: 1, raisedTail: true, skin: ['#8d9ab8', '#a0acc8'], shade: ['#6b7899', '#7986a7'],
        belly: ['#d5dcec', '#e6ebf6'], trim: ['#343a5a', '#454d78'], horn: ['#e6ebf6', '#cfd8ea'], wing: ['#454d78', '#566091'],
        eye: '#cfe8ff', gem: '#dcebff', span: .76 });
    m.arc(m.tip(0, 4.6), 3.8, 140, 400, 14, 1.9, ['#dcebff', '#f4f9ff']).write(.84, clips());
}
{ // 보름달 문지기: 등 뒤의 보름달
    const m = drake('full_moon_gatekeeper', { rank: 2, raisedTail: true, skin: ['#b4c0da', '#c6d1e6'], shade: ['#8492b6', '#94a2c4'],
        belly: ['#f2f6fd', '#ffffff'], trim: ['#2f3868', '#3a4478'], horn: ['#ffffff', '#e3ebf8'], wing: ['#3a4478', '#4c5890'],
        eye: '#9fd0ff', gem: '#9fd0ff', wingTip: '#dcebff', horns: 'big', span: .92 });
    m.arc(m.tip(0, 5.4), 4.6, 140, 400, 16, 2.4, ['#e8f3ff', '#ffffff']).box(m.tip(0, 5.6), [1.8, 1.8, 1.3], ['#9fd0ff'], { rz: 45, glow: true });
    m.on('halo').disc([0, 23.5, 1.8], 8, ['#dfeaff', '#eef5ff', '#cfdefa']).write(.9, clips());
}
{ // 집행자: 낫 꼬리와 초승달 고리
    const m = drake('enforcer', { rank: 3, raisedTail: true, skin: ['#2f3350', '#3a3f60'], shade: ['#232640', '#2b2f4c'], belly: ['#5c678f', '#6d79a3'],
        trim: ['#c9d4ea', '#dbe4f4'], horn: ['#dcecff', '#f3f9ff'], wing: ['#1c1e36', '#2a2e52'], eye: '#9fdcff', gem: '#9fdcff',
        wingTip: '#cfe6ff', spine: ['#cfe6ff', '#ffffff'], spineGlow: true, fin: 1.2, horns: 'moon', span: .98 });
    m.box(m.tip(0, 1.6), [2.8, 2.8, 2.6], ['#c9d4ea'], { rz: 45 }).arc(m.tip(-7.4, 3), 8.4, -4, 108, 18, 3.4, ['#cfe6ff', '#ffffff']);
    m.on('halo').arc([0, 25, 2.4], 10.4, -215, 35, 26, 3, ['#dcecff', '#f3f9ff']).write(.98, clips());
}
