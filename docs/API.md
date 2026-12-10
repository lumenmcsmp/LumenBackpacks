# LumenBackpacks API for other mods (0.16.0)

Server side only. Guard every reference with `FabricLoader.getInstance().isModLoaded("lumenbackpacks")` and keep it in one class.
Packages: `dev.lumenmc.backpacks` (data, layout, worn slot) and `dev.lumenmc.backpacks.api` (stable helpers).

## Slot indexes (layout 3)
`BackpackData.read(bag)` returns a fresh list of `BackpackLayout.TOTAL` (228) copies in the **logical** order below; `BackpackData.write(bag, list)` saves it.
Old backpacks (layouts 1 and 2) are converted by `read`.

| Index | Constant | What | Accepts |
|---|---|---|---|
| 0..215 | `STORAGE_MAX` = 216 | storage (effective size 27 x 1..8, `BackpackLayout.effectiveSize(bag)`) | anything that holds no backpack |
| 216 | `POWER_SLOT` (deprecated) | retired power slot of layout 2 | nothing |
| 217..219 | `TOOL_SLOT`, `BASE_TOOL_SLOTS` = 3 | tools 1..3 | `BackpackRules.isTool`, one item |
| 220..224 | `UPGRADE_SLOT`, `UPGRADE_SLOTS` = 5 | **retired in 0.14.0**: the five gem slots (`api.Upgrade#slot()`); powers are switches now | nothing |
| 225 | `ABILITY_SLOT` | ability (`ability.Ability`; `ability.Abilities.active(player)` says which one runs); unchanged in 0.14.0 | one item of an enabled ability |
| 226..227 | `EXTRA_TOOL_SLOT` | tools 4 and 5 (`BackpackLayout.toolSlot(n)`) | `BackpackRules.isTool`, one item |

Since 0.16.0 the indexes above are **logical**; the saved `minecraft:container` keeps the order of 0.15 (storage 0..107, fixed slots 108..119) and stores the added storage 108..215 at 120..227 (`BackpackLayout.savedIndex(i)` / `logicalIndex(s)`), so nothing already saved moved. Code that reads the raw component must convert; `BackpackData.read/write` already do. The retired slots (216 and 220..224) are emptied by `read`: an old power gem is
deleted (see "Old gems" below) and any other item is moved to the first free storage slot (or stays when the storage is full; the
powers page of the window gives it back).

`BackpackRules.canPlace(index, stack)` is the single rule. If you write a backpack's slots yourself, also respect the size cap:
`BackpackSize.fits(BackpackData.read(bag), index, stack)` (the container views below already do).

Constants are inlined by the Java compiler: recompile against 0.5.0, and stop using the old index 108 as "the power" (it is a storage slot now).

## Powers (switches, 0.14.0)
Powers have no item any more (abilities still do): each power is a per-player switch stored in the backpack's `custom_data`
(`lumenbackpacks_state`, one sub-tag per id, only the ON state is stored: everything starts OFF).
```java
EnumSet<Upgrade> Backpacks.upgrades(ItemStack bag);              // the powers switched ON (whether the server allows them or not)
boolean          Backpacks.isActive(ServerPlayer p, Upgrade u);  // worn + server config + the player's switch
boolean          Powers.isOn(ItemStack bag, Identifier id);      // id = Upgrade.id()
void             Powers.setOn(ItemStack bag, Identifier id, boolean on);
Ability          Abilities.active(ServerPlayer p);               // the ability of slot 117 (worn backpack), or null
List<ItemStack>  Backpacks.tools(ItemStack bag);                 // copies of the 5 tool slots, empties included
Upgrade.slot() (retired slot number), kind(), id(), icon(), Upgrade.atSlot(index)
Set<Identifier>  PowerTicker.activePowers(ServerPlayer p);       // what is running right now
```
Removed: `ModItems.power(..)`, `ModItems.isPower(..)`, `ModItems.POWER_*`, `Upgrade.accepts/of`, `BackpackData.upgradeItem`, `BackpackPower.accepts`, `PowerRegistry.forItem`, `PowerContext.powerItem`. Third-party powers
registered through `PowerRegistry.register` now run when the player's switch for their id is on (`Powers.setOn(bag, id, true)`).

## Old gems
`Gems.isGem(stack)` recognises an old power gem (custom_data `{lumenbackpacks:"power_<kind>"}`); `Gems.legacy(kind)` builds one (tests
only). `Gems.cleanInside(stack)` / `cleanList` / `cleanContainer` remove gems at any depth (shulker boxes, bundles, backpacks) and keep
every other item in its own slot. `BackpackData.read` already does it; `GemSweep` does it for players, containers in loaded chunks and
items on the ground. Do not give gems to players: they are deleted.

## AutoSwitch exchanges
While AutoSwitch has a backpack tool in a player's hand, that tool slot holds what they had in the hand. Window clicks, saves,
deaths and `ItemContainers` storage views are already safe. A mod that moves a player's **hotbar** items on its own (sorting or
restocking from a payload or tick) should first call `dev.lumenmc.backpacks.power.AutoSwitch.restore(player)`; if it reads or writes a
backpack's tool slots, `BackpackData.swap(bag)` is non-empty while an exchange is pending.

## One backpack per player
```java
int             Backpacks.count(Player p);   // worn + inventory + offhand + armor + cursor + crafting grid / anvil / trade inputs
List<ItemStack> Backpacks.held(Player p);    // those live stacks
boolean         Backpacks.mayAcquire(Player p, ItemStack incoming, ItemStack... leaving);
void            Backpacks.refused(ServerPlayer p);   // the throttled "only one backpack" message
boolean         Backpacks.isOwnSlot(Player p, AbstractContainerMenu menu, Slot slot);
```
- `mayAcquire` is true for non backpacks, for a stack the player already has (same instance) and when they have no other.
  `leaving` = stacks that go away in the same move.
- Already enforced: `Inventory.add` (returns false, stack untouched: handle it like a full inventory) and vanilla window clicks.
- **Not** enforced, ask first: `Inventory.setItem`, writing slots yourself, `moveItemStackTo` / `quickMoveStack` called by your
  own code, `WornBackpack.set`. `placeItemBackInInventory` is only for handing players their own items back: it never refuses.
- Players may already have several (from before, creative, `/item`): never delete one.

Recovering something that holds a backpack (a grave):
```java
if (!Backpacks.mayAcquire(player, bag)) { /* leave it where it is */ Backpacks.refused(player); }
else if (!WornBackpack.has(player)) WornBackpack.set(player, bag);
else player.getInventory().add(bag);
```

## Contents
`ItemContainers.backpacksOf(player)` (worn first), `shulkersInBackpacks(player)`, `viewOf(stack)`, `childrenOf(view)`. A backpack
view covers the whole effective storage only (no tool or retired slots). See [ARCHITECTURE.md](ARCHITECTURE.md).

## Window
`BackpackMenu extends ChestMenu`. `visibleStorageSlots()` menu slots, then the control row (`BackpackView.C_*`). `page()` is 0
(storage), 1 (powers: the switches) or 2 (filters); on pages 1 and 2 the top rows are not storage. `Slot.getContainerSlot()` gives the layout index of a real slot,
1000+ for buttons. Button items carry `custom_data` key `lumenbackpacks_ui`; every row with buttons has at least one (inventory
mods use it to leave the row alone), keep it that way.
