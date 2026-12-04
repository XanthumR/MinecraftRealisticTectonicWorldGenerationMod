"""Mountain shape in blocks, the game's (out/<name>.f32 from mtndump.jsh or mtntypes.jsh) against real ranges as blocks
(tools/alpsview.py's sampling): ridge relief, slopes, relief within 32 and 128 blocks, and how far apart the valleys run.
Only ground 40+ blocks over the sea.
python -X utf8 tools/mtnstats.py game:out/mtn_now.f32 real:45.9763,7.6586,76 ...
"""
import math, sys
import numpy as np
from numpy.lib.stride_tricks import sliding_window_view as sw
sys.path.insert(0, 'tools')


def real(lat, lon, block_m, n=224):
    """Real ground as game blocks: 15 m a block over the sea at y 63, on blocks block_m wide."""
    import realdem
    # terrarium pixel ~156543 m cos(lat) / 2^zoom: the coarsest zoom still at least twice finer than a block
    realdem.ZOOM = min(14, max(9, math.ceil(math.log2(156543 * math.cos(math.radians(lat)) / (block_m / 2)))))
    km = block_m / 1000
    return np.round(63 + np.maximum(realdem.real_box(lat, lon, n * km, n * km, km), -15) / 15)


def load(spec):
    kind, arg = spec.split(':', 1)
    if kind == 'game':
        a = np.fromfile(arg, '<f4'); n = int(round(math.sqrt(a.size))); return a.reshape(n, n)
    return real(*map(float, arg.split(',')))


def relief(y, w):
    r = w // 2; p = np.pad(y, r, mode='edge'); v = sw(p, (2 * r + 1, 2 * r + 1))
    return v.max(axis=(2, 3)) - v.min(axis=(2, 3))


def stats(y):
    high = y > 63 + 40
    if not high.any(): high = y > 63
    gz, gx = np.gradient(y)
    deg = np.degrees(np.arctan(np.hypot(gx, gz)))  # as the blocks stand
    # valley spacing: the wavelength holding the most relief between 16 and 112 blocks (radial power spectrum x k)
    f = np.abs(np.fft.fftshift(np.fft.fft2(y - y.mean()))) ** 2
    k = np.fft.fftshift(np.fft.fftfreq(y.shape[0]))
    kk = np.hypot(*np.meshgrid(k, k)); waves = np.arange(16, 113, 8); power = []
    for wl in waves:
        sel = (kk > 1 / (wl + 4)) & (kk <= 1 / (wl - 4)); power.append(f[sel].mean() / wl if sel.any() else 0)
    blur = y.copy()
    for _ in range(3):  # three box blurs of 33 blocks: about a Gaussian over 2-3 valleys' spacing
        blur = sw(np.pad(blur, 16, mode='edge'), (33, 33)).mean(axis=(2, 3))
    # summits: highest in their 9x9 blocks and standing 8+ blocks over the lowest ground within 8 (a col's depth at least)
    peak = (y == sw(np.pad(y, 4, mode='edge'), (9, 9)).max(axis=(2, 3))) & (y - sw(np.pad(y, 8, mode='edge'), (17, 17)).min(axis=(2, 3)) >= 8) & high
    summits = int(peak[8:-8, 8:-8].sum())  # not on the box's edge
    return {'summits': summits, 'ridges': (y - blur)[high].std(),  # the ridges and valleys alone, without the massif's own swell
            'slope': deg[high].mean(), 'cliffs': np.mean(deg[high] > 70), 'flat': np.mean(deg[high] < 20), 'relief32': np.median(relief(y, 32)[high]),
            'relief128': np.median(relief(y, 128)[high]), 'top': y.max() - 63, 'valleys': waves[int(np.argmax(power))]}


if __name__ == '__main__':
    for spec in sys.argv[1:]:
        s = stats(load(spec))
        print(f"{spec[:40]:40s} summits {s['summits']:3d}, ridges {s['ridges']:4.1f} blocks, slope mean {s['slope']:4.1f}°, over 70°: {s['cliffs']:4.0%}, "
              f"relief 32: {s['relief32']:4.0f}, 128: {s['relief128']:4.0f} blocks, top {s['top']:.0f}, valleys ~{s['valleys']} blocks apart")
