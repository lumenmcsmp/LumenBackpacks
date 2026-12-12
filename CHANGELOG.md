# Changelog

## 0.20.0
- Commands: everything the mod offers now hangs from the single `/lumen` root (see the table in LumenMC `docs/COMANDOS.md`). The old `/lumen*` roots are gone, with no aliases.

## 0.19.0
- **Hide the backpack.** A new button on the powers page (worn backpack only) and `/lumenbackpack hide` hide the worn backpack from your back, for you and for everybody who sees you. It stays worn and keeps working. Click again to show it. The flag lives on the backpack (`custom_data`), so it follows it; others receive a marker skin instead of the real one (a client without this version draws the default look).

## 0.18.0
- **Portable workstations** on the powers page (third row, left): **crafting table**, **stonecutter** and **furnace**. Each opens the vanilla window, so players without the mod get them too. Config `workstations.craftingTable`, `workstations.stonecutter`, `workstations.furnace` (all `true`).
- Crafting table and stonecutter work anywhere; what you leave in them comes back to you when you close the window (vanilla code).
- The furnace is a real vanilla furnace (recipes, fuel, speed, experience) stored in the backpack's `custom_data`, not in the world. It ticks while its window is open; when you open it again the time that passed is played back (up to 30 minutes), so it behaves as if it had kept smelting. Items and progress are saved on the backpack itself, so they can never be in two places.
- Tests: buttons, windows that stay open away from any block, grid/input returned on close, furnace smelting open and closed; the fuzz reopens the backpack when a button opens another window.

## 0.17.0
- Every command now starts with `/lumen` (see the README); the old short names and aliases were removed.

## 0.16.0
- **Up to 216 storage slots (27 x 8).** `storageSlots` accepts 27, 54, 81, 108, 135, 162, 189 or 216; the default is now **162** (27 x 6, was 108). An existing `storageSlots` in a server config is kept as written (a server on 108 stays on 108 until you change it). A backpack never shrinks below what its items need, and raising the value grows the existing ones.
- Nothing already saved moves. The code now works on a logical layout (storage `0..215`, then the fixed slots) and `BackpackData.read/write` convert it to the **saved** one, which is unchanged for what existed: storage `0..107`, the fixed slots `108..119`, and the new storage `108..215` saved at `120..227`. An old backpack reads exactly as before; a backpack with the added slots **cannot be downgraded** (0.15 and older would ignore them and drop them on the next change).
- API: `BackpackLayout.STORAGE_MAX` is 216, `TOOL_SLOT` 217, `ABILITY_SLOT` 225, `TOTAL` 228 (logical indexes, constants are inlined: recompile). New `savedIndex` / `logicalIndex`. See docs/API.md.
- A retired-slot leftover now moves to the first free storage slot even when the old 108 are full (there is room past them).
- Client: `wideColumns` now defaults to 18 (162 = 18 x 9); existing client configs keep their value. The wide window already scrolls when the screen is too short.
- Tests: logical/saved mapping (bijection, stability of every saved index, the added storage saved after the old slots), config rounding up to 216.

## 0.15.3
- Fix: the backpack bucket blocked right click on every entity (villagers, horses...); now only on cows and goats, where an empty bucket would milk.

## 0.15.2
- Two water tanks are now the default (`bucket.waterTanks` = 2: water holds 128, lava 64). Set it to 1 for the old 64.

## 0.15.1
- **Fix:** with Easy Shulker Boxes installed, the mouse wheel over a shulker box (or a bundle) in the backpack window scrolled the backpack instead of choosing what to take out of the box. The wheel now goes to the box under the mouse or on the cursor; everywhere else it still scrolls (chest window and wide window).
- **Tanks:** optional second water tank, `bucket.waterTanks` = 1 (default) or 2 (water holds 2 x `capacity`). Lava stays one tank. Going back to 1 caps what a backpack holds.
- Tests: two water tanks, back to one.

