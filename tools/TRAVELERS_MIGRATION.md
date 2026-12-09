# Migrating from Traveler's Backpack to LumenBackpacks

`tools/travelers_migrate.py` converts the backpacks people own in Traveler's Backpack into **migration claims**
(`<world>/lumenbackpacks/migration/<uuid>.nbt`). The mod delivers each claim the next time that player joins
(`MigrationClaim`). Pure Python 3 standard library, run it with `python3 -I`. It never writes next to its inputs.

## What it migrates

Source of truth is the **live player data** (`<world>/players/data/<uuid>.dat`), not the `backpacks/` death backups:

- the equipped backpack (Fabric attachment `travelersbackpack:travelers_backpack`),
- any Traveler's backpack carried in `Inventory` or `EnderItems`,
- optionally (`--region-scan`) backpacks **placed as blocks** in the world, read from the `.mca` files (read only, never edited).

Per player everything goes into **one** claim; the mod delivers one 108-slot backpack at a time; an overflow stays in the claim file until the player has no backpack and joins again.

| Kept (as normal items, every component intact) | Dropped (and counted) |
|---|---|
| storage contents (sparse slots are compacted to a flat list) | the backpack item itself and every `travelersbackpack:*` item |
| items in the tool slots | upgrades and whatever sat inside them (filters, crafting grid, discs...) |
| shulker boxes / bundles with their full contents | fluids of the tank upgrade |
| enchanted, named, `custom_data` items, untouched | `travelersbackpack:*` items nested inside shulkers/bundles (the container is cleaned, the rest stays) |

The claim `type` is the skin of the equipped backpack (`dragon`, `enderman`, `spider`, `fox`...); the mod picks the skin with
that name and falls back to the default. Loose upgrades in chests or ender chests are ignored.

## Safety net: the balance

Every run computes, per player and per item id, `input = claim + dropped` and **exits with 1 when any id does not close**
(then no claim is written; the report is). Fluids are tracked as `fluid:<id>` (81000 units = 1 bucket).
A Traveler's backpack with contents nested inside a shulker is refused rather than silently emptied.

## Commands

```
python3 -I tools/travelers_migrate.py scan    <playerdata_dir> [--world-backups DIR] [--usercache usercache.json]
python3 -I tools/travelers_migrate.py convert <playerdata_dir> --out <dir> [--usercache FILE]
          [--region-scan [--region-dir DIR ...]] [--orphan-owner UUID] [--clean-playerdata] [--apply]
```

- `scan` lists who has what and writes nothing.
- `convert` is a **dry run** (report on stdout) until you add `--apply`.
- `--region-scan` reads `.mca` files (default: `dimensions/minecraft/*/region` next to `players/data`; or pass `--region-dir`).
  Placed blocks have no known owner. Without `--orphan-owner` each one with items is written to `<out>/orphans/orphan-<id>.nbt`
  (no recipient: rename it to `<uuid>.nbt` yourself when you pick one). With `--orphan-owner UUID` the contents are merged into
  that player's claim. Empty blocks are only reported.
- `--clean-playerdata` (**risky, off by default**) also writes copies of the `.dat` files without the Traveler's attachment and
  without `travelersbackpack:*` items in `Inventory`/`EnderItems` into `<out>/playerdata-cleaned/`. Never over the originals.

Output of `--apply`: `<out>/lumenbackpacks/migration/<uuid>.nbt`, `<out>/report.md` (table per player, balance per item id,
dump of orphan blocks, region scan stats), and optionally `orphans/` and `playerdata-cleaned/`.
The report contains player data: keep `<out>` outside any git repository.

## Procedure (exact order)

1. **Stop the server.** A running server rewrites the `.dat` files every few minutes and on logout.
2. **Copy** `<world>/players/data` (and, for placed blocks, the region folders) to a work directory and keep an untouched
   backup of the whole world. Work on the copy.
3. `scan` it, then `convert` as a dry run, then read the report: every player row says `CLOSED`, check the dropped lists
   (fluids, items that sat inside upgrades) and the orphan dump.
4. Run `convert ... --apply --out <dir>` (+ `--orphan-owner`, `--clean-playerdata` if you decided so).
5. Copy `<out>/lumenbackpacks/migration/*.nbt` into `<world>/lumenbackpacks/migration/` (create the folders).
   **Never overwrite a claim that is already marked `claimed:true`**: that would deliver it a second time.
6. Optional: put the files of `playerdata-cleaned/` over `<world>/players/data/` (keep the backup of the originals). Without this,
   the old attachment and items stay in the player files; the game ignores unknown ids, but it is untidy.
7. Remove the Traveler's Backpack jar (keep it in a `mods-disabled` folder as a fallback), install the LumenBackpacks jar (+ its
   dependencies), start the server.
8. Players join and receive one backpack (worn when `claimEquip` is on, else in the inventory or at their feet). An overflow
   waits in the claim file (`claimed:false`) until they have no backpack and join again. Placed backpack blocks stay in the world as unknown blocks:
   remove them by hand.
9. **Verify**: the server log has one `Migration claim for <name> ... Per item: {...}` line per player (compare with the report's
   claim column) followed by `delivered`; the claim files now say `claimed:true` (unless an overflow is waiting) (`python3 -I tools/nbt_dump.py FILE`).

## Tests

```
python3 -I -m unittest discover -s tools -p 'test_*.py'     # converter, synthetic data only
./gradlew runServerTest                                      # includes: the mod accepts and delivers a claim made by the tool
```

`src/test/resources/migration/example-claim.nbt` is a synthetic claim made by the tool (regenerate with
`python3 -I tools/test_travelers_migrate.py --write-example src/test/resources/migration/example-claim.nbt`).

## Limits

- Reads Anvil chunks stored with gzip/zlib/uncompressed (and external `.mcc`); lz4-compressed regions are counted and skipped
  (the report prints the number).
- Potions and fluids in tanks become only a `fluid:` line in the report: there is no item equivalent.
- Upgrades have no equivalent (magnet/feeding powers are not converted automatically).
- Item data is copied as stored: the claim is only valid for the Minecraft data version of the world it came from.
