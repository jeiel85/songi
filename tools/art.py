"""Turns the drawn pictures in art/new/ into the game's pictures in assets/gfx/.

python tools/art.py [--sheet preview.jpg] [--stand-in]
Things are drawn on flat magenta: that is taken away, with its tint in the soft edges. A sheet holds six things in 3 columns and 2 rows; each is cut to itself.
--stand-in: for drawings that do not exist yet, something else is put in their place, to try the game out (never for a release: bundleRelease stops at the mark it leaves, assets/gfx/stand-in.txt).
"""
import sys
from pathlib import Path
import numpy as np
from PIL import Image
from scipy.ndimage import binary_dilation, label
ROOT = Path(__file__).resolve().parent.parent; ART = ROOT / "art/new"; OUT = ROOT / "assets/gfx"; OUT.mkdir(parents=True, exist_ok=True); made = []; missing = []

def clear(name):
    rgb = np.asarray(Image.open(ART / f"{name}.png").convert("RGB")).astype(np.float32); ground = np.median(rgb[:6].reshape(-1, 3), axis=0)
    # How magenta a place is: red and blue both well over green. (Rose fruit has a little of that: what is under .3 stays whole.)
    pink = np.clip((np.minimum(rgb[..., 0], rgb[..., 2]) - rgb[..., 1]) / max(1.0, min(ground[0], ground[2]) - ground[1]), 0, 1); a = 1 - np.clip((pink - .3) / .5, 0, 1)
    out = np.clip((rgb - (1 - a[..., None]) * ground) / np.maximum(a[..., None], .08), 0, 255)
    edge = binary_dilation(a < .98, iterations=2); spill = np.maximum(0, np.minimum(out[..., 0], out[..., 2]) - out[..., 1]) * edge; out[..., 0] -= spill * .8; out[..., 2] -= spill
    a[a < .05] = 0; return np.dstack([out, a * 255]).astype(np.uint8)
