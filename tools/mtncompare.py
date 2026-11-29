"""Each mountain type of a world (out/type_<name>.f32 from mtntypes.jsh) beside a real twin rendered as blocks at Huge x4
(76 m a block: the scale where real terrain reads right in Minecraft), same renderer and colours for both, with
mtnstats' numbers under each. Writes out/mtn_types.png and prints the table. python -X utf8 tools/mtncompare.py
"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, 'tools')
import alpsview, mtnstats

TWINS = [  # type, label, real twin, lat, lon
    ('young', 'young collision range', 'Himalaya (Everest)', 27.988, 86.925),
    ('arc', 'arc volcano', 'Cascades (Mt Rainier)', 46.853, -121.760),
    ('old', 'old worn-down range', 'Appalachians (Great Smokies)', 35.563, -83.498),
    ('fault', 'fault blocks', 'Sierra Nevada (Mt Whitney)', 36.578, -118.292),
    ('dome', 'dome', 'Black Hills (Black Elk Peak)', 43.866, -103.531),
    ('plateau', 'plateau edge / mesas', 'Colorado Plateau (Monument Valley)', 36.98, -110.11),
]
W = 560
try:
    font, small = ImageFont.truetype('arial.ttf', 22), ImageFont.truetype('arial.ttf', 17)
except OSError:
    font = small = ImageFont.load_default()


def panel(img, title, s):
    im = img.convert('RGB'); im = im.resize((W, im.height * W // im.width))
    p = Image.new('RGB', (W, 40 + 860 + 70), (24, 26, 30)); d = ImageDraw.Draw(p)
    d.text((6, 8), title, fill=(235, 235, 235), font=font)
    p.paste(im.crop((0, max(0, im.height - 860), W, im.height)), (0, 40 + max(0, 860 - im.height)))
    d.text((6, 908), f"ridges {s['ridges']:.1f}  slope {s['slope']:.0f}°  cliffs {s['cliffs']:.0%}", fill=(200, 210, 220), font=small)
    d.text((6, 932), f"relief 32: {s['relief32']:.0f}  128: {s['relief128']:.0f}  top {s['top']:.0f}  valleys ~{s['valleys']}", fill=(200, 210, 220), font=small)
    return p


cols, rows = [], []
for key, label, twin, lat, lon in TWINS:
    path = f'out/type_{key}.f32'
    if not os.path.exists(path): continue
    ours = mtnstats.load('game:' + path); real = mtnstats.real(lat, lon, 76)
    so, sr = mtnstats.stats(ours), mtnstats.stats(real)
    a = panel(alpsview.render(ours, 600, f'out/type_{key}.png'), f'ours: {label}', so)
    b = panel(alpsview.render(real, 76, f'out/real_{key}.png'), f'real: {twin}', sr)
    cols.append((a, b)); rows.append((label, twin, so, sr))
sheet = Image.new('RGB', (len(cols) * (W + 12) + 12, 2 * 970 + 36), (24, 26, 30))
for i, (a, b) in enumerate(cols):
    sheet.paste(b, (12 + i * (W + 12), 12)); sheet.paste(a, (12 + i * (W + 12), 24 + 970))
sheet.save('out/mtn_types.png')
print(f"{'type':24s} {'':6s} ridges slope cliffs rel32 rel128 top valleys")
for label, twin, so, sr in rows:
    for who, s in (('real', sr), ('ours', so)):
        print(f"{label if who == 'real' else '':24s} {who:6s} {s['ridges']:6.1f} {s['slope']:5.0f} {s['cliffs']:6.0%} {s['relief32']:5.0f} {s['relief128']:6.0f} {s['top']:4.0f} {s['valleys']:7d}")
print('out/mtn_types.png', sheet.size)
