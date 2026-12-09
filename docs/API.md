# LumenBackpacks API for other mods (0.6.0)

Server side only. Guard every reference with `FabricLoader.getInstance().isModLoaded("lumenbackpacks")` and keep it in one class.
Packages: `dev.lumenmc.backpacks` (data, layout, worn slot) and `dev.lumenmc.backpacks.api` (stable helpers).

## Slot indexes (layout 3)
`BackpackData.read(bag)` returns a fresh list of `BackpackLayout.TOTAL` (118) copies; `BackpackData.write(bag, list)` saves it.
Old backpacks (layouts 1 and 2) are converted by `read`.

| Index | Constant | What | Accepts |
|---|---|---|---|
| 0..107 | `STORAGE_MAX` = 108 | storage (effective size 27/54/81/108, `BackpackLayout.effectiveSize(bag)`) | anything that holds no backpack |
| 108 | `POWER_SLOT` (deprecated) | retired power slot of layout 2: normally empty | nothing |
| 109..111 | `TOOL_SLOT`, `TOOL_SLOTS` = 3 | tools | `BackpackRules.isTool`, one item |
| 112..116 | `UPGRADE_SLOT`, `UPGRADE_SLOTS` = 5 | magnet, autofeed, totem, enderchest, autoswitch (`api.Upgrade` order) | only its own item |
| 117 | `ABILITY_SLOT` | ability (0.7.0, `ability.Ability`; `ability.Abilities.active(player)` says which one runs) | one item of an enabled ability |

`BackpackRules.canPlace(index, stack)` is the single rule. If you write a backpack's slots yourself, also respect the size cap:
`BackpackSize.fits(BackpackData.read(bag), index, stack)` (the container views below already do).

Constants are inlined by the Java compiler: recompile against 0.5.0, and stop using index 108 as "the power".

## Upgrades
```java
EnumSet<Upgrade> Backpacks.upgrades(ItemStack bag);              // installed, switched on or not
boolean          Backpacks.isActive(ServerPlayer p, Upgrade u);  // worn + installed + server config + the player's switch
ItemStack        BackpackData.upgradeItem(ItemStack bag, Upgrade u);
List<ItemStack>  Backpacks.tools(ItemStack bag);                 // copies of the 3 tool slots, empties included
Upgrade.slot(), kind(), id(), accepts(stack), Upgrade.of(stack), Upgrade.atSlot(index)
Set<Identifier>  PowerTicker.activePowers(ServerPlayer p);       // what is running right now
```
Items are vanilla items with `custom_data` `{lumenbackpacks:"power_<kind>"}`; autoswitch is a popped chorus fruit.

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
view covers the whole effective storage only (no tool, upgrade or ability slots). See [ARCHITECTURE.md](ARCHITECTURE.md).

## Window
`BackpackMenu extends ChestMenu`. `visibleStorageSlots()` menu slots, then the control row (`BackpackView.C_*`). `page()` is 0
(storage) or 1 (upgrades); on page 1 the top rows are not storage. `Slot.getContainerSlot()` gives the layout index of a real slot,
1000+ for buttons. Button items carry `custom_data` key `lumenbackpacks_ui`; every row with buttons has at least one (inventory
mods use it to leave the row alone), keep it that way.
