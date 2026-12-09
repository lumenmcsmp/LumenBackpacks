#!/usr/bin/env python3
"""Writes the item definitions (assets/minecraft/items/*.json) and the recipe results of LumenBackpacks.

The mod registers no items: the backpack is a vanilla chest carrying data components (the power gems of 0.13 are gone). Its look for
players with the mod comes from these overrides (select on custom_model_data, falling back to the vanilla model), and the recipes
build the same stacks as ModItems (a unit test, RecipeResultsTest, compares them). No Pillow needed.
Run from the repo root: python3 art/make_data.py
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
SKINS = ["forest", "ocean", "ember", "sand", "violet", "slate", "rose", "midnight",
         "dragon", "enderman", "fox", "netherite", "creeper", "bee", "wolf", "warden", "bat"]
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

# recipe results
for rid in ["backpack"]:
    path = "data/lumenbackpacks/recipe/%s.json" % rid
    full = os.path.join(ROOT, path)
    with open(full) as f:
        r = json.load(f)
    r["result"] = stack("chest", "backpack", "item.lumenbackpacks.backpack", "Backpack", [gray("lumenbackpacks.tooltip.empty", "Empty")],
                        "uncommon", "lumenbackpacks:default",
                        {"minecraft:container": [], "!minecraft:cooking_fuel": {}})
    write(path, r)
print("ok")
