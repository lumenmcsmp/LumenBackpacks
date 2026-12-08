#!/usr/bin/env python3
"""Generates every texture and the skin/model JSON of LumenBackpacks from small palettes (no hand-drawn art to keep in sync).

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
    cases = [{"when": f"lumenbackpacks:{n}", "model": {"type": "minecraft:model", "model": f"lumenbackpacks:item/backpack/{n}"}}
             for n in SKINS]
    write_json(os.path.join(ASSETS, "items", "backpack.json"), {"model": {
        "type": "minecraft:select", "property": "minecraft:component", "component": "lumenbackpacks:skin", "cases": cases,
        "fallback": {"type": "minecraft:model", "model": "lumenbackpacks:item/backpack/forest"}}})
    write_json(os.path.join(ASSETS, "items", "power_core.json"),
               {"model": {"type": "minecraft:model", "model": "lumenbackpacks:item/power_core"}})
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
    gui_sprite()
    print("done:", len(SKINS), "skins")
