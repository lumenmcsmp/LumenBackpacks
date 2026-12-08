# LumenBackpacks architecture

Fabric, Minecraft 26.3 (Mojang names), Java 25. Package root `dev.lumenmc.backpacks`. Built from scratch (not a fork of Traveler's Backpack).
This file is the map for later phases (powers, compat). Read "Invariants" before changing anything that touches item storage.

## What a backpack is
- **One item**, `lumenbackpacks:backpack` (stack size 1, fire resistant so lava/fire cannot destroy the item entity). It has no variants: the look is a **skin** stored in a component.
- **Contents live in the item**, component `lumenbackpacks:contents` (an `ItemContainerContents`, network-synced so the tooltip can summarise it).
  One fixed slot list, `BackpackLayout`: `0..53` storage (up to 6 rows), `54` power slot, `55` tool slot. Rows shown come from the config (default 3); items in hidden rows are
  still shown (`effectiveRows`), so lowering `rows` never loses anything.
- Other components: `lumenbackpacks:skin` (Identifier), `lumenbackpacks:power_state` (CompoundTag, server only, one sub-tag per power), vanilla `custom_name`.

## Where it is worn (decision)
The backpack is **worn in a player data attachment** (`WornBackpack`, Fabric Data Attachment API), not in a vanilla equipment slot.
- It never competes with armor, an elytra or the offhand, and needs no Trinkets/Accessories-style mod.
- Vanilla `EquipmentSlot.BODY` was rejected: players do not use it, equipment layers only render the asset types vanilla defines (no custom back model), and the sync packet rules for BODY on players are not designed for it.
- Persistence: the full stack is saved with the player. Sync: everyone near the player receives only a *light copy* (skin id), enough to render; contents never leave the server except to the owner's open menu.
- Rendering: a `RenderLayer` (`client/BackpackLayer`) registered through Fabric's `LivingEntityRenderLayerRegistrationCallback`. Because layers only see the render state, `AvatarRendererMixin` copies the texture id into the state (`RenderStateDataKey`). The model (`BackpackModel`) is built on the player model's body part, so it follows sneaking like the cape. It is moved out 1 px over chest armor and 2 px over an elytra.
- Death: `BackpackEvents.onDeath` drops the worn backpack as an ordinary item entity with all its contents unless `keepInventory` is on (checked with the game rule); if the entity cannot be added it stays worn. A carried backpack drops with the rest of the inventory (vanilla). `COPY_FROM` carries a worn backpack to the new player object (End portal, keepInventory).
- A backpack carried in the inventory works too (open with right click). The key and the inventory button open the worn one, else the first carried.

## Opening and editing (server authoritative)
```
client: key / button / right click ──> OpenRequest (open_v2)           ──> BackpackAccess.openPreferred
client: screen "Wear/Take off"      ──> WearRequest (wear_v2)           ──> BackpackAccess.toggleWear (acts on the OPEN menu, then reopens)
client: skin screen                 ──> AppearanceRequest (appearance_v2) ──> BackpackAccess.setAppearance (validates skin, trims name)
```
All payload ids end in `_v2`; bump the suffix if a field is ever added so old clients go inert.
- `BackpackRef` says where the stack is (`InSlot(0..40)` or `Worn`). `BackpackAccess.open` builds a `StackContainer` over that exact stack instance and an `ExtendedMenuProvider<OpenData>`; `OpenData` (rows, slots, worn flag, skin, name) is the client's only extra input.
- `BackpackMenu` (`ExtendedMenuType`): storage slots, tool, power, then the player's 36 slots. A `Slot` subclass applies `BackpackRules`; the inventory slot holding the open backpack is frozen (cannot be picked, placed or swapped).
- `stillValid` re-checks every tick that the live stack is still the same instance the menu opened, so a backpack that moved or vanished closes the menu.

## Invariants (never break these)
1. **Write-through.** `StackContainer` writes the stack on *every* `setChanged`, never only on close. A crash, a kick or a forced close cannot lose or duplicate anything. `BackpackMenu.removed` saves once more as belt and braces.
2. **Same instance.** Wearing / taking off / opening moves the same `ItemStack` object; nothing is copied (no duplication window).
3. **No backpack inside a backpack.** `BackpackRules.canPlace` for storage slots; `BackpackItem.canFitInsideContainerItems()` is false so shulkers and bundles refuse it too. Shulker boxes ARE allowed inside a backpack (a requirement); they are never emptied by this mod.
4. **The API never creates or destroys items** (`insert` returns the remainder, `extract` returns exactly what left).
5. Tests that enforce this: the fuzz in `ServerTest` (8000 random clicks incl. shift-click, swap, double-click, drag; checks per-item totals everywhere, write-through equality and "no nesting") and `ViewTest`.

## Skins
A skin is an entry of the synced data pack registry `lumenbackpacks:skin` (`skin/Skins`, registered with `DynamicRegistries.registerSynced`): file `data/<ns>/lumenbackpacks/skin/<name>.json`
```json
{ "color": -10000000, "order": 10, "texture": "ns:textures/entity/backpack/x.png", "name": "Optional literal name" }
```
Only `color` and `order` are needed; the texture defaults to `<ns>:textures/entity/backpack/<name>.png` and the name to the lang key `lumenbackpacks.skin.<ns>.<name>`. The server's data packs decide the list; clients get it through registry sync (textures come from a resource pack or the mod).
`SkinList` (pure) orders by `order` then id and resolves/cycles. A backpack whose skin vanished falls back to `config.defaultSkin`, then the first skin. Eight built-ins are generated by `art/make_textures.py` from palettes (it also writes the item model, icons and skin JSON).
Item icon: `items/backpack.json` is a `select` on the component `lumenbackpacks:skin` with one case per built-in skin (data pack skins show the default icon).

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
- Views are short lived (take, use, drop in the same tick). Backpack view `size()` is the visible storage (rows*9), it excludes the power and tool slots.
- Phase 3 integration plan (other mods are handled in parallel): TotemRefill adds its own shulker-in-backpack source (the Totem power here is separate and optional); AutoShulker/ChestToShulker/TidyUp use `backpacksOf` + `children` to treat backpack shulkers like inventory ones; TidyUp's Traveler's Backpack reflection compat can be replaced for this backpack by `BackpackMenu` (storage slots `0..storageSlots()-1`; the power and tool slots are the next two).

## Client
`LumenBackpacksClient`: menu screen registration, model layer + render layer, key (no default key; pick one in Controls), inventory button.
- `BackpackScreen`: plain rectangles in the vanilla look (no GUI texture to maintain), "Look" and "Wear/Take off" buttons to the right of the window, ghost icons in empty tool/power slots.
- LumenUI is **optional** (`recommends`). Everything that touches it goes through `UiBridge` (checks `isModLoaded("lumenui")`): the inventory button is a LumenUI `ScreenButtons` button (draggable, hideable) or a plain one; "Look" opens `SkinScreen` (a `LumenScreen` with name box + paged skin grid + previews) or, without LumenUI, cycles to the next skin.
- Skin preview (`SkinPreview`) crops the back faces out of the skin texture, so it needs no extra art. Layout of the texture: see `BackpackModel` and `art/make_textures.py`.

## Server config `config/lumenbackpacks.json`
`rows` (1-6, default 3), `powerSlot`, `toolSlot`, `sneakUseEquips`, `defaultSkin`, `tooltipLines`, `powers.<id>.*`. Recipe is a data pack file (`data/lumenbackpacks/recipe/backpack.json`: leather ring, string, chest; override it with a data pack). Client config `config/lumenbackpacks-client.json`: `showInventoryButton`, `showWornBackpacks`.

## Testing
- `gradle test` (unit): `SkinListTest`, `ConfigTest`, `LayoutTest`, `ViewTest` (API default methods incl. random conservation), `LangTest` (keys, placeholders, every built-in skin has names + textures). Plain tests need `McBootstrap` (items get the common components bound by hand because 26.3 binds them when a data pack loads).
- `gradle runServerTest` (headless, real server tick loop, detached `ServerPlayer`): open/equip/take off, shift-click, nesting refusal, locked slot, shulker inside, power slot rules, container API through a live menu, power lifecycle and persistent state, the four real powers (magnet, autofeed, totem source via LumenTotemRefill, ender chest, window switch), power bursts inside the fuzz with item-conservation checks, skins and names, 8000-click fuzz, death drop with contents. No windowed tests.

## Pitfalls found while building (26.3)
- Menu types need `ExtendedMenuType` (the vanilla constructor is private); screens register with `MenuScreens.register` (made accessible by Fabric's class tweaker).
- `ItemContainerContents.nonEmptyItems()` returns `ItemStackTemplate`, not `ItemStack`: use `copyInto(NonNullList)` / `nonEmptyItemCopyStream()` / `fromItems(list)`.
- Item components are bound when a data pack loads: `new ItemStack(item)` in a plain unit test needs `McBootstrap`.
- Items need `Item.Properties.setId(ResourceKey)` before construction; creative tab hooks are `CreativeModeTabEvents`.
- `AvatarRenderer.extractRenderState` erases to `Avatar`; mixin it with the full descriptor.
- A dropped item entity only exists if its chunk is loaded (the server test force-loads chunk 0,0).

## Not done / debt
See CHANGELOG ("Next") and the README. Phase 3: integration in TotemRefill, AutoShulker, ChestToShulker, TidyUp, LumenGraves (graves must also collect the worn backpack: it is not in the inventory list).
