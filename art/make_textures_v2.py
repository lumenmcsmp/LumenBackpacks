#!/usr/bin/env python3
"""Improved LumenBackpacks skin textures (entity 64x64 + item 16x16), same layout/names as the repo. Output: ./out/"""
import colorsys, os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out", "src/main/resources/assets/lumenbackpacks/textures")

# id: (base, accent). Same base/accent identity as the current skins; ramps are derived (hue-shifted shadows/lights).
SKINS = {
    "forest": ((62, 110, 60), (214, 178, 70)), "ocean": ((48, 98, 160), (235, 225, 190)),
    "ember": ((170, 60, 40), (240, 200, 90)), "sand": ((196, 168, 112), (110, 70, 40)),
    "violet": ((110, 70, 160), (240, 210, 120)), "slate": ((96, 102, 112), (220, 190, 90)),
    "rose": ((200, 100, 140), (250, 236, 200)), "midnight": ((30, 34, 56), (228, 190, 80)),
    "dragon": ((38, 30, 48), (208, 90, 236)), "enderman": ((24, 24, 28), (214, 100, 250)),
    "fox": ((222, 118, 36), (250, 244, 232)), "netherite": ((72, 66, 68), (150, 112, 96)),
    "creeper": ((82, 168, 70), (18, 28, 18)), "bee": ((238, 190, 52), (54, 36, 20)),
    "wolf": ((176, 172, 168), (186, 40, 40)), "warden": ((16, 54, 62), (80, 226, 220)),
    "bat": ((86, 66, 52), (232, 196, 120)),
}
ORDER = list(SKINS)
CREATURES = {"dragon", "enderman", "fox", "creeper", "bee", "wolf", "warden", "bat"}


def hs(c, target, amt):
    h, l, s = colorsys.rgb_to_hls(*[v / 255 for v in c])
    return h, l, s


def ramp(c):
    """5 tones: outline, dark, base, light, highlight. Shadows drift to blue/violet, lights to warm yellow."""
    h, l, s = colorsys.rgb_to_hls(*[v / 255 for v in c])
    def towards(h, t, a):
        d = ((t - h + 0.5) % 1.0) - 0.5
        return (h + d * a) % 1.0
    def mk(hh, ll, ss):
        return tuple(int(round(max(0, min(1, v)) * 255)) for v in colorsys.hls_to_rgb(hh, max(0, min(1, ll)), max(0, min(1, ss))))
    lift = max(0.15 if l < 0.25 else 0.08, (1 - l) * 0.22)
    return {
        "o": mk(towards(h, 0.72, 0.14), l * 0.40, s * 0.85),
        "d": mk(towards(h, 0.72, 0.09), l * 0.58, s * 0.95),
        "b": c,
        "l": mk(towards(h, 0.12, 0.07), l + lift, s * 0.95),
        "h": mk(towards(h, 0.14, 0.12), l + lift * 2.1, s * 0.8),
    }


def fixed(letters):
    return {"k": (14, 11, 14), "w": (248, 246, 240), "p": (226, 132, 142), "r": (196, 40, 44), **letters}


def palette(name):
    base, acc = SKINS[name]
    r, a = ramp(base), ramp(acc)
    col = {"o": r["o"], "d": r["d"], "b": r["b"], "l": r["l"], "h": r["h"],
           "a": acc, "A": a["h"] if sum(acc) < 600 else a["l"], "s": a["d"] if sum(acc) > 120 else a["l"]}
    return fixed(col), r, a


