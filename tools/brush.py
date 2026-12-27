"""Makes the printed labels that buttons and panels are made of (assets/gfx/bar.png, slab.png, bubble.png) and the name of the game (logo.png), as on an old fruit crate."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import distance_transform_edt, gaussian_filter
ROOT = Path(__file__).resolve().parent.parent; OUT = ROOT / "assets/gfx"; rng = np.random.default_rng(7)
def grain(h, w, s=.7): a = gaussian_filter(rng.standard_normal((h, w)), s, mode="wrap"); return (a - a.mean()) / a.std()
def tag(name, w, h, bite, line, gap):
    """A paper label: its corners bitten out in quarter circles, a thin line printed inside the rim, worn a little. White, to be tinted."""
    S = 3; W, H = w * S, h * S; yy, xx = np.mgrid[0:H, 0:W].astype(np.float32) / S; cx = np.minimum(xx, w - xx); cy = np.minimum(yy, h - yy); d = np.minimum(np.minimum(cx, cy) - 2, np.hypot(cx - 1, cy - 1) - bite)
    a = np.clip(d + .5 + grain(H, W, 2.2) * .22, 0, 1); ring = np.clip(line / 2 + .5 - np.abs(d - gap), 0, 1); tone = 1 - ring * .30 - np.clip(1 - d / 2.2, 0, 1) * .22 + grain(H, W, 1.1) * .013; worn = np.clip((grain(H, W, 9) - 1.55) * 1.6, 0, 1) * .07; tone = np.clip(tone - worn, 0, 1)
    im = Image.fromarray((np.dstack([tone, tone, tone, a]) * 255).clip(0, 255).astype(np.uint8), "RGBA").resize((w, h), Image.LANCZOS); im.save(OUT / f"{name}.png", optimize=True)
tag("bar", 640, 150, 17, 3.2, 11); tag("slab", 640, 800, 30, 3.4, 15); tag("bubble", 300, 200, 20, 3, 10)

# The name: fat letters on a bow, cream with a red shade thrown to the lower right and a thin dark outline, as crate labels have it.
W, H = 1300, 560; S = 2; font = ImageFont.truetype(str(ROOT / "assets/fonts/title.ttf"), 330 * S)
m = Image.new("L", (W * S, H * S), 0)
for k, ch in enumerate("송이송이"):
    b = font.getbbox(ch); t = Image.new("L", (b[2] - b[0] + 80, b[3] - b[1] + 80), 0); ImageDraw.Draw(t).text((40 - b[0], 40 - b[1]), ch, 255, font); u = (k - 1.5) / 1.5; t = t.rotate(-u * 9, Image.BICUBIC, expand=True)
    x = W * S / 2 + u * 455 * S; y = 235 * S + (abs(u) ** 2) * 62 * S; m.paste(255, (int(x - t.width / 2), int(y - t.height / 2)), t)
mask = np.asarray(m) > 127; near = distance_transform_edt(~mask); deep = distance_transform_edt(mask); hh, ww = mask.shape; yy = np.mgrid[0:hh, 0:ww][0]
CREAM, SUN, RED, RUST, NIGHT = [np.array(c, float) for c in ((255, 248, 230), (242, 181, 48), (217, 64, 43), (142, 36, 24), (10, 28, 32))]
col = np.zeros((hh, ww, 3)); a = np.zeros((hh, ww)); far = np.zeros_like(mask)
for k in range(1, 30 * S): far |= np.roll(np.roll(mask, k, 0), int(k * .75), 1)
def lay(c, k): global col, a; k = np.clip(k, 0, 1); col = col * (1 - k[..., None]) + c * k[..., None]; a = np.maximum(a, k)
g = grain(hh, ww, 1.4); rim = distance_transform_edt(~(far | mask)); lay(NIGHT, 11 * S - rim); shade = distance_transform_edt(far); lay(RED, shade - 1); hatch = ((np.mgrid[0:hh, 0:ww].sum(0) // (5 * S)) % 2 == 0) * (np.clip(near / (24 * S), 0, 1) > .45 + g * .12); lay(RUST, (hatch & far & ~mask) * 1.0); lay(NIGHT, 5 * S - near)
face = CREAM + (SUN - CREAM) * np.clip((yy / hh - .30) / .42 + g * .16, 0, 1)[..., None]; k = np.clip(deep - .5, 0, 1); col = col * (1 - k[..., None]) + face * k[..., None]; inner = np.clip(2.2 * S - np.abs(deep - 9 * S), 0, 1) * .55; col = col * (1 - inner[..., None]) + RED * inner[..., None]
im = Image.fromarray(np.dstack([col, a * 255]).clip(0, 255).astype(np.uint8), "RGBA").resize((W, H), Image.LANCZOS); im = im.crop(im.getbbox()); im.save(OUT / "logo.png", optimize=True)
print({p.name: (Image.open(p).size, p.stat().st_size // 1024) for p in OUT.glob("*.png") if p.stem in ("bar", "slab", "bubble", "logo")})
