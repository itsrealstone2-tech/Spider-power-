#!/usr/bin/env python3
"""Generates every texture, sound and JSON asset of the mod procedurally (original art, no copyrighted material).

Usage: python3 tools/generate_assets.py   (needs Pillow, numpy, scipy and ffmpeg)
"""
import json
import os
import subprocess
import tempfile
import wave

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
NS = "spiderultimate"
A = os.path.join(ROOT, "assets", NS)
D = os.path.join(ROOT, "data", NS)


def mk(path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    return path


def write_json(path, obj):
    with open(mk(path), "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


# ----------------------------------------------------------------------------- palette
NAVY = (22, 30, 70, 255)
NAVY_DARK = (14, 20, 48, 255)
CRIMSON = (178, 28, 44, 255)
CRIMSON_DARK = (120, 16, 30, 255)
SILVER = (205, 215, 230, 255)
CYAN = (90, 220, 255, 255)
BLACK = (12, 12, 16, 255)
JET = (8, 8, 10, 255)
STEEL = (96, 104, 120, 255)
STEEL_DARK = (58, 64, 78, 255)
WHITE = (245, 248, 255, 255)


# ----------------------------------------------------------------------------- suit variants
# Every suit is the same cut, only recoloured (see armor_texture / icon_*). Add another dict here
# for a new variant - ModItems.java registers it under its own ArmorMaterial, and because SpiderGear
# checks the suit_* item tags (not one fixed item), any variant already works with every ability.
SUITS = [
    {
        "id": "spider_suit", "name": "Classic",
        "head": CRIMSON, "head_dark": CRIMSON_DARK,
        "front": CRIMSON, "front_dark": CRIMSON_DARK,
        "sides": NAVY, "sides_dark": NAVY_DARK,
        "arms": CRIMSON, "cuff": NAVY_DARK,
        "legs": NAVY, "legs_dark": NAVY_DARK, "legs_stripe": CRIMSON,
        "boots": CRIMSON, "boots_dark": CRIMSON_DARK, "boots_trim": NAVY,
        "emblem": SILVER, "lens": WHITE, "pupil": CYAN,
        "gadget": STEEL, "gadget_dark": STEEL_DARK,
        "mat_a": "minecraft:red_wool", "mat_b": "minecraft:blue_wool",
    },
    {
        "id": "spider_suit_stealth", "name": "Stealth",
        "head": BLACK, "head_dark": JET,
        "front": BLACK, "front_dark": JET,
        "sides": CRIMSON, "sides_dark": CRIMSON_DARK,
        "arms": BLACK, "cuff": CRIMSON_DARK,
        "legs": BLACK, "legs_dark": JET, "legs_stripe": CRIMSON,
        "boots": BLACK, "boots_dark": JET, "boots_trim": CRIMSON,
        "emblem": CRIMSON, "lens": WHITE, "pupil": CRIMSON,
        "gadget": STEEL, "gadget_dark": STEEL_DARK,
        "mat_a": "minecraft:black_wool", "mat_b": "minecraft:red_wool",
    },
]


# ----------------------------------------------------------------------------- item icons (16x16)
def px(img, pts, col):
    for x, y in pts:
        if 0 <= x < img.width and 0 <= y < img.height:
            img.putpixel((x, y), col)


def rect(img, x0, y0, x1, y1, col):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            px(img, [(x, y)], col)


def outline(img):
    """Adds a dark outline around opaque pixels."""
    src = img.copy()
    for y in range(img.height):
        for x in range(img.width):
            if src.getpixel((x, y))[3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < img.width and 0 <= ny < img.height and src.getpixel((nx, ny))[3] > 0:
                        img.putpixel((x, y), BLACK)
                        break


def icon_web_shooter():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rect(im, 3, 6, 11, 11, STEEL)           # gauntlet body
    rect(im, 3, 6, 11, 7, STEEL_DARK)
    rect(im, 4, 8, 10, 8, CRIMSON)           # red band
    rect(im, 4, 10, 10, 10, NAVY)            # blue band
    rect(im, 11, 7, 13, 9, STEEL_DARK)       # nozzle housing
    px(im, [(14, 8)], WHITE)                 # nozzle tip
    px(im, [(13, 8)], CYAN)
    rect(im, 5, 5, 8, 5, STEEL_DARK)         # top rail
    px(im, [(6, 12), (7, 12), (8, 12)], STEEL_DARK)
    px(im, [(5, 7)], SILVER)
    outline(im)
    return im


def web_lines(im, x0, y0, x1, y1):
    """Few silver web strands on a rectangular patch."""
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    for x in range(x0, x1 + 1):
        if (x - x0) % 3 == 0:
            px(im, [(x, cy)], SILVER)
    for y in range(y0, y1 + 1):
        if (y - y0) % 3 == 0:
            px(im, [(cx, y)], SILVER)


def icon_helmet(p):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rect(im, 3, 3, 12, 12, p["head"])
    rect(im, 3, 3, 12, 4, p["head_dark"])
    rect(im, 3, 11, 5, 12, (0, 0, 0, 0))
    rect(im, 10, 11, 12, 12, (0, 0, 0, 0))
    rect(im, 5, 7, 7, 9, p["lens"])
    rect(im, 9, 7, 11, 9, p["lens"])
    rect(im, 6, 8, 6, 8, p["pupil"])
    rect(im, 10, 8, 10, 8, p["pupil"])
    web_lines(im, 3, 3, 12, 6)
    outline(im)
    return im


def icon_chest(p):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rect(im, 2, 2, 13, 14, p["front"])
    rect(im, 0, 2, 2, 8, p["sides"])
    rect(im, 13, 2, 15, 8, p["sides"])
    rect(im, 5, 2, 10, 3, (0, 0, 0, 0))
    rect(im, 5, 2, 10, 2, p["front_dark"])
    rect(im, 7, 5, 8, 9, p["emblem"])        # spider emblem (abstract web star)
    rect(im, 5, 7, 10, 7, p["emblem"])
    px(im, [(6, 6), (9, 6), (6, 8), (9, 8)], p["pupil"])
    rect(im, 2, 12, 13, 14, p["front_dark"])
    outline(im)
    return im


def icon_legs(p):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rect(im, 3, 2, 12, 5, p["front_dark"])
    rect(im, 3, 6, 7, 14, p["legs"])
    rect(im, 8, 6, 12, 14, p["legs"])
    rect(im, 7, 6, 8, 14, (0, 0, 0, 0))
    rect(im, 3, 6, 4, 14, p["legs_dark"])
    rect(im, 11, 6, 12, 14, p["legs_dark"])
    px(im, [(5, 9), (10, 9)], p["legs_stripe"])
    outline(im)
    return im


def icon_boots(p):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rect(im, 2, 6, 6, 12, p["boots"])
    rect(im, 9, 6, 13, 12, p["boots"])
    rect(im, 1, 11, 6, 13, p["boots_dark"])
    rect(im, 9, 11, 14, 13, p["boots_dark"])
    rect(im, 2, 6, 6, 7, p["boots_trim"])
    rect(im, 9, 6, 13, 7, p["boots_trim"])
    px(im, [(4, 9), (11, 9)], p["emblem"])
    outline(im)
    return im


# ----------------------------------------------------------------------------- armor layers (64x32)
def spider_emblem(d, cx, cy, scale, col):
    """A small, recognizable spider silhouette: body + 4 bent legs each side (original shape)."""
    d.ellipse([cx - scale, cy - scale * 0.6, cx + scale, cy + scale * 0.6], fill=col)
    d.ellipse([cx - scale * 0.55, cy - scale * 1.25, cx + scale * 0.55, cy - scale * 0.45], fill=col)
    for s in (-1, 1):
        for i in range(3):
            y0 = cy - scale * 0.45 + i * scale * 0.4
            x1 = cx + s * scale * 0.25
            x2 = cx + s * (scale * 1.5 - i * 0.1 * scale)
            y2 = y0 - scale * 0.25 + i * scale * 0.1
            d.line([x1, y0, x2, y2], fill=col, width=1)


def gadget_mark(d, x0, y0, col, col_dark):
    """A tiny wrist-shooter mechanism baked into the glove/cuff texture (not a separate held item)."""
    d.rectangle([x0, y0, x0 + 1, y0 + 1], fill=col_dark)
    d.point([x0 + 2, y0], fill=col)


def armor_texture(layer, p):
    """Suit texture in the classic 64x32 layout. Original design, recoloured per suit variant."""
    im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)

    def region(x0, y0, w, h, base, pattern=True):
        d.rectangle([x0, y0, x0 + w - 1, y0 + h - 1], fill=base)
        if pattern:
            for i in range(0, w, 3):
                d.line([x0 + i, y0, x0 + i, y0 + h - 1], fill=(base[0] + 14, base[1] + 14, base[2] + 18, 255))
            for j in range(0, h, 3):
                d.line([x0, y0 + j, x0 + w - 1, y0 + j], fill=(base[0] + 14, base[1] + 14, base[2] + 18, 255))

    if layer == 1:
        # head: 8x8 faces at (0,8) (8,8) (16,8) (24,8), top (8,0), bottom (16,0)
        for x0 in (0, 8, 16, 24):
            region(x0, 8, 8, 8, p["head"])
        region(8, 0, 8, 8, p["head_dark"])
        region(16, 0, 8, 8, p["head_dark"])
        d.rectangle([9, 11, 11, 13], fill=p["lens"])        # white lenses on the front face
        d.rectangle([12, 11, 14, 13], fill=p["lens"])
        d.point([10, 12], fill=p["pupil"])
        d.point([13, 12], fill=p["pupil"])
        # body: top (20,16) 8x4, front (20,20) 8x12, back (32,20) 8x12, sides (16,20) and (28,20) 4x12
        region(20, 16, 8, 4, p["front_dark"])
        region(28, 16, 8, 4, p["front_dark"])
        region(20, 20, 8, 12, p["front"])     # chest - red, matches the real suit
        region(32, 20, 8, 12, p["front"])     # back
        region(16, 20, 4, 12, p["sides"])     # under-arm sides - blue, matches the real suit
        region(28, 20, 4, 12, p["sides"])
        spider_emblem(d, 23.5, 24.5, 2.0, p["emblem"])       # chest emblem
        spider_emblem(d, 35.5, 24.5, 2.0, p["emblem"])       # back emblem
        d.rectangle([20, 29, 27, 31], fill=p["front_dark"])  # belt
        # arms (right arm layout, left arm mirrors it): top (44,16), bottom (48,16), faces at y=20
        for x0 in (44, 48):
            region(x0, 16, 4, 4, p["cuff"])
        for x0 in (40, 44, 48, 52):
            region(x0, 20, 4, 8, p["arms"])
            region(x0, 28, 4, 4, p["cuff"], pattern=False)   # cuff / glove band
            gadget_mark(d, x0 + 1, 29, p["gadget"], p["gadget_dark"])  # wrist shooter, baked into the glove
        # boots (legs, lower part) on layer 1: right leg faces at (0,20) (4,20) (8,20) (12,20)
        for x0 in (0, 4, 8, 12):
            region(x0, 26, 4, 6, p["boots_dark"])
        region(4, 16, 4, 4, p["boots_dark"])
        region(8, 16, 4, 4, p["boots_dark"])
    else:
        # leggings layer: legs and the lower body (the overlay strip visible under the chestplate)
        region(4, 16, 4, 4, p["legs_dark"])
        region(8, 16, 4, 4, p["legs_dark"])
        for x0 in (0, 4, 8, 12):
            region(x0, 20, 4, 12, p["legs"])
            d.line([x0, 20, x0 + 3, 20], fill=p["legs_stripe"])
        for x0 in (0, 8):
            d.line([x0 + 1, 22, x0 + 1, 31], fill=p["legs_stripe"])   # side stripe
        region(20, 16, 8, 4, p["sides_dark"])
        region(28, 16, 8, 4, p["sides_dark"])
        region(20, 20, 8, 12, p["sides"])
        region(32, 20, 8, 12, p["sides"])
        region(16, 20, 4, 12, p["sides_dark"])
        region(28, 20, 4, 12, p["sides_dark"])
        d.rectangle([20, 20, 27, 22], fill=p["sides_dark"])  # belt line
    return im


def icon_main():
    im = Image.new("RGBA", (128, 128), NAVY_DARK)
    d = ImageDraw.Draw(im)
    cx = cy = 64
    for r in (14, 28, 42, 56):
        pts = []
        for k in range(8):
            a = k * np.pi / 4
            rr = r * (0.82 if k % 2 else 1.0)
            pts.append((cx + rr * np.cos(a), cy + rr * np.sin(a)))
        d.polygon(pts, outline=SILVER)
    for k in range(8):
        a = k * np.pi / 4
        d.line([cx, cy, cx + 58 * np.cos(a), cy + 58 * np.sin(a)], fill=SILVER, width=1)
    d.ellipse([cx - 9, cy - 9, cx + 9, cy + 9], fill=CRIMSON)
    d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=CYAN)
    return im


# ----------------------------------------------------------------------------- sounds
SR = 44100
rng = np.random.default_rng(1234)


def t_axis(sec):
    return np.linspace(0, sec, int(SR * sec), endpoint=False)


def env(n, attack=0.01, decay=6.0):
    t = np.linspace(0, 1, n)
    e = np.exp(-decay * t)
    a = max(1, int(attack * SR))
    e[:a] *= np.linspace(0, 1, a)
    return e


def lowpass(x, cutoff):
    from scipy.signal import butter, lfilter
    b, a = butter(2, cutoff / (SR / 2), btype="low")
    return lfilter(b, a, x)


def bandpass(x, lo, hi):
    from scipy.signal import butter, lfilter
    b, a = butter(2, [lo / (SR / 2), hi / (SR / 2)], btype="band")
    return lfilter(b, a, x)


def norm(x, peak=0.8):
    m = np.max(np.abs(x)) or 1.0
    return x / m * peak


def snd_web_shoot():
    t = t_axis(0.28)
    f = 500 + 2600 * (t / t[-1]) ** 1.6
    ph = 2 * np.pi * np.cumsum(f) / SR
    tone = np.sin(ph) * 0.5
    noise = bandpass(rng.standard_normal(len(t)), 1500, 7000) * 0.9
    return norm((tone + noise) * env(len(t), 0.004, 5.0))


def snd_web_hit():
    t = t_axis(0.2)
    thud = np.sin(2 * np.pi * (140 - 60 * t / t[-1]) * t) * env(len(t), 0.002, 14)
    splat = bandpass(rng.standard_normal(len(t)), 800, 5000) * env(len(t), 0.001, 20) * 0.6
    return norm(thud + splat)


def snd_web_swing():
    t = t_axis(0.7)
    n = bandpass(rng.standard_normal(len(t)), 250, 2200)
    shape = np.sin(np.pi * np.linspace(0, 1, len(t))) ** 2
    return norm(n * shape, 0.6)


def snd_web_land():
    t = t_axis(0.4)
    thump = np.sin(2 * np.pi * (95 - 55 * t / t[-1]) * t) * env(len(t), 0.002, 9)
    dust = lowpass(rng.standard_normal(len(t)), 2500) * env(len(t), 0.003, 10) * 0.7
    return norm(thump * 1.2 + dust)


def snd_spider_sense():
    t = t_axis(0.55)
    vib = 1 + 0.02 * np.sin(2 * np.pi * 24 * t)
    s = np.sin(2 * np.pi * 1760 * vib * t) + 0.7 * np.sin(2 * np.pi * 2349 * vib * t)
    s = s * (0.6 + 0.4 * np.sin(2 * np.pi * 18 * t))
    return norm(s * env(len(t), 0.01, 3.5), 0.6)


def snd_web_wings():
    t = t_axis(0.5)
    n = bandpass(rng.standard_normal(len(t)), 300, 3500)
    flutter = 0.55 + 0.45 * np.sin(2 * np.pi * 26 * t)
    shape = np.sin(np.pi * np.linspace(0, 1, len(t)))
    return norm(n * flutter * shape, 0.6)


def snd_web_shield():
    t = t_axis(0.6)
    mod = np.sin(2 * np.pi * 7 * t) * 6
    s = np.sin(2 * np.pi * 700 * t + mod) * 0.6 + np.sin(2 * np.pi * 1400 * t + mod * 0.5) * 0.3
    n = bandpass(rng.standard_normal(len(t)), 2000, 8000) * 0.25
    return norm((s + n) * env(len(t), 0.01, 4.0), 0.6)


SOUNDS = {
    "web_shoot": snd_web_shoot,
    "web_hit": snd_web_hit,
    "web_swing": snd_web_swing,
    "web_land": snd_web_land,
    "spider_sense": snd_spider_sense,
    "web_wings": snd_web_wings,
    "web_shield": snd_web_shield,
}


_ENC = None


def _encoders():
    """Names of the ffmpeg encoders (cached). Never blocks: no stdin, hard timeout."""
    global _ENC
    if _ENC is None:
        try:
            _ENC = subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-encoders"], capture_output=True, text=True,
                                  stdin=subprocess.DEVNULL, timeout=60).stdout
        except Exception as e:  # missing ffmpeg, timeout...
            print("ffmpeg is not usable:", e, flush=True)
            _ENC = ""
    return _ENC


