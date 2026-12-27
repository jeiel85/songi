"""Makes every sound and the music of the game (assets/sound/*.ogg). Nothing is recorded or taken from elsewhere: fruit, wood, bells and a small village band are worked out here.

python tools/sound.py [name ...]     (needs numpy, scipy and ffmpeg)
"""
import subprocess, sys
from pathlib import Path
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
R = 44100; OUT = Path(__file__).resolve().parent.parent / "assets/sound"; rng = np.random.default_rng(3)

def t(s): return np.arange(int(R * s)) / R
def noise(s): return rng.standard_normal(int(R * s))
def band(x, lo, hi, order=2):
    lo = max(lo, 20); hi = min(hi, R / 2 - 200); return sosfilt(butter(order, [lo, hi], "band", fs=R, output="sos"), x)
def low(x, f, order=2): return sosfilt(butter(order, f, "low", fs=R, output="sos"), x)
def high(x, f, order=2): return sosfilt(butter(order, f, "high", fs=R, output="sos"), x)
def decay(s, k, attack=.001): x = t(s); return np.exp(-k * x) * np.minimum(1, x / attack)
def mix(*parts):
    """(when, sound, how loud) laid over one another."""
    n = max(int(R * a) + len(x) for a, x, _ in parts); out = np.zeros(n)
    for a, x, g in parts: i = int(R * a); out[i:i + len(x)] += x * g
    return out
def room(x, s=.5, wet=.25, tone=3500):
    ir = low(noise(s) * np.exp(-6.5 / s * t(s)), tone); ir /= np.sqrt((ir ** 2).sum()); return mix((0, x, 1), (.012, fftconvolve(x, ir), wet))
def grains(s, count, lo, hi, k, shape=lambda u: 1):
    """Many tiny clicks: thick at first, then thinning out."""
    out = np.zeros(int(R * s))
    for _ in range(count):
        u = rng.random() ** 1.8; at = int(u * s * R * .9); f = rng.uniform(lo, hi); d = rng.uniform(.01, .05); g = np.sin(2 * np.pi * f * t(d) + rng.random() * 6) * decay(d, k / d, .0004) * rng.uniform(.3, 1) * shape(u); end = min(len(out), at + len(g)); out[at:end] += g[:end - at]
    return out
def glass(f, s, k=9): x = t(s); return sum(a * np.sin(2 * np.pi * f * m * x + p) * np.exp(-k * q * x) for m, a, q, p in ((1, 1, 1, 0), (2.76, .5, 1.7, 1), (5.4, .28, 2.6, 2), (8.93, .12, 3.6, 3))) * np.minimum(1, x / .0008)
def boom(f0, f1, s, k): x = t(s); f = f1 + (f0 - f1) * np.exp(-x * 14); return np.sin(2 * np.pi * np.cumsum(f) / R) * decay(s, k, .003)
def pluck(f, s, bright=.5, damp=.996):
    """A string, plucked (Karplus and Strong)."""
    n = int(R / f); buf = low(rng.uniform(-1, 1, n), 800 + bright * 7000); out = np.empty(int(R * s)); prev = 0.0
    whole = len(out) // n + 1; line = buf.copy(); parts = []
    for _ in range(whole): parts.append(line); line = damp * .5 * (line + np.roll(line, 1))
    return np.concatenate(parts)[:len(out)] * np.minimum(1, t(s)[:len(out)] / .001)
def bar(f, s, k=7): x = t(s); return (np.sin(2 * np.pi * f * x) * np.exp(-k * x) + .35 * np.sin(2 * np.pi * f * 3.93 * x) * np.exp(-k * 3 * x) + .1 * np.sin(2 * np.pi * f * 9.2 * x) * np.exp(-k * 7 * x)) * np.minimum(1, x / .0015)
def hz(n): return 440 * 2 ** ((n - 69) / 12)

