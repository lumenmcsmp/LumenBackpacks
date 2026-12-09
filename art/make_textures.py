#!/usr/bin/env python3
"""NOTE (0.14.0): the power gems are retired; the power_items() part of this old generator is history, do not run it.
Generates every texture and the skin/model JSON of LumenBackpacks from small palettes (no hand-drawn art to keep in sync).

Run from the repo root:  python3 art/make_textures.py      (needs Pillow, e.g. a venv: python3 -m venv /tmp/v && /tmp/v/bin/pip install pillow)
Writes into src/main/resources: entity textures (64x64, unwrap layout of BackpackModel), 16x16 item icons, item model JSON,
the skin data pack entries, the power core icon and the inventory button sprite.
To add a skin: add a line to SKINS, run the script, add a lang key (lumenbackpacks.skin.lumenbackpacks.<id>) in en_us/es_ar.
"""
import json
import os
import random

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main")
ASSETS = os.path.join(ROOT, "resources", "assets", "lumenbackpacks")
DATA = os.path.join(ROOT, "resources", "data", "lumenbackpacks", "lumenbackpacks", "skin")
ROOT_DATA = os.path.join(ROOT, "resources", "data", "lumenbackpacks")

# id: (order, base, dark, light, accent)
SKINS = {
    "forest":   (0, (62, 110, 60), (36, 70, 38), (92, 150, 84), (214, 178, 70)),
    "ocean":    (1, (48, 98, 160), (28, 60, 110), (84, 140, 205), (235, 225, 190)),
    "ember":    (2, (170, 60, 40), (104, 32, 22), (215, 106, 64), (240, 200, 90)),
    "sand":     (3, (196, 168, 112), (138, 114, 70), (228, 206, 150), (110, 70, 40)),
    "violet":   (4, (110, 70, 160), (66, 40, 104), (154, 110, 205), (240, 210, 120)),
    "slate":    (5, (96, 102, 112), (56, 60, 70), (140, 148, 160), (220, 190, 90)),
    "rose":     (6, (200, 100, 140), (130, 58, 90), (236, 148, 184), (250, 236, 200)),
    "midnight": (7, (30, 34, 56), (16, 18, 32), (60, 68, 100), (228, 190, 80)),
}

# Creature skins: id: (order, base, dark, light, accent). Their details are painted by DECOR below (our own pixel art).
SKINS.update({
    "dragon":    (8, (38, 30, 48), (18, 12, 26), (74, 58, 92), (208, 90, 236)),
    "enderman":  (9, (24, 24, 28), (8, 8, 12), (48, 48, 56), (214, 100, 250)),
    "fox":       (10, (222, 118, 36), (140, 66, 18), (246, 160, 74), (250, 244, 232)),
    "netherite": (11, (72, 66, 68), (40, 34, 38), (108, 98, 100), (150, 112, 96)),
    "creeper":   (12, (82, 168, 70), (44, 104, 40), (134, 208, 110), (18, 28, 18)),
    "bee":       (13, (238, 190, 52), (150, 108, 20), (252, 218, 104), (54, 36, 20)),
    "wolf":      (14, (176, 172, 168), (110, 106, 104), (214, 210, 206), (186, 40, 40)),
    "warden":    (15, (16, 54, 62), (6, 28, 36), (30, 88, 96), (80, 226, 220)),
    "bat":       (16, (86, 66, 52), (50, 36, 28), (120, 96, 76), (232, 196, 120)),
})

