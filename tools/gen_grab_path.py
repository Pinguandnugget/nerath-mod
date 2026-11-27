#!/usr/bin/env python3
"""
Lee nerath.bbmodel (sin modificarlo) y genera GrabPath.java con la trayectoria
por tick del hueso `grab_point` y del centro del cuerpo durante `grab_and_dive`.

Uso:  python3 tools/gen_grab_path.py nerath.bbmodel src/main/java/com/nerath/capture/GrabPath.java
"""
import json, math, sys

src, dst = sys.argv[1], sys.argv[2]
d = json.load(open(src))
groups = {g['name']: g for g in d['groups']}
anim = next(a for a in d['animations'] if a['name'] == 'grab_and_dive')
LEN = anim['length']          # 8.0 s
TICKS = int(round(LEN * 20))  # 160

def channel(bone, ch):
    for an in anim['animators'].values():
        if an.get('name') == bone:
            kfs = sorted((k for k in an['keyframes'] if k['channel'] == ch), key=lambda k: k['time'])
            return [(k['time'], [float(k['data_points'][0][a]) for a in 'xyz']) for k in kfs]
    return []

def sample(kfs, t, default):
    if not kfs: return default
    if t <= kfs[0][0]: return kfs[0][1]
    if t >= kfs[-1][0]: return kfs[-1][1]
    for (t0, v0), (t1, v1) in zip(kfs, kfs[1:]):
        if t0 <= t <= t1:
            f = 0 if t1 == t0 else (t - t0) / (t1 - t0)
            return [a + (b - a) * f for a, b in zip(v0, v1)]

dive_pos, dive_rot, gp_pos = channel('dive', 'position'), channel('dive', 'rotation'), channel('grab_point', 'position')
D = groups['dive']['origin']          # pivote del hueso dive
G = groups['grab_point']['origin']    # pivote del hueso grab_point (punto de agarre)
# centro del hitbox en reposo: (0, 1.8 bloques, 0)
BOX_H = 3.6
C0 = [0.0, BOX_H / 2 * 16, 0.0]

def rot(v, r):  # Blockbench: orden ZYX  ->  v' = Rz*Ry*Rx*v
    rx, ry, rz = [math.radians(a) for a in r]
    x, y, z = v
    y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
    x, z = x * math.cos(ry) + z * math.sin(ry), -x * math.sin(ry) + z * math.cos(ry)
    x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
    return [x, y, z]

def through_dive(p, t):
    r = sample(dive_rot, t, [0, 0, 0]); T = sample(dive_pos, t, [0, 0, 0])
    rel = rot([p[i] - D[i] for i in range(3)], r)
    return [D[i] + rel[i] + T[i] for i in range(3)]

rows = []
for i in range(TICKS + 1):
    t = i / 20
    off = sample(gp_pos, t, [0, 0, 0])
    anchor = through_dive([G[k] + off[k] for k in range(3)], t)
    box = through_dive(C0, t)
    # px -> bloques ; Z negativo del modelo = delante
    rows.append((anchor[1] / 16, -anchor[2] / 16, box[1] / 16, -box[2] / 16))

def arr(name, idx):
    vals = ', '.join(f'{r[idx]:.4f}f' for r in rows)
    lines, line = [], '        '
    for v in vals.split(', '):
        if len(line) + len(v) > 100: lines.append(line.rstrip()); line = '        '
        line += v + ', '
    lines.append(line.rstrip().rstrip(','))
    return f'    private static final float[] {name} = {{\n' + '\n'.join(lines) + '\n    };\n'

java = f'''package com.nerath.capture;

/**
 * GENERADO por tools/gen_grab_path.py a partir de nerath.bbmodel (animacion "grab_and_dive").
 * No editar a mano: vuelve a ejecutar el script si cambias la animacion.
 *
 * Una muestra por tick (0.05 s). Medidas en bloques, en el espacio del modelo:
 *  - UP  = altura sobre el origen de la entidad
 *  - FWD = distancia hacia delante (el frente del modelo es -Z)
 */
public final class GrabPath {{
    public static final int LAST_TICK = {TICKS};
    public static final float BOX_HEIGHT = {BOX_H}f;

{arr('ANCHOR_UP', 0)}
{arr('ANCHOR_FWD', 1)}
{arr('BOX_UP', 2)}
{arr('BOX_FWD', 3)}
    private GrabPath() {{}}

    private static int clamp(int tick) {{ return Math.max(0, Math.min(LAST_TICK, tick)); }}

    /** Altura del punto de agarre (grab_point) sobre el origen de la entidad. */
    public static float anchorUp(int tick) {{ return ANCHOR_UP[clamp(tick)]; }}
    /** Distancia hacia delante del punto de agarre. */
    public static float anchorFwd(int tick) {{ return ANCHOR_FWD[clamp(tick)]; }}
    /** Altura del centro del cuerpo (hitbox). */
    public static float boxUp(int tick) {{ return BOX_UP[clamp(tick)]; }}
    /** Distancia hacia delante del centro del cuerpo (hitbox). */
    public static float boxFwd(int tick) {{ return BOX_FWD[clamp(tick)]; }}
}}
'''
open(dst, 'w').write(java)
print('ticks', TICKS)
print('anchor t0 ', rows[0][:2], ' t4s', rows[80][:2], ' t6s', rows[120][:2], ' t8s', rows[160][:2])
print('box    t0 ', rows[0][2:], ' t8s', rows[160][2:])
