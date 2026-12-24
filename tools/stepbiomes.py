# Trees and grass colour of the biomes that may stand between two climates, WWOO (vanilla biomes) and Biomes O' Plenty: how TectonicBiomeSource picks one for each step (format 155). python tools/stepbiomes.py
import json,glob,zipfile,re
G='C:/Users/Gaming/.gradle/caches/modules-2/files-2.1/maven.modrinth/'
w=zipfile.ZipFile(glob.glob(G+'wwoo/sU7oaRZv/*/*.jar')[0]); b=zipfile.ZipFile(glob.glob(G+'biomes-o-plenty/BtZKRp69/*/*.jar')[0])
def grass(t,d): # vanilla colormap, roughly: corners hot-wet, hot-dry, cold
    t=max(0,min(1,t)); d=max(0,min(1,d))*t
    hw,hd,c=(71,205,51),(191,183,85),(128,180,151); u=1-t; return '#%02x%02x%02x'%tuple(int(c[i]*u+hw[i]*d+hd[i]*(t-d)) for i in range(3))
def cnt(z,ns,name,root):
    for p in (f'{root}data/{ns}/worldgen/placed_feature/{name}.json',):
        try: j=json.loads(z.read(p))
        except KeyError: return ''
        for m in j['placement']:
            if 'count' in m: return re.sub(r'[^0-9.,:a-z]','',json.dumps(m['count']))[:60]
            if 'chance' in m: return '1/'+str(m['chance'])
        return '1'
def show(z,root,ns,n):
    j=json.loads(z.read(f'{root}data/{ns}/worldgen/biome/{n}.json')); e=j['effects']; t=[x for st in j['features'] for x in ([st] if isinstance(st,str) else st) if isinstance(x,str) and re.search('tree|grass|bush|shrub',x)]
    c=e.get('grass_color'); print(n,'T',j['temperature'],'R',j['downfall'],'grass','#%06x'%c if c is not None else '~'+grass(j['temperature'],j['downfall']),[x.split(':')[-1].split('/')[-1]+'='+str(cnt(z,x.split(':')[0],x.split(':')[-1],root)) for x in t][:12])
names=[n for n in b.namelist() if '/worldgen/biome/' in n and '/tags/' not in n and n.endswith('.json')]
for n in 'lush_savanna dryland scrubland shrubland rocky_shrubland lush_desert prairie grassland field forested_field pasture woodland seasonal_forest maple_woods fir_clearing muskeg tundra rainforest rocky_rainforest tropics mediterranean_forest coniferous_forest snowy_fir_clearing lavender_field redwood_forest'.split():
    try: show(b,'','biomesoplenty',n)
    except KeyError: print(n,'missing')
print('--- wwoo')
for n in 'savanna sparse_jungle jungle bamboo_jungle windswept_savanna savanna_plateau forest plains desert taiga snowy_plains sunflower_plains windswept_forest'.split(): show(w,'resources/wwoo_main/','minecraft',n)
