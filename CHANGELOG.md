# Changelog

## 0.1.0
- First release (phase 1, the core): one backpack item with swappable skins, worn in its own back slot, 3 configurable rows plus a power slot and a tool slot, saved inside the item on every change.
- Opens with right click, a key (no default) or an inventory button (LumenUI screen button when present). Sneak + right click wears it; the window has Wear / Take off and Look.
- 8 built-in skins as a synced data pack registry (`lumenbackpacks:skin`), skin picker with previews and optional name (LumenUI), rendered on the player's back.
- Power framework: `BackpackPower`, `PowerRegistry`, server ticking for worn backpacks, persistent state and per-power config, plus a no-effect example power and `Power Core` item.
- Public container API (`dev.lumenmc.backpacks.api`): list and safely modify items and shulker boxes inside a player's backpacks.
- Death drop with contents (keepInventory respected), fire proof item, shulker boxes allowed inside, no backpack in a backpack.
- Recipe: leather, string, chest (data pack). English and Spanish (es_ar). Network ids `_v2`.

## Next
- Phase 2: real powers.
- Phase 3: use the container API in LumenTotemRefill, LumenAutoShulker, LumenChestToShulker, LumenTidyUp; LumenGraves support for the worn backpack.
