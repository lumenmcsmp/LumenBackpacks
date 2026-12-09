# Migrating from Traveler's Backpack to LumenBackpacks

`tools/travelers_migrate.py` converts the backpacks people own in Traveler's Backpack into **migration claims**
(`<world>/lumenbackpacks/migration/<uuid>.nbt`). The mod delivers each claim the next time that player joins
(`MigrationClaim`). Pure Python 3 standard library, run it with `python3 -I`. It never writes next to its inputs.

## What it migrates

Source of truth is the **live player data** (`<world>/players/data/<uuid>.dat`), not the `backpacks/` death backups:

- the equipped backpack (Fabric attachment `travelersbackpack:travelers_backpack`),
- any Traveler's backpack carried in `Inventory`, `equipment` (offhand, armor slots) or `EnderItems`,
- optionally (`--region-scan`) backpacks **placed as blocks** in the world, read from the `.mca` files (read only, never edited).

No item is ever dropped except Traveler's own (backpacks, upgrades, hose) and fluids: the balance fails otherwise.
Items held by a **loose** upgrade (inventory, ender chest, a carried shulker) go into that player's claim, even if they own no backpack.
Loose upgrades holding items in world containers or entities (`--region-scan`) are treated like placed backpacks (orphans).

Per player everything goes into **one** claim, delivered as **one backpack of 54 slots**:

- stacks that do not fit in the slots go into **new shulker boxes** (a gift) inside that backpack;
- shulker boxes the player already had are never nested: each keeps a slot of its own;
- tool-slot items come first, so they stay outside the gift boxes;
- only what does not fit even so (more than 54 x 27 stacks, more than 54 own shulkers, or over the backpack's 1,000,000 byte cap) stays in the claim file, listed as **DOES NOT FIT** in `report.md`; it is delivered once the player has no backpack and joins again.

The converter checks that every stack, component for component, is exactly once in that layout, and aborts otherwise. The mod checks the item totals again before giving anything.

| Kept (as normal items, every component intact) | Dropped (and counted) |
|---|---|
| storage contents (sparse slots are compacted to a flat list) | the backpack item itself and every `travelersbackpack:*` item |
| items in the tool slots | the upgrades themselves |
| **items stored in upgrades**: crafting grid, stonecutter, anvil, furnace / smoker / blast furnace, jukebox disc | filter entries of magnet, pickup, void, refill and feeding (copies, not items) |
| shulker boxes / bundles with their full contents | fluids of the tank upgrade |
| enchanted, named, `custom_data` items, untouched | `travelersbackpack:*` items nested inside shulkers/bundles (the container is cleaned; items they held are kept) |

The claim `type` is the skin of the equipped backpack (`dragon`, `enderman`, `fox`, `netherite`, `creeper`, `bee`, `wolf`, `warden`, `bat`...);
the mod picks the skin with that name and any other type (`standard`, `spider`...) gets the default skin. Loose upgrades that hold no items are ignored.

## Safety net: the balance

Every run computes, per player and per item id, `input + gifted shulker boxes = claim + dropped` and **exits with 1 when any id does not close**
(then no claim is written; the report is). Fluids are tracked as `fluid:<id>` (81000 units = 1 bucket).
A Traveler's backpack with contents nested inside a shulker is refused rather than silently emptied.
The run also fails when a backpack with contents sits somewhere nothing migrates: inside a carried shulker, or (with `--region-scan`)
in a chest or other container block, as a dropped item, in an item frame, minecart or boat. Take it out by hand and run again.

## Commands

```
python3 -I tools/travelers_migrate.py scan    <playerdata_dir> [--world-backups DIR] [--usercache usercache.json]
python3 -I tools/travelers_migrate.py convert <playerdata_dir> --out <dir> [--usercache FILE]
          [--region-scan [--region-dir DIR ...]] [--orphan-owner UUID] [--clean-playerdata] [--apply]
```

- `scan` lists who has what and writes nothing.
- `convert` is a **dry run** (report on stdout) until you add `--apply`.
- `--region-scan` reads `.mca` files (default: `dimensions/minecraft/*/{region,entities}` next to `players/data`; or pass `--region-dir`).
  Placed blocks have no known owner. Without `--orphan-owner` each one with items is written to `<out>/orphans/orphan-<id>.nbt`
  (no recipient: rename it to `<uuid>.nbt` yourself when you pick one). With `--orphan-owner UUID` the contents are merged into
  that player's claim. Empty blocks are only reported.
- `--clean-playerdata` (**risky, off by default**) also writes copies of the `.dat` files without the Traveler's attachment and
  without `travelersbackpack:*` items in `Inventory`/`EnderItems` into `<out>/playerdata-cleaned/`. Never over the originals.

Output of `--apply`: `<out>/lumenbackpacks/migration/<uuid>.nbt`, `<out>/report.md` (table per player, balance per item id,
dump of orphan blocks, region scan stats), and optionally `orphans/` and `playerdata-cleaned/`.
The report contains player data: keep `<out>` outside any git repository.

## Deploy day (exact order)

The rehearsal on an old copy proves nothing about today's items: the claims must be built from the **live state, copied with the server stopped**.

1. Back up the world, `mods/` and `config/`.
2. **Stop the server** and check the process is gone (a running server rewrites the `.dat` files every few minutes and on logout).
3. **Now** copy `<world>/players/data`, the region and entity folders (`<world>/dimensions/minecraft/*/region` and `*/entities`) and `usercache.json` into a fresh,
   private work directory, keeping the same relative layout. Never reuse the copy or the output of a rehearsal.
4. Dry run on that copy and read the report:
   `python3 -I tools/travelers_migrate.py convert <copy>/players/data --out <out> --usercache <copy>/usercache.json --region-scan [--orphan-owner <uuid>]`
   Required: exit code 0, `all balances closed`, every row `CLOSED`, "Left waiting" 0 (or you accept what DOES NOT FIT), no unreadable or lz4
   chunks, and the dropped lists and orphan dump are what you expect.
   `--orphan-owner <uuid>` adds the contents of the placed backpack to that player's own (single) backpack.
5. **If anything fails, stop here**: nothing was changed. Start the old server again.
6. Same command with `--apply` (+ `--clean-playerdata` if you decided so).
7. Copy `<out>/lumenbackpacks/migration/*.nbt` into `<world>/lumenbackpacks/migration/` (create the folders).
   **Never overwrite a claim that is already marked `claimed:true`**: that would deliver it a second time.
8. Optional: put the files of `playerdata-cleaned/` over `<world>/players/data/` (keep the backup of the originals). Without this,
   the old attachment and items stay in the player files; the game ignores unknown ids, but it is untidy.
9. Remove the Traveler's Backpack jar (keep it in a `mods-disabled` folder as a fallback), install the LumenBackpacks jar (+ its
   dependencies), start the server.
