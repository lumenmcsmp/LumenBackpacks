LumenBackpacks
==============

![LumenBackpacks](docs/thumbnail.png)

**Report issues to:** https://github.com/lumenmcsmp/LumenBackpacks/issues

One backpack, many skins. Wear it on your back, open it with a key or a button, keep your shulker boxes in it.

**No client mod needed.** The mod registers no items, menus or components: the backpack is a vanilla chest and its window is a vanilla chest window, so vanilla clients and Fabric clients without the mod join and play normally. With the mod installed on the client you also get the custom look (icons, the backpack on your back, the skin picker). See "Compatibility: clients without the mod" (Compatibilidad: clientes sin mod).

- **One item, many looks.** Open the backpack, press **Look**, pick a skin (17 built in: 8 colours plus dragon, enderman, fox, netherite, creeper, bee, wolf, warden and bat; only cosmetic) and optionally give it a name. The skin shows on your back for everyone.
- **Wear it:** right click with it in hand (when the back slot is free; Shift + right click opens it instead, and with a backpack already worn right click opens the carried one). It goes in its own back slot, so it does not compete with armor, an elytra or the offhand. Also the **wear button** in its window and, with the mod, a **W** button next to the inventory.
- **Opens with** right click (see above), `/lumen backpack` (opens the worn one, or the first carried; `/lumen backpack wear`, `/lumen backpack takeoff`), and, with the mod, a key (Controls > LumenBackpacks, **unbound by default**: no mod of ours claims a default key, pick one yourself) or the backpack button next to your inventory.
- **Inside:** 27 to 216 slots of storage, in steps of 27 (server config `storageSlots`, default 162 = 27 x 6, maximum 216 = 27 x 8; the window shows 5 rows and scrolls), **5 tool slots**, **switches for the 5 powers** (no items, see Powers) and an **ability slot** (see Abilities). Shulker boxes go inside and keep working; backpacks never go inside backpacks, shulkers or bundles (not even a shulker that holds a backpack).
- **Removing a mod:** items of a removed mod that sit inside a backpack disappear (as in a shulker box); the backpack and everything else stay. Back up the world first.
- **Data limit:** a backpack holds at most 1 MB of item data. Normal items never get close (108 shulkers of enchanted tools are about 0.12 MB, so even 216 slots stay far under it); hundreds of custom heads or long books are refused.
- **One per player** (see below).
- **Safe:** every change is saved on the spot, nothing is ever lost or duplicated. If you die the worn backpack drops as an item with everything in it (an item that fire, cactus and explosions cannot destroy, though it despawns like any drop; `keepInventory` is respected).
- **Tooltip** (item lore, rebuilt on every change) lists the biggest item totals, the powers that are on and the ability.
- **Recipe:** 6 leather, 1 string, 1 chest (data pack file `data/lumenbackpacks/recipe/backpack.json`, replace it freely).
- Translations: en_us, es_ar (server messages follow the player's game language).

## One backpack per player
A player can only get **one** backpack: worn, or in the inventory, offhand or cursor. A second one stays where it was (on the ground, in the chest, in the crafting result without using the ingredients) with a message. This covers pickup, clicks, shift-click, number keys, offhand swap, crafting, armor stands, allays, shelves, the magnet, `Inventory.add` (so `/give` and other mods too) and migration claims.
- Nothing is ever deleted. Players who already have several keep them all and can move, store or drop them; they just cannot get more.
- Swapping yours for the one in a chest is fine, and so is renaming it in an anvil.
- `/give` with a backpack to someone who has one drops it at their feet, reserved for them (vanilla behaviour for anything that does not fit; it despawns after 5 minutes like any drop).
- Creative is not fully restricted: the creative inventory screen and `/item replace` write slots directly and can create a second one. Pickup and clicks in chests are limited in creative too.

## Save in backpack, Void and filters
Both work with the **worn** backpack only, for survival players, and have a switch per player (kept on the backpack) and one in the server config.
- **Save in backpack** (on by default): what does not fit your inventory goes into the backpack. Order: a shulker box inside it that already holds that item, then the backpack's own slots (merging first), then any other shulker box inside. It only inserts: shulker boxes are never emptied, no backpack ever goes inside, and the 1 MB size cap is respected. LumenAutoShulker (inventory shulkers) runs first. The magnet also pulls what the backpack can take.
- **Void** (off by default): an item you pick up whose type is on your Void list is discarded. No trash can, nothing is kept. An empty list never discards anything, not even as a black list.
- **Filters page**: open it with a right click on the book of the control row (or the hopper button on the powers page). Each function has its switch (green ON / red OFF), a white/black list button and ghost item slots: click with an item on the cursor to add its type, click with an empty cursor to remove it. Ghosts are vanilla items marked in `custom_data` and can never be taken out. The lists live in the backpack's `custom_data`.

## Backpack bucket and tanks
The backpack carries two tanks, **water** and **lava**, 64 sources each (`bucket.capacity` in the config). Water has **two tanks** by default (`bucket.waterTanks: 2`, so 128 sources of water; set it to 1 for 64; lava is always one tank). They are used through the **Backpack Bucket**, a vanilla bucket with data, so players without the mod see a renamed bucket.
- **Recipe:** 2 iron ingots, 2 leather, 1 bucket, 1 ender pearl (`data/lumenbackpacks/recipe/backpack_bucket.json`).
- **Right click on a water or lava source:** picks it up into the matching tank (1 source = 1 use). A full tank refuses.
- **Right click anywhere else:** places one source of the bucket's mode and uses one up. An empty tank does nothing: pick up a source to refill it.
- **Shift + right click:** switches the mode between water and lava (picking up the other liquid switches it too).
- It draws from the **worn** backpack, or the first one you carry. The tooltip of the backpack shows both tanks; the bucket's shows the mode and its tank. Creative players place without using the tank (`bucket.creativeFree`).
- The bucket cannot milk a cow, be used on a cauldron or be eaten by a dispenser (each would turn it into a plain bucket), and, like the backpack, survives fire and lava as a dropped item. `bucket.enabled` switches the whole thing off.

## Wide window
With the mod on the client (and the server not turning it off with `wideWindow: false`), the backpack opens as its own screen: all storage rows at once, **18 columns x 9 rows** by default (162 slots fit exactly; 216 slots use 12 rows and scroll when the screen is short), the control buttons grouped in a column at the right (look and wear / tools / capacity, pages, ender chest), a capacity bar (percentage in use, green / amber / red, with a "full" notice) under the grid and the page name next to the title. The look is the light vanilla inventory one; empty tool slots show a faint tool icon. With a server on 0.13+ all **five** tool slots are in the control column. If your screen is too short for every row, only the rows that fit show and the mouse wheel scrolls them. Change it in `config/lumenbackpacks-client.json`: `wideWindow` (`false` = the scrolling chest), `wideColumns` (6 to 18, default 18), `wideRows` (default 9); if the rows or your screen height do not hold the whole backpack, more columns are used. Players without the mod see the vanilla scrolling chest window, unchanged.

## Tool belt wheel
With the mod on the client: assign **Tool belt wheel** in Controls (no default key), hold it, move the mouse towards one of the five tool slots and release. The tool goes to your main hand and what you held waits in that slot. The server validates it (worn backpack, tool slots on, no window open). Without the mod, AutoSwitch picks tools for you as before.

## Hide the backpack
On the powers page (worn backpack), the **ender pearl / eye** button, or `/lumen backpack hide`, hides the worn backpack from your back (you and everybody else stop seeing it) without taking it off: powers, abilities and contents keep working. Click again to show it. Client-only alternative: `showWornBackpacks` in `lumenbackpacks-client.json` hides every backpack on your own screen.

## Portable workstations
On the powers page (third row, left) there are three buttons: **crafting table**, **stonecutter** and **furnace** (vanilla items, so they also show for players without the mod). Each opens the vanilla window anywhere. What you leave in the crafting grid or the stonecutter comes back to you when you close it. The furnace is a real furnace that lives in the backpack: it smelts while its window is open and, when you open it again, the time that passed is played back (up to 30 minutes). Its items and progress are saved on the backpack. Config: `workstations` (`craftingTable`, `stonecutter`, `furnace`, all `true`).

## Straw bed button
On the **powers page**, top left, there is a straw bed button (a vanilla straw bed item, so it also shows for players without the mod; it needs `powerSlot`). Click it and a vanilla **straw bed** is laid on free ground next to you (facing first, two free blocks in a row on solid floor; it never replaces or breaks a block) and you go to sleep with the game's own bed code: night or thunderstorm only, no monsters near, not too far, Overworld only (elsewhere it vanishes). It does **not** move your respawn point, does not count for villagers, gives no advancement and is never an item. The bed disappears when you get up, the night passes or you leave it. Safety net: every bed is written to `<world>/lumenbackpacks/strawbeds.json` before it is placed and removed from there when its blocks are gone; on death, disconnect, being moved away, server stop or start, and when its chunk loads, anything left is removed (only blocks that are still a straw bed; anything else on those spots is left alone). Refused in adventure and spectator mode, near the spawn protection and outside the world border. Config: `strawBed` (see Server config).

## Powers
Open the backpack and press **Powers** (the book): one switch per power, all **OFF** until you turn them on. No item is needed (since 0.14.0 the power gems are gone). All five can run at the same time on a **worn** backpack (never from a carried one). A switch is the power's icon (vanilla item): a glint and a green **ON** when it is on, a red **OFF** when it is not; click it to flip it. The switches live in the backpack's `custom_data` (they move with it, like Save and Void). **Back** returns to the storage. The server can turn a power off for everybody (`powers.<id>.enabled`, the switch then shows a barrier). Every power has its own config section (`powers.<id>`), starting with `enabled`. Tooltips and names are in es_ar and en_us (the server picks Spanish or English for players without the mod).

| Power | What it does |
|---|---|
| Magnet | Pulls dropped items within 6 blocks to you; they go to your inventory with the normal pickup (respects pickup delay and who an item is reserved for, ignores what you threw yourself, never pulls what does not fit) |
| Autofeed | Whenever you are not full, eats one food item (the best that fits the missing hunger, else the smallest) from the backpack and its shulker boxes with the vanilla eating code (effects, remainders like bowls). Never eats pufferfish, spider eyes, rotten flesh, chorus fruit or anything with bad effects; golden apples only if enabled; can reserve the last of chosen foods |
| Totem | After a totem saves you, the next one goes to your **offhand** (only if it is empty): from your inventory, the shulker boxes in it, the backpack and the shulker boxes in the backpack. Stacks of boxes are left alone |
| Ender Chest | Button **Ender chest** in the backpack window (a vanilla ender chest item) and **Shift + the open key** open your own ender chest (follows LumenEnderChest's rules when that mod is installed) |
| AutoSwitch | Puts the best tool (mining) or sword/axe (attacking) of your hotbar and the **5 tool slots** in your hand, and puts things back when you stop (see AutoSwitch) |

**The old gems are gone (0.14.0).** The power items of 0.13 and older no longer exist: no item, no recipe, no model, no texture. Any old gem found anywhere (the old power slots of a backpack, inventory, cursor, ender chest, chests and other containers, shulker boxes and bundles, backpacks inside any of them, items on the ground) is **deleted silently** and nothing else is touched: a container with gems loses only the gems, every other item stays in its own slot. Players are checked when they join and twice a second; a container is checked when its chunk loads and when a player opens it. Old backpacks keep the same saved layout (120 slots, no index moved); the retired slots accept nothing. The ability slot (117) is NOT retired and is untouched. Old on/off states are not kept: everything starts off.

Optional: LumenEnderChest. The totem power needs no other mod; with the standalone LumenTotemRefill also installed nothing is refilled twice (both only fill an empty offhand).

Options (all in `config/lumenbackpacks.json`, under `powers`):
- `lumenbackpacks:magnet`: `radius` (6), `maxItems` per pass (24), `pullSpeed` (0.5), `ignoreOwnDrops` (true), `pauseWhenSneaking` (false).
- `lumenbackpacks:autofeed`: `hungerThreshold` (19), `cooldownSeconds` (3), `order` (`saturation` | `cheapest` | `slot`), `prefer` (item ids eaten first), `blacklist`, `reserve` (never eat the last one), `allowGoldenApples` (false), `useShulkers` (true), `message` (false).
- `lumenbackpacks:enderchest`: `button` (true), `shiftKey` (true), `useEnderChestMod` (true).
- `lumenbackpacks:totem`: `useShulkers` (true), `looseFirst` (true; false = shulker boxes first), `notify` (true).
- `lumenbackpacks:autoswitch`: `blocks` (true), `weapons` (true), `returnToPrevious` (true), `returnDelayTicks` (30), `minDurability` (5), `preferSilkTouchAndFortune` (true), `pauseWhenSneaking` (false).

## Abilities
The powers page also has the **ability slot**: leave ONE of these items in it and wear the backpack. The item stays there (it is not used up) and you get it back by taking it out. Only a **worn** backpack gives its ability, one at a time. Shift-click puts the item there only while the powers page is shown. (Abilities are NOT switches: they work as in 0.13.)

| Item (default) | Ability | What it does |
|---|---|---|
| Sweet berries | Fox | Speed II |
| Spider eye | Spider | Climb walls by walking into them (**needs the mod on your game**); sliding down is not a fall |
| Blaze rod | Blaze | No fall damage; small fireballs that hit you vanish |
| Golden carrot | Bat | Night Vision |
| Glow ink sac | Squid | Water Breathing, and Night Vision while in water |
| Magma cream | Magma cube | Fire Resistance |
| Block of quartz | Quartz | Haste I |
| Eye of ender | Enderman | +1 block of reach (blocks and mobs) |
| Block of lapis | Lapis | 15% chance that an XP orb gives double (only what is left after Mending; commands are not affected) |
| Dragon's breath | Dragon | Regeneration I and Strength I |
| Sculk catalyst | Warden | +2 hearts (they come empty); what you hit in melee gets Slowness II for 2 s |

Nothing is permanent: the effects are short and renewed, and they end when the item or the backpack comes off, on death and on leaving. Effects from potions, beacons or commands are never removed or weakened. After logging in again the Warden hearts come back empty. Config: `abilities.<fox|spider|...>` with `enabled`, `item` and, where it applies, `extraReach`, `chance`, `extraHealth`, `slownessSeconds`.

## AutoSwitch
- **Mining:** it switches only to something better than what you hold: first what gets the drops, then Silk Touch / Fortune on the blocks of the tags `lumenbackpacks:autoswitch_silk` / `autoswitch_fortune` (data packs can edit them), then speed (Efficiency included). **Attacking:** the sword or axe with the most damage per second against that mob. A mace, trident or spear in hand is never swapped away; nor is a totem.
- A **hotbar** tool is selected; a **backpack** tool is exchanged with the held item, which waits in that tool slot until you stop. The exchange is undone before you change slot, open or click any window, take the backpack off, die, leave, or the player is saved, so nothing can be lost or duplicated, crash included.
- Not in creative or spectator. A full inventory with the borrowed tool gone leaves the held item in the tool slot (take it from the window).

**Limits (the server decides, the client only sees the result):**
- The switch reaches your game one round trip later; a vanilla client restarts the dig with the new item, so with high ping the first block feels slower, and a block may flicker back once.
- Opening your own inventory is invisible to the server: you may see the borrowed tool there for a moment; the first click puts things back (and acts on what is really there).
- Dropping (Q) or offhand swap (F) act on the borrowed tool you see; what you held comes back by itself.
- The hit that triggers a weapon switch uses the new weapon's damage; the attack cooldown restarts from the next tick, like a manual switch.
- Instantly breaking blocks never switch.

## Needs
Fabric, Minecraft 26.3, Fabric API on the **server**. The client needs nothing: see below. [LumenUI](https://github.com/lumenmcsmp/LumenUI) is optional on the client: with it the skin picker is a nice screen and the inventory buttons can be moved or hidden.

## Compatibility: clients without the mod (Compatibilidad: clientes sin mod)
Nothing is registered (no Item, MenuType, DataComponentType, block, block entity or entity), no data pack registry is synced, and the optional channels are only used with clients that declare them. A vanilla client and a Fabric client without the mod can join and use everything:

| What | With the mod on the client | Without it |
|---|---|---|
| Backpack item | custom icon per skin, name and tooltip in your language | a **chest** named "Backpack" with a lore summary of what is inside (English text; Spanish text comes only from the mod's lang file) |
| Window | the same chest window plus a **Look** button (skin picker, name) to its right | the vanilla chest window: up to 5 storage rows, then a **control row** at the bottom (scroll with its up/down buttons) |
| Control row | same | look (click: next skin, right click: previous), wear / take off, **one scroll button** (click: a row down, right click: a row up, Shift-click: the end), **5 tool slots**, **Powers** / Back (right click on Back: the other page). The powers page holds the switches, the ability slot, the straw bed button and the ender chest button. Labels follow the player's game language (the server picks English or Spanish). `fiveToolRow: false` brings back the 0.12 row (3 tools, scroll up / down, ender in the row) |
| Scrolling | mouse wheel over the window (`scroll_v3`, validated and rate limited by the server), plus the buttons | the control row buttons |
| On your back | the skin model, for you and others | nothing is drawn (it is a chest in a hidden slot) |
| Key / inventory buttons | yes | no: use right click with the item in hand, or `/lumen backpack` |

Things the server does so the chest does not behave like a chest: placing it is cancelled (right click on a block wears/opens it), vanilla recipes never match it (a hopper recipe would eat the contents), it is not furnace fuel, as a dropped item it survives fire, lava, cactus, explosions and lightning, donkeys, mules and llamas do not take it as their chest (nor does a dispenser put it on them), and shulker boxes (also through hoppers) and bundles refuse it. A vanilla client may show a chest ghost for a moment when right clicking a block; the server corrects it.

## Server config
`config/lumenbackpacks.json`, read when the server starts:

| Option | Default | Meaning |
|---|---|---|
| `storageSlots` | `162` | Storage slots per backpack: any multiple of 27 up to 216 (27 x 8). Anything else is rounded to the nearest valid value (logged). A backpack never shrinks below what its items need: lowering this never trims a full backpack, raising it grows the existing ones |
| `claimEquip` | `true` | A migration claim (see below) wears the first delivered backpack when the player wears none |
| `powerSlot` | `true` | Show the powers page (switches of the powers and abilities) |
| `toolSlot` | `true` | Show the tool slots |
| `rightClickEquips` | `true` | Right click with the backpack in hand wears it (when the back slot is free); Shift + right click opens it. `false` flips both |
| `defaultSkin` | `lumenbackpacks:forest` | Skin for backpacks that never picked one |
| `tooltipLines` | `5` | Item lines in the tooltip |
| `workstations` | `craftingTable`, `stonecutter`, `furnace` | Portable workstation buttons of the powers page (all `true`) |
| `strawBed` | see below | Straw bed button: `enabled` (`true`), `cooldownSeconds` (`10`, per player), `requireHayBale` (`false`; when `true` a use takes 1 hay bale from the open backpack or the inventory, only if the player really goes to sleep) |
| `overflow` | `{enabled: true}` | Global switch of Save in backpack: when `false` nobody's pickups go to the backpack |
| `voidItems` | `{enabled: true, notify: false}` | Global switch of Void; `notify` shows an action bar notice of what was discarded |
| `wideWindow` | `true` | Let clients with the mod open the wide window (see below) |
| `fiveToolRow` | `true` | All five tool slots in the control row (chest window and wide window); `false` = the 0.12 row |
| `powers` | `{}` | One section per power with its own options (filled in by each power) |

Client: `config/lumenbackpacks-client.json` (`showInventoryButton`, `showWornBackpacks`).

## Size and scrolling
The window is a vanilla chest window, so it shows at most **5 storage rows plus the control row**. A 27-slot backpack shows 3 rows; bigger ones scroll. Scroll state lives in the open window only (never saved).
- **Without the mod:** the control row has one **scroll** button (its tooltip says which rows you are on). Click = one row down, right click = one row up, Shift-click = bottom/top. It is a gray pane on the other pages. Its tooltip also shows how full the backpack is (slots or the 1 MB data cap); a backpack with nothing to scroll shows a Capacity button instead. Buttons click, the book turns a page, and on the Powers/Filters pages a right click on Back jumps to the other page.
- **With the mod:** the mouse wheel over the window scrolls too.
- Shift-click from your inventory fills the *whole* backpack (hidden rows too); clicks, double click, drag, number keys and swap act on the real slot you see.
- Effective size of each backpack = max(config, what its last occupied slot needs rounded up to 27). Items are never lost when the config changes.
- Tools live at fixed slots 109..111 and 118..119 of the container, the ability at 117; 108 and 112..116 are retired ([docs/API.md](docs/API.md)). Backpacks from older versions are converted the first time they are read: old gems are deleted, leftover vanilla items in a retired slot move to free storage. Do not downgrade the mod after that (older versions ignore the new slots and would drop them on the next change).

## Migration claim
An offline tool can leave `<world>/lumenbackpacks/migration/<player uuid>.nbt` (compressed NBT: `version:1`, `source`, `type`, `items` = the game's ItemStack codec, flat list, `claimed:false`). When that player joins, the items go into **one** LumenBackpacks backpack of 54 slots (a skin named like `type` if it exists), worn if nothing is worn (`claimEquip`), else in the inventory (the feet when full). What does not fit in the slots goes into new shulker boxes inside it; shulker boxes already in the claim are never nested. One backpack per player: a player who already has one keeps the claim waiting, and whatever not even that holds stays in the file (`items` = what is left, `originalItems` = everything) until they have none and join again. The file is marked `claimed:true` + `claimedAt` (atomic write, **before** delivering; reverted if delivery throws) and kept as a backup. Invalid items are logged and skipped; the log lists every item count. If the server dies exactly between marking and giving, nothing is given twice: set `claimed` back to `false` by hand to retry. Traveler's Backpack converter: [tools/TRAVELERS_MIGRATION.md](tools/TRAVELERS_MIGRATION.md).

## Add skins
A data pack file `data/<ns>/lumenbackpacks/skin/<name>.json` (loaded by a reload listener, not a registry) with `{"color": <argb int>, "order": 10}`, a texture at `<ns>:textures/entity/backpack/<name>.png` (64x64, same layout as the built-in ones) and a lang key `lumenbackpacks.skin.<ns>.<name>` (or a literal `"name"` in the JSON). The server's list reaches the clients that have the mod (a custom model for a data pack skin needs a resource pack override of `assets/minecraft/items/chest.json`).

## For other mods
Server-side API in `dev.lumenmc.backpacks.api`: slot layout, powers that are switched on, how many backpacks a player has, and safe access to the items and shulker boxes inside a backpack. See [docs/API.md](docs/API.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build
`./gradlew build` (JUnit tests included). Headless server test with a real tick loop: `./gradlew runServerTest`. To compile, copy the release jars of LumenUI and LumenEnderChest into `libs/` (not committed; versions in `gradle.properties`). Art is generated: `python3 art/make_textures.py` (needs Pillow); item definitions and recipe results: `python3 art/make_data.py`.

License: MIT.

## Walking with a container open (InvMove)
InvMove is optional and never required. LumenBackpacks adds its own InvMove module (Movement tab, **LumenBackpacks**, `walk`, on by default, file `config/invmove/lumenbackpacks.json`) so you can walk with the backpack window open.

**Chests and other containers** are not ours: they are blocked by **LumenUI's** InvMove module. Its `containers` switch is off by default and, for every container screen that carries a LumenUI button or panel (all chests with the quick-stack panel, for example), it answers "do not allow movement". To walk with chests open, set in `config/invmove/lumenui.json`:

```json
"movement": { "inventory": true, "containers": true, "screens": false }
```

(or InvMove's config screen: Movement > LumenUI > containers = Yes). Text boxes still stop movement while they are focused.