def save(im, name): im.save(OUT / f"{name}.png", optimize=True); made.append((name, im.size, (OUT / f"{name}.png").stat().st_size // 1024))
def cells(sheet):
    px = clear(sheet); h, w = px.shape[:2]; solid = px[..., 3] > 40; marks, n = label(solid); sizes = np.bincount(marks.ravel()); ys, xs = np.indices(solid.shape); cut = []
    middle = {k: (xs[marks == k].mean(), ys[marks == k].mean()) for k in range(1, n + 1) if sizes[k] > 60}
    for k in range(6):
        mine = [m for m, (x, y) in middle.items() if int(x * 3 / w) == k % 3 and int(y * 2 / h) == k // 3]; keep = np.isin(marks, mine); q = px.copy(); q[~keep] = 0; yy, xx = np.where(keep)
        cut.append(Image.fromarray(q, "RGBA").crop((int(xx.min()) - 1, int(yy.min()) - 1, int(xx.max()) + 2, int(yy.max()) + 2)))
    return cut
def six(sheet, names, longest, same=False, square=False):
    """The six things of a sheet: all made smaller by one measure (`same`: poses of one figure), each to its longest side, or each to fill a square (`square`: round fruit)."""
    cut = cells(sheet); one = longest / max(max(c.size) for c in cut)
    for c, name in zip(cut, names): f = one if same else longest / max(c.size); save(c.resize((longest, longest) if square else (max(1, round(c.width * f)), max(1, round(c.height * f))), Image.LANCZOS), name)
def off(name, box, target, size, below=1.0):
    """Something cut out of a key picture, off its plain midnight ground. From `below` (in parts of the height) on it fades out."""
    rgb = np.asarray(Image.open(ART / f"{name}.png").convert("RGB").crop(box)).astype(np.float32); ground = np.array([10, 33, 40], np.float32); d = np.sqrt(((rgb - ground) ** 2).sum(2)); a = np.clip((d - 16) / 34, 0, 1)
    marks, n = label(a > .5); sizes = np.bincount(marks.ravel()); big = np.isin(marks, [k for k in range(1, n + 1) if sizes[k] > 500]); a *= binary_dilation(big, iterations=2); yy = np.linspace(0, 1, a.shape[0])[:, None]; a = a * np.clip((1 - yy) / max(1e-6, 1 - below), 0, 1) if below < 1 else a
    im = Image.fromarray(np.dstack([rgb, a * 255]).astype(np.uint8), "RGBA"); b = im.getchannel("A").point(lambda v: 255 if v > 30 else 0).getbbox() if below == 1 else (0, 0, *im.size); im = im.crop(b); f = size / im.width; save(im.resize((size, round(im.height * f)), Image.LANCZOS), target)

def have(n): e = (ART / f"{n}.png").exists(); (None if e else missing.append(n)); return e
if have("back"): save(Image.open(ART / "back.png").convert("RGB"), "back")
if have("key-a"): save(Image.open(ART / "key-a.png").convert("RGB"), "title")
if have("crate"):
    p = clear("crate"); ys = np.where((p[..., 3] > 128).mean(axis=1) > .05)[0]; save(Image.fromarray(p[ys[0]:ys[-1] + 1], "RGBA"), "crate")
if have("sling"): c = Image.fromarray(clear("sling"), "RGBA"); c = c.crop(c.getbbox()); save(c.resize((round(c.width * 512 / c.height), 512), Image.LANCZOS), "sling")
if have("fruits1"): six("fruits1", [f"fruit{k}" for k in range(6)], 256, square=True)
if have("fruits2"): six("fruits2", [f"fruit{k}" for k in range(6, 12)], 320, square=True)
if have("badger"): six("badger", [f"farmer{k}" for k in range(6)], 512, same=True)
for n in range(3):
    if have(f"guests{n + 1}"): six(f"guests{n + 1}", [f"guest{n * 6 + k}" for k in range(6)], 512, same=True)
for n in range(2):
    if have(f"tools{n + 1}"): six(f"tools{n + 1}", [f"tool{n * 6 + k}" for k in range(6)], 260)
if have("bits"): six("bits", [f"bit{k}" for k in range(6)], 200)
else: off("key-b", (290, 18, 336, 112), "bit0", 90); off("key-b", (688, 88, 796, 124), "bit1", 160)
if have("branch"): c = Image.fromarray(clear("branch"), "RGBA"); save(c.crop((0, c.getbbox()[1], c.width, c.getbbox()[3])), "branch")
else: off("key-b", (14, 6, 1012, 134), "branch", 1536, below=.86)
mark = OUT / "stand-in.txt"; mark.unlink(missing_ok=True)
if missing: print("not drawn yet:", ", ".join(missing))
if missing and "--stand-in" in sys.argv:
    def like(a, b): im = Image.open(OUT / f"{a}.png"); im.save(OUT / f"{b}.png")
    if "guests3" in missing: [like(f"guest{k}", f"guest{k + 12}") for k in range(6)]
    if "tools1" in missing: [like(f, f"tool{k}") for k, f in enumerate(("fruit9", "fruit1", "fruit9", "fruit5", "fruit6", "bit0"))]
    if "tools2" in missing: [like(f, f"tool{k + 6}") for k, f in enumerate(("fruit8", "fruit11", "fruit3", "sling", "farmer0", "guest11"))]
    if "bits" in missing: [like(f, f"bit{k}") for k, f in ((2, "bit0"), (3, "fruit9"), (4, "fruit4"), (5, "sling"))]
    mark.write_text("Some pictures are stand-ins: " + ", ".join(missing) + "\n")
print("\n".join(f"{n} {s} {k} KB" for n, s, k in made))
if "--sheet" in sys.argv:
    W = 1500; board = Image.new("RGB", (W, 1700), (16, 38, 43)); x = y = row = 0
    for n, _, _ in made:
        im = Image.open(OUT / f"{n}.png").convert("RGBA"); im.thumbnail((210, 210))
        if x + im.width > W: x = 0; y += row; row = 0
        board.paste(im, (x, y), im); x += im.width + 8; row = max(row, im.height + 8)
    board.crop((0, 0, W, y + row)).save(sys.argv[sys.argv.index("--sheet") + 1], quality=88)
