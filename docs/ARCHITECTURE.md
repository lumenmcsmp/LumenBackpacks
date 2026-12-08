# LumenBackpacks architecture

Fabric, Minecraft 26.3 (Mojang names), Java 25. Package root `dev.lumenmc.backpacks`. Built from scratch (not a fork of Traveler's Backpack).
This file is the map for later phases (powers, compat). Read "Invariants" before changing anything that touches item storage.

## Hard rule: nothing is registered, no client mod is required
0.3.0+ registers **no** Item, MenuType, DataComponentType, block, block entity, entity or data pack registry (a test asserts it). Anything registered in a Minecraft registry makes vanilla clients (decode errors) and Fabric clients without the mod (registry sync) unable to join. So everything is vanilla pieces plus data, and the mod on the client is a bonus: custom looks and a skin picker. Never add a registry entry; extend with components, `custom_data` and server logic.

## What a backpack is
- **A vanilla `minecraft:chest`** identified by `minecraft:custom_data` `{lumenbackpacks:"backpack"}` (`ModItems.isBackpack`, `ModItems.backpack()`). Components: `item_name` (translatable with English fallback), `lore` (the contents summary, rebuilt on every write), `max_stack_size` 1, `rarity`, `custom_model_data` (string = skin id, `lumenbackpacks:default` before a skin is picked), no `cooking_fuel`.
- **Contents** are the vanilla `minecraft:container` component (`ItemContainerContents`, chosen over custom_data/bundle_contents because it is vanilla-synced like a shulker box and holds up to 256 slots). One fixed slot list, `BackpackLayout` (layout 2, 0.4.0): `0..107` storage, `108` power slot, `109` tool slot. A backpack's **effective size** is 27, 54, 81 or 108 = max(config `storageSlots`, what its last occupied slot needs rounded up to 27) (`BackpackLayout.effectiveSize`), so the config can never trim items. Layout 1 (0.1-0.3) had power/tool at 45/46: `BackpackData.read` moves them when `custom_data.lumenbackpacks_layout` is missing and `write` stamps it.
- **Skin and power state** live in `custom_data` (`lumenbackpacks_skin`, `lumenbackpacks_state`, one sub-tag per power id). `BackpackData` is the only class that touches these keys.
- **Power items** are vanilla items with `custom_data` `{lumenbackpacks:"power_<kind>"}`: magnet = heart of the sea, autofeed = nautilus shell, ender chest = shulker shell, totem = disc fragment 5, core = prismarine crystals. Bases have no use of their own and are not armor trim or repair materials. Each base's item definition (`assets/minecraft/items/<base>.json`) selects the mod model by `custom_model_data` and falls back to the vanilla model; `assets/minecraft/items/chest.json` does the same for the skins. Two mods overriding the same base file would collide: LumenMirror owns `compass` and `echo_shard`, so avoid those.
- **Recipes** are data pack files with result components; `art/make_data.py` writes them from one table and `ItemsTest.recipeResultsAreExactlyTheStacksTheCodeBuilds` fails if they ever differ from `ModItems`.
- **Guards** (a chest must not act like a chest): `BlockItemMixin` cancels placement (the server wears/opens instead), `RecipeManagerMixin` makes every recipe lookup fail while our items are in the input, `ItemStackMixin` makes the backpack immune to fire damage, `ShulkerBoxSlotMixin` / `BundleContentsMixin` refuse backpacks (`BackpackRules.holdsBackpack` also sees a shulker/bundle that holds one), `cooking_fuel` is removed from the stack. Server-side mixins do not require anything of clients.

## Where it is worn (decision)
The backpack is **worn in a player data attachment** (`WornBackpack`, Fabric Data Attachment API): its own back slot, no dependency on any slot library, no vanilla equipment slot.
- It never competes with armor, an elytra or the offhand. `EquipmentSlot.BODY` was rejected: players do not use it, equipment layers only render asset types vanilla defines, and the sync rules for BODY on players are not designed for it.
- Persistence: the full stack is saved with the player. Sync: the attachment is synced with a *light copy* (skin id) only to clients that report supporting it (Fabric's attachment sync does a configuration-phase handshake), so vanilla clients are never sent anything. Contents never leave the server except inside the owner's open window.
- **Ways to equip** (all go through `BackpackAccess.equip/unequip/toggleWear/useInHand`, one stack instance moved, nothing copied): right click with the backpack in hand (vanilla path: wears it when the back slot is free, opens it otherwise; Shift flips; config `rightClickEquips`; also fires when clicking a block, via `BlockItemMixin`), the wear/take off filler in the window, `/backpack wear|takeoff`, and with the mod the **W** inventory button (`WearRequest`).
- **Rendering on the back is client-mod only.** A client without the mod sees nothing on the back (a chest in a hidden slot has no vanilla model). `AvatarRendererMixin` (client mixin) reads the worn stack's skin; `BackpackLayer` draws it. Adapted unchanged to the new data: skin id from `custom_data`.
- Death: `BackpackEvents.onDeath` drops the worn backpack as an ordinary item entity with all its contents unless `keepInventory` is on; if the entity cannot be added it stays worn. `COPY_FROM` carries a worn backpack to the new player object.
- A backpack carried in the inventory works too. `/backpack`, the key and the inventory button open the worn one, else the first carried.

## Opening and editing (server authoritative)
```
vanilla:   right click in hand / on a block / /backpack      ──> BackpackAccess.useInHand / openPreferred
mod:       key / inventory button                           ──> OpenRequest (open_v3)      ──> BackpackAccess.openPreferred
mod:       mouse wheel over the window                      ──> ScrollRequest (scroll_v3)  ──> BackpackMenu.handleWheel
mod:       inventory "W" button                             ──> WearRequest (wear_v3)      ──> BackpackAccess.toggleWear
mod:       Look picker                                      ──> AppearanceRequest (appearance_v3) ──> BackpackAccess.setAppearance
window:    click on a filler of the control row             ──> BackpackMenu.clicked       ──> look / wear / power switch / ender chest
```
Payload ids end in `_v3`; bump the suffix if a field is ever added so old clients go inert. `ServerPlayNetworking.canSend` is checked before every S2C payload.
- `BackpackRef` says where the stack is (`InSlot(0..40)` or `Worn`). `BackpackAccess.open` builds a `StackContainer` over that exact stack instance and a `BackpackMenu`.
- **The window is a vanilla `ChestMenu`** (`MenuType.GENERIC_9x{visibleRows+1}`), `BackpackMenu extends ChestMenu` (other mods match `instanceof BackpackMenu`). Menu slots: visible storage `0..n-1` (`n = visibleStorageSlots()` = min(5, rows) * 9), control row `n..n+8`, player 36 slots. `totalStorageSlots()` is what the backpack holds; `storageSlots()` is kept as an alias of the visible count. Its container is a `BackpackView`: view slot `i` is real slot `scrollRow*9 + i` (the **scroll window**), the tool/power slots map to 108/109, all of it through the backpack's own `StackContainer` (write-through); the rest of the control row are vanilla filler items built by `UiItems` (control row: look chest, wear armor stand, scroll up, `rows X-Y of Z`, scroll down, TOOL, POWER, power switch glass, ender chest; barrier = slot disabled by config). Names are `translatableWithFallback` with the fallback in the viewer's language (the server picks en/es), so vanilla clients read them and mod clients translate them.
- `BackpackMenu` overrides `addSlot` to swap the plain slots `ChestMenu` creates for `ViewSlot` (rules from `BackpackRules`, fillers can never be taken or filled, `getContainerSlot()` reports the backpack's layout index, or `1000+` for fillers so a tool like TidyUp never mistakes them for storage) and `PlayerSlot` (the inventory slot holding the open backpack is frozen). `ViewSlot` resolves its real index on every call (it changes when the window scrolls).
- **Scrolling** (`BackpackMenu.scrollBy/scrollTo`, state in the view, never persisted): cancels a drag in progress (`resetQuickCraft`), rebuilds the fillers and `broadcastFullState`. The cursor stack belongs to the player, not to a slot, so it is untouched. Triggers: the up/down fillers (a click in `clicked`), or the wheel payload `scroll_v3` (`ScrollRequest`: containerId + delta, handled by `BackpackMenu.handleWheel`: same menu, delta exactly +-1, max 20 per second). A click already in flight when the window scrolls lands on the new mapping (inherent to any scroll; nothing is lost). Shift-click from the inventory goes through `insertIntoStorage` over the whole container, not only the shown rows.
- **Clicks on fillers** are intercepted in `clicked`: a PICKUP/QUICK_MOVE runs the action on the server, every other input (swap, clone, throw...) is ignored, then `broadcastFullState` corrects the client's guess (vanilla clients simulate a pick-up locally; the server's full state wins). Fillers are rebuilt in `refreshUi` (signature of skin, worn, power, switch, ender availability) before each broadcast. Any filler that reached the cursor or the inventory is removed on close.
- **Client with the mod: overlay, not a custom screen.** After opening, the server sends `opened_v3` (container id, skin, name) to clients that can receive it; the client adds a **Look** button (LumenUI screen button when present) to that vanilla chest screen, which opens the skin picker. A custom replacement screen was rejected as fragile (it would have to intercept `GenericContainerScreen` by title or id and keep vanilla slots in sync); the vanilla window is complete on its own.
- `stillValid` re-checks every tick that the live stack is still the same instance the menu opened, so a backpack that moved or vanished closes the menu.

## Invariants (never break these)
1. **Write-through.** `StackContainer` writes the stack on *every* `setChanged`, never only on close. A crash, a kick or a forced close cannot lose or duplicate anything. `BackpackMenu.removed` saves once more as belt and braces.
2. **Same instance.** Wearing / taking off / opening moves the same `ItemStack` object; nothing is copied (no duplication window).
3. **No backpack inside a backpack.** `BackpackRules.canPlace` for storage slots, recursing into shulker boxes and bundles (`holdsBackpack`); the shulker slot and bundle mixins refuse backpacks too. Shulker boxes ARE allowed inside a backpack (a requirement); they are never emptied by this mod.
4. **The API never creates or destroys items** (`insert` returns the remainder, `extract` returns exactly what left).
5. Tests that enforce this: the fuzz in `ServerTest` (3 rounds x 4000 random clicks, the third on a 108-slot backpack with random scrolls (filler, wheel, direct) and `storageSlots` changes mid-run; incl. shift-click, swap, double-click, drag; checks per-item totals everywhere, write-through equality and "no nesting") and `ViewTest`.

## Skins
A skin is a data pack file `data/<ns>/lumenbackpacks/skin/<name>.json`, **not a registry** (a registry would be synced to every client): `skin/Skins` registers a `SimpleJsonResourceReloadListener` with Fabric's `ResourceLoader`; the loaded map is static and replaced on every reload.
```json
{ "color": -10000000, "order": 10, "texture": "ns:textures/entity/backpack/x.png", "name": "Optional literal name" }
```
Only `color` and `order` are needed; the texture defaults to `<ns>:textures/entity/backpack/<name>.png` and the name to the lang key `lumenbackpacks.skin.<ns>.<name>`. The server sends the list (`skins_v3`) on join and after `/reload` to clients that declared the channel; `ClientSkins` keeps it. `SkinList` (pure) orders by `order` then id and resolves/cycles. A backpack whose skin vanished falls back to `config.defaultSkin`, then the first skin. Eight built-ins are generated by `art/make_textures.py`.
Item icon: `assets/minecraft/items/chest.json` selects on `custom_model_data` string 0 with one case per built-in skin and falls back to the vanilla chest definition (data pack skins and plain chests keep the vanilla look unless a resource pack adds a case).

## Powers (phase 1 = framework; phase 2 = four real powers, 0.2.0)
`power/BackpackPower`: `id()`, `accepts(ItemStack)` (which item activates it), `tickInterval()` (multiple of 10 ticks), `defaultConfig()`, `onActivate/tick/onDeactivate(PowerContext)`.
- Register with `PowerRegistry.register(power)` from your mod initializer. The power slot only accepts items some registered power accepts.
- `PowerTicker` runs only for **worn** backpacks, every 10 ticks per player: starts/stops the power matching the power slot, ticks it on its interval, stops it on take-off, death, disconnect and errors (a throwing power is stopped and logged, never crashes the tick).
- `PowerContext` = player, backpack stack, power item, `PowerState`, config JSON. `PowerState` is persistent state in the backpack (`getInt/setInt/...`, one sub-tag per power id, written immediately). `ctx.contents()` gives a safe `ItemContainerView` of the backpack.
- Config: each power gets a section in `config/lumenbackpacks.json` under `powers.<id>` with its defaults filled in; `PowerRegistry.configOf(power)` returns the merged values.
- `ExamplePower` + item `lumenbackpacks:power_core`: no effect, counts active seconds in its state. Copy it as a template.
- A power may keep nothing between calls except `PowerState`. The item decides the power (beacon-like), one item per power.
- Common to all powers: config key `enabled` (added by `PowerRegistry.defaultsOf`; false = the ticker treats the power as absent), and the player's own switch `PowerState` key `enabled` (`Powers.ENABLED`, missing = on; `PowerContext.enabled()`), set by the window's ON/OFF button (`PowerRequest` action 0, `BackpackAccess.powerAction`). `Powers.wornWith(player, power)` answers "is this power usable for this player right now" for powers that are not ticker-driven. `Opts` reads config values without throwing.
- `MagnetPower` (10 ticks): entities in `radius`, filtered by pickup delay, the reserved-for UUID (private vanilla field read through `ItemEntityAccessor`), own drops; items within 1.5 blocks go through `ItemEntity.playerTouch` (vanilla pickup, so nothing is created or removed by us), farther ones get a velocity towards the player. Never pulls what does not fit.
- `AutofeedPower` (20 ticks) + `FoodRules` (pure): candidates from `Powers.storageViews` (backpack, then its shulkers, through the API so an open window is the live container), filtered (FOOD + CONSUMABLE components, blacklist, no harmful status effects, no random teleport, golden apples opt-in), ordered by `prefer`, then `saturation`/`cheapest`/`slot`; `reserve` items are skipped when only one is left. One item is extracted (API, saved) and eaten with `ItemStack.finishUsingItem`; a returned or use-remainder stack goes to the player via `handleExtraItemsCreatedOnUse`. Cooldown and last meal live in `PowerState` (game time).
- `EnderChestPower`: no tick; `PowerRequest` action 1 and, in `Net`, `OpenRequest` with Shift held. `compat/EnderAccess` calls `compat/EnderChestBridge` (LumenEnderChest API, rules followed) only when that mod is loaded, else opens `player.getEnderChestInventory()` in a plain `ChestMenu`.
- `TotemPower`: no tick; `take`/`count` over `Powers.storageViews`. `compat/TotemBridge` registers a `TotemSource` with `LumenTotemRefill.register` from `Compat.init` on `SERVER_STARTING` (LumenTotemRefill rebuilds its source list in its own initializer, so registering at mod init could be wiped).
- Window sync: `BackpackMenu` has a `DataSlot` for the power's on/off switch (computed on the server from the stack, so it follows item swaps); the client menu exposes `powerItem()` and `powerOn()`. Buttons are plain, or LumenUI screen buttons (movable) when it is present.
- Power items are `ModItems.isPower(stack, kind)` checks (`BackpackPower.accepts`); the slot accepts only items some registered power accepts.
- Compile-time deps (`compileOnly` + `localRuntime` so `runServerTest` exercises them): jars in `libs/` (not committed) for LumenUI, LumenEnderChest, LumenTotemRefill.

## Container API (`api` package) for other mods
Server side only. Entry point `ItemContainers`:
```java
Optional<ItemContainerView> ItemContainers.viewOf(ItemStack stack);                // any registered container item (backpack, shulker box)
List<ItemContainerView>     ItemContainers.backpacksOf(ServerPlayer p);            // worn first, then carried
List<ItemContainerView>     ItemContainers.shulkersInBackpacks(ServerPlayer p);   // shulkers inside the player's backpacks
List<ItemContainerView>     ItemContainers.childrenOf(ItemContainerView parent);  // containers directly inside
void                        ItemContainers.register(ItemContainerProvider provider);
```
`ItemContainerView`: `kind()`, `owner()`, `size()`, `get(i)` (live stack), `canPlace(i, s)`, `set(i, s)` (throws if refused, saves), `commit()` (after changing live stacks), `stacks()` (live, in slot order), `find`, `count`, `insert` (returns remainder), `extract(filter, max)`, `children()`.
- Saving a shulker view also saves the backpack around it (the `afterCommit` chain), so `shulkersInBackpacks(p).get(0).insert(x)` is complete.
- If the player has that backpack open, the view wraps the **menu's live container**, so the API and the player's clicks cannot overwrite each other.
- Views are short lived (take, use, drop in the same tick). Backpack view `size()` is the **whole effective storage** (27..108), never just the window; it excludes the power and tool slots. `PowerContext.contents()` is the same view.
- Phase 3 integration plan (other mods are handled in parallel): TotemRefill adds its own shulker-in-backpack source (the Totem power here is separate and optional); AutoShulker/ChestToShulker/TidyUp use `backpacksOf` + `children` to treat backpack shulkers like inventory ones; TidyUp's Traveler's Backpack reflection compat can be replaced for this backpack by `BackpackMenu` (storage slots `0..storageSlots()-1`; the power and tool slots are the next two).

## Migration claim (`MigrationClaim`)
`<world>/lumenbackpacks/migration/<uuid>.nbt` (compressed NBT `{version:1, source, type, items:[ItemStack codec], claimed}`), claimed on `ServerPlayConnectionEvents.JOIN`. `claim(player, file, Delivery)`: validate (size cap 8 MB, <= 20000 items, version) -> decode (invalid items logged and skipped) -> `pack` (merge to real stack maxima, 108 stacks per backpack, anything holding a backpack goes loose) -> **mark claimed + atomic move** -> deliver (`deliver`: wear the first when nothing is worn and `claimEquip`, inventory, else an item entity at the feet) -> on a throw, un-mark. Never delivers twice, the file is kept as a backup. Audit line in the log with per-item totals.

The claim files are produced offline by `tools/travelers_migrate.py` (Traveler's Backpack converter, see `tools/TRAVELERS_MIGRATION.md`); `ServerTest` section 7 feeds the mod a claim made by that tool (`src/test/resources/migration/example-claim.nbt`).

## Client
Everything here is optional for players (`LumenBackpacksClient`): the S2C receivers (`skins_v3`, `opened_v3`), the model layer + render layer for the worn backpack, the key (`InputConstants.UNKNOWN`: unbound by default, a project rule for every Lumen mod), the mouse wheel scroll (`scroll_v3`, only sent when `ClientPlayNetworking.canSend`), the inventory buttons (open, W = wear/take off) and the Look button added to the announced chest window. No menu or screen is registered.
- LumenUI is **optional** (`recommends`). Everything that touches it goes through `UiBridge` (checks `isModLoaded("lumenui")`): buttons are LumenUI `ScreenButtons` (draggable, hideable) or plain; "Look" opens `SkinScreen` (a `LumenScreen` with name box + paged skin grid + previews) or, without LumenUI, cycles to the next skin (`BackpackLook` holds the skin/name in flight).
- Skin preview (`SkinPreview`) crops the back faces out of the skin texture. Layout of the texture: see `BackpackModel` and `art/make_textures.py`.

## Server config `config/lumenbackpacks.json`
`storageSlots` (27, 54, 81, 108; default 54; others are rounded), `claimEquip`, `powerSlot`, `toolSlot`, `rightClickEquips`, `defaultSkin`, `tooltipLines`, `powers.<id>.*`. Recipe is a data pack file (`data/lumenbackpacks/recipe/backpack.json`: leather ring, string, chest; result carries the components; override it with a data pack and keep the result components). Client config `config/lumenbackpacks-client.json`: `showInventoryButton`, `showWornBackpacks`.

## Testing
- `gradle test` (unit): `ItemsTest` (identification by custom_data, container round trip, nesting rules, recipe results equal to the code stacks, English fallbacks equal en_us, item definitions, no entries in the vanilla registries), `SkinListTest`, `ConfigTest`, `LayoutTest`, `ViewTest` (API default methods incl. random conservation), `LangTest`, `PowerOptsTest`. Plain tests need `McBootstrap` (items get the common components bound by hand because 26.3 binds them when a data pack loads).
- `gradle runServerTest` (headless, real server tick loop, detached `ServerPlayer`): no lumenbackpacks entries in the item/menu/component/block/block entity/entity registries nor in the dynamic registries; backpack is a chest with custom_data; recipe and fire/fuel guards; hopper recipe refused with a backpack; open/equip/take off by every path (right click in hand, right click on a block, toggleWear, `/backpack`, window button); window buttons (look, power switch, ender chest, wear) and inert fillers (shift-click, swap, clone, throw, placing items); nesting through shulker/bundle slots; powers (magnet, autofeed, totem source via LumenTotemRefill, ender chest); power bursts inside the fuzz; 8000-click fuzz (shift-click, swap, double-click, drag, clicks on fillers; per-item totals everywhere, write-through equality, no nesting, no filler leaks); death drop and keepInventory. No windowed tests.

## Pitfalls found while building (26.3)
- Menu types: do not register one. `ChestMenu` has a public constructor taking any `Container`; its constructor calls the overridable `addSlot`, which is how the plain slots are replaced.
- A vanilla client builds a plain `ChestMenu`: slot rules exist only on the server, so a refused click makes the client guess wrong and the server must resync (`broadcastFullState`).
- `ItemContainerContents.nonEmptyItems()` returns `ItemStackTemplate`, not `ItemStack`: use `copyInto(NonNullList)` / `nonEmptyItemCopyStream()` / `fromItems(list)`.
- Item components are bound when a data pack loads: `new ItemStack(item)` in a plain unit test needs `McBootstrap`.
- `DamageResistant` needs a registry `HolderSet`, so fire proofing is a mixin on `ItemStack.canBeHurtBy` instead.
- Fabric's resource reloader API is `ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id, listener)`.
- `AvatarRenderer.extractRenderState` erases to `Avatar`; mixin it with the full descriptor.
- A dropped item entity only exists if its chunk is loaded (the server test force-loads chunk 0,0).

## Not done / debt
Phase 3 integration in the other Lumen mods is done on their side through the API. A backpack hidden on the back is invisible to clients without the mod (by design). Custom models for data pack skins need a resource pack.