def write_ogg(name, data):
    """Writes mono Ogg Vorbis. Tries ffmpeg+libvorbis (CI), then ffmpeg's native encoder (stereo only), then soundfile."""
    out = mk(os.path.join(A, "sounds", name + ".ogg"))
    pcm = (np.clip(data, -1, 1) * 32767).astype("<i2")
    attempts = []
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        base = ["ffmpeg", "-nostdin", "-y", "-loglevel", "error", "-i", wav]
        if " libvorbis " in _encoders():
            attempts.append(base + ["-c:a", "libvorbis", "-ac", "1", "-q:a", "5", out])
        attempts.append(base + ["-c:a", "vorbis", "-strict", "-2", "-ac", "2", "-b:a", "96k", out])
        for cmd in attempts:
            try:
                subprocess.run(cmd, check=True, stdin=subprocess.DEVNULL, timeout=60)
                print("sound ok:", name, flush=True)
                return True
            except Exception as e:
                print("ffmpeg failed for", name, "->", e, flush=True)
    try:
        import soundfile
        soundfile.write(out, data, SR, format="OGG", subtype="VORBIS")
        print("sound ok (soundfile):", name, flush=True)
        return True
    except Exception as e:
        print("WARNING: could not write sound", name, "->", e, flush=True)
        return False


