#!/usr/bin/env python3
"""Texture, 3D item model and language file of the Hero Powers mod (assets/heropowers).

Standard library only. It writes its own files and does not touch the Spider Ultimate assets.

The Void Trident is a real 3D model built pixel by pixel from the reference painting of the teal trident: the painting
was cut out, mirrored to make it symmetric and turned into a grid of 28 x 72 small cells (VOX_* below, one letter per
cell = one palette colour, one digit per cell = how thick that cell is). Neighbouring cells of the same colour and
thickness are merged into boxes. So the long centre blade, the two curved side horns, the scroll crown with its
hanging drops, the wrapped shaft and the pommel all come from the picture itself, in its own teal colours.
The model is authored upright and then turned 45 degrees in the picture plane (element rotation), so that it sits like
the diagonal sprite of a handheld tool: handle bottom left, blade top right. The inventory transform is computed from
the real size of the model so that it fills the slot exactly, and the hand transforms are the vanilla handheld ones,
moved along the weapon until the grip (the shaft) sits where a vanilla handle sits.
The texture is only a colour palette (16 x 16, one pixel per colour): every box face points at one pixel of it.
Bright colours are given light_emission, so the weapon glows a little in the dark.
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


# ---- the trident, cut out of the reference painting (generated offline; do not edit by hand) ----
VOX_ROWS = 72
VOX_COLS = 28
VOX_PALETTE = [
    (10, 111, 113), (50, 100, 106), (9, 134, 138), (35, 128, 131), (70, 130, 124), (76, 148, 152),
    (90, 145, 137), (56, 164, 167), (76, 163, 163), (118, 148, 135), (86, 178, 179), (53, 190, 210),
    (104, 174, 162), (125, 168, 165), (146, 160, 152), (116, 191, 184), (140, 187, 175), (47, 224, 238),
    (83, 210, 217), (104, 203, 198), (168, 200, 181), (115, 220, 227), (141, 214, 207), (151, 232, 227),
    (205, 223, 200), (187, 250, 236),
]
VOX_COLOR = [
    "............................",
    ".............HH.............",
    ".............BB.............",
    ".............AA.............",
    ".............88.............",
    ".............88.............",
    "............A88A............",
    "............A8AA............",
    "............7887............",
    "...........A7557A...........",
    "...........C7557C...........",
    ".......H...A8888A...H.......",
    "......H....A8888A....H......",
    "......L....7BAAB7....L......",
    ".....LN.....JNNJ.....NL.....",
    ".....MN....JJPPJJ....NM.....",
    ".....LMN...CMNNMA...NMJ.....",
    "......INL..66NNC6..LNI......",
    "......LLI..6CPPC6..ILL......",
    ".....NNJB...MPPM...BJNN.....",
    "....MMJBB..FPPPPF..BBJMM....",
    ".....MJIB..DPPPPG..BIJM.....",
    "....ANFL..5MPPPPM5..LFMA....",
    "....AFFM.4CJMPPNLC4.MFFA....",
    "..88FFFD.445MPPM844..FFF888.",
    ".788FJ....44NNNN44....JF887.",
    "..35CJ.KPN.INNNNI.NPK.JF53..",
    "..355JFKAMNNOOOONNMAKFJ553..",
    "..044CFGGGMNKOOKNMGGGFC440..",
    "..02468CCFIIMOOMIIFCC86420..",
    "...23446CCAIJKKJIACC64432...",
    ".....3446AFCCKKCCFA64432....",
    ".........AA86EE68AA.........",
    "..........7A6EE6A7..........",
    ".......65FFD9DD9DFF56.......",
    "......66AFF99EE99FFA56......",
    ".......AAJC96GG69CJAA.......",
    ".........D966KK669D.........",
    "............9ED9............",
    "............6EE6............",
    "............6EE9............",
    "............EKKE............",
    "............9EE9............",
    "............4994............",
    "............0220............",
    ".............22.............",
    ".............DD.............",
    ".............DD6............",
    "............4DD4............",
    "............4GG4............",
    ".............EE.............",
    ".............EE.............",
    ".............99.............",
    ".............DD.............",
    ".............CC.............",
    ".............CC.............",
    ".............DD.............",
    ".............GG.............",
    ".............GG.............",
    "............5DD5............",
    "............5CC5............",
    "...........045540...........",
    "...........344443...........",
    "...........334433...........",
    "...........339933...........",
    "............3443............",
    "............00100...........",
    "...........000000...........",
    "............0110............",
    ".............11.............",
    ".............11.............",
    ".............11.............",
]
VOX_DEPTH = [
    "............................",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    "............0110............",
    "............0220............",
    "............0220............",
    "...........012210...........",
    "...........023320...........",
    ".......0...023320...0.......",
    "......0....023320....0......",
    "......0....012210....0......",
    ".....00.....0220.....00.....",
    ".....00....012210....00.....",
    ".....010...023320...010.....",
    "......010..023320..010......",
    "......020..012210..020......",
    ".....0120...0220...0210.....",
    "....01220..012210..02210....",
    ".....0210..023320..0120.....",
    "....0120..01233210..0210....",
    "....0220.0123333210.0120....",
    "..001100.0123333210..011000.",
    ".01220....01233210....02210.",
    "..0220.000.023320.000.0220..",
    "..022101210123321012101220..",
    "..023222322233332223222320..",
    "..012233333333333333333210..",
    "...0012222333333332222210...",
    ".....0000123333332100000....",
    ".........0123333210.........",
    "..........02333320..........",
    ".......00012333321000.......",
    "......0122233333322210......",
    ".......00122233222100.......",
    ".........0001221000.........",
    "............0220............",
    "............0220............",
    "............0220............",
    "............0220............",
    "............0220............",
    "............0220............",
    "............0110............",
    ".............00.............",
    ".............00.............",
    ".............010............",
    "............0120............",
    "............0110............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
    "............0110............",
    "............0220............",
    "...........012210...........",
    "...........023320...........",
    "...........023320...........",
    "...........012210...........",
    "............0220............",
    "............02210...........",
    "...........012210...........",
    "............0110............",
    ".............00.............",
    ".............00.............",
    ".............00.............",
]

ALPH = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz+/"
CELL = 0.32            # size of one cell in model units (1/16 block); 72 rows make the weapon 22.4 units long
DEPTHS = [0.8, 1.2, 1.6, 2.0]  # thickness (z) of a cell by depth class
FIRST_ROW = 1          # first row that holds cells
LAST_ROW = 70          # last row that holds cells
U_TOP = 22.8           # u (along the weapon, from the bottom tip) of the top of the first row
Y_OFF = 3.6            # the weapon spans u = 0.4 .. 22.8, its middle (11.6) sits on the rotation origin (y = 8)
GRIP_U = 6.64          # u of the grip on the shaft (row 51)

ELEMENTS = []


def lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def emission(i):
    y = lum(VOX_PALETTE[i])
    if y > 150:
        return 12
    if y > 105:
        return 7
    return 0


def palette_texture():
    px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    for i, (r, g, b) in enumerate(VOX_PALETTE):
        px[i // 16][i % 16] = (r, g, b, 255)
    return px


def _add(x1, u1, z1, x2, u2, z2, color, faces):
    face = {"uv": [color % 16, color // 16, color % 16 + 1, color // 16 + 1], "texture": "#0"}
    element = {
        "from": [round(x1, 3), round(u1 - Y_OFF, 3), round(z1, 3)],
        "to": [round(x2, 3), round(u2 - Y_OFF, 3), round(z2, 3)],
        "rotation": {"angle": -45, "axis": "z", "origin": [8, 8, 8]},
    }
    em = emission(color)
    if em:
        element["light_emission"] = em
    element["faces"] = {n: dict(face) for n in faces}
    ELEMENTS.append(element)


def build_trident():
    rows, cols = VOX_ROWS, VOX_COLS
    ci = [[ALPH.index(ch) if ch != "." else -1 for ch in row] for row in VOX_COLOR]
    dc = [[int(ch) if ch != "." else -1 for ch in row] for row in VOX_DEPTH]
    used = [[False] * cols for _ in range(rows)]

    def filled(r, c):
        return 0 <= r < rows and 0 <= c < cols and ci[r][c] >= 0

    for r in range(rows):
        for c in range(cols):
            if ci[r][c] < 0 or used[r][c]:
                continue
            col, dep = ci[r][c], dc[r][c]
            # widen to the right while colour and thickness stay the same, then grow downwards as far as whole rows match
            c2 = c
            while c2 + 1 < cols and not used[r][c2 + 1] and ci[r][c2 + 1] == col and dc[r][c2 + 1] == dep:
                c2 += 1
            r2 = r
            while r2 + 1 < rows and all(
                    not used[r2 + 1][k] and ci[r2 + 1][k] == col and dc[r2 + 1][k] == dep for k in range(c, c2 + 1)):
                r2 += 1
            for rr in range(r, r2 + 1):
                for cc in range(c, c2 + 1):
                    used[rr][cc] = True
            # faces that are completely covered by an equally thick or thicker neighbour are left out
            faces = ["north", "south"]
            if not all(filled(rr, c2 + 1) and dc[rr][c2 + 1] >= dep for rr in range(r, r2 + 1)):
                faces.append("east")
            if not all(filled(rr, c - 1) and dc[rr][c - 1] >= dep for rr in range(r, r2 + 1)):
                faces.append("west")
            if not all(filled(r - 1, cc) and dc[r - 1][cc] >= dep for cc in range(c, c2 + 1)):
                faces.append("up")
            if not all(filled(r2 + 1, cc) and dc[r2 + 1][cc] >= dep for cc in range(c, c2 + 1)):
                faces.append("down")
            d = DEPTHS[dep]
            x1 = 8.0 + (c - cols / 2.0) * CELL
            x2 = 8.0 + (c2 + 1 - cols / 2.0) * CELL
            u2 = U_TOP - (r - FIRST_ROW) * CELL
            u1 = U_TOP - (r2 + 1 - FIRST_ROW) * CELL
            _add(x1, u1, 8.0 - d / 2.0, x2, u2, 8.0 + d / 2.0, col, faces)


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
    grip_d = GRIP_U - 11.6  # distance of the grip from the model middle along the weapon, in units
    k = 0.70710678
    grip = (grip_d * k, grip_d * k, 0.0)
    handle = (-4.5, -4.5, 0.0)
    diff = [handle[i] - grip[i] for i in range(3)]
    m = rot_xyz(*rotation)
    moved = [sum(m[r][c] * diff[c] for c in range(3)) * scale for r in range(3)]
    return [round(translation[0], 2), round(translation[1] + moved[1], 2), round(translation[2] + moved[2], 2)]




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