## 0.15.0 - backpack bucket and tanks
- **New:** a water tank and a lava tank on every backpack (64 sources each, `bucket.capacity`), used through the **Backpack Bucket** (a vanilla bucket with data; recipe 2 iron, 2 leather, 1 bucket, 1 ender pearl). Right click on a source picks it up into its tank (1 source = 1 use, a full tank refuses); right click elsewhere places one source and uses one (empty = nothing); Shift + right click switches water / lava. Draws from the worn backpack, or the first carried. Tooltips show the amounts; es_ar and en_us.
- The bucket is shielded from vanilla traps: no milking, no cauldron, no dispenser pickup; dropped, it survives fire and lava like the backpack.
- Config `bucket` section: `enabled`, `capacity`, `creativeFree`.
- Tests: 22 server checks (place, pick up, full/empty tank, mode, carried backpack, switch off, cow, cauldron), tank unit tests, bucket recipe equals the code stack.

## 0.14.1 - the gem sweep can no longer hang the server
- **Fix (critical):** the sweep of containers in newly loaded chunks and of dropped items ran INSIDE the chunk/entity load: `MinecraftServer.execute()` runs the task immediately when called from the server thread, so the "deferred" work was not deferred. Reading an unopened loot chest rolled its loot (dirty chunk, forced chunk load) and deadlocked the server thread. The load events now only queue; the queue is drained at the end of the tick, at most 64 containers and 64 items per tick, skipping anything removed or whose chunk is gone, and it never loads a chunk. Unopened loot containers (any `RandomizableContainer` with a loot table) are never read, queued or swept (the 0.14.0 hot fix in `Gems.cleanContainer` is kept as a second guard).
- **Quieter log:** saved recipe books that still list `lumenbackpacks:power_*` (the retired gem recipes) no longer log "Tried to load unrecognized recipe" on every join; those entries are dropped silently.
- Tests: queued chest untouched until the drain, drain cleans it, a loot chest is never queued nor rolled, a block entity removed before the drain is skipped.