def save(name, x, peak=.85, loop=False, quality=4):
    x = np.asarray(x, float); x = x / max(1e-9, np.abs(x).max()) * peak
    if not loop: n = min(len(x), 900); x[-n:] *= np.linspace(1, 0, n)
    raw = (np.clip(np.tanh(x * 1.05), -1, 1) * 32000).astype("<i2").tobytes(); path = OUT / f"{name}.ogg"
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "s16le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", str(quality), "-map_metadata", "-1", str(path)], input=raw, check=True)
    print(f"{name:10} {len(x) / R:5.2f} s {path.stat().st_size // 1024:4} KB")

def plop(f, s=.12, up=1.9):
    """A drop, a cork, a ripe fruit: a tone that jumps up."""
    x = t(s); return np.sin(2 * np.pi * np.cumsum(f * (1 + (up - 1) * np.minimum(1, x / (s * .55)) ** 1.6)) / R) * decay(s, 5 / s * .55, .002)
def squish(s, lo=300, hi=2600): x = t(s); return band(noise(s) * (.5 + .5 * np.sin(2 * np.pi * (38 + 60 * x / s) * x) ** 2), lo, hi) * np.sin(np.pi * np.minimum(1, x / s)) ** .7
def wood(f, s=.12): return mix((0, bar(f, s, 26), .9), (0, band(noise(.02), 600, 3200) * decay(.02, 200, .0004), .7))
def reed(f, s, soft=.5):
    """A note of an accordion: two reeds a little apart, swelling and falling."""
    x = t(s); env = np.minimum(1, x / .05) * np.minimum(1, (s - x) / .09).clip(0, 1); out = np.zeros(len(x))
    for d in (-.0024, .0031):
        for k in range(1, 9): out += np.sin(2 * np.pi * f * (1 + d) * k * x + k * d * 900) * (.62 if k % 2 else .4) / k ** (1.15 + soft)
    return out * env * (1 + .06 * np.sin(2 * np.pi * 5.1 * x))
def bell(f, s=.9): x = t(s); return sum(a * np.sin(2 * np.pi * f * m * x) * np.exp(-k * x) for m, a, k in ((1, 1, 4), (2.0, .6, 6), (2.76, .5, 8), (4.07, .3, 12), (5.4, .2, 17))) * np.minimum(1, x / .001)

S = {}
S["aim"] = lambda: (mix((0, band(noise(.012), 1200, 4200) * decay(.012, 300, .0003), .6), (0, boom(700, 480, .014, 180), .5)), .35)
S["shot"] = lambda: (mix((0, pluck(150, .22, .35, .985), .9), (0, band(noise(.13), 500, 3000) * np.sin(np.pi * t(.13) / .13) ** 1.4, .5), (.004, boom(210, 90, .1, 30), .6)), .7)
S["bounce"] = lambda: (mix((0, wood(210, .11), 1), (0, low(noise(.05), 900) * decay(.05, 60), .5)), .5)
S["stick"] = lambda: (mix((0, plop(300, .07, 1.3), .7), (0, squish(.07, 500, 3400), .5), (.01, band(noise(.05), 2200, 6500) * decay(.05, 70), .25)), .5)
S["pick"] = lambda: (mix((0, plop(hz(76), .13, 1.45), .9), (0, high(noise(.016), 2600) * decay(.016, 260, .0003), .45), (.004, bar(hz(88), .13, 26), .22)), .7)
S["drop"] = lambda: (room(mix((0, squish(.3, 200, 1800), .6), (0, boom(170, 60, .3, 12), 1), (.02, grains(.35, 26, 300, 1500, 5), .5)), .4, .2), .8)
S["merge"] = lambda: (mix((0, plop(hz(69), .16, 1.6), .8), (.012, bar(hz(81), .32, 11), .62), (.012, bar(hz(88), .22, 16), .22), (0, squish(.06, 700, 3600), .3)), .8)
def grown(n, size):
    """A big fruit has come about: a chord of wood and bell over a soft blow, lower and longer the bigger it is."""
    return room(mix((0, boom(180 - 26 * size, 70 - 8 * size, .3 + .12 * size, 11 - 2 * size), 1.1), (0, squish(.16 + .05 * size, 240, 2200), .5), *[(i * .035, bar(hz(k), .7, 6), .42) for i, k in enumerate(n)], *([(.1, bell(hz(n[-1] + 12), .9), .16)] if size > 1 else [])), .5 + .15 * size, .25)
