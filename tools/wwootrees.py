# Dev server (rcon on): logs in a 3x3-chunk square at the nearest of each vanilla biome WWOO decorates, to see whether
# its trees grow (format 120's marker soils, TectonicChunkGenerator.wwooMarks). Destroys nothing but turns every log
# in the squares into diamond blocks (into oak it missed the oaks): a test world only. python tools/wwootrees.py [biome ...]
import re, socket, struct, sys, time
s = socket.create_connection(("127.0.0.1", 25575), timeout=600)
def send(body):
    b = body.encode() + b"\0\0"; s.sendall(struct.pack("<iii", len(b) + 8, 1, 2) + b)
    n = struct.unpack("<i", s.recv(4))[0]; data = b""
    while len(data) < n: data += s.recv(n - len(data))
    return data[8:-2].decode()
b = "dev".encode() + b"\0\0"; s.sendall(struct.pack("<iii", len(b) + 8, 1, 3) + b); s.recv(4096)
biomes = sys.argv[1:] or ["savanna", "jungle", "sparse_jungle", "bamboo_jungle", "grove", "snowy_taiga", "birch_forest", "old_growth_birch_forest", "mangrove_swamp"]
for bio in biomes:
    r = send(f"locate biome minecraft:{bio}")
    m = re.search(r"\[(-?\d+), ~?(-?\d+|~), (-?\d+)\]", r)
    if not m: print(bio, "not found:", r[:80]); continue
    x, z = int(m.group(1)) >> 4 << 4, int(m.group(3)) >> 4 << 4
    send(f"forceload add {x - 16} {z - 16} {x + 31} {z + 31}")
    logs = 0
    for dx in (-16, 0, 16):
        for dz in (-16, 0, 16):
            for t in range(60):  # wait for the chunk to be decorated
                r = send(f"execute positioned {x + dx + 8} 0 {z + dz + 8} positioned over motion_blocking_no_leaves run fill ~-8 ~-25 ~-8 ~7 ~34 ~7 minecraft:diamond_block replace #minecraft:logs")
                if "not loaded" not in r and "position is not" not in r.lower(): break
                time.sleep(1)
            n = re.search(r"filled (\d+)", r)
            logs += int(n.group(1)) if n else 0
    send(f"forceload remove {x - 16} {z - 16} {x + 31} {z + 31}")
    print(f"{bio:26s} at {x} {z}: {logs} logs")
