#!/usr/bin/env node
// Blender 원본(.blend)을 게임용 .bbmodel로 변환합니다. 저장소 루트에서 실행합니다. 원본의 규칙은 dump_blend.py에 있습니다.
//   node tools/fantasy-models/blend-to-bbmodel.mjs [파일.blend ...]
// 파일을 적지 않으면 blend 폴더 전체를 변환합니다. Blender가 다른 곳에 있으면 BLENDER 환경 변수로 알려 줍니다.
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Rig } from './rig.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const BLENDER = process.env.BLENDER ?? 'C:/Program Files/Blender Foundation/Blender 5.3/blender.exe';
const files = process.argv.length > 2 ? process.argv.slice(2)
    : readdirSync(join(HERE, 'blend')).filter(file => file.endsWith('.blend')).map(file => join(HERE, 'blend', file));
const temp = mkdtempSync(join(tmpdir(), 'fantasy-models-'));
try {
    for (const file of files) {
        const out = join(temp, 'model.json');
        const run = spawnSync(BLENDER, ['-b', '--factory-startup', '--python-exit-code', '1', file,
            '-P', join(HERE, 'dump_blend.py'), '--', out], { encoding: 'utf8' });
        if (run.status !== 0) throw new Error(`${file}\n${run.error ?? ''}${run.stdout ?? ''}${run.stderr ?? ''}`);
        const { name, boxes, clips, pivots, parents } = JSON.parse(readFileSync(out, 'utf8'));
        const rig = new Rig(name, pivots, parents);
        for (const { colors, ...box } of boxes) rig.boxes.push({ ...box, slot: rig.patch(colors) });
        rig.write(1, () => clips);
    }
} finally {
    rmSync(temp, { recursive: true, force: true });
}