S["merge5"] = lambda: (grown((64, 69, 73), 0), .8)
S["merge6"] = lambda: (grown((62, 69, 74, 78), 1), .88)
S["merge7"] = lambda: (grown((57, 64, 69, 73, 81), 2), .94)
S["merge8"] = lambda: (grown((50, 57, 62, 66, 69, 74, 81, 86), 3), .98)
S["thud"] = lambda: (mix((0, boom(150, 72, .13, 28), 1.1), (0, low(noise(.07), 1100) * decay(.07, 50), .8), (0, wood(170, .08), .3)), .7)
S["pop"] = lambda: (mix((0, plop(420, .09, 2.2), .8), (0, squish(.12, 500, 4200), .6), (.02, grains(.16, 10, 900, 3200, 5), .5)), .6)
S["boom"] = lambda: (room(mix((0, boom(190, 40, .75, 6), 1.6), (0, squish(.5, 180, 2600), 1.1), (.0, noise(.018), .9), (.03, grains(.7, 90, 300, 2600, 5), .8), (.05, low(noise(.6), 700) * decay(.6, 8), .8)), .7, .28), .98)
S["give"] = lambda: (mix(*[(i * .07, pluck(hz(n), .6, .8), .6) for i, n in enumerate((69, 73, 76, 81))], (.21, bell(hz(93), .5), .18)), .7)
S["served"] = lambda: (room(mix(*[(a, reed(hz(n), d, .5), .3) for a, n, d in ((0, 69, .16), (.16, 73, .16), (.32, 76, .16), (.48, 81, .5), (.48, 76, .5), (.48, 73, .5))], *[(a, pluck(hz(n), .7, .6), .6) for a, n in ((0, 45), (.16, 57), (.32, 57), (.48, 45), (.48, 64))], (.48, bell(hz(93), .8), .2), (.48, boom(130, 60, .3, 11), .6)), .7, .22), .85)
S["bell"] = lambda: (room(mix((0, bell(hz(88), .9), .7), (.16, bell(hz(91), 1.0), .6)), .5, .2), .55)
S["row"] = lambda: (room(mix((0, band(noise(.45) * (.55 + .45 * np.sin(2 * np.pi * 17 * t(.45))), 160, 1100) * np.sin(np.pi * t(.45) / .45), 1.1), (.05, band(noise(.4), 2400, 7000) * np.sin(np.pi * t(.4) / .4) ** 2, .4), (.1, wood(130, .2), .5)), .4, .2), .7)
S["lift"] = lambda: (mix((0, plop(240, .2, 2.4), .9), (.06, squish(.12, 400, 2600), .4), (.1, bar(hz(76), .2, 16), .3)), .7)
S["swap"] = lambda: (mix((0, plop(520, .06, 1.4), .7), (.07, plop(690, .06, 1.4), .7)), .5)
S["shake"] = lambda: (room(mix(*[(i * .075, mix((0, wood(110 + 25 * (i % 3), .14), 1), (0, low(noise(.09), 900) * decay(.09, 34), .9), (.01, grains(.1, 8, 300, 1500, 5), .5)), 1 - i * .11) for i in range(6)]), .4, .2), .9)
S["bee"] = lambda: (mix((0, sum(np.sin(2 * np.pi * np.cumsum(f * (1 + .12 * np.sin(2 * np.pi * 3.1 * t(.5)) - .2 * t(.5))) / R) / (k + 1) for k, f in enumerate((205, 410, 615, 820))) * np.sin(np.pi * t(.5) / .5) ** .8, 1)), .45)
S["spit"] = lambda: (mix(*[(i * .045, mix((0, plop(700 + 130 * i, .05, .6), .7), (0, high(noise(.02), 2500) * decay(.02, 200), .5)), .8) for i in range(4)]), .55)
S["knot"] = lambda: (mix((0, wood(300, .1), .8), (.02, wood(240, .1), .6), (0, grains(.25, 24, 500, 2600, 5), .7)), .6)
S["lost"] = lambda: (room(mix((0, boom(120, 34, 1.2, 3.4), 1.4), (0, low(noise(1.1), 800) * decay(1.1, 4.5), 1.1), (.04, grains(1.0, 120, 300, 2600, 5), .7), *[(a, reed(hz(n), .5, .8), .3) for a, n in ((.5, 57), (.85, 56), (1.2, 55))]), .8, .3), .95)
S["jackpot"] = lambda: (room(mix((0, boom(200, 32, 1.3, 3.6), 1.8), (0, squish(.8, 160, 2800), 1.3), (.04, grains(1.2, 240, 300, 3600, 5), .9), *[(.1 + i * .07, bell(hz(n), 1.2), .3) for i, n in enumerate((69, 73, 76, 81, 85, 88, 93))]), 1.1, .35), .98)
S["over"] = lambda: (room(mix(*[(a, pluck(hz(n), 1.6, .4), .7) for a, n in ((0, 69), (.24, 64), (.48, 61), (.72, 57), (.72, 45))], (.72, reed(hz(57), 1.0, .9), .18)), .8, .25), .75)
S["button"] = lambda: (mix((0, wood(520, .07), .9), (0, band(noise(.02), 900, 4000) * decay(.02, 180), .4)), .5)
S["card"] = lambda: (mix((0, band(noise(.1), 900, 5200) * np.sin(np.pi * t(.1) / .1), .6), (.07, wood(390, .09), .5)), .5)
S["take"] = lambda: (room(mix(*[(i * .055, pluck(hz(n), .7, .9), .6) for i, n in enumerate((64, 69, 76))], (0, boom(170, 80, .2, 20), .8)), .4, .2), .75)
S["buy"] = lambda: (room(mix(*[(i * .06, bell(hz(n), .5), .5) for i, n in enumerate((88, 93, 97))], (0, band(noise(.05), 3000, 9000) * decay(.05, 60), .25)), .4, .15), .6)
S["no"] = lambda: (mix((0, boom(170, 130, .1, 24), .8), (.09, boom(140, 105, .12, 22), .8)), .5)

