#!/usr/bin/env python3
"""Textures and language entries of the extra powers (Block Carry, Void Trident, Glitch Teleport).

Standard library only. Run after tools/generate_assets.py: the language entries are merged into the file that it wrote.
"""
import json
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
NS = "spiderultimate"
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
OUTLINE = (58, 18, 0, 255)
DARK = (176, 64, 0, 255)
MID = (255, 122, 16, 255)
LIGHT = (255, 176, 56, 255)
HOT = (255, 226, 140, 255)
SHAFT = (150, 56, 0, 255)
SHAFT_LIGHT = (214, 96, 8, 255)


def void_trident():
    """A trident in the classic diagonal item pose: handle bottom left, three prongs top right. Orange."""
    px = [[CLEAR for _ in range(16)] for _ in range(16)]

    def put(x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            px[y][x] = c

    for i in range(0, 10):
        put(2 + i, 13 - i, SHAFT_LIGHT if i % 2 == 0 else SHAFT)
    put(1, 14, DARK)
    for k in range(-3, 4):
        put(11 + k, 4 + k, DARK if abs(k) == 3 else MID)
    for j in range(1, 5):
        put(11 + j, 4 - j, LIGHT)
    put(15, 0, HOT)
    put(9, 0, HOT)
    put(15, 6, HOT)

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
    "item.spiderultimate.void_trident": "Void Trident",
    "key.category.spiderultimate.powers": "Spider Ultimate - Powers",
    "key.spiderultimate.glitch_teleport": "Glitch Teleport",
    "key.spiderultimate.block_grab": "Block Carry: Grab Block",
    "key.spiderultimate.block_throw": "Block Carry: Throw Block",
    "key.spiderultimate.block_drop": "Block Carry: Drop Blocks",
    "spiderultimate.powers.no_server": "The server does not have this mod",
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


def merge_lang():
    path = os.path.join(A, "lang", "en_us.json")
    data = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    data.update(LANG)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def main():
    write_png(os.path.join(A, "textures", "item", "void_trident.png"), 16, 16, void_trident())
    merge_lang()
    print("power assets written")


if __name__ == "__main__":
    main()