10. Players join and receive one backpack (worn when `claimEquip` is on, else in the inventory or at their feet). A player who already has
    a LumenBackpacks backpack keeps the claim waiting. Placed backpack blocks stay in the world as unknown blocks: remove them by hand.
11. **Verify**: the server log has one `Migration claim for <name> ... Per item: {...}` line per player (compare with the report) followed by
    `delivered`; the claim files now say `claimed:true` (`python3 -I tools/nbt_dump.py FILE`).

## Tests

```
python3 -I -m unittest discover -s tools -p 'test_*.py'     # converter, synthetic data only
./gradlew runServerTest                                      # includes: the mod accepts and delivers a claim made by the tool
```

`src/test/resources/migration/example-claim.nbt` is a synthetic claim made by the tool (regenerate with
`python3 -I tools/test_travelers_migrate.py --write-example src/test/resources/migration/example-claim.nbt`).

## Player data left behind

- The first time a player is saved without Traveler's installed, its attachment is gone from their `.dat`: the backup of step 1 is the only copy.
- Its ability bonuses are ordinary attribute modifiers and would survive; LumenBackpacks removes them on join.

## Limits

- Reads Anvil chunks stored with gzip/zlib/uncompressed (and external `.mcc`); lz4-compressed regions are counted and skipped
  (the report prints the number).
- Potions and fluids in tanks become only a `fluid:` line in the report: there is no item equivalent.
- Upgrades have no equivalent (magnet/feeding powers are not converted automatically).
- Item data is copied as stored: the claim is only valid for the Minecraft data version of the world it came from.
