"""Real mountains as Minecraft blocks, in uview3d.jsh's isometric view, at a planet's block width: what "realistic" looks like
at each World size and World scale. Heights are 15 m a block (Mountains 1.0) and sea level is y 63, as in the game; only
the block's width changes. Elevations from the public terrarium tiles (tools/realdem.py downloads and caches them).
python tools/alpsview.py out_name lat lon block_m [n]   e.g. Matterhorn at Medium x2: python tools/alpsview.py alps_m2 45.9763 7.6586 600
"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, 'tools')
import realdem

name, lat, lon, block_m = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4])
n = int(sys.argv[5]) if len(sys.argv) > 5 else 224
# terrarium pixel ~156543 m cos(lat) / 2^zoom: the coarsest zoom still at least twice finer than a block
realdem.ZOOM = min(14, max(9, math.ceil(math.log2(156543 * math.cos(math.radians(lat)) / (block_m / 2)))))
km = block_m / 1000
z = realdem.real_box(lat, lon, n * km, n * km, km)
y = np.round(63 + np.maximum(z, -15) / 15).astype(int)  # the game's ground: 15 m a block over the sea at y 63

s = 3
lo, hi = int(y.min()), int(y.max())
W, H = 2 * n * s, n * s + (hi - lo) * s + 20
img = Image.new('RGB', (W, H), (0xbc, 0xd4, 0xe6))
d = ImageDraw.Draw(img)
for total in range(2 * n - 1):
    for x in range(max(0, total - n + 1), min(n - 1, total) + 1):
        zz = total - x
        top, m = int(y[zz, x]), z[zz, x]
        sl = max(abs(top - int(y[j, i])) for j, i in ((zz, x - 1), (zz, x + 1), (zz - 1, x), (zz + 1, x)) if 0 <= i < n and 0 <= j < n)
        steep = sl >= 3 or sl * 15 > 0.7 * block_m  # bare rock past 35 degrees, or a 3-block step (uview3d's rule)
        rgb = (0x3c78dc if m <= 0 else 0x8a8580 if steep else 0xf0f4f8 if m > 3000 else 0x9a9a8a if m > 2400
               else 0x8cc864 if m > 1900 else 0x2e7d32)  # sea, bare rock, snow, alpine stone, meadow, forest
        lit = 1 + 0.08 * max(-3, min(3, (y[zz, max(0, x - 1)] - y[zz, min(n - 1, x + 1)]) + (y[max(0, zz - 1), x] - y[min(n - 1, zz + 1), x])))  # light from the back
        r, g, b = (min(255, int(c * lit)) for c in (rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255))
        sx, sy, hgt = (x - zz + n) * s, (x + zz) * s // 2 + (hi - top) * s + 10, (top - lo + 2) * s
        d.rectangle([sx, sy, sx + 2 * s - 1, sy + s - 1], fill=(r, g, b))
        d.rectangle([sx, sy + s, sx + s - 1, sy + s + hgt - 1], fill=(int(r * .65), int(g * .65), int(b * .65)))
        d.rectangle([sx + s, sy + s, sx + 2 * s - 1, sy + s + hgt - 1], fill=(int(r * .8), int(g * .8), int(b * .8)))
img.save(f'out/{name}.png')
print(f'out/{name}.png', f'{n} blocks = {n * km:.1f} km, highest y {hi}, terrarium zoom {realdem.ZOOM}')
