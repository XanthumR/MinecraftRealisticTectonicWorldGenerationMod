import json, os, sys, re, collections
R = sys.argv[1]
PF = os.path.join(R, 'wythers/worldgen/placed_feature')
CF = os.path.join(R, 'wythers/worldgen/configured_feature')
def load(base, ident):
    ns, p = ident.split(':') if ':' in ident else ('minecraft', ident)
    if ns != 'wythers': return None
    f = os.path.join(base, p + '.json')
    return json.load(open(f)) if os.path.exists(f) else None
def ftype(pf):
    f = pf['feature']
    if isinstance(f, str):
        c = load(CF, f); return c['type'] if c else '?'
    return f.get('type', '?')
def dropped(ident, pf):
    p = ident.split(':')[1]
    t = ftype(pf)
    return t in ('minecraft:disk', 'minecraft:ore', 'minecraft:scattered_ore') or p.startswith('terrain/') or p in ('vegetation/local/trees/pine_mesa', 'vegetation/local/patch/berries_badlands')
# blocks laid by kept features would need state providers scan; we only report predicate requirements
def preds(node, out, path=''):
    if isinstance(node, dict):
        if node.get('type') in ('minecraft:matching_blocks', 'minecraft:matching_block_tag'):
            out.append((node.get('blocks') or ('#' + node.get('tag', '')), tuple(node.get('offset', [0, 0, 0]))))
        for k, v in node.items():
            if k in ('state_provider', 'trunk_provider', 'foliage_provider', 'to_place', 'root_provider', 'dirt_provider'): continue
            preds(v, out)
    elif isinstance(node, list):
        for v in node: preds(v, out)
def heightmaps(node, out):
    if isinstance(node, dict):
        if node.get('type') == 'minecraft:heightmap': out.append(node['heightmap'])
        for v in node.values(): heightmaps(v, out)
    elif isinstance(node, list):
        for v in node: heightmaps(v, out)
COMMON = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:air', 'minecraft:water', 'minecraft:sand', 'minecraft:stone', 'minecraft:snow_block', 'minecraft:podzol'}
for bf in sorted(os.listdir(os.path.join(R, 'minecraft/worldgen/biome'))):
    b = json.load(open(os.path.join(R, 'minecraft/worldgen/biome', bf)))
    rows = []
    for step in b.get('features', []):
        for ident in step:
            pf = load(PF, ident)
            if not pf or dropped(ident, pf): continue
            ps = []; preds(pf.get('placement', []), ps)
            hm = []; heightmaps(pf.get('placement', []), hm)
            interesting = [(bl, o) for bl, o in ps if not isinstance(bl, str) or not bl.startswith('#')]
            def names(bl): return [bl] if isinstance(bl, str) else bl
            odd = [(bl, o) for bl, o in interesting if any(n not in COMMON for n in names(bl))]
            if odd: rows.append((ident.split(':')[1], hm, odd))
    if rows:
        print('==', bf[:-5])
        for r in rows: print('  ', r[0], r[1], [(','.join(x.replace('minecraft:', '') for x in ([bl] if isinstance(bl, str) else bl)), o) for bl, o in r[2]])