## 0.14.0 - powers are switches, the power gems are gone
The five powers no longer need an item. Each one is a per-player on/off switch on the backpack (like Void and Save), **all OFF by default**. Abilities are unchanged: they still come from a vanilla item left in the ability slot (117), `abilities.<id>.item` still applies.
- **Powers page** (the book of the control row, renamed from "Upgrades"): five power switches (Magnet, Autofeed, Totem, Ender Chest, AutoSwitch) plus the ability slot, the straw bed, filters and ender chest buttons. Each switch is the power's vanilla icon: glint and a green ON, or a red OFF; click to flip; es_ar and en_us names and tooltips. Same page in the chest window (no mod on the client) and in the wide window (same filler items, no new channel needed).
- All powers can be on at once; they work only on a WORN backpack. Old on/off states are not kept: everything starts off.
- Server switch per power (`powers.<id>.enabled`, like `voidItems.enabled`): off means the switch shows a barrier and cannot be flipped.
- The tooltip of the backpack lists the powers that are on (and the ability).
Gems removed:
- The five power items (and the developers' Power Core) are gone: no item, recipe, advancement, loot, model, texture or lang entry. `assets/minecraft/items/chest.json` is the only item definition left.
- Any old gem found anywhere is **deleted silently, and nothing else is touched**: the old gem slots (112..116) and power slot (108) of a backpack, storage, inventory, cursor, ender chest, containers (when their chunk loads and when a player opens them), shulker boxes, bundles, boxes inside boxes, backpacks inside any of those, and items on the ground. A container that holds gems only loses the gems; every other item stays in its own slot. Players are checked when they join and every half second.
- The saved layout does not change: still 120 slots, no index moved. Slots 108 and 112..116 are retired: they accept nothing; a non-gem item left there moves to the first free storage slot (or stays, and the powers page gives it back). The ability slot (117) is untouched.
- Protocol: no new channel. The windows are still vanilla chest menus whose filler items changed; 0.13 clients (chest or wide window) render them as they are, and no click can create, lose or duplicate an item.
API: `Backpacks.upgrades` now reports the switches that are on; `Powers.isOn/setOn`, `Upgrade.icon()/nameKey()`; removed `ModItems.power/isPower/POWER_*`, `Upgrade.accepts/of`, `BackpackData.upgradeItem`, `BackpackPower.accepts`, `PowerRegistry.forItem`, `PowerContext.powerItem` (see docs/API.md). `Gems.legacy(kind)` builds an old gem for tests.
Tests: JUnit `GemsTest` (gems in every retired slot, in a shulker inside the backpack, in bundles and boxes in boxes, in a chest, exact census; switches start off, turn on and off, independent; old OFF states stay off) and updated layout/items tests; `runServerTest` `gems()` (worn backpack, inventory, cursor, ender chest, open chest window, chest block entity, items on the ground, opening the window, a gem forced into the open window) with exact censuses, powers driven by switches, the powers page clicks, and the existing fuzzes and ability tests unchanged.
Not checked in a real game window.

## 0.13.0 - five tools in the window, light vanilla look, capacity bar, InvMove
Five tool slots in the control row (window shape change, compatible):
- The chest window (no client mod) shows all five tool slots in the control row: `[look] [wear] [scroll] [T1..T5] [upgrades]`. Up and down became ONE scroll button (click = one row down, right click = up, Shift = to the end). The ender chest button moved to the upgrades page (cell 7 of the first row); on the upgrades and filters pages, right click on Back hops to the other page. The upgrades page no longer repeats tool slots 4 and 5.
- The wide window gets a new channel, `lumenbackpacks:wide_v2` (S2C, only sent to clients that declared it): tools 4 and 5 take the cells the first wide channel left for scroll-up and the capacity read-out. Clients on 0.12 (only `wide_v1`) keep the old three-tool row exactly (tools 4 and 5 on the upgrades page), so nothing is lost, duplicated or moved for them. Saved layout indexes do not change.
- Server option `fiveToolRow` (default `true`): `false` = everybody gets the 0.12 row.
- Tests: JUnit for the row shapes and the wide layout; runServerTest opens the same backpack in all four shapes (chest, wide v2, wide v1, option off) and compares an exact census; the click fuzz now runs on both row shapes.
Wide window look:
- Light vanilla inventory style: gray panel (#C6C6C6) with bevel, sunken slots (#373737 / #FFFFFF, interior #8B8B8B), dark title text (#404040), raised light control buttons, flat quiet pads, the vanilla slot highlight under the cursor and a frame on the button under the mouse. Tool slots have a green-teal frame and a faint tool icon when empty (pickaxe, axe, shovel, hoe, sword; vanilla smithing sprites).
- Capacity bar: taller, green, amber from 70 % and red from 90 %, with the percentage in it and "Almost full" / "Full" notices.
- "Free slots" is gone everywhere (wide window, capacity button and scroll tooltips of the chest window). The capacity line shows the share in use (slots or the 1 MB data cap, whichever is fuller).
- Tool belt wheel: lighter slots, slot numbers, a dark plate behind the tool name. Skin picker: long skin names are cut instead of spilling over the next cell.
InvMove (optional, never a dependency):
- LumenBackpacks registers its own InvMove module (Movement tab, "LumenBackpacks", switch `walk`, on by default): you can walk with the backpack window open. It answers FORCE_ENABLE, so it also beats LumenUI's module, which suggests "no movement" on every container that carries a LumenUI button (see README, "Walking with a container open"). A focused text box still stops movement; the wide window has none.
- New lang keys in es_ar and en_us. No registrations; ids and protocol versions unchanged except the new `wide_v2`.

## 0.12.1 - new backpack textures
- All 17 looks have new item icons and worn textures (5-tone palettes, emblems on the plain colours, new silhouettes on the creature ones). Same ids and sizes. The generator is `art/make_textures_v2.py` (`art/make_textures.py` is the old one: do not run it over these).

## 0.12.0 - window UI/UX pass (vanilla chest window and wide window)
Without the mod (chest window):
- Tooltip lines longer than 38 characters are cut at spaces (the straw bed tip ran off the screen); short lines stay translatable.
- Click feedback: buttons play a soft click (higher pitch = switched on, lower = off), the book a page turn, wearing the backpack an armor sound, an empty upgrade switch a low note.
- Capacity: free slots and the share of the 1 MB data cap show in the scroll buttons; when there is nothing to scroll the down button becomes a Capacity button (yellow from 70 %, red from 90 % with a warning).
- Navigation: the back button reads "Back to storage" and names the page you are on; the ender slot, when it has no ender chest to open, hops to Filters (from storage and upgrades) or Upgrades (from filters). The book's tooltip lists both clicks.
Wide window (with the mod):
- Buttons grouped (look and wear / tools / capacity, pages, ender) with dividers; the useless scroll-up button is gone. Two short columns on small screens.
- Quiet pads, a border on the button under the mouse, the page name next to the title, a free-slots bar on the storage page.
- Short screens: only the rows that fit show (never under five), the wheel scrolls them client-side with a scroll bar. Hidden slots are inactive; the menu, slot indexes and packets are unchanged.
- No new protocol, no saved-index changes, no registrations. New lang keys in es_ar and en_us.
- Tests: wrap and tooltip length (JUnit), layout for short and tall screens (JUnit), page names, hop button, capacity lines and 44-character tooltip limit on every page (runServerTest, existing click fuzz unchanged and green).

## 0.11.1 - adversarial pass on the 0.11.0 features (no item lost or duplicated)
- Void never destroys a shulker box or bundle that holds items: only its TYPE is listed, so it is picked up like anything else (an empty one is still voided).
- Void no longer destroys what ANOTHER player threw (gifts, trades, their drops): it is picked up normally. Your own thrown items and anything else on the ground still follow your list.
- Fixed a duplication/loss when the player object is replaced while AutoSwitch has a tool borrowed (leaving the End): the old object undid the exchange on its own copy of the inventory, duplicating the tool and deleting what waited in the tool slot. The exchange is now undone on the new player.
- Tool belt wheel: a stack of several tool-like items is never put into a tool slot (they hold one); requests are limited to one every 4 ticks per player.
- Save in backpack: a partial store now reports progress like vanilla (pickup sound/stats for what moved).
- Tests: component-aware census (item + components, shulker and bundle contents, worn backpack all slots, item entities) and a mixed fuzz with fixed seeds (pickups with Save/Void, tool belt with forged slot numbers, every click type on every page, wide window, closing with a cursor item, filters, pending AutoSwitch), plus death with items in tool slots 4/5 and filters. Checked, no change needed: filters are ids in `custom_data` (ghost slots are inert display items, nothing can be taken or duplicated through them), tool/upgrade/ability slots, gem switches, scrolling and wide-window slot indexes.

## 0.11.0 - fox, save in backpack, void, filters, tool belt wheel, wide window
- Fox: Speed II only, no more Jump Boost I.
- Save in backpack: what does not fit your inventory goes into the WORN backpack (a shulker inside that already holds the item first, then the backpack slots, then other shulkers; insert only, shulkers never emptied, 1 MB cap respected, no backpacks inside). Per-player switch on the backpack (on by default) and global config `overflow.enabled`. The magnet also pulls what the backpack can take. Hooks `Inventory.add` at a late priority, after LumenAutoShulker.
- Void: a pickup whose item type is on the player's Void list is discarded (no trash can, nothing kept). Off by default per player; an empty list never discards anything (also as a black list). Global config `voidItems.enabled` (true) and `voidItems.notify` (false: action bar notice). Respects the pickup delay and reserved drops; only your own list applies.
- Filters page (new, third page of the window; right click the book, or the hopper button on the upgrades page): the Save and Void switches of each player, white/black list mode per function, and ghost item slots (a vanilla item marked in `custom_data`, they cannot be taken out; click with an item on the cursor to add its type, with an empty cursor to remove it). 16 entries per function (7 when the window has fewer than 4 rows). Saved in the backpack's `custom_data` (`lumenbackpacks_filters`). With `powerSlot` off the book opens this page.
- Tool belt wheel (clients with the mod): hold the key (unassigned by default, "Tool belt wheel" in Controls), move towards one of the five tools and let go (or click) to put it in your hand; the held tool waits in that slot (the AutoSwitch exchange, kept). A block in hand goes to a free slot; an empty slot stores the held tool. New optional channels `lumenbackpacks:toolbelt_open_v1`, `toolbelt_v1` (tools, display only) and `toolbelt_pick_v1`; the server checks everything and clients without the mod are unaffected (AutoSwitch still works for them).
- Wide window (clients with the mod): the backpack opens as its own screen with every storage row at once, 12 columns x 9 rows by default (108 slots = exactly 12 x 9), the control row as one stacked column of buttons at the right, your inventory below. Still a vanilla chest menu on the wire (generic_9x6 with more rows); the client swaps in its own menu and screen through a client mixin only for a window the server announced first (`wide_v1`, `wide_page_v1`; the client opts in with `wide_pref_v1`). Clients without the mod (or with `wideWindow` off) keep the scrolling 5-row chest. Client options in `config/lumenbackpacks-client.json`: `wideWindow` (true), `wideColumns` (12), `wideRows` (9); more columns are used when the rows or the screen height do not hold the backpack. Server config `wideWindow` (true). No LumenUI change was needed (the colors mirror its dark palette). Not checked in a real game window.
- Clearer switches: green bold ON / red bold OFF (with a glint when on) on the upgrades and filters pages, plus a click hint.

## 0.10.0 - bigger backpack, five tool slots
- Default storage is now 108 slots (the maximum). An existing `storageSlots` in a server config is kept as written.
- Two more tool slots (5 in total): saved at 118..119, so every saved index stays where it was. In the window they sit on the upgrades page, left of the upgrade slots; AutoSwitch and `Backpacks.tools` use all five.

## 0.9.0 - straw bed button
- New button on the upgrades page (top left, vanilla item with custom_data, works without the mod on the client): lays a temporary vanilla straw bed next to you and makes you sleep with the game's own rules (night or storm, no monsters near, Overworld only). Respawn point untouched, no items given, no block replaced; the bed is removed when you get up.
- Always cleaned up: registry file `<world>/lumenbackpacks/strawbeds.json`, swept on start, stop, chunk load, death, disconnect and when the player is carried away.
- Config `strawBed`: `enabled` (true), `cooldownSeconds` (10), `requireHayBale` (false). Refused in adventure/spectator, in spawn protection and outside the world border.

## 0.8.0
- The look button at the right of the window is gone: the look icon of the control row opens the skin and name picker (clients with the mod; others keep cycling skins). New optional channel `lumenbackpacks:open_look_v1`.
- AutoSwitch: changing slot during a hotbar switch keeps your choice; selecting the tool's slot again takes you to the slot you had before.
- Fox: Speed II instead of +10% speed (Jump Boost I stays). `speedBonus` is no longer used.
- Autofeed: eats whenever you are not full, picking food that does not waste. `hungerThreshold` default 19 (an old 14 is upgraded once), `message` default false.

## 0.7.3
- A claim file with `overflow:"chest"` puts what does not fit into chests above the player instead of keeping it waiting.

## 0.7.2 - leftover Traveler's bonuses
- Traveler's Backpack saved its ability bonuses (reach, armor, speed) in the player data, where they stayed after removing it. They are now removed when the player joins (only while that mod is not installed).

## 0.7.1 - migration converter: places it did not look at
- The converter now migrates a Traveler's backpack held in the offhand or an armor slot.
- It fails the run (instead of ignoring it) when a backpack with contents sits in a carried shulker, a container block or an entity. `--region-scan` also reads the `entities` folders.
- No change in the mod itself.

## 0.7.0 - abilities, creature skins, one-backpack migration
- **Migration:** each player gets ONE 54-slot backpack; the rest goes into new shulker boxes inside it (own shulkers are never nested). Only what not even that holds waits in the claim. The mod refuses to deliver if the item totals do not match; the converter lays out the claim, verifies it stack by stack and reports slots, gift shulkers and what is left waiting.
- **9 new skins** (only cosmetic, own pixel art): dragon, enderman, fox, netherite, creeper, bee, wolf, warden, bat. 17 in total.
- **Ability slot** (upgrades page) works: leave one vanilla item in it and wear the backpack. Fox, spider, blaze, bat, squid, magma cube, quartz, enderman, lapis, dragon and warden; items, numbers and on/off per ability in `abilities` of the config. Table in the README.
- Climbing (spider) needs the mod on the client; everything else works for vanilla clients.
- New optional channel `lumenbackpacks:climb_v1`.

## 0.6.0 - totem and AutoSwitch upgrades
- **Totem upgrade** does the whole refill by itself: after a totem is used, the next one goes to the empty offhand from the inventory, its shulker boxes, the backpack or the backpack's shulker boxes. New options `looseFirst`, `notify`. No more link to LumenTotemRefill (the code is ours, brought over); installed together they never refill twice.
- **AutoSwitch** works, server side: best tool when mining, best sword/axe when attacking, from the hotbar and the 3 tool slots; borrowed tools go back when you stop and before anything touches the inventory (slot change, any window, taking the backpack off, death, leaving, saving, server stop; crash safe). Options and limits in the README. Block tags `lumenbackpacks:autoswitch_silk` / `autoswitch_fortune`.
- For other mods: `AutoSwitch.restore(player)` / `finish(player)` before moving a player's items without a window click; `BackpackData.swap(bag)` says whether an exchange is pending.

## 0.5.0 - one backpack per player, 3 tools, 5 upgrades
- **One backpack per player** (worn, inventory, offhand, cursor). A second one stays where it was, with a message: pickup, clicks, shift-click, number keys, offhand swap, crafting result (no ingredients used), armor stands, allays, shelves, magnet, `Inventory.add`, migration claims. Nothing is deleted; players with several keep them. Creative inventory and `/item` can still create a second one.
- **Layout 3:** storage `0..107`, tools `109..111`, upgrades `112..116` (magnet, autofeed, totem, ender chest, autoswitch), ability `117` (reserved, locked). Old backpacks convert on first read, the power moves from 108 to its upgrade slot. **Do not downgrade** after that.
- **Five upgrades at once**, each with its own slot and switch. New AutoSwitch item and recipe (no effect yet).
- **Window:** control row is look, wear, up, 3 tools, **Upgrades**, down, ender chest; the upgrades page opens in the same window. The "rows X-Y of Z" text is now in the up/down tooltips.
- Migration claim: one backpack per delivery, the rest waits in the file.
- Default size stays 54 (`storageSlots`).
- The developers' Power Core no longer fits any slot (one found in an old backpack moves to the storage); `ExamplePower` is gone.
- **For other mods** ([docs/API.md](docs/API.md)): new `api.Backpacks` and `api.Upgrade`; `BackpackData.powerItem` -> `upgradeItem(bag, upgrade)`, `PowerTicker.activePower` -> `activePowers`, `BackpackMenu.powerItem/powerOn` -> `upgradeItem/upgradeOn`, `BackpackAccess.POWER_TOGGLE` -> `toggleUpgrade`, `BackpackLayout.POWER_SLOT` deprecated, `TOTAL` = 118, `BackpackView.C_*` changed.

## 0.4.2 - size cap, partly readable claim items
- **Size cap:** a backpack's contents may take at most 1,000,000 bytes on the network. An insert over it is refused (window clicks, shift-click, number keys, container API including shulkers inside the backpack) with a message. Without it, heavy items (custom heads, long books) could make the backpack larger than one packet and kick players for good. Nothing already stored is touched. The migration claim splits heavy items over more backpacks. A mod that writes to the backpack through its own slots (not the API) is not checked.
- Migration claim: a stack that is only partly readable (a shulker box with one item of a removed mod, an unknown component) is delivered without the unreadable part instead of being skipped whole. The claim file keeps the original.
- Items of a removed mod inside a backpack: vanilla already drops only the unreadable item (or component) and keeps the backpack and everything else, carried, worn or in a chest, exactly like a shulker box. Now covered by the server test. The dropped item is gone after the next save.

## 0.4.1 - bug pass: item loss and nesting holes
Item loss:
- Taking the worn backpack off with an item on the cursor and one free slot no longer overwrites the cursor item (it was destroyed).
- A tamed donkey, mule or llama no longer takes a backpack as its chest, by hand or from a dispenser (the backpack and its contents were consumed).
- A dropped backpack now also survives cactus, explosions and lightning, not only fire and lava (`/kill` and the void still remove it).
- Migration claim: a player who joins on the death screen is served after respawning (before, everything but the worn backpack was discarded by the respawn). Stacks that do not fit and drop at the feet no longer despawn.
- Layout 1 conversion: a layout 2 backpack that lost its marker keeps storage slot 45/46 items and its power/tool items (they could overwrite each other).

Nesting:
- Hoppers and droppers cannot put a backpack (or a shulker box holding one) into a placed shulker box.
- The container API's shulker box view refuses them too.

Other:
- Autofeed skips suspicious stew with a harmful effect.
- A broken `config/lumenbackpacks.json` is no longer overwritten with the defaults.
- A data pack skin name or a custom backpack name longer than 256 characters no longer breaks the network payloads.
- "Take off" in the window reopens that same backpack, not the first one carried.
- Built and tested against LumenTotemRefill 0.1.1.

Also in this release - Traveler's Backpack converter
- `tools/travelers_migrate.py`: offline converter from Traveler's Backpack player data (and placed blocks, read only) to migration claims, with a per-item balance (exit 1 when it does not close), `scan`/`convert`, dry-run by default. Guide: `tools/TRAVELERS_MIGRATION.md`. Tests: `python3 -I -m unittest discover -s tools -p 'test_*.py'` and a new server-test section that feeds the mod a claim made by the tool.

## 0.4.0 - sizes, scrolling, migration claim
- **Configurable size** `storageSlots` in `config/lumenbackpacks.json`: 27, 54, 81 or 108 (default 54). Other values are rounded to the nearest valid one with a warning in the log. The old `rows` option is gone (ignored if still in the file). A backpack's **effective size** = max(config, what its last occupied slot needs, rounded up to 27): lowering the config never trims a full backpack, raising it grows existing ones.
- **Scrolling.** The window still shows at most 5 storage rows + the control row. The control row is now: look, wear, **scroll up**, **rows X-Y of Z**, **scroll down**, tool, power, power switch, ender chest (the two label panes are gone). Click = one row, right click = a page, Shift-click = the end; texts in en/es. With the mod: mouse wheel over the window (`scroll_v3`, validated + max 20/s). Scroll state is per open menu, never saved; the cursor stack is untouched and a drag in progress is cancelled. Shift-click from the inventory fills the whole backpack, including hidden rows.
- **Storage layout 2:** storage `0..107`, power slot **108**, tool slot **109** (`BackpackLayout.TOTAL` = 110). Backpacks from 0.1-0.3 (power 45 / tool 46) are converted on first read (marker `lumenbackpacks_layout` in `custom_data`).
- **Migration claim:** `<world>/lumenbackpacks/migration/<uuid>.nbt` is delivered on join as one or more LumenBackpacks backpacks (108 slots each, nothing dropped or lost), equipped when nothing is worn (`claimEquip`), marked `claimed` atomically before delivery, kept as a backup, idempotent, audited in the log. See README.
- **Key:** the "open backpack" key has no default key (`InputConstants.UNKNOWN`, project rule: no Lumen mod binds a default key). It was already unbound in 0.3.0; now documented.
- Tests: sizes 27/54/81/108, config rounding, no-trim, scroll by filler and by payload, cursor while scrolling, API over the whole container, claim (normal, overflow, idempotent, corrupt, no space, crash in the middle, reconnect), fuzz round on a 108-slot backpack with random scrolls and `storageSlots` changes mid-run. Server test port 25814. Fixed the `No key layers in MapLike[{}]` log error: it came from the test server's flat world (empty generator settings), not from the mod.
- **For other mods (TidyUp, Graves, AutoShulker, ChestToShulker, TotemRefill):**
  - `BackpackLayout.STORAGE_MAX` is now **108** (was 45); `POWER_SLOT` 108, `TOOL_SLOT` 109, `TOTAL` 110. Anything that hardcoded 45/46/47 breaks.
  - `BackpackMenu.storageSlots()` is kept but means **visible** storage (menu slots `0..n-1`, same as new `visibleStorageSlots()`); new `totalStorageSlots()` is all of it. The visible slots scroll: `Slot.getContainerSlot()` reports the REAL index (`scrollRow*9 + i`), which changes when the player scrolls. A sorter that walks menu slots only sees the shown rows: use the API (`ItemContainers.backpacksOf`, size() is the whole effective storage) or `menu.serverContainer()` instead.
  - The control row indexes changed (`BackpackView.C_*`, labels removed, `C_UP`, `C_DOWN` added). `OpenData(rows, ...)` became `OpenData(size, ...)`; `BackpackLayout.effectiveRows/clampRows/MAX_ROWS` were removed (use `effectiveSize`, `visibleRows`).
  - `ItemContainerView.size()` of a backpack and `PowerContext.contents()` now cover all effective slots (27..108), not only the window.

## 0.3.0 - no client mod required
- **Zero registrations.** No Item, MenuType, DataComponentType, block, block entity, entity or data pack registry is registered, so vanilla clients and Fabric clients without the mod join and play. The mod on the client is now optional (looks and a skin picker only).
- The backpack is a vanilla `minecraft:chest` identified by `custom_data` (`{lumenbackpacks:"backpack"}`); contents in the vanilla `minecraft:container` component; skin in `custom_data` and as the `custom_model_data` string that selects the model. The four powers (and the Power Core) are vanilla items (heart of the sea, nautilus shell, shulker shell, disc fragment 5, prismarine crystals) with `custom_data`, names and lore. Recipes build them with result components (a unit test keeps recipes and code identical).
- The window is a vanilla chest menu (`generic_9xN`): storage rows plus a control row (look, wear/take off, tool slot, power slot, power ON/OFF, ender chest) of filler items whose clicks run on the server. The tooltip is the item lore. Max storage rows is now 5 (6 total rows in a chest window).
- Models: `assets/minecraft/items/chest.json` and the power bases select on `custom_model_data` and fall back to the vanilla model. Only clients with the mod see them.
- Skins are plain data pack files with a reload listener, sent to clients that have the mod through an optional payload (no registry sync). Network ids are now `_v3`; new S2C `skins_v3` and `opened_v3` (the mod client adds its Look button to the vanilla window).
- Equipping: right click with the backpack in hand wears it (back slot free) or opens it, Shift flips; `/backpack [open|wear|takeoff]`; window button; with the mod an inventory **W** button. Config `sneakUseEquips` became `rightClickEquips`. Own back slot kept (player attachment), no slot library.
- Guards so a chest-based item cannot be hurt by vanilla: block placement cancelled, no recipe matches our items (mixin on `RecipeManager`), no furnace fuel, fire proof drop, shulker boxes and bundles refuse backpacks (and shulkers that hold one).
- API and classes used by other mods keep their signatures (`api.*`, `WornBackpack`, `PowerTicker`, `BackpackData`, `BackpackLayout`, `BackpackMenu`, `BackpackRef`, `StackContainer`, `OpenData`), except: `ModItems.BACKPACK`/`POWER_*` are gone (use `ModItems.backpack()`, `ModItems.power(kind)`, `BackpackData.isBackpack`), `BackpackLayout` is 45 storage + power 45 + tool 46 (was 54/54/55), `ModComponents`/`ModMenus`/`BackpackItem`/`PowerItem`/`BackpackScreen` are removed.
- Tests: nothing of ours in the item/menu/component/block/entity registries, recipe results equal to the code stacks, window buttons, both equip paths, placement and recipe guards, 8000-click fuzz (now also with fillers and shulkers holding backpacks).

## 0.2.0
- Four real powers, each switched on by its own item in the power slot of a worn backpack: **Magnet** (pulls dropped items, vanilla pickup), **Autofeed** (eats safe food from the backpack and its shulker boxes below a hunger threshold, vanilla eating code), **Ender Chest** (button in the window, or Shift + the open key), **Totem** (offers the backpack's totems to LumenTotemRefill).
- Per-power config sections with a common `enabled` switch; the player's own ON/OFF button in the backpack window (state saved on the backpack); the window shows the active power.
- Power items: tooltips, recipes, recipe-unlock advancements, icons (generated by `art/make_textures.py`), en_us and es_ar.
- Optional integrations in isolated classes: LumenEnderChest (rules followed, or an own minimal implementation without it) and LumenTotemRefill (source registered at server start).
- `PowerContext.contents()` now goes through the player's live view (safe while the backpack window is open); `PowerContext.enabled()`.
- Tests: powers in `runServerTest` (magnet, autofeed, totem source through LumenTotemRefill, ender chest, window switch), power activity inside the 8000-click fuzz with item conservation checks, unit tests for option parsing and assets. Server test uses its own port (25677).

## 0.1.0
- First release (phase 1, the core): one backpack item with swappable skins, worn in its own back slot, 3 configurable rows plus a power slot and a tool slot, saved inside the item on every change.
- Opens with right click, a key (no default) or an inventory button (LumenUI screen button when present). Sneak + right click wears it; the window has Wear / Take off and Look.
- 8 built-in skins as a synced data pack registry (`lumenbackpacks:skin`), skin picker with previews and optional name (LumenUI), rendered on the player's back.
- Power framework: `BackpackPower`, `PowerRegistry`, server ticking for worn backpacks, persistent state and per-power config, plus a no-effect example power and `Power Core` item.
- Public container API (`dev.lumenmc.backpacks.api`): list and safely modify items and shulker boxes inside a player's backpacks.
- Death drop with contents (keepInventory respected), fire proof item, shulker boxes allowed inside, no backpack in a backpack.
- Recipe: leather, string, chest (data pack). English and Spanish (es_ar). Network ids `_v2`.

## Next
- Phase 3: use the container API in LumenTotemRefill, LumenAutoShulker, LumenChestToShulker, LumenTidyUp; LumenGraves support for the worn backpack.
