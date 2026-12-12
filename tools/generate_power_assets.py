#!/usr/bin/env python3
"""Texture and language file of the Hero Powers mod (assets/heropowers).

Standard library only. It writes its own files and does not touch the Spider Ultimate assets.
Palette: deep electric blue, vibrant dimensional purple, bright cyan highlights, white accents.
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


CLEAR = (0, 0, 0, 0)
OUTLINE = (22, 10, 84, 255)
DEEP_BLUE = (30, 60, 205, 255)
BLUE = (52, 112, 255, 255)
PURPLE = (138, 66, 236, 255)
PURPLE_DARK = (92, 40, 180, 255)
CYAN = (96, 232, 255, 255)
WHITE = (240, 250, 255, 255)


def void_trident():
    """A trident in the classic diagonal item pose: handle bottom left, three prongs top right."""
    px = [[CLEAR for _ in range(16)] for _ in range(16)]

    def put(x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            px[y][x] = c

    # shaft: deep blue with cyan highlights
    for i in range(0, 10):
        c = DEEP_BLUE if i % 2 == 0 else BLUE
        if i in (3, 7):
            c = CYAN
        put(2 + i, 13 - i, c)
    put(1, 14, PURPLE_DARK)
    put(0, 15, PURPLE)
    # crossbar (purple, bright centre)
    for k in range(-3, 4):
        put(11 + k, 4 + k, PURPLE_DARK if abs(k) == 3 else PURPLE)
    put(11, 4, CYAN)
    put(10, 5, BLUE)
    put(12, 3, BLUE)
    # centre prong
    for j in range(1, 4):
        put(11 + j, 4 - j, BLUE if j % 2 else CYAN)
    put(15, 0, WHITE)
    # side prongs
    put(8, 1, BLUE)
    put(9, 0, WHITE)
    put(14, 7, BLUE)
    put(15, 6, WHITE)

    src = [row[:] for row in px]
    for y in range(16):
        for x in range(16):
            if src[y][x][3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and src[ny][nx][3] > 0:
                        px[y][x] = OUTLINE
                        break
    return px


LANG = {
    "item.heropowers.void_trident": "Void Trident",
    "itemGroup.heropowers": "Hero Powers",
    "key.category.spiderultimate.powers": "Hero Powers",
    "key.spiderultimate.glitch_teleport": "Glitch Teleport",
    "key.spiderultimate.block_grab": "Block Carry: Grab Block",
    "key.spiderultimate.block_throw": "Block Carry: Throw Block",
    "key.spiderultimate.block_drop": "Block Carry: Drop Blocks",
    "spiderultimate.powers.no_server": "The server does not have this mod",
    "spiderultimate.powers.need_trident": "Hold the Void Trident in your main hand",
    "spiderultimate.powers.glitch.cooldown": "Glitch is recharging",
    "spiderultimate.powers.glitch.no_target": "No safe spot in range",
    "spiderultimate.powers.carry.count": "Carrying %s / %s blocks",
    "spiderultimate.powers.carry.full": "Cannot carry more blocks",
    "spiderultimate.powers.carry.no_block": "No block you can grab",
    "spiderultimate.powers.carry.cooldown": "Not ready yet",
    "spiderultimate.powers.carry.empty": "You carry no blocks",
    "spiderultimate.powers.carry.dropped": "Blocks dropped",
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
    write_png(os.path.join(A, "textures", "item", "void_trident.png"), 16, 16, void_trident())
    write_lang()
    print("power assets written")


if __name__ == "__main__":
    main()