def band_of(calm):
    """The porch in the evening (calm): a slow waltz of guitar, bass and accordion. The harvest: a quick two-step, the mandolin on top. In A major, and the end runs into the beginning."""
    global rng; rng = np.random.default_rng(31 if calm else 47); bpm = 104 if calm else 128; beat = 60 / bpm; per = 3 if calm else 4; bars = 16; total = int(R * beat * per * bars); out = np.zeros(total + R * 4)
    def at(b, x, g): i = max(0, int(b * beat * R)); out[i:i + len(x)] += x[:len(out) - i] * g
    A, D, E, F, B7 = (45, (57, 61, 64)), (50, (57, 62, 66)), (40, (56, 59, 64)), (42, (57, 61, 66)), (47, (57, 59, 63))
    def strum(b, notes, s, g, up=False):
        for k, n in enumerate(reversed(notes) if up else notes): at(b + k * .022, pluck(hz(n), s, .5, .992), g * rng.uniform(.85, 1))
    if calm:
        for b, (root, notes) in enumerate((A, F, D, E, A, F, B7, E, D, A, E, F, D, E, A, E)):
            at(b * 3, pluck(hz(root if b % 2 == 0 or root < 44 else root - 5), 1.6, .2, .997), .75)
            for k in (1, 2): strum(b * 3 + k + rng.uniform(-.01, .01), notes, .8, .2)
        tune = [(0, 76, 2), (2, 73, 1), (3, 69, 3), (6, 74, 1.5), (7.5, 73, .5), (8, 71, 1), (9, 76, 3), (12, 76, 2), (14, 78, 1), (15, 81, 2), (17, 78, 1), (18, 75, 1.5), (19.5, 73, .5), (20, 71, 1), (21, 71, 3), (24, 78, 2), (26, 76, 1), (27, 73, 3), (30, 71, 1), (31, 73, 1), (32, 74, 1), (33, 73, 2), (35, 69, 1), (36, 66, 1.5), (37.5, 69, .5), (38, 74, 1), (39, 73, 1), (40, 71, 1), (41, 68, 1), (42, 69, 3), (45, 71, 1), (46, 73, 1), (47, 74, 1)]
        for b, n, d in tune: at(b, reed(hz(n), d * beat * .97, .55), .2); at(b, reed(hz(n - 12), d * beat * .97, .9), .07)
    else:
        for b, (root, notes) in enumerate((A, A, D, E, A, F, B7, E, D, A, E, A, D, F, E, A)):
            for k in (0, 2): at(b * 4 + k, pluck(hz(root if k == 0 else (root + 7 if root < 45 else root - 5)), .75, .25, .994), .8); at(b * 4 + k, boom(118, 52, .2, 18), .5)
            for k in (1, 3): strum(b * 4 + k, notes, .3, .24); at(b * 4 + k, mix((0, band(noise(.07), 700, 4200) * decay(.07, 44), .7), (0, wood(260, .07), .4)), .22)
            for k in (.5, 1.5, 2.5, 3.5): strum(b * 4 + k, notes[1:], .16, .09, True); at(b * 4 + k, high(noise(.03), 5200) * decay(.03, 110), .05)
        riff = [(0, 69), (.5, 73), (1, 76), (1.5, 73), (2, 81), (3, 76), (4, 78), (4.5, 76), (5, 73), (5.5, 76), (6, 69), (8, 78), (8.5, 81), (9, 78), (9.5, 74), (10, 78), (11, 74), (12, 76), (12.5, 80), (13, 76), (13.5, 71), (14, 76), (15, 74), (16, 73), (16.5, 76), (17, 81), (17.5, 76), (18, 85), (19, 81), (20, 78), (20.5, 81), (21, 85), (21.5, 81), (22, 78), (24, 75), (24.5, 78), (25, 83), (25.5, 78), (26, 81), (26.5, 78), (27, 75), (28, 76), (28.5, 80), (29, 83), (30, 80), (31, 76),
                (32, 78), (32.5, 74), (33, 78), (33.5, 81), (34, 86), (35, 81), (36, 85), (36.5, 81), (37, 76), (38, 73), (39, 76), (40, 80), (40.5, 76), (41, 71), (41.5, 76), (42, 83), (43, 80), (44, 81), (45, 76), (46, 73), (46.5, 71), (47, 69), (48, 74), (48.5, 78), (49, 81), (50, 86), (50.5, 85), (51, 81), (52, 78), (52.5, 81), (53, 85), (54, 78), (55, 76), (56, 80), (56.5, 83), (57, 80), (57.5, 76), (58, 74), (58.5, 71), (59, 68), (60, 69), (61, 73), (61.5, 76), (62, 81)]
        for k, (b, n) in enumerate(riff):
            d = (riff[k + 1][0] if k + 1 < len(riff) else 64) - b; at(b, pluck(hz(n), .6, .95, .99), .3)
            if d >= 1: [at(b + j * .125, pluck(hz(n), .25, .85, .985), .15) for j in range(1, int(min(d, 1.5) * 8))]      # the mandolin's tremolo on long notes
        for b, n, d in ((32, 66, 4), (36, 64, 4), (40, 64, 4), (44, 61, 4), (48, 66, 4), (52, 66, 4), (56, 64, 4), (60, 61, 3.5)): at(b, reed(hz(n), d * beat * .98, .8), .08); at(b, reed(hz(n - 5), d * beat * .98, .9), .06)
    ir = low(noise(.9) * np.exp(-5 * t(.9)), 3000); ir /= np.sqrt((ir ** 2).sum()); out = out + fftconvolve(out, ir)[:len(out)] * (.16 if calm else .09); loop = out[:total].copy(); tail = out[total:]; m = min(len(tail), len(loop)); loop[:m] += tail[:m]; return loop      # what rings past the end sounds over the beginning
S["porch"] = lambda: (band_of(True), .62, True, 3)
S["harvest"] = lambda: (band_of(False), .62, True, 3)

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name in sys.argv[1:] or S: x, peak, *more = S[name](); save(name, x, peak, *more)
