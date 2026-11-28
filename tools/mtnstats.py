"""Mountain shape in blocks, the game's (out/<name>.f32 from mtndump.jsh) against real ranges as blocks (tools/alpsview.py's
sampling): slopes, relief within 32 and 128 blocks, and how far apart the valleys run. Only ground 40+ blocks over the sea.
python tools/mtnstats.py game:out/mtn_now.f32 alps:45.9763,7.6586,76 ...
"""
import math, sys
import numpy as np
from numpy.lib.stride_tricks import sliding_window_view as sw
sys.path.insert(0, 'tools')


def load(spec):
    kind, arg = spec.split(':', 1)
    if kind == 'game':
        a = np.fromfile(arg, '<f4'); n = int(round(math.sqrt(a.size))); return a.reshape(n, n)
    import realdem
    lat, lon, block_m = map(float, arg.split(','))
    realdem.ZOOM = min(14, max(9, math.ceil(math.log2(156543 * math.cos(math.radians(lat)) / (block_m / 2)))))
    return np.round(63 + np.maximum(realdem.real_box(lat, lon, 224 * block_m / 1000, 224 * block_m / 1000, block_m / 1000), -15) / 15)


def relief(y, w):
    r = w // 2; p = np.pad(y, r, mode='edge'); v = sw(p, (2 * r + 1, 2 * r + 1))
    return v.max(axis=(2, 3)) - v.min(axis=(2, 3))


for spec in sys.argv[1:]:
    y = load(spec)
    high = y > 63 + 40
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
    ridges = (y - blur)[high].std()  # the ridges and valleys alone, without the massif's own swell
    print(f"{spec[:40]:40s} ridges {ridges:4.1f} blocks, high {high.mean():4.0%}  slope mean {deg[high].mean():4.1f}° p90 {np.percentile(deg[high], 90):4.1f}°  "
          f"steeper than 30°: {np.mean(deg[high] > 30):4.0%}  relief 32: {np.median(relief(y, 32)[high]):4.0f}  128: {np.median(relief(y, 128)[high]):4.0f} blocks  "
          f"top {y.max() - 63:.0f}  valley wavelength ~{waves[int(np.argmax(power))]} blocks")