# Pixel patterns on the visible faces: (flap: 8x3, pocket: 6x4, icon top: 8x3 at (4,2), icon pocket: 6x4 at (5,9)).
# Letters: a accent, d dark, l light, k black, w white, p pink, . keep.
DECOR = {
    "dragon":    (["........", ".aa..aa.", "........"], ["d....d", "......", ".l..l.", "wdwdwd"],
                  ["l......l", ".aa..aa.", "........"], ["d....d", ".l..l.", "wdwdwd", "......"]),
    "enderman":  (["........", "aaa..aaa", "........"], ["......", "..kk..", ".kkkk.", "......"],
                  ["........", "aaa..aaa", "........"], ["......", "..kk..", "..kk..", "......"]),
    "fox":       (["........", ".kw..wk.", "........"], ["wwwwww", "wwkkww", "wwwwww", ".wwww."],
                  ["w......w", ".kw..wk.", "........"], ["wwwwww", "wwkkww", ".wwww.", "......"]),
    "netherite": (["a......a", "..llll..", "a......a"], ["aaaaaa", "a.dd.a", "a.dd.a", "aaaaaa"],
                  ["a......a", "..llll..", "a......a"], ["aaaaaa", "a.dd.a", "aaaaaa", "......"]),
    "creeper":   (["l..l..l.", ".kk..kk.", ".kk..kk."], ["..kk..", ".kkkk.", ".kkkk.", ".k..k."],
                  ["........", ".kk..kk.", ".kk..kk."], ["..kk..", ".kkkk.", ".k..k.", "......"]),
    "bee":       (["aaaaaaaa", ".kw..wk.", "aaaaaaaa"], ["aaaaaa", "......", "aaaaaa", "......"],
                  ["aaaaaaaa", ".kw..wk.", "........"], ["aaaaaa", "......", "aaaaaa", "......"]),
    "wolf":      (["d......d", ".kw..wk.", "aaaaaaaa"], ["wwwwww", "wwkkww", "wkwwkw", "wwwwww"],
                  ["d......d", ".kw..wk.", "aaaaaaaa"], ["wwwwww", "wwkkww", "wwwwww", "......"]),
    "warden":    (["a......a", "aa....aa", ".a....a."], ["d.aa.d", ".aaaa.", "d.aa.d", "dddddd"],
                  ["a......a", "aa....aa", "........"], ["..aa..", ".aaaa.", "..aa..", "......"]),
    "bat":       (["d......d", ".ak..ka.", "........"], ["......", "..pp..", ".w..w.", "......"],
                  ["d......d", ".ak..ka.", "........"], ["......", "..pp..", ".w..w.", "......"]),
}


def stamp(img, x, y, pattern, colors):
    px = img.load()
    for j, row in enumerate(pattern):
        for i, c in enumerate(row):
            if c != ".":
                px[x + i, y + j] = colors[c] + (255,)


def colors_of(dark, light, accent):
    return {"a": accent, "d": dark, "l": light, "k": (12, 10, 12), "w": (248, 246, 240), "p": (222, 130, 140)}


def decorate_entity(img, name, base, dark, light, accent):
    """Faces go on the flap (back face at 18,21) and the front pocket (10,28); extras on the bag's sides and top."""
    c = colors_of(dark, light, accent)
    flap, pocket = DECOR[name][0], DECOR[name][1]
    stamp(img, 18, 21, flap, c)
    stamp(img, 10, 28, pocket, c)
    d = ImageDraw.Draw(img)
    if name == "bee":                      # stripes all around the bag and its side pockets
        for y in (6, 9, 12):
            d.line([(0, y), (23, y)], fill=accent + (255,))
        d.line([(0, 39), (9, 39)], fill=accent + (255,))
    elif name == "dragon":                 # spine on the flap's top, wing bones on the sides
        for y in range(16, 21, 2):
            d.line([(8, y), (9, y)], fill=light + (255,))
        d.line([(1, 12), (3, 5)], fill=light + (255,))
        d.line([(12, 5), (14, 12)], fill=light + (255,))
    elif name == "fox":                    # white tail tip on the side pockets
        d.rectangle([3, 40, 4, 41], fill=c["w"] + (255,))
    elif name in ("warden", "enderman"):   # glowing specks on the sides
        for pt in [(1, 6), (2, 10), (13, 8), (14, 12)]:
            d.point(pt, fill=accent + (255,))
    elif name == "creeper":
        for pt in [(1, 6), (2, 9), (1, 12), (13, 7), (14, 11), (5, 1), (8, 2)]:
            d.point(pt, fill=dark + (255,))