# ---------- decor: flap 8x3, pocket 6x4 (shared by the item icon and the entity back faces) ----------
# a accent, A accent light, s accent dark, d dark, l light, h highlight, k black, w white, p pink, r red, . keep
DECOR = {
    "forest":   (["...aa...", "..aAAa..", "...as..."], ["......", "......", "..aa..", "..ss.."]),
    "ocean":    (["........", "aA.aA.aA", ".aA.aA.."], ["......", "......", "..aa..", "..ss.."]),
    "ember":    (["...a....", "..aAa.a.", ".aAAAaAa"], ["......", "......", "..aa..", "..ss.."]),
    "sand":     (["...aa...", "..aAAa..", "...aa..."], ["......", "......", "..aa..", "..ss.."]),
    "violet":   (["...A....", "..aAa...", "...A..a."], ["......", "......", "..aa..", "..ss.."]),
    "slate":    (["a......a", "........", "a......a"], ["......", "......", "..aa..", "..ss.."]),
    "rose":     ([".aa..aa.", "..aaaa..", "...aa..."], ["......", "......", "..aa..", "..ss.."]),
    "midnight": (["...aa...", "..a.....", "...aa..A"], ["......", "......", "..aa..", "..ss.."]),
    "dragon":    (["........", ".aa..aa.", "l..aa..l"], ["d....d", "......", ".l..l.", "wdwdwd"]),
    "enderman":  (["........", "aaa..aaa", ".A....A."], ["......", "..kk..", ".kkkk.", "......"]),
    "fox":       (["........", ".kw..wk.", "...kk..."], ["wwwwww", "wwkkww", "wwwwww", ".wwww."]),
    "netherite": (["a......a", "..llll..", "a......a"], ["aaaaaa", "a.dd.a", "a.dd.a", "aaaaaa"]),
    "creeper":   (["........", ".kk..kk.", ".kk..kk."], ["..kk..", ".kkkk.", ".kkkk.", ".k..k."]),
    "bee":       (["aaaaaaaa", ".kw..wk.", "aaaaaaaa"], ["aaaaaa", "......", "aaaaaa", "......"]),
    "wolf":      (["d......d", ".kw..wk.", "aaaaaaaa"], ["wwwwww", "wwkkww", "wkwwkw", "wwwwww"]),
    "warden":    (["a......a", "aa....aa", ".a....a."], ["d.aa.d", ".aaaa.", "d.aa.d", "dddddd"]),
    "bat":       (["d......d", ".ak..ka.", "........"], ["......", "..pp..", ".w..w.", "......"]),
}

# Item-icon silhouette extras, LEFT HALF only (x 0..7), mirrored to the right. row -> 8 chars.
EXTRA = {
    "fox":   {0: "...oo...", 1: "...obo..", 2: "..obo..."},
    "wolf":  {0: "....o...", 1: "...obo..", 2: "..obbo.."},
    "bat":   {0: "...o....", 1: "..obo...", 2: "..obo..."},
    "dragon": {0: "..o.....", 1: "..ol.o.."},
    "bee":   {0: "...k....", 1: "....k...", 3: ".ww.....", 4: "ww......", 5: "ww......", 6: ".w......"},
    "warden": {4: ".oo.....", 5: "odd.....", 6: ".oo....."},
    "enderman": {1: ".A......", 5: "a......."},
    "ember": {1: "........", },
}


def new(w, h):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def put(img, x, y, c):
    if 0 <= x < img.width and 0 <= y < img.height and c is not None:
        img.putpixel((x, y), tuple(c) + (255,))


