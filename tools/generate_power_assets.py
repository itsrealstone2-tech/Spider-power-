#!/usr/bin/env python3
"""Texture, 3D item model and language file of the Hero Powers mod (assets/heropowers).

Standard library only. It writes its own files and does not touch the Spider Ultimate assets.

The Void Trident is a real 3D model (many small boxes), built after the ornate trident reference: the centre blade is
the longest part (a leaf that ends in a white point), two side prongs rise from crescent wings and lean inwards, a
cyan crystal core sits in the crown, a segmented cream shaft with purple bands leads down to a cyan collar and a golden
pointed bottom tip. Gold, orange, cyan, purple and white are the colours. Behind every purple, cyan and shaft part sits
a thin glowing orange plate that only shows as a rim: the orange outline of the weapon.
The model is authored upright and then turned 45 degrees in the picture plane (element rotation), so that it sits like
the diagonal sprite of a handheld tool: handle bottom left, prongs top right. The inventory transform is computed from
the real size of the model so that it fills the slot exactly, and the hand transforms are the vanilla handheld ones,
moved along the weapon until the grip (the shaft) sits where a vanilla handle sits.
The texture is only a colour palette: every box face points at one pixel of it. The gold, orange, cyan, purple and
white boxes are emissive (light_emission, no directional shading), so they glow, while the cream shaft keeps its
normal lighting and the texture stays readable.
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

# model height offset: the weapon spans u = 0.4 .. 22.9, its middle (11.65) sits on the rotation origin (y = 8)
Y_OFF = 3.65

# parts with these colours get a thin glowing orange plate behind them (the "outline"), the size of the margin in units
OUTLINE = {"CYAN": 0.40, "PURPLE": 0.40, "PURPLE_DARK": 0.34, "CREAM": 0.15, "TAN": 0.15}


def _add(x1, u1, z1, x2, u2, z2, color):
    i = NAMES.index(color)
    face = {"uv": [i, 0, i + 1, 1], "texture": "#0"}
    element = {
        "from": [round(x1, 3), round(u1 - Y_OFF, 3), round(z1, 3)],
        "to": [round(x2, 3), round(u2 - Y_OFF, 3), round(z2, 3)],
        "rotation": {"angle": -45, "axis": "z", "origin": [8, 8, 8]},
    }
    if color in EMISSIVE:
        element["light_emission"] = EMISSIVE[color]
        element["shade"] = False
    element["faces"] = {n: dict(face) for n in ("north", "east", "south", "west", "up", "down")}
    ELEMENTS.append(element)


def cube(x1, u1, z1, x2, u2, z2, color):
    """A box. x and z are across the weapon, u is along it from the bottom tip (0) to the top (about 23)."""
    margin = OUTLINE.get(color)
    if margin:
        # a thin orange plate in the middle of the box depth, larger than the box in x and u: it only shows as a rim
        t = max(0.12, (z2 - z1) * 0.3)
        _add(x1 - margin, u1 - margin, z1 + t, x2 + margin, u2 + margin, z2 - t, "ORANGE")
    _add(x1, u1, z1, x2, u2, z2, color)


def mirror(x1, u1, z1, x2, u2, z2, color):
    cube(16.0 - x2, u1, z1, 16.0 - x1, u2, z2, color)


def both(x1, u1, z1, x2, u2, z2, color):
    cube(x1, u1, z1, x2, u2, z2, color)
    mirror(x1, u1, z1, x2, u2, z2, color)


def side(l1, u1, l2, u2, color, z1=7.45, z2=8.55):
    """A box on both sides of the axis, from l1 to l2 away from it."""
    both(8.0 - l2, u1, z1, 8.0 - l1, u2, z2, color)


def build_trident():
    # golden arrow tip with two barbs
    cube(7.45, 0.4, 7.45, 8.55, 1.5, 8.55, "GOLD_LIGHT")
    cube(7.15, 1.5, 7.3, 8.85, 2.7, 8.7, "GOLD")
    cube(6.6, 2.5, 7.3, 9.4, 3.3, 8.7, "ORANGE")
    side(1.3, 2.5, 2.1, 3.9, "GOLD_LIGHT")
    # lower crystal collar with small purple fins
    cube(6.9, 3.4, 6.9, 9.1, 4.8, 9.1, "CYAN")
    cube(7.4, 3.7, 9.1, 8.6, 4.5, 9.25, "CYAN_LIGHT")
    cube(7.4, 3.7, 6.75, 8.6, 4.5, 6.9, "CYAN_LIGHT")
    side(1.1, 3.5, 2.6, 4.7, "PURPLE")
    # slim segmented cream shaft with glowing purple bands
    for k in range(6):
        u0 = 4.8 + k * 1.3
        cube(7.4, u0, 7.4, 8.6, u0 + 1.3, 8.6, "CREAM" if k % 2 == 0 else "TAN")
    for ub in (5.9, 8.5, 11.1):
        cube(7.1, ub, 7.1, 8.9, ub + 0.35, 8.9, "PURPLE")
    # top collar: dark purple and a golden ring
    cube(7.0, 12.6, 7.0, 9.0, 13.2, 9.0, "PURPLE_DARK")
    cube(6.6, 13.2, 6.6, 9.4, 13.7, 9.4, "GOLD")
    # cyan crystal core with bright facets
    cube(6.7, 13.7, 6.7, 9.3, 16.3, 9.3, "CYAN")
    cube(7.35, 14.3, 9.3, 8.65, 15.7, 9.45, "CYAN_LIGHT")
    cube(7.35, 14.3, 6.55, 8.65, 15.7, 6.7, "CYAN_LIGHT")
    cube(6.55, 14.3, 7.35, 6.7, 15.7, 8.65, "CYAN_LIGHT")
    cube(9.3, 14.3, 7.35, 9.45, 15.7, 8.65, "CYAN_LIGHT")
    cube(7.6, 14.7, 9.45, 8.4, 15.4, 9.55, "WHITE")
    # crown: crescent wings that sweep out and up, ending in gold tips
    side(1.3, 13.3, 3.2, 14.5, "PURPLE")
    side(2.9, 14.1, 4.4, 15.5, "PURPLE")
    side(4.0, 15.0, 5.0, 16.9, "PURPLE_DARK")
    side(4.1, 16.9, 5.0, 17.5, "GOLD")
    # small cyan drops that hang under the wings
    side(3.0, 12.7, 3.7, 13.7, "CYAN_LIGHT", 7.65, 8.35)
    side(4.1, 13.5, 4.7, 14.4, "CYAN_LIGHT", 7.65, 8.35)
    # side prongs: lean inwards while they rise, orange to gold
    side(3.9, 16.4, 5.0, 17.9, "ORANGE_DEEP")
    side(3.6, 17.9, 4.7, 19.3, "ORANGE")
    side(3.2, 19.3, 4.3, 20.5, "GOLD")
    side(2.9, 20.5, 3.8, 21.3, "GOLD_LIGHT")
    # centre blade: the longest part, a leaf that is widest in the lower third and ends in a white point
    cube(7.3, 16.3, 7.4, 8.7, 17.0, 8.6, "GOLD")
    cube(6.8, 17.0, 7.35, 9.2, 18.4, 8.65, "ORANGE_DEEP")
    cube(6.6, 18.4, 7.35, 9.4, 19.6, 8.65, "ORANGE")
    cube(7.0, 19.6, 7.4, 9.0, 20.9, 8.6, "GOLD")
    cube(7.4, 20.9, 7.5, 8.6, 22.0, 8.5, "GOLD_LIGHT")
    cube(7.7, 22.0, 7.7, 8.3, 22.9, 8.3, "WHITE")
    # a cyan gem in the middle of the blade, a thin purple spine at its foot
    cube(7.7, 18.6, 8.65, 8.3, 19.5, 8.75, "CYAN_LIGHT")
    cube(7.7, 18.6, 7.25, 8.3, 19.5, 7.35, "CYAN_LIGHT")
    cube(7.55, 16.4, 8.6, 8.45, 17.1, 8.7, "PURPLE")
    cube(7.55, 16.4, 7.3, 8.45, 17.1, 7.4, "PURPLE")


def rot_xyz(rx, ry, rz):
    """Matrix of JOML rotationXYZ (degrees): rotate about z first, then y, then x."""
    import math
    cx, sx = math.cos(math.radians(rx)), math.sin(math.radians(rx))
    cy, sy = math.cos(math.radians(ry)), math.sin(math.radians(ry))
    cz, sz = math.cos(math.radians(rz)), math.sin(math.radians(rz))
    mx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    my = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    mz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]

    def mul(a, b):
        return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]

    return mul(mx, mul(my, mz))


def hand(rotation, translation, scale):
    """The vanilla handheld transform holds a sprite at its lower left (the handle, about 4.5 units from the middle on
    both axes). This trident is gripped on the shaft, so the item is moved along the weapon until the grip sits where
    a vanilla handle would be."""
    grip_d = GRIP_U - 11.65  # distance of the grip from the model middle along the weapon, in units
    k = 0.70710678
    grip = (grip_d * k, grip_d * k, 0.0)
    handle = (-4.5, -4.5, 0.0)
    diff = [handle[i] - grip[i] for i in range(3)]
    m = rot_xyz(*rotation)
    moved = [sum(m[r][c] * diff[c] for c in range(3)) * scale for r in range(3)]
    return [round(translation[0], 2), round(translation[1] + moved[1], 2), round(translation[2] + moved[2], 2)]


GRIP_U = 8.7


def bounds():
    """Bounding box of the model in the picture plane (after the 45 degree turn), in model units."""
    import math
    xs, ys = [], []
    c, s = math.cos(math.radians(-45)), math.sin(math.radians(-45))
    for e in ELEMENTS:
        for x in (e["from"][0], e["to"][0]):
            for y in (e["from"][1], e["to"][1]):
                dx, dy = x - 8.0, y - 8.0
                xs.append(8.0 + dx * c - dy * s)
                ys.append(8.0 + dx * s + dy * c)
    return min(xs), max(xs), min(ys), max(ys)


def display():
    x0, x1, y0, y1 = bounds()
    cx, cy = (x0 + x1) / 2.0, (y0 + y1) / 2.0
    size = max(x1 - x0, y1 - y0)
    gui_scale = round(min(1.0, 15.0 / size), 3)
    gui_t = [round((8.0 - cx) * gui_scale, 2), round((8.0 - cy) * gui_scale, 2), 0]
    return {
        "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": hand([0, -90, 55], [0, 4.0, 0.5], 0.85), "scale": [0.85, 0.85, 0.85]},
        "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": hand([0, -90, 55], [0, 4.0, 0.5], 0.85), "scale": [0.85, 0.85, 0.85]},
        "firstperson_righthand": {"rotation": [0, -90, 25], "translation": hand([0, -90, 25], [1.13, 3.2, 1.13], 0.68), "scale": [0.68, 0.68, 0.68]},
        "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": hand([0, -90, 25], [1.13, 3.2, 1.13], 0.68), "scale": [0.68, 0.68, 0.68]},
        "gui": {"rotation": [0, 0, 0], "translation": gui_t, "scale": [gui_scale, gui_scale, gui_scale]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [gui_scale, gui_scale, gui_scale]},
    }


def write_model():
    build_trident()
    model = {
        "textures": {"0": NS + ":item/void_trident", "particle": NS + ":item/void_trident"},
        "gui_light": "front",
        "elements": ELEMENTS,
        "display": display(),
    }
    path = os.path.join(A, "models", "item", "void_trident.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(model, f, separators=(",", ":"))
        f.write("\n")
    return model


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
