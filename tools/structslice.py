import os, sys
from PIL import Image, ImageDraw
# Side cuts through a structure in a saved world: python tools/structslice.py <world> x z half out.png [label]
# One east-west cut through z and one north-south cut through x, y -64..96, 3 px a block.
# Water blue, air black, natural rock and soil gray/brown, structure blocks orange (prismarine cyan).
sys.argv = [sys.argv[0], *sys.argv[1:]]
world, X, Z, H, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
label = sys.argv[6] if len(sys.argv) > 6 else ''
__file__ = os.path.join('tools', 'mcablocks.py'); src = open(__file__).read()
exec(src.split('world, x0')[0])
exec('chunks = {}\n' + src.split('chunks = {}')[1].split('legend = {}')[0])
NATURAL = ('stone', 'deepslate', 'tuff', 'granite', 'diorite', 'andesite', 'calcite', 'dirt', 'gravel', 'sand', 'clay', 'basalt', 'bedrock', 'ore', 'sandstone', 'terracotta', 'mud', 'magma', 'grass_block', 'snow', 'ice', 'obsidian', 'dripstone', 'moss', 'glow_lichen', 'sculk', 'cobbled_deepslate')
def colour(n):
    n = n.split(':')[1]
    if n in ('water', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass', 'bubble_column'): return (40, 90, 200)
    if n in ('air', 'cave_air', 'void_air'): return (12, 12, 12)
    if n == 'lava': return (230, 80, 0)
    if 'prismarine' in n or n in ('sea_lantern', 'wet_sponge', 'gold_block'): return (60, 220, 200)
    if any(k in n for k in NATURAL) and 'brick' not in n and 'polished' not in n and 'chiseled' not in n and 'tiles' not in n: return (110, 105, 100) if 'dirt' not in n and 'grass' not in n else (120, 90, 60)
    return (255, 150, 30)
Y0, Y1, S = -64, 96, 3
W = 2 * H + 1
img = Image.new('RGB', (2 * W * S + 10, (Y1 - Y0 + 1) * S + 16), (255, 255, 255))
for k, (dx, dz) in enumerate(((1, 0), (0, 1))):
    for i in range(W):
        x, z = (X - H + i, Z) if dx else (X, Z - H + i)
        for y in range(Y0, Y1 + 1):
            img.paste(colour(block(x, y, z)), (k * (W * S + 10) + i * S, 16 + (Y1 - y) * S, k * (W * S + 10) + i * S + S, 16 + (Y1 - y) * S + S))
d = ImageDraw.Draw(img)
d.text((4, 2), f'{label}  east-west through z {Z}  |  north-south through x {X}   (y {Y0}..{Y1}, sea 63)', fill=(0, 0, 0))
for y in (63, 0):
    d.line([(0, 16 + (Y1 - y) * S), (img.width, 16 + (Y1 - y) * S)], fill=(255, 255, 255) if y == 63 else (90, 90, 90))
img.save(out)