def rect(img, x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(img, x, y, c)


def stamp(img, x, y, pat, col):
    for j, row in enumerate(pat):
        for i, ch in enumerate(row):
            if ch != "." and ch in col:
                put(img, x + i, y + j, col[ch])


# ---------------- item icon ----------------
def icon(name):
    col, r, a = palette(name)
    img = new(16, 16)
    o, d, b, l, h = r["o"], r["d"], r["b"], r["l"], r["h"]
    fl = tuple(min(255, int(v * 1.06) + 6) for v in b)           # flap a touch brighter than the body
    # side pockets (behind the bag)
    for x0, mirror in ((0, False), (13, True)):
        rect(img, x0, 8, x0 + 2, 13, o)
        rect(img, x0 + 1, 9, x0 + 2, 12, d)
        put(img, x0 + (2 if mirror else 1), 9, b)
        put(img, x0 + (2 if mirror else 1), 10, b)
        put(img, x0 + (0 if mirror else 2), 13, None)  # keep outline pixel
    for x in (0, 15):
        put(img, x, 13, None); img.putpixel((x, 13), (0, 0, 0, 0))   # clip bottom outer corners (rounded)
    # bag body
    rect(img, 2, 3, 13, 14, o)
    rect(img, 3, 4, 12, 13, b)
    for y in range(4, 14):
        put(img, 3, y, l)
        put(img, 12, y, d)
    for x in range(3, 13):
        put(img, x, 13, d)
    put(img, 3, 13, b); put(img, 12, 13, d)
    for p in ((2, 14), (13, 14)):
        img.putpixel(p, (0, 0, 0, 0))
    for p in ((3, 14), (12, 14)):
        put(img, p[0], p[1], o)
    # front pocket
    mid = tuple((p + q) // 2 for p, q in zip(b, d))
    rect(img, 4, 8, 11, 13, mid)
    rect(img, 5, 9, 10, 12, b)
    for x in range(5, 11):
        put(img, x, 9, l)
        put(img, x, 12, d)
    put(img, 5, 10, l); put(img, 5, 11, l)
    # flap
    rect(img, 3, 2, 12, 6, o)
    rect(img, 4, 3, 11, 5, fl)
    for x in range(4, 12):
        put(img, x, 3, h if x < 7 else l)
        put(img, x, 5, b)
    for y in (3, 4, 5):
        put(img, 4, y, h)
    for p in ((3, 2), (12, 2)):
        img.putpixel(p, (0, 0, 0, 0))
    put(img, 4, 2, o)
    for x in (7, 8):                       # flap tip
        put(img, x, 7, o)
    # handle
    rect(img, 6, 0, 9, 0, o)
    put(img, 5, 1, o); put(img, 10, 1, o)
    rect(img, 6, 1, 9, 1, d)
    put(img, 6, 1, b); put(img, 7, 1, b)
    # decor
    flap, pocket = DECOR[name]
    stamp(img, 4, 3, flap, col)
    stamp(img, 5, 9, pocket, col)
    # buckle (accent metal), drawn over the flap tip; creatures keep their face above it
    ac, al, ad = col["a"], col["A"], col["s"]
    if sum(SKINS[name][1]) < 160:   # dark accent: use a neutral gold buckle
        ac, al, ad = (222, 186, 76), (252, 232, 140), (140, 100, 30)
    for y in (6, 7) if name not in CREATURES else ():
        put(img, 7, y, ac); put(img, 8, y, ad if y == 7 else ac)
    if name not in CREATURES:
        put(img, 7, 6, al)
    if name not in EXTRA or name in ("ember",):
        pass
    # silhouette extras
    for row, s in EXTRA.get(name, {}).items():
        for i, ch in enumerate(s):
            if ch == "." or ch not in col:
                continue
            put(img, i, row, col[ch]); put(img, 15 - i, row, col[ch])
    # bee wings translucent look
    if name == "bee":
        for row in (3, 4, 5, 6):
            for i in (0, 1):
                for x in (i, 15 - i):
                    if img.getpixel((x, row))[3]:
                        put(img, x, row, (214, 236, 250))
    return img


# ---------------- entity (64x64) ----------------
def face(img, x, y, w, h, pal, kind):
    """Painted face: flat base, light top/left, dark bottom/right, subtle woven checker. kind: front/side/top/bottom"""
    o, d, b, l, hh = pal["o"], pal["d"], pal["b"], pal["l"], pal["h"]
    base = b
    if kind == "side":
        base = tuple(int(v * 0.88) for v in b)
    elif kind == "top":
        base = l
    elif kind == "bottom":
        base = d
    weave = tuple(max(0, min(255, v + (5 if kind != "bottom" else 3))) for v in base)
    for j in range(h):
        for i in range(w):
            c = weave if (i + j) % 2 == 0 else base
            put(img, x + i, y + j, c)
    if kind in ("front", "side") and w > 2 and h > 2:
        for i in range(w):
            put(img, x + i, y, l if kind == "front" else b)
            put(img, x + i, y + h - 1, d)
        for j in range(h):
            put(img, x, y + j, l if kind == "front" else b) if j < h - 1 else None
            put(img, x + w - 1, y + j, d)
        put(img, x + w - 1, y, b)
    elif kind in ("top", "bottom"):
        for i in range(w):
            put(img, x + i, y + h - 1, d if kind == "top" else o)


def box(img, u, v, w, h, d, pal, tint=1.0):
    face(img, u + d, v, w, d, pal, "top")
    face(img, u + d + w, v, w, d, pal, "bottom")
    face(img, u, v + d, d, h, pal, "side")
    face(img, u + d, v + d, w, h, pal, "front")
    face(img, u + d + w, v + d, d, h, pal, "side")
    face(img, u + d + w + d, v + d, w, h, pal, "front")


def entity(name):
    col, r, a = palette(name)
    img = new(64, 64)
    o, d, b, l, h = r["o"], r["d"], r["b"], r["l"], r["h"]
    pal_main = r
    fl = {k: tuple(min(255, int(v * 1.05) + 5) for v in c) for k, c in r.items()}
    gold = (222, 186, 76) if sum(SKINS[name][1]) < 160 else SKINS[name][1]
    gl, gd = ((252, 232, 140), (140, 100, 30)) if sum(SKINS[name][1]) < 160 else (col["A"], col["s"])
    box(img, 0, 0, 8, 10, 4, pal_main)
    box(img, 0, 16, 8, 3, 5, fl)
    box(img, 0, 26, 6, 4, 2, pal_main)
    box(img, 0, 34, 2, 5, 3, {**r, "b": tuple(int(v * 0.94) for v in b)})
    # --- back of the bag (16,4) 8x10: stitched seam and a strap down the middle
    bx, by = 16, 4
    for y in range(by + 1, by + 9):
        put(img, bx + 1, y, d if (y % 2) else b)
        put(img, bx + 6, y, d if (y % 2) else b)
    for x in range(bx + 2, bx + 6):
        put(img, x, by + 9, o)
    # --- flap back (18,21) 8x3: edge stitches + buckle tab
    fx, fy = 18, 21
    for x in range(fx + 1, fx + 7, 2):
        put(img, x, fy + 2, d)
    if name not in CREATURES:
        put(img, fx + 3, fy + 2, gold); put(img, fx + 4, fy + 2, gd)
    # strap loops on the flap sides
    put(img, 5 + 0, 21, h)
    # --- pocket back (10,28) 6x4: zipper line
    px_, py_ = 10, 28
    for x in range(px_, px_ + 6):
        put(img, x, py_, l)
    # decor
    flap, pocket = DECOR[name]
    stamp(img, fx, fy, flap, col)
    stamp(img, px_, py_, pocket, col)
    # side details for creatures
    dr = ImageDraw.Draw(img)
    if name == "bee":
        for y in (6, 9, 12):
            for x in range(0, 24):
                if img.getpixel((x, y))[3]:
                    put(img, x, y, col["a"] if y != 9 else col["a"])
        for x in range(8, 10):
            put(img, x, 39, col["a"]); put(img, x, 41, col["a"])
    elif name == "fox":
        rect(img, 3, 40, 4, 41, col["w"])
    elif name == "dragon":
        for y in range(16, 21, 2):
            put(img, 8, y, l); put(img, 9, y, l)
        for p in ((1, 12), (2, 9), (3, 6), (12, 6), (13, 9), (14, 12)):
            put(img, *p, l)
    elif name in ("warden", "enderman"):
        for p in [(1, 6), (2, 10), (13, 8), (14, 12), (6, 2), (9, 3)]:
            put(img, *p, col["a"])
    elif name == "creeper":
        for p in [(1, 6), (2, 9), (1, 12), (13, 7), (14, 11), (5, 1), (8, 2), (20, 6), (23, 10), (17, 12)]:
            put(img, *p, d)
        for p in [(19, 5), (22, 9)]:
            put(img, *p, l)
    elif name == "wolf":
        for p in [(3, 6), (4, 11)]:
            put(img, *p, h)
    return img


def save(img, *parts):
    path = os.path.join(OUT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


if __name__ == "__main__":
    for n in ORDER:
        save(icon(n), "item", "backpack", n + ".png")
        save(entity(n), "entity", "backpack", n + ".png")
    print("ok", len(ORDER))