def decorate_icon(img, name, dark, light, accent):
    c = colors_of(dark, light, accent)
    stamp(img, 4, 2, DECOR[name][2], c)
    stamp(img, 5, 9, DECOR[name][3], c)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def noisy(rng, c, amount=7):
    n = rng.randint(-amount, amount)
    return tuple(max(0, min(255, v + n)) for v in c) + (255,)


def fill(img, rng, x, y, w, h, base, dark, light, edge=True):
    px = img.load()
    for j in range(h):
        for i in range(w):
            col = noisy(rng, base)
            if edge and (i in (0, w - 1) or j in (0, h - 1)):
                col = noisy(rng, dark, 3)
            elif edge and (i == 1 or j == 1) and w > 4 and h > 4:
                col = noisy(rng, light, 3)
            px[x + i, y + j] = col


def box(img, rng, u, v, w, h, d, pal, back=None):
    """Paints the six faces of a w x h x d box unwrapped at (u, v); back(x, y, w, h) decorates the +z face."""
    base, dark, light = pal
    fill(img, rng, u + d, v, w, d, light, dark, light, False)            # top
    fill(img, rng, u + d + w, v, w, d, shade(base, 0.7), dark, light, False)  # bottom
    fill(img, rng, u, v + d, d, h, shade(base, 0.9), dark, light)         # -x side
    fill(img, rng, u + d, v + d, w, h, base, dark, light)                 # -z (against the body)
    fill(img, rng, u + d + w, v + d, d, h, shade(base, 0.9), dark, light) # +x side
    fill(img, rng, u + d + w + d, v + d, w, h, base, dark, light)         # +z, the visible back
    if back:
        back(u + d + w + d, v + d, w, h)


