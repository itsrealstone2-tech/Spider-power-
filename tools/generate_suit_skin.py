#!/usr/bin/env python3
"""Spider Ultimate - full-body suit SKINS (64x64), one per suit and arm type.

The mod swaps the wearer's skin for one of these textures while the whole suit is worn, so the suit is
painted on the body like a normal player skin (head, torso, arms, legs, gloves, boots) instead of being
drawn as bulky armour pieces.

Every texel is painted from its 3D position on the player model, so web threads, colour panels and
outlines continue across the edges between faces (front -> side -> back) instead of restarting.

Usage: python tools/generate_suit_skin.py [output_dir]
Needs only Pillow. Writes classic.png, classic_slim.png, stealth.png, stealth_slim.png.
"""
import math
import os
import sys

from PIL import Image

# ---------------------------------------------------------------------------------------------------------
# palette
# ---------------------------------------------------------------------------------------------------------
RED = (206, 26, 38, 255)
RED_LIGHT = (232, 58, 62, 255)
RED_SHADE = (156, 16, 30, 255)
BLUE = (34, 62, 164, 255)
BLUE_LIGHT = (54, 92, 200, 255)
BLUE_SHADE = (22, 40, 114, 255)
INK_RED = (62, 6, 18, 255)       # web threads / outlines on red
INK_BLUE = (8, 14, 52, 255)      # web threads / outlines on blue
BLACK = (22, 20, 26, 255)
BLACK_LIGHT = (40, 38, 48, 255)
BLACK_SHADE = (12, 11, 15, 255)
INK_BLACK = (60, 10, 16, 255)    # web threads on the black stealth suit (dark red)
EMBLEM_BLACK = (14, 10, 14, 255)
WHITE = (246, 248, 252, 255)
LENS_SHADE = (196, 210, 232, 255)
STEEL = (92, 100, 116, 255)
STEEL_LIGHT = (160, 170, 188, 255)
STEEL_DARK = (54, 60, 74, 255)
LED = (96, 224, 255, 255)
CLEAR = (0, 0, 0, 0)

SUITS = {
    "classic": dict(
        head=RED, head_light=RED_LIGHT, head_ink=INK_RED,
        torso=RED, torso_light=RED_LIGHT, torso_ink=INK_RED,
        panel=BLUE, panel_light=BLUE_LIGHT, panel_ink=INK_BLUE,
        arm=RED, arm_light=RED_LIGHT, arm_ink=INK_RED,
        inner=BLUE, inner_ink=INK_BLUE,
        leg=BLUE, leg_light=BLUE_LIGHT, leg_ink=INK_BLUE,
        boot=RED, boot_light=RED_LIGHT, boot_ink=INK_RED, cuff=INK_RED, sole=RED_SHADE,
        emblem=EMBLEM_BLACK, back_emblem=EMBLEM_BLACK,
        lens=WHITE, lens_rim=EMBLEM_BLACK, stripe=None,
    ),
    "stealth": dict(
        head=BLACK, head_light=BLACK_LIGHT, head_ink=INK_BLACK,
        torso=BLACK, torso_light=BLACK_LIGHT, torso_ink=INK_BLACK,
        panel=RED_SHADE, panel_light=RED, panel_ink=INK_RED,
        arm=BLACK, arm_light=BLACK_LIGHT, arm_ink=INK_BLACK,
        inner=RED_SHADE, inner_ink=INK_RED,
        leg=BLACK, leg_light=BLACK_LIGHT, leg_ink=INK_BLACK,
        boot=BLACK, boot_light=BLACK_LIGHT, boot_ink=INK_BLACK, cuff=RED, sole=BLACK_SHADE,
        emblem=RED, back_emblem=RED,
        lens=WHITE, lens_rim=RED_SHADE, stripe=RED_SHADE,
    ),
}

# ---------------------------------------------------------------------------------------------------------
# model layout (units = skin pixels, feet at y = 0, +x = the player's LEFT, +z = the front of the player)
# ---------------------------------------------------------------------------------------------------------
def parts(arm_w):
    return {
        # name: (texture origin, overlay origin, size (w, h, d), min corner (x, y, z))
        "head": ((0, 0), (32, 0), (8, 8, 8), (-4, 24, -4)),
        "body": ((16, 16), (16, 32), (8, 12, 4), (-4, 12, -2)),
        "rarm": ((40, 16), (40, 32), (arm_w, 12, 4), (-4 - arm_w, 12, -2)),
        "larm": ((32, 48), (48, 48), (arm_w, 12, 4), (4, 12, -2)),
        "rleg": ((0, 16), (0, 32), (4, 12, 4), (-4, 0, -2)),
        "lleg": ((16, 48), (0, 48), (4, 12, 4), (0, 0, -2)),
    }


