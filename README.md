LumenBackpacks
==============

![LumenBackpacks](docs/thumbnail.png)

**Report issues to:** https://github.com/lumenmcsmp/LumenBackpacks/issues

One backpack, many skins. Wear it on your back, open it with a key or a button, keep your shulker boxes in it. No commands.

- **One item, many looks.** Open the backpack, press **Look**, pick a skin (8 built in) and optionally give it a name. The skin shows on your back for everyone.
- **Opens with** right click on the item, or, when worn, a key (Controls > LumenBackpacks, no default key) or the backpack button next to your inventory.
- **Wear it:** sneak + right click with it in hand, or press **Wear** in its window. It goes in its own back slot, so it does not compete with armor, an elytra or the offhand. **Take off** puts it back in your inventory.
- **Inside:** 3 rows of storage (configurable, up to 6), a **power slot** (for power items, powers come in a later version) and a **tool slot**. Shulker boxes go inside and keep working; backpacks never go inside backpacks, shulkers or bundles.
- **Safe:** every change is saved on the spot, nothing is ever lost or duplicated. If you die the worn backpack drops as an item with everything in it (fire proof item; `keepInventory` is respected).
- **Tooltip** lists the biggest item totals and the power.
- **Recipe:** 6 leather, 1 string, 1 chest (data pack file `data/lumenbackpacks/recipe/backpack.json`, replace it freely).
- Translations: en_us, es_ar (server messages follow the player's game language).

## Needs
Fabric, Minecraft 26.3, Fabric API on the server and the client. [LumenUI](https://github.com/lumenmcsmp/LumenUI) is optional: with it the skin picker is a nice screen and the inventory button can be moved or hidden; without it "Look" cycles to the next skin.

## Server config
`config/lumenbackpacks.json`, read when the server starts:

| Option | Default | Meaning |
|---|---|---|
| `rows` | `3` | Storage rows (1 to 6). Lowering it never hides items that are already in lower rows |
| `powerSlot` | `true` | Show the power slot |
| `toolSlot` | `true` | Show the tool slot |
| `sneakUseEquips` | `true` | Sneak + right click wears the backpack |
| `defaultSkin` | `lumenbackpacks:forest` | Skin for backpacks that never picked one |
| `tooltipLines` | `5` | Item lines in the tooltip |
| `powers` | `{}` | One section per power with its own options (filled in by each power) |

Client: `config/lumenbackpacks-client.json` (`showInventoryButton`, `showWornBackpacks`).

## Add skins
A data pack file `data/<ns>/lumenbackpacks/skin/<name>.json` with `{"color": <argb int>, "order": 10}`, a texture at `<ns>:textures/entity/backpack/<name>.png` (64x64, same layout as the built-in ones) and a lang key `lumenbackpacks.skin.<ns>.<name>` (or a literal `"name"` in the JSON). The server's list reaches every client.

## For other mods
Server-side API in `dev.lumenmc.backpacks.api`: list and safely modify the shulker boxes (and items) inside a player's backpack, `ItemContainers.shulkersInBackpacks(player)`. Powers: implement `BackpackPower` and call `PowerRegistry.register`. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build
`./gradlew build` (JUnit tests included). Headless server test with a real tick loop: `./gradlew runServerTest`. To compile with the optional LumenUI support, copy its release jar into `libs/` (not committed). Art is generated: `python3 art/make_textures.py` (needs Pillow).

License: MIT.