def entity_texture(name, order, base, dark, light, accent):
    rng = random.Random(name)
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    pal = (base, dark, light)

    def stitch(x, y, w, h):
        for i in range(2, w - 2, 2):
            d.point((x + i, y + h - 3), fill=light + (255,))
        d.line([(x + 2, y + 3), (x + w - 3, y + 3)], fill=dark + (255,))

    def buckle(x, y, w, h):
        d.rectangle([x + w // 2 - 1, y + h - 2, x + w // 2, y + h - 1], fill=accent + (255,), outline=dark + (255,))

    def button(x, y, w, h):
        d.rectangle([x + w // 2 - 1, y + 1, x + w // 2, y + 2], fill=accent + (255,))

    box(img, rng, 0, 0, 8, 10, 4, pal, stitch)
    box(img, rng, 0, 16, 8, 3, 5, (shade(base, 1.08), dark, light), buckle)
    box(img, rng, 0, 26, 6, 4, 2, pal, button)
    box(img, rng, 0, 34, 2, 5, 3, (shade(base, 0.95), dark, light))
    if name in DECOR:
        decorate_entity(img, name, base, dark, light, accent)
    path = os.path.join(ASSETS, "textures", "entity", "backpack")
    os.makedirs(path, exist_ok=True)
    img.save(os.path.join(path, name + ".png"))


def item_icon(name, base, dark, light, accent):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    o = shade(dark, 0.55) + (255,)
    d.rectangle([2, 6, 3, 12], fill=shade(dark, 1.0) + (255,), outline=o)       # side pockets
    d.rectangle([12, 6, 13, 12], fill=dark + (255,), outline=o)
    d.rectangle([3, 3, 12, 14], fill=base + (255,), outline=o)                   # bag
    d.rectangle([4, 4, 11, 5], fill=light + (255,))
    d.rectangle([4, 9, 11, 13], fill=shade(base, 1.12) + (255,), outline=dark + (255,))  # pocket
    d.rectangle([3, 1, 12, 5], fill=shade(base, 1.1) + (255,), outline=o)        # flap
    d.rectangle([7, 4, 8, 6], fill=accent + (255,), outline=o)                   # buckle
    d.line([(5, 2), (10, 2)], fill=light + (255,))
    if name in DECOR:
        decorate_icon(img, name, dark, light, accent)
    path = os.path.join(ASSETS, "textures", "item", "backpack")
    os.makedirs(path, exist_ok=True)
    img.save(os.path.join(path, name + ".png"))


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def models():
    for name in SKINS:
        write_json(os.path.join(ASSETS, "models", "item", "backpack", name + ".json"),
                   {"parent": "minecraft:item/generated", "textures": {"layer0": f"lumenbackpacks:item/backpack/{name}"}})
    write_json(os.path.join(ASSETS, "models", "item", "power_core.json"),
               {"parent": "minecraft:item/generated", "textures": {"layer0": "lumenbackpacks:item/power_core"}})


def skin_data(name, order, base):
    argb = 0xFF000000 | (base[0] << 16) | (base[1] << 8) | base[2]
    if argb >= 1 << 31:
        argb -= 1 << 32
    write_json(os.path.join(DATA, name + ".json"), {"color": argb, "order": order})


def power_core():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.polygon([(8, 1), (13, 7), (8, 15), (3, 7)], fill=(70, 200, 230, 255), outline=(14, 60, 80, 255))
    d.polygon([(8, 2), (8, 14), (4, 7)], fill=(120, 235, 250, 255))
    d.polygon([(8, 2), (12, 7), (8, 8)], fill=(40, 150, 190, 255))
    d.point([(6, 5), (6, 6)], fill=(255, 255, 255, 255))
    path = os.path.join(ASSETS, "textures", "item")
    os.makedirs(path, exist_ok=True)
    img.save(os.path.join(path, "power_core.png"))


# power items: a gem in the power's colour with a small white glyph. (name, base, light, dark, glyph pixels, recipe)
POWERS = {
    "power_magnet": ((220, 60, 60), (255, 130, 120), (110, 20, 30),
                     [(5, 5), (5, 6), (5, 7), (5, 8), (6, 9), (7, 9), (8, 9), (9, 8), (10, 7), (10, 6), (10, 5)],
                     {"pattern": ["R R", "I I", "III"], "key": {"R": "minecraft:redstone", "I": "minecraft:iron_ingot"}, "trigger": "minecraft:iron_ingot"}),
    "power_autofeed": ((70, 190, 90), (150, 240, 150), (20, 90, 40),
                       [(7, 4), (8, 4), (6, 6), (7, 6), (9, 6), (10, 6), (6, 7), (10, 7), (6, 8), (10, 8), (7, 9), (9, 9), (8, 10)],
                       {"pattern": ["GBG", "BCB", "GBG"], "key": {"G": "minecraft:gold_ingot", "B": "minecraft:bread", "C": "minecraft:golden_carrot"}, "trigger": "minecraft:golden_carrot"}),
    "power_enderchest": ((140, 70, 210), (200, 150, 250), (50, 20, 100),
                         [(5, 6), (6, 6), (7, 6), (8, 6), (9, 6), (10, 6), (5, 7), (10, 7), (5, 8), (6, 8), (7, 8), (8, 8), (9, 8), (10, 8), (5, 9), (10, 9), (5, 10), (6, 10), (7, 10), (8, 10), (9, 10), (10, 10)],
                         {"pattern": ["OPO", "PCP", "OPO"], "key": {"O": "minecraft:obsidian", "P": "minecraft:ender_pearl", "C": "minecraft:ender_chest"}, "trigger": "minecraft:ender_chest"}),
    "power_totem": ((235, 190, 60), (255, 235, 140), (120, 80, 10),
                    [(6, 4), (7, 4), (8, 4), (9, 4), (6, 5), (9, 5), (7, 6), (8, 6), (7, 7), (8, 7), (6, 8), (9, 8), (7, 9), (8, 9), (7, 10), (8, 10)],
                    {"pattern": ["GEG", "ETE", "GEG"], "key": {"G": "minecraft:gold_ingot", "E": "minecraft:emerald", "T": "minecraft:totem_of_undying"}, "trigger": "minecraft:totem_of_undying"}),
    "power_autoswitch": ((60, 150, 220), (140, 210, 250), (20, 60, 110),
                         [(5, 5), (6, 5), (7, 5), (8, 5), (9, 5), (8, 4), (8, 6), (6, 9), (7, 9), (8, 9), (9, 9), (10, 9), (7, 8), (7, 10)],
                         {"pattern": ["RPR", "ACS", "RIR"], "key": {"R": "minecraft:redstone", "P": "minecraft:iron_pickaxe", "A": "minecraft:iron_axe",
                                                                  "C": "minecraft:comparator", "S": "minecraft:iron_shovel", "I": "minecraft:iron_ingot"},
                          "trigger": "minecraft:comparator"}),
}


def power_items():
    """Textures, item definitions, models, recipes and recipe-unlock advancements of the power items."""
    for name, (base, light, dark, glyph, recipe) in POWERS.items():
        img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.polygon([(8, 1), (13, 7), (8, 15), (3, 7)], fill=base + (255,), outline=dark + (255,))
        d.polygon([(8, 2), (8, 14), (4, 7)], fill=light + (255,))
        d.polygon([(8, 2), (12, 7), (8, 8)], fill=tuple(int(c * 0.8) for c in base) + (255,))
        for pt in glyph:
            d.point(pt, fill=(255, 255, 255, 255))
        os.makedirs(os.path.join(ASSETS, "textures", "item"), exist_ok=True)
        img.save(os.path.join(ASSETS, "textures", "item", name + ".png"))
        write_json(os.path.join(ASSETS, "models", "item", name + ".json"),
                   {"parent": "minecraft:item/generated", "textures": {"layer0": f"lumenbackpacks:item/{name}"}})
        write_json(os.path.join(ROOT_DATA, "recipe", name + ".json"),
                   {"type": "minecraft:crafting_shaped", "category": "equipment", "key": recipe["key"], "pattern": recipe["pattern"],
                    "result": {"id": f"lumenbackpacks:{name}"}})
        crit = "has_" + recipe["trigger"].split(":")[1]
        write_json(os.path.join(ROOT_DATA, "advancement", "recipes", name + ".json"), {
            "parent": "minecraft:recipes/root",
            "criteria": {crit: {"conditions": {"items": [{"items": recipe["trigger"]}]}, "trigger": "minecraft:inventory_changed"},
                         "has_the_recipe": {"conditions": {"recipes": f"lumenbackpacks:{name}"}, "trigger": "minecraft:recipe_unlocked"}},
            "requirements": [["has_the_recipe", crit]],
            "rewards": {"recipes": [f"lumenbackpacks:{name}"]}})


def gui_sprite():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    o, body, flap, gold = (40, 26, 14, 255), (150, 96, 48, 255), (190, 134, 70, 255), (235, 205, 90, 255)
    d.rectangle([1, 6, 2, 12], fill=(100, 62, 30, 255), outline=o)
    d.rectangle([13, 6, 14, 12], fill=(100, 62, 30, 255), outline=o)
    d.rectangle([3, 3, 12, 14], fill=body, outline=o)
    d.rectangle([4, 9, 11, 13], fill=flap, outline=o)
    d.rectangle([3, 1, 12, 5], fill=flap, outline=o)
    d.rectangle([7, 4, 8, 6], fill=gold, outline=o)
    path = os.path.join(ASSETS, "textures", "gui", "sprites")
    os.makedirs(path, exist_ok=True)
    img.save(os.path.join(path, "open.png"))


if __name__ == "__main__":
    for name, (order, base, dark, light, accent) in SKINS.items():
        entity_texture(name, order, base, dark, light, accent)
        item_icon(name, base, dark, light, accent)
        skin_data(name, order, base)
    models()
    power_core()
    power_items()
    gui_sprite()
    print("done:", len(SKINS), "skins")