def face_rects(w, h, d):
    """face -> (u offset, v offset, width, height) inside the box's texture area."""
    return {
        "top": (d, 0, w, d),
        "bottom": (d + w, 0, w, d),
        "right": (0, d, d, h),        # the player's right side (-x)
        "front": (d, d, w, h),
        "left": (d + w, d, d, h),     # the player's left side (+x)
        "back": (d + w + d, d, w, h),
    }


def face_point(face, c, r, mn, size):
    """3D centre of texel (c, r) (already +0.5) on a face, plus the outward normal."""
    w, h, d = size
    x0, y0, z0 = mn
    x1, y1, z1 = x0 + w, y0 + h, z0 + d
    if face == "front":
        return (x0 + c, y1 - r, z1), (0, 0, 1)
    if face == "back":
        return (x1 - c, y1 - r, z0), (0, 0, -1)
    if face == "right":
        return (x0, y1 - r, z0 + c), (-1, 0, 0)
    if face == "left":
        return (x1, y1 - r, z1 - c), (1, 0, 0)
    if face == "top":
        return (x0 + c, y1, z0 + r), (0, 1, 0)
    return (x0 + c, y0, z1 - r), (0, -1, 0)   # bottom


def texels(name, arm_w, overlay=False):
    base, over, size, mn = parts(arm_w)[name]
    u0, v0 = over if overlay else base
    w, h, d = size
    for face, (du, dv, rw, rh) in face_rects(w, h, d).items():
        for row in range(rh):
            for col in range(rw):
                p, n = face_point(face, col + 0.5, row + 0.5, mn, size)
                yield u0 + du + col, v0 + dv + row, face, p, n, col, row, rw, rh


# ---------------------------------------------------------------------------------------------------------
# web pattern: radial threads + scalloped rings
# ---------------------------------------------------------------------------------------------------------
def web_line(phi, radius, along, spokes, ring_step, sag, spoke_w=0.5, ring_w=0.5, min_radius=2.2):
    """True when the point lies on a web thread.

    phi    angle around the hub (radians)
    radius distance from the hub axis (arc length of a spoke = angle * radius)
    along  ring coordinate (distance from the hub the rings are measured in)
    """
    step = 2.0 * math.pi / spokes
    idx = phi / step - 0.5
    t = idx - math.floor(idx)
    ang = min(t, 1.0 - t) * step
    if radius >= min_radius and ang * radius < spoke_w:
        return True
    scallop = sag * 4.0 * t * (1.0 - t)
    m = round((along + scallop) / ring_step)
    return m >= 1 and abs(along + scallop - m * ring_step) < ring_w


def web_vertical(p, hub, spokes, ring_step, sag, **kw):
    """Limbs and head: spokes run down from the hub, rings wrap around."""
    dx, dy, dz = p[0] - hub[0], hub[1] - p[1], p[2] - hub[2]
    return web_line(math.atan2(dx, dz), math.hypot(dx, dz), dy, spokes, ring_step, sag, **kw)


def web_dome(p, hub, spokes, ring_step, sag, **kw):
    """Head: rings are concentric around the crown (distance from the hub)."""
    dx, dy, dz = p[0] - hub[0], hub[1] - p[1], p[2] - hub[2]
    rho = math.sqrt(dx * dx + dy * dy + dz * dz)
    return web_line(math.atan2(dx, dz), math.hypot(dx, dz), rho, spokes, ring_step, sag, **kw)


def web_plane(p, hub, front, spokes, ring_step, sag, **kw):
    """Torso: threads radiate in the plane of the chest or back, around the emblem."""
    dx = p[0] - hub[0]
    dy = p[1] - hub[1]
    rho = math.hypot(dx, dy)
    # angle measured from straight down, mirrored for the back so left/right match
    phi = math.atan2(dx if front else -dx, -dy)
    return web_line(phi, rho, rho, spokes, ring_step, sag, **kw)


# ---------------------------------------------------------------------------------------------------------
# emblem and mask art (hand drawn on the face grids)
# ---------------------------------------------------------------------------------------------------------
def ascii_pixels(rows):
    """{(col, row)} for every 'K' in a list of strings."""
    return {(c, r) for r, line in enumerate(rows) for c, ch in enumerate(line) if ch == "K"}


