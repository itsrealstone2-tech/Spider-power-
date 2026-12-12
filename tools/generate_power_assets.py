#!/usr/bin/env python3
"""Texture, 3D item model and language file of the Hero Powers mod (assets/heropowers).

Standard library only. It writes its own files and does not touch the Spider Ultimate assets.

The Void Trident is a real 3D model (many small boxes), built after the legendary trident reference picture, but
slim and elegant: golden-orange prongs, a cyan crystal core with purple fins, a segmented cream shaft with purple
bands and a golden pointed bottom tip. The model is authored upright and then turned 45 degrees in the picture plane
(element rotation), so that it sits like the diagonal sprite of a handheld tool: handle bottom left, prongs top right.
The texture is only a colour palette: every box face points at one pixel of it. The gold, orange, cyan and white
boxes are emissive (light_emission, no directional shading), so they glow like the reference picture, while the cream
shaft keeps its normal lighting and the texture stays readable.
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

# glowing parts: colour -> light emission (0-15)
EMISSIVE = {
    "ORANGE_DEEP": 11,
    "ORANGE": 14,
    "GOLD": 15,
    "GOLD_LIGHT": 15,
    "CYAN": 15,
    "CYAN_LIGHT": 15,
    "WHITE": 15,
    "PURPLE": 12,
}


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
    element = {
        "from": [round(x1, 3), round(u1 - 3.0, 3), round(z1, 3)],
        "to": [round(x2, 3), round(u2 - 3.0, 3), round(z2, 3)],
        "rotation": {"angle": -45, "axis": "z", "origin": [8, 8, 8]},
    }
    if color in EMISSIVE:
        element["light_emission"] = EMISSIVE[color]
        element["shade"] = False
    element["faces"] = {n: dict(face) for n in ("north", "east", "south", "west", "up", "down")}
    ELEMENTS.append(element)


def mirror(x1, u1, z1, x2, u2, z2, color):
    cube(16.0 - x2, u1, z1, 16.0 - x1, u2, z2, color)


def both(x1, u1, z1, x2, u2, z2, color):
    cube(x1, u1, z1, x2, u2, z2, color)
    mirror(x1, u1, z1, x2, u2, z2, color)


def build_trident():
    # bottom arrow tip (golden orange) with two small barbs
    cube(7.3, 0.5, 7.45, 8.7, 2.5, 8.55, "GOLD")
    cube(6.7, 2.5, 7.3, 9.3, 3.5, 8.7, "ORANGE")
    both(5.9, 2.6, 7.45, 6.7, 4.0, 8.55, "GOLD_LIGHT")
    # lower crystal collar with small purple fins
    cube(6.9, 3.9, 6.9, 9.1, 5.3, 9.1, "CYAN")
    cube(7.4, 4.2, 9.1, 8.6, 5.0, 9.25, "CYAN_LIGHT")
    cube(7.4, 4.2, 6.75, 8.6, 5.0, 6.9, "CYAN_LIGHT")
    both(5.4, 4.0, 7.5, 6.9, 5.2, 8.5, "PURPLE")
    # slim segmented cream shaft with glowing purple bands
    for k in range(6):
        u0 = 5.3 + k * 1.45
        cube(7.4, u0, 7.4, 8.6, u0 + 1.45, 8.6, "CREAM" if k % 2 == 0 else "TAN")
    for ub in (6.5, 9.4, 12.3):
        cube(7.1, ub, 7.1, 8.9, ub + 0.35, 8.9, "PURPLE")
    # top collar: dark purple and a golden ring
    cube(7.0, 14.0, 7.0, 9.0, 14.7, 9.0, "PURPLE_DARK")
    cube(6.6, 14.7, 6.6, 9.4, 15.2, 9.4, "GOLD")
    # cyan crystal core with bright facets and purple fins
    cube(6.6, 15.2, 6.6, 9.4, 18.0, 9.4, "CYAN")
    cube(7.3, 15.9, 9.4, 8.7, 17.4, 9.55, "CYAN_LIGHT")
    cube(7.3, 15.9, 6.45, 8.7, 17.4, 6.6, "CYAN_LIGHT")
    cube(6.45, 15.9, 7.3, 6.6, 17.4, 8.7, "CYAN_LIGHT")
    cube(9.4, 15.9, 7.3, 9.55, 17.4, 8.7, "CYAN_LIGHT")
    cube(7.6, 16.3, 9.55, 8.4, 17.0, 9.65, "WHITE")
    both(5.2, 14.7, 7.55, 6.8, 15.8, 8.45, "PURPLE")
    both(4.6, 15.8, 7.6, 6.45, 17.6, 8.4, "PURPLE")
    both(3.9, 17.0, 7.7, 4.8, 18.8, 8.3, "PURPLE_DARK")
    # centre prong
    cube(7.4, 18.0, 7.4, 8.6, 19.8, 8.6, "ORANGE_DEEP")
    cube(7.4, 19.8, 7.4, 8.6, 20.6, 8.6, "ORANGE")
    cube(6.9, 20.6, 7.3, 9.1, 21.4, 8.7, "GOLD")
    cube(7.4, 21.4, 7.45, 8.6, 22.0, 8.55, "GOLD_LIGHT")
    # side prongs: slim zig-zag with golden heads
    both(5.8, 18.0, 7.45, 7.0, 19.4, 8.55, "ORANGE_DEEP")
    both(4.6, 19.2, 7.45, 5.8, 20.6, 8.55, "ORANGE")
    both(3.6, 20.4, 7.45, 4.8, 21.6, 8.55, "GOLD")
    both(3.2, 21.6, 7.6, 4.2, 22.0, 8.4, "GOLD_LIGHT")


DISPLAY = {
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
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
