#!/usr/bin/env python3
"""Writes the item definitions (assets/minecraft/items/*.json) and the recipe results of LumenBackpacks.

The mod registers no items: the backpack is a vanilla chest and each power is a vanilla item carrying data components. Their look for
players with the mod comes from these overrides (select on custom_model_data, falling back to the vanilla model), and the recipes
build the same stacks as ModItems (a unit test, RecipeResultsTest, compares them). No Pillow needed.
Run from the repo root: python3 art/make_data.py
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
SKINS = ["forest", "ocean", "ember", "sand", "violet", "slate", "rose", "midnight",
         "dragon", "enderman", "fox", "netherite", "creeper", "bee", "wolf", "warden", "bat"]
POWERS = {  # kind: (base item, English name)
    "magnet": ("heart_of_the_sea", "Magnet Power"),
    "autofeed": ("nautilus_shell", "Autofeed Power"),
    "enderchest": ("shulker_shell", "Ender Chest Power"),
    "totem": ("disc_fragment_5", "Totem Power"),
    "autoswitch": ("popped_chorus_fruit", "AutoSwitch Power"),
    "core": ("prismarine_crystals", "Power Core"),
}
TIPS = {
    "magnet": "Pulls nearby dropped items to you",
    "autofeed": "Eats food from the backpack when you get hungry",
    "enderchest": "Opens your ender chest from the backpack",
    "totem": "Puts the next totem in your offhand after one saves you",
    "autoswitch": "Picks the best tool or weapon for you",
    "core": "Does nothing: a template for developers",
}
HINT = "Put it in its upgrade slot of a worn backpack"

VANILLA_CHEST = {
    "type": "minecraft:select",
    "cases": [{
        "model": {"type": "minecraft:special", "base": "minecraft:item/chest", "model": {"type": "minecraft:chest", "texture": "minecraft:christmas"}},
        "when": ["12-24", "12-25", "12-26"],
    }],
    "fallback": {"type": "minecraft:special", "base": "minecraft:item/chest", "model": {"type": "minecraft:chest", "texture": "minecraft:normal"}},
    "pattern": "MM-dd",
    "property": "minecraft:local_time",
}


def write(path, obj):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def model(m):
    return {"type": "minecraft:model", "model": m}


def select(cases, fallback):
    return {"model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                      "cases": [{"when": w, "model": m} for w, m in cases], "fallback": fallback}}


def gray(key, fallback, color="gray"):
    return {"translate": key, "fallback": fallback, "color": color, "italic": False}


def stack(item, kind, name_key, name, lore, rarity, cmd, extra=None):
    comps = {
        "minecraft:custom_data": {"lumenbackpacks": kind},
        "minecraft:item_name": {"translate": name_key, "fallback": name},
        "minecraft:lore": lore,
        "minecraft:max_stack_size": 1,
        "minecraft:rarity": rarity,
        "minecraft:custom_model_data": {"strings": [cmd]},
    }
    comps.update(extra or {})
    return {"id": "minecraft:" + item, "count": 1, "components": comps}


# item definitions
write("assets/minecraft/items/chest.json", select(
    [("lumenbackpacks:default", model("lumenbackpacks:item/backpack/forest"))]
    + [("lumenbackpacks:" + s, model("lumenbackpacks:item/backpack/" + s)) for s in SKINS], VANILLA_CHEST))
for kind, (base, _) in POWERS.items():
    write("assets/minecraft/items/%s.json" % base, select([("lumenbackpacks:power_" + kind, model("lumenbackpacks:item/power_" + kind))],
                                                          model("minecraft:item/" + base)))

# recipe results
for rid in ["backpack"] + ["power_" + k for k in POWERS if k != "core"]:
    path = "data/lumenbackpacks/recipe/%s.json" % rid
    full = os.path.join(ROOT, path)
    with open(full) as f:
        r = json.load(f)
    if rid == "backpack":
        r["result"] = stack("chest", "backpack", "item.lumenbackpacks.backpack", "Backpack", [gray("lumenbackpacks.tooltip.empty", "Empty")],
                            "uncommon", "lumenbackpacks:default",
                            {"minecraft:container": [], "!minecraft:cooking_fuel": {}})
    else:
        kind = rid[len("power_"):]
        base, name = POWERS[kind]
        r["result"] = stack(base, "power_" + kind, "item.lumenbackpacks." + rid, name,
                            [gray("lumenbackpacks.power.%s.tip" % kind, TIPS[kind]), gray("lumenbackpacks.power.hint", HINT, "dark_aqua")],
                            "rare", "lumenbackpacks:" + rid)
    write(path, r)
print("ok")