# black spider on the chest (8 x 7) and a bigger one on the back (8 x 9)
CHEST_EMBLEM = ascii_pixels([
    "K..KK..K",
    ".K.KK.K.",
    "..KKKK..",
    "KK.KK.KK",
    "..KKKK..",
    ".K.KK.K.",
    "K..KK..K",
])
BACK_EMBLEM = ascii_pixels([
    "K..KK..K",
    "KK.KK.KK",
    ".KKKKKK.",
    "..KKKK..",
    "KKKKKKKK",
    "..KKKK..",
    ".KKKKKK.",
    "KK.KK.KK",
    "K..KK..K",
])

# mask eyes on the 8 x 8 front face of the head: W = white lens, K = dark rim. The lenses are slanted,
# the inner corners are lower (the classic angry look).
MASK_EYES = [
    "........",
    "........",
    ".KK..KK.",
    "KWWKKWWK",
    ".KWKKWK.",
    "..K..K..",
    "........",
    "........",
]


# ---------------------------------------------------------------------------------------------------------
# painting
# ---------------------------------------------------------------------------------------------------------
def region_torso(p, su):
    """'T' main colour, 'P' side panel colour."""
    ly = p[1] - 12.0
    ax = abs(p[0])
    if ax > 2.9 and ly < 8.0:
        return "P"
    if ly < 2.6 + 0.9 * ax:
        return "P"
    return "T"


def paint(name, arm_w, su, img):
    """Base colours, web threads, panel outlines, cuffs and soles for one body part."""
    grid = {}
    for u, v, face, p, n, col, row, rw, rh in texels(name, arm_w):
        region = "T"
        if name == "head":
            color, ink = su["head"], su["head_ink"]
            on_web = web_dome(p, (0.0, 32.0, 0.0), 8, 3.4, 1.0)
        elif name == "body":
            region = region_torso(p, su)
            if region == "P":
                color, ink = su["panel"], su["panel_ink"]
            else:
                color, ink = su["torso"], su["torso_ink"]
            front = p[2] >= 0
            on_web = web_plane(p, (0.0, 25.5, 0.0), front, 12, 3.4, 1.0, min_radius=4.0)
            if (face == "front" and 1 <= row <= 7) or (face == "back" and 1 <= row <= 9):
                on_web = False                      # the emblem owns this area
        elif name in ("rarm", "larm"):
            hub = ((-4 - arm_w / 2.0) if name == "rarm" else (4 + arm_w / 2.0), 24.0, 0.0)
            inner_face = (name == "rarm" and face == "left") or (name == "larm" and face == "right")
            ly = p[1] - 12.0
            if inner_face and ly > 5.0:
                color, ink = su["inner"], su["inner_ink"]
                region = "P"
            else:
                color, ink = su["arm"], su["arm_ink"]
            on_web = web_vertical(p, hub, 5, 4.0, 1.0)
            if face in ("top", "bottom"):
                on_web = False
            if row_from_bottom(face, row, rh) == 9 and face not in ("top", "bottom"):
                color = ink                          # glove cuff line
        else:
            hub = (-2.0 if name == "rleg" else 2.0, 12.0, 0.0)
            ly = p[1]
            if ly < 4.0:
                color, ink = su["boot"], su["boot_ink"]
                region = "B"
            else:
                color, ink = su["leg"], su["leg_ink"]
            on_web = web_vertical(p, hub, 5, 4.0, 1.0)
            if face in ("top", "bottom"):
                on_web = False
        grid[(face, col, row)] = (u, v, region, color, ink, on_web, p)

    for (face, col, row), (u, v, region, color, ink, on_web, p) in grid.items():
        c = ink if on_web else color
        # region outlines: the lower-priority region draws a 1 px dark line where two colour regions meet
        if not on_web and region != "B":
            for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nb = grid.get((face, col + dc, row + dr))
                if nb is not None and nb[2] != region and REGION_RANK[region] < REGION_RANK[nb[2]]:
                    c = ink
                    break
        if name in ("rleg", "lleg"):
            if region == "B" and p[1] < 0.5:
                c = su["sole"]                       # sole
            if region == "B" and 3.5 <= p[1] < 4.5 and face not in ("top", "bottom"):
                c = su["cuff"]                       # boot cuff line
        if name in ("rleg", "lleg") and su["stripe"] is not None and region != "B" and face in ("left", "right"):
            if abs(abs(p[0]) - 4.0) < 0.1:
                c = su["stripe"]                     # stealth racing stripe on the outer thigh
        img.putpixel((u, v), c)


