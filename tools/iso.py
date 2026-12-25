"""Saved chunks as blocks in 3D, seen from the south-east above, trees and all, grass and leaves in their biome's own colour (WWOO, Biomes O' Plenty); prints biomes, logs, plants and ground.
No server needed: python tools/iso.py "<world dir>" chunkX chunkZ n out.png"""
import sys, re, json, glob, zipfile, collections, numpy as np
from PIL import Image
world, cx0, cz0, n, out = sys.argv[1], *map(int, sys.argv[2:5]), sys.argv[5]
src = open('tools/mcablocks.py').read().split('def block(')[0].replace("if 'block_states' in s}", "if 'block_states' in s}; bio[(cx, cz)] = {s['Y']: s['biomes'] for s in root['sections'] if 'biomes' in s}")
sys.argv = ['x', world, '0', '0', '0', '0']; bio = {}; g = {'__file__': 'tools/mcablocks.py', 'bio': bio}; exec(src, g); chunk = g['chunk']
G = 'C:/Users/Gaming/.gradle/caches/modules-2/files-2.1/maven.modrinth/'
zs = [(zipfile.ZipFile(glob.glob(G + 'wwoo/sU7oaRZv/*/*.jar')[0]), 'resources/wwoo_main/'), (zipfile.ZipFile(glob.glob(G + 'biomes-o-plenty/BtZKRp69/*/*.jar')[0]), '')]
def cmap(t, d):
    t = max(0, min(1, t)); d = max(0, min(1, d)) * t; u = 1 - t
    return tuple(int((128, 180, 151)[i] * u + (71, 205, 51)[i] * d + (191, 183, 85)[i] * (t - d)) for i in range(3))
tint = {}
def tints(b):
    if b not in tint:
        ns, p = b.split(':'); e = None
        for z, r in zs:
            try: j = json.loads(z.read(f'{r}data/{ns}/worldgen/biome/{p}.json'))
            except KeyError: continue
            m = cmap(j['temperature'], j['downfall']); h = lambda k: (lambda v: m if v is None else (v >> 16, v >> 8 & 255, v & 255))(j['effects'].get(k))
            e = h('grass_color'), h('foliage_color'); break
        tint[b] = e or ((145, 189, 89), (119, 171, 47))
    return tint[b]
def vals(s, size, bitsmin):
    p = s['palette']
    if len(p) == 1: return [0] * size
    bits = max(bitsmin, (len(p) - 1).bit_length()); per = 64 // bits; m = (1 << bits) - 1; d = [x & (2 ** 64 - 1) for x in s['data']]
    return [d[i // per] >> (i % per * bits) & m for i in range(size)]
C = [('water', (60, 90, 200)), ('lava', (255, 110, 0)), ('snow', (245, 248, 250)), ('log|stem|wood', (92, 70, 46)), ('red_sand|orange_sand', (196, 110, 56)), ('orange_terracotta', (162, 84, 38)), ('terracotta', (152, 94, 68)), ('sand', (222, 210, 160)),
     ('coarse_dirt', (119, 85, 59)), ('dirt|podzol|path', (134, 96, 67)), ('deepslate|basalt|blackstone|tuff', (84, 82, 88)), ('granite', (150, 104, 86)), ('cactus', (88, 130, 50)), ('dead_bush', (120, 90, 45)), ('mushroom', (160, 90, 70)), ('stone|andesite|diorite|gravel|calcite|ore', (136, 136, 136))]
def colour(name, b):
    if 'leaves' in name: return tuple(int(v * .62) for v in tints(b)[1])
    if name == 'grass_block': return tuple(int(v * .78) for v in tints(b)[0])
    if re.search('grass|fern|vine|bush|heather|flower|clover|sprout', name) and name != 'dead_bush': return tuple(int(v * .66) for v in tints(b)[0])
    for p, c in C:
        if re.search(p, name): return c
    return (200, 120, 160)
N = n * 16; cols = {}; top = collections.Counter(); bc = collections.Counter(); logs = plants = 0
for cz in range(cz0, cz0 + n):
    for cx in range(cx0, cx0 + n):
        secs = chunk(cx, cz); B = bio[(cx, cz)]
        dec = {}
        for y, s in secs.items():
            names = [p['Name'].split(':')[1] for p in s['palette']]
            if y >= 3 and any(v != 'air' for v in names): dec[y] = (names, vals(s, 4096, 4))
        bd = {y: (s['palette'], vals(s, 64, 1)) for y, s in B.items()}
        for lz in range(16):
            for lx in range(16):
                L = []; first = True; exposed = 0
                for y in sorted(dec, reverse=True):
                    nm, v = dec[y]
                    for yy in range(15, -1, -1):
                        b = nm[v[lx + lz * 16 + yy * 256]]
                        if b.endswith('air'): continue
                        p, w = bd[y]; bb = p[w[lx // 4 + lz // 4 * 4 + yy // 4 * 16]]
                        L.append((y * 16 + yy, colour(b, bb)))
                        if 'log' in b: logs += 1
                        if re.search('grass$|fern|bush|flower|heather|clover|sprout', b): plants += 1
                        elif first and not re.search('leaves|log|vine|mushroom', b): top[b] += 1; bc[bb.split(':')[1]] += 1; first = False
                        if not first: exposed += 1
                        if exposed > 14: break
                    if exposed > 14: break
                cols[(cx - cx0) * 16 + lx, (cz - cz0) * 16 + lz] = L
S = 4; ys = [l[0][0] for l in cols.values()]; lo, hi = min(l[-1][0] for l in cols.values()), max(ys)
W, H = 2 * N * S // 2 * 2 // 2 + S, 0
W = N * S + 8; H = N * S // 2 + (hi - lo) * S // 2 * 1 + 40
im = np.full((H, W, 3), (196, 216, 236), 'uint8')
for s in range(2 * N - 1): # back to front, seen from the south-east
    for x in range(max(0, s - N + 1), min(N, s + 1)):
        z = s - x; px = (x - z + N) * S // 2; base = s * S // 4 + 10
        for y, c in reversed(cols[x, z]):
            py = base + (hi - y) * S // 2
            c = np.array(c, float); im[py:py + 1, px:px + S] = np.clip(c * 1.12, 0, 255); im[py + 1:py + 4, px:px + S // 2] = c * .86; im[py + 1:py + 4, px + S // 2:px + S] = c * .68
Image.fromarray(im).save(out)
print(out.split('/')[-1], 'biomes', [(k, f'{v * 100 // N // N}%') for k, v in bc.most_common(4)], '| logs', logs, 'plants', plants, '| ground', [(k, f'{v * 100 // N // N}%') for k, v in top.most_common(5)])
