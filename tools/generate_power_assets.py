#!/usr/bin/env python3
"""Texture, 3D item model and language file of the Hero Powers mod (assets/heropowers).

Standard library only. It writes its own files and does not touch the Spider Ultimate assets.

The Void Trident is a real 3D model (many small boxes), built after the legendary trident reference picture:
golden-orange prongs, a cyan crystal core with purple fins, a segmented cream shaft with purple bands and a golden
pointed bottom tip. The model is authored upright and then turned 45 degrees in the picture plane (element rotation),
so that it sits like the diagonal sprite of a handheld tool: handle bottom left, prongs top right. The texture is only
a colour palette: every box face points at one pixel of it.
"""
import json
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
NS = "heropowers"
A = os.path.join(ROOT, "assets", NS)


def write_png(path, width, height, pixels):
    raw = bytearray()
    for row in pixels:
        raw.append(0)
        for (r, g, b, a) in row:
            raw += bytes((r, g, b, a))

    def chunk(tag, data):
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


# palette: name -> colour, in the order of the pixels in the first row of the texture
COLORS = [
    ("ORANGE_DEEP", (232, 88, 10)),
    ("ORANGE", (255, 138, 20)),
    ("GOLD", (255, 196, 44)),
    ("GOLD_LIGHT", (255, 228, 120)),
    ("CYAN", (58, 208, 255)),
    ("CYAN_DARK", (22, 132, 214)),
    ("CYAN_LIGHT", (176, 246, 255)),
    ("PURPLE", (152, 72, 242)),
    ("PURPLE_DARK", (88, 38, 168)),
    ("CREAM", (240, 222, 172)),
    ("TAN", (186, 156, 108)),
    ("WHITE", (252, 252, 255)),
    ("BLUE", (52, 110, 255)),
]
NAMES = [n for n, _ in COLORS]


def palette_texture():
    row = [(r, g, b, 255) for _, (r, g, b) in COLORS]
    row += [(0, 0, 0, 0)] * (16 - len(row))
    px = [row] + [[(0, 0, 0, 0)] * 16 for _ in range(15)]
    return px


ELEMENTS = []


def cube(x1, u1, z1, x2, u2, z2, color):
    """A box. x and z are across the weapon, u is along it from the bottom tip (0) to the top (about 22)."""
    i = NAMES.index(color)
    face = {"uv": [i, 0, i + 1, 1], "texture": "#0"}
    ELEMENTS.append({
        "from": [round(x1, 3), round(u1 - 3.0, 3), round(z1, 3)],
        "to": [round(x2, 3), round(u2 - 3.0, 3), round(z2, 3)],
        "rotation": {"angle": -45, "axis": "z", "origin": [8, 8, 8]},
        "faces": {n: dict(face) for n in ("north", "east", "south", "west", "up", "down")},
    })


def mirror(x1, u1, z1, x2, u2, z2, color):
    cube(16.0 - x2, u1, z1, 16.0 - x1, u2, z2, color)


def both(x1, u1, z1, x2, u2, z2, color):
    cube(x1, u1, z1, x2, u2, z2, color)
    mirror(x1, u1, z1, x2, u2, z2, color)