# ----------------------------------------------------------------------------- main
def main():
    items = {"web_shooter": icon_web_shooter()}
    suit_tags = {"helmet": [], "chestplate": [], "leggings": [], "boots": []}

    for s in SUITS:
        sid = s["id"]
        parts = {
            "helmet": icon_helmet(s),
            "chestplate": icon_chest(s),
            "leggings": icon_legs(s),
            "boots": icon_boots(s),
        }
        for part, im in parts.items():
            items[f"{sid}_{part}"] = im
            suit_tags[part].append(f"{NS}:{sid}_{part}")

        armor_texture(1, s).save(mk(os.path.join(A, "textures", "entity", "equipment", "humanoid", sid + ".png")))
        armor_texture(2, s).save(mk(os.path.join(A, "textures", "entity", "equipment", "humanoid_leggings", sid + ".png")))
        write_json(os.path.join(A, "equipment", sid + ".json"), {
            "layers": {
                "humanoid": [{"texture": f"{NS}:{sid}"}],
                "humanoid_leggings": [{"texture": f"{NS}:{sid}"}],
            }
        })

    for name, im in items.items():
        im.save(mk(os.path.join(A, "textures", "item", name + ".png")))
        write_json(os.path.join(A, "items", name + ".json"),
                   {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})
        write_json(os.path.join(A, "models", "item", name + ".json"),
                   {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{name}"}})

    print("item icons written", flush=True)
    icon_main().save(mk(os.path.join(A, "icon.png")))

    for name, fn in SOUNDS.items():
        write_ogg(name, fn())
    write_json(os.path.join(A, "sounds.json"),
               {name: {"sounds": [f"{NS}:{name}"], "subtitle": f"subtitles.{NS}.{name}"} for name in SOUNDS})

    # recipes (1.21.11 format)
    write_json(os.path.join(D, "recipe", "web_shooter.json"), {
        "type": "minecraft:crafting_shaped", "category": "equipment",
        "key": {"I": "minecraft:iron_ingot", "S": "minecraft:string", "P": "minecraft:slime_ball", "R": "minecraft:redstone"},
        "pattern": ["ISI", "SPS", "IRI"],
        "result": {"id": f"{NS}:web_shooter", "count": 1}})

    part_pattern = {
        "helmet": ["AAA", "A A"],
        "chestplate": ["A A", "BBB", "AAA"],
        "leggings": ["AAA", "B B", "B B"],
        "boots": ["A A", "B B"],
    }
    repair_values = {"minecraft:string"}
    for s in SUITS:
        sid = s["id"]
        repair_values.add(s["mat_a"])
        repair_values.add(s["mat_b"])
        for part, pattern in part_pattern.items():
            write_json(os.path.join(D, "recipe", f"{sid}_{part}.json"), {
                "type": "minecraft:crafting_shaped", "category": "equipment",
                "key": {"A": s["mat_a"], "B": s["mat_b"]},
                "pattern": pattern,
                "result": {"id": f"{NS}:{sid}_{part}", "count": 1}})
    write_json(os.path.join(D, "tags", "item", "repairs_spider_suit.json"), {"values": sorted(repair_values)})
    for part, values in suit_tags.items():
        write_json(os.path.join(D, "tags", "item", f"suit_{part}.json"), {"values": values})

    # language
    lang = {
        "itemGroup.spiderultimate": "Spider Ultimate",
        "item.spiderultimate.web_shooter": "Web Shooter",
        "key.category.spiderultimate.main": "Spider Ultimate",
        "key.spiderultimate.shoot": "Shoot Web (current mode)",
        "key.spiderultimate.swing": "Swing (shoot / release)",
        "key.spiderultimate.spider_sense": "Toggle Spider Sense",
        "key.spiderultimate.wings": "Toggle Web Wings",
        "key.spiderultimate.change_mode": "Change Web Mode",
        "key.spiderultimate.special": "Use Special Ability",
        "key.spiderultimate.next_ability": "Next Special Ability",
        "key.spiderultimate.toggle_crawl": "Toggle Wall Crawl",
        "key.spiderultimate.release": "Release Webs",
        "key.spiderultimate.reel": "Reel In Web (hold)",
        "key.spiderultimate.toggle_hud": "Toggle HUD",
        "key.spiderultimate.reload_config": "Reload Config",
        "key.spiderultimate.shoot_left": "Shoot Left Hand",
        "key.spiderultimate.shoot_right": "Shoot Right Hand",
        "spiderultimate.mode.single": "Single Web",
        "spiderultimate.mode.rapid": "Rapid Fire",
        "spiderultimate.mode.zip": "Zip",
        "spiderultimate.mode.pull": "Pull",
        "spiderultimate.mode.trap": "Trap",
        "spiderultimate.mode.bomb": "Web Bomb",
        "spiderultimate.mode.dual": "Dual Web",
        "spiderultimate.ability.swing_boost": "Swing Boost",
        "spiderultimate.ability.quick_zip": "Quick Zip",
        "spiderultimate.ability.air_trick": "Air Trick",
        "spiderultimate.ability.web_shield": "Web Shield",
        "spiderultimate.ability.slow_motion": "Slow Motion",
        "spiderultimate.ability.wall_launch": "Wall Launch",
        "spiderultimate.ability.multi_web": "Multi Web",
        "spiderultimate.hud.mode": "Mode",
        "spiderultimate.hud.ability": "Ability",
        "spiderultimate.hud.shooter": "Shooters",
        "spiderultimate.hud.swinging": "SWING",
        "spiderultimate.hud.zipping": "ZIP",
        "spiderultimate.hud.gliding": "WINGS",
        "spiderultimate.hud.crawling": "CRAWL",
        "spiderultimate.hud.shield": "SHIELD",
        "spiderultimate.hud.sense_on": "Sense ON",
        "spiderultimate.hud.sense_off": "Sense off",
        "spiderultimate.hud.crawl_on": "Crawl ON",
        "spiderultimate.hud.crawl_off": "Crawl off",
        "spiderultimate.msg.no_gear": "Hold the Web Shooter or wear a Spider Suit jacket",
        "spiderultimate.msg.no_energy": "Out of web fluid",
        "spiderultimate.msg.no_midair": "Midair shooting is disabled",
        "spiderultimate.msg.no_target": "No target in range",
        "spiderultimate.msg.cooldown": "Not ready yet",
        "spiderultimate.msg.invalid_target": "The web did not stick",
        "spiderultimate.msg.too_fast": "Too fast for this server",
        "spiderultimate.msg.disabled": "Disabled in the config",
        "spiderultimate.msg.not_now": "Cannot use that right now",
        "spiderultimate.msg.slow_motion_sp": "Slow motion only works in single player",
        "spiderultimate.msg.config_reloaded": "Config reloaded",
        "spiderultimate.msg.crawl_on": "Wall crawl ON",
        "spiderultimate.msg.crawl_off": "Wall crawl off",
        "spiderultimate.msg.wings_on": "Web wings ON",
        "spiderultimate.msg.wings_off": "Web wings off",
    }
    for s in SUITS:
        sid = s["id"]
        label = s["name"]
        lang[f"item.spiderultimate.{sid}_helmet"] = f"Spider Suit Mask ({label})"
        lang[f"item.spiderultimate.{sid}_chestplate"] = f"Spider Suit Jacket ({label})"
        lang[f"item.spiderultimate.{sid}_leggings"] = f"Spider Suit Pants ({label})"
        lang[f"item.spiderultimate.{sid}_boots"] = f"Spider Suit Boots ({label})"
    for name in SOUNDS:
        lang[f"subtitles.{NS}.{name}"] = name.replace("_", " ").capitalize()
    write_json(os.path.join(A, "lang", "en_us.json"), lang)
    print("assets generated")


if __name__ == "__main__":
    main()