REGION_RANK = {"T": 0, "P": 1, "B": 2}


def row_from_bottom(face, row, rh):
    """Rows counted from the bottom edge of a side face (0 = lowest row)."""
    return rh - 1 - row


def finish_details(arm_w, su, img):
    # mask eyes (front face of the head)
    (hu, hv), _, _, _ = parts(arm_w)["head"]
    for r, line in enumerate(MASK_EYES):
        for c, ch in enumerate(line):
            if ch == "W":
                img.putpixel((hu + 8 + c, hv + 8 + r), su["lens"])
            elif ch == "K":
                img.putpixel((hu + 8 + c, hv + 8 + r), su["lens_rim"])
    # emblems: chest = front face, back = back face of the torso (face areas start at u+4 and u+4+8+4)
    (bu, bv), _, _, _ = parts(arm_w)["body"]
    for (c, r) in CHEST_EMBLEM:
        img.putpixel((bu + 4 + c, bv + 4 + 1 + r), su["emblem"])
    for (c, r) in BACK_EMBLEM:
        img.putpixel((bu + 4 + 8 + 4 + c, bv + 4 + 1 + r), su["back_emblem"])


def paint_overlay(arm_w, su, img):
    """Raised wrist shooter bands on the sleeve layer (the base layer stays plain if sleeves are hidden)."""
    for name in ("rarm", "larm"):
        for u, v, face, p, n, col, row, rw, rh in texels(name, arm_w, overlay=True):
            ly = p[1] - 12.0
            if 3.0 <= ly < 5.0:
                colr = STEEL
                if face in ("top", "bottom"):
                    continue
                if abs(ly - 4.0) > 0.9:
                    colr = STEEL_DARK
                img.putpixel((u, v), colr)
        # forearm plate on the front face (back of the wrist when the arm points forward) + LED
        (bu, bv), (ou, ov), (w, h, d), mn = parts(arm_w)[name]
        fu, fv = ou + d, ov + d
        mid = w // 2
        for dx in range(max(0, mid - 1), min(w, mid + 1)):
            for dy in range(5, 10):
                img.putpixel((fu + dx, fv + dy), STEEL_LIGHT if dy in (5, 9) else STEEL)
        img.putpixel((fu + mid - (1 if w == 4 else 0), fv + 7), LED)


def build(suit, arm_w):
    su = SUITS[suit]
    img = Image.new("RGBA", (64, 64), CLEAR)
    for name in ("head", "body", "rarm", "larm", "rleg", "lleg"):
        paint(name, arm_w, su, img)
    finish_details(arm_w, su, img)
    paint_overlay(arm_w, su, img)
    return img


HIDDEN_ARMOUR_IDS = ("spider_suit", "spider_suit_stealth")


def write_all(root):
    """Writes the suit skins and blanks the old armour layers. root = .../assets/spiderultimate"""
    out = os.path.join(root, "textures", "entity", "suit")
    os.makedirs(out, exist_ok=True)
    for suit in SUITS:
        for slim in (False, True):
            img = build(suit, 3 if slim else 4)
            path = os.path.join(out, "%s%s.png" % (suit, "_slim" if slim else ""))
            img.save(path)
            print("wrote", path)
    # The suit is part of the player's skin now, so the armour layers of the suit items are made fully
    # transparent: nothing bulky is drawn on top of the skin. (Item icons are unchanged.)
    blank = Image.new("RGBA", (64, 32), CLEAR)
    for sid in HIDDEN_ARMOUR_IDS:
        for layer in ("humanoid", "humanoid_leggings"):
            d = os.path.join(root, "textures", "entity", "equipment", layer)
            os.makedirs(d, exist_ok=True)
            blank.save(os.path.join(d, sid + ".png"))
            print("blanked", os.path.join(d, sid + ".png"))


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    res = os.path.join(root, "src", "main", "resources", "assets", "spiderultimate")
    if len(sys.argv) > 1:
        # preview mode: only the skins, into the given folder
        os.makedirs(sys.argv[1], exist_ok=True)
        for suit in SUITS:
            for slim in (False, True):
                build(suit, 3 if slim else 4).save(os.path.join(sys.argv[1], "%s%s.png" % (suit, "_slim" if slim else "")))
        return
    write_all(res)


if __name__ == "__main__":
    main()