def build_trident():
    # bottom arrow tip (golden orange)
    cube(7.2, 0.0, 7.2, 8.8, 2.4, 8.8, "GOLD")
    cube(6.4, 2.4, 6.6, 9.6, 3.6, 9.4, "ORANGE")
    both(5.4, 2.6, 7.1, 6.6, 4.4, 8.9, "GOLD_LIGHT")
    # bottom crystal collar with purple fins
    cube(6.2, 4.4, 6.2, 9.8, 6.2, 9.8, "CYAN")
    cube(7.2, 4.9, 9.8, 8.8, 5.8, 10.05, "CYAN_LIGHT")
    cube(7.2, 4.9, 5.95, 8.8, 5.8, 6.2, "CYAN_LIGHT")
    both(4.6, 4.6, 7.3, 6.2, 5.9, 8.7, "PURPLE")
    cube(7.3, 4.6, 4.6, 8.7, 5.9, 6.2, "PURPLE_DARK")
    cube(7.3, 4.6, 9.8, 8.7, 5.9, 11.4, "PURPLE_DARK")
    # segmented cream shaft with glowing purple bands
    for k in range(5):
        u0 = 6.2 + k * 1.6
        cube(7.1, u0, 7.1, 8.9, u0 + 1.6, 8.9, "CREAM" if k % 2 == 0 else "TAN")
    for ub in (7.5, 10.7, 13.3):
        cube(6.7, ub, 6.7, 9.3, ub + 0.4, 9.3, "PURPLE")
    # top collar and the cyan crystal core with purple fins
    cube(6.3, 14.2, 6.3, 9.7, 15.0, 9.7, "PURPLE_DARK")
    cube(5.6, 15.0, 5.6, 10.4, 19.0, 10.4, "CYAN")
    cube(6.8, 16.0, 10.4, 9.2, 18.0, 10.65, "CYAN_LIGHT")
    cube(6.8, 16.0, 5.35, 9.2, 18.0, 5.6, "CYAN_LIGHT")
    cube(5.4, 14.9, 5.4, 6.4, 19.1, 6.4, "CYAN_DARK")
    cube(9.6, 14.9, 9.6, 10.6, 19.1, 10.6, "CYAN_DARK")
    both(3.6, 15.8, 7.0, 5.4, 19.6, 9.0, "CYAN")
    both(2.4, 14.6, 7.4, 3.8, 16.4, 8.6, "PURPLE")
    cube(7.2, 16.6, 10.65, 8.8, 20.0, 11.6, "PURPLE")
    cube(7.2, 16.6, 4.4, 8.8, 20.0, 5.35, "PURPLE")
    # centre prong
    cube(7.0, 19.0, 7.0, 9.0, 19.8, 9.0, "ORANGE_DEEP")
    cube(7.0, 19.8, 7.0, 9.0, 20.4, 9.0, "ORANGE")
    cube(6.2, 20.4, 6.8, 9.8, 21.4, 9.2, "GOLD")
    cube(7.2, 21.4, 7.2, 8.8, 22.0, 8.8, "GOLD_LIGHT")
    # side prongs (zig-zag, golden heads with a cyan shard)
    both(5.8, 18.8, 7.0, 7.0, 20.2, 9.0, "ORANGE_DEEP")
    both(4.4, 19.6, 7.0, 5.8, 20.8, 9.0, "ORANGE")
    both(2.8, 20.2, 6.6, 4.4, 21.4, 9.4, "GOLD")
    both(2.4, 21.4, 7.4, 3.4, 22.2, 8.6, "CYAN_LIGHT")


DISPLAY = {
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
}


def write_model():
    build_trident()
    model = {
        "textures": {"0": NS + ":item/void_trident", "particle": NS + ":item/void_trident"},
        "gui_light": "front",
        "elements": ELEMENTS,
        "display": DISPLAY,
    }
    path = os.path.join(A, "models", "item", "void_trident.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(model, f, separators=(",", ":"))
        f.write("\n")


LANG = {
    "item.heropowers.void_trident": "Void Trident",
    "itemGroup.heropowers": "Hero Powers",
    "key.category.spiderultimate.powers": "Hero Powers",
    "key.spiderultimate.glitch_teleport": "Glitch Teleport",
    "key.spiderultimate.block_grab": "Block Carry: Grab Block",
    "key.spiderultimate.stone_summon": "Block Carry: Summon Stone",
    "key.spiderultimate.block_throw": "Block Carry: Throw Block",
    "key.spiderultimate.block_drop": "Block Carry: Drop Blocks",
    "key.spiderultimate.rope_capture": "Rope Capture",
    "spiderultimate.powers.no_server": "The server does not have this mod",
    "spiderultimate.powers.need_trident": "Hold the Void Trident in your main hand",
    "spiderultimate.powers.glitch.cooldown": "Glitch is recharging",
    "spiderultimate.powers.glitch.no_target": "No safe spot in range",
    "spiderultimate.powers.carry.count": "Carrying %s / %s blocks",
    "spiderultimate.powers.carry.full": "Cannot carry more blocks",
    "spiderultimate.powers.carry.no_block": "No block you can grab",
    "spiderultimate.powers.carry.cooldown": "Not ready yet",
    "spiderultimate.powers.carry.empty": "You carry no blocks",
    "spiderultimate.powers.carry.dropped": "Blocks released",
    "spiderultimate.powers.rope.cooldown": "Rope Capture is recharging",
    "spiderultimate.powers.rope.no_target": "No target in range",
    "spiderultimate.powers.void.cooldown": "Void Trident is recharging",
    "spiderultimate.powers.void.no_target": "No ground in range",
    "spiderultimate.powers.void.active": "The Void Trident is already out",
}


def write_lang():
    path = os.path.join(A, "lang", "en_us.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(LANG, f, indent=2, ensure_ascii=False)
        f.write("\n")


def main():
    write_png(os.path.join(A, "textures", "item", "void_trident.png"), 16, 16, palette_texture())
    write_model()
    write_lang()
    print("power assets written")


if __name__ == "__main__":
    main()
