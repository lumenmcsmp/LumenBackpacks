package dev.lumenmc.backpacks.gametest;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.BackpackRef;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.BackpackRules;
import dev.lumenmc.backpacks.BackpackView;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import dev.lumenmc.backpacks.power.ExamplePower;
import dev.lumenmc.backpacks.power.PowerState;
import dev.lumenmc.backpacks.power.PowerTicker;
import dev.lumenmc.backpacks.skin.Skins;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Headless server test (gradle runServerTest): a real server, a real ServerPlayer on a detached connection. Equip, open, move items,
 * shulker inside, container API, powers, death drop, skins, and a fuzz that clicks the menu thousands of times and checks that no item
 * is ever created or destroyed.
 */
public class ServerTest implements ModInitializer {
    private int ticks;
    private boolean failed;
    private MinecraftServer server;
    private ServerPlayer p;

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("lumenbackpacks.servertest")) return;
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void check(boolean ok, String what) {
        System.out.println("[ServerTest] " + (ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed = true;
    }

    private void tick(MinecraftServer server) {
        if (++ticks == 3) server.overworld().setChunkForced(0, 0, true); // so a dropped item entity really lives in the world
        if (ticks < 40) return;
        this.server = server;
        try {
            run();
        } catch (Throwable t) {
            t.printStackTrace();
            failed = true;
        }
        System.out.println("[ServerTest] " + (failed ? "FAILED" : "ALL OK"));
        server.halt(false);
        Runtime.getRuntime().halt(failed ? 1 : 0);
    }

    private ServerPlayer newPlayer(String name) {
        ServerPlayer sp = new ServerPlayer(server, server.overworld(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), name),
                net.minecraft.server.level.ClientInformation.createDefault());
        new net.minecraft.server.network.ServerGamePacketListenerImpl(server,
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), sp,
                net.minecraft.server.network.CommonListenerCookie.createInitial(sp.getGameProfile(), false));
        return sp;
    }

    private static int countBackpacks(net.minecraft.world.entity.player.Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (BackpackData.isBackpack(inv.getItem(i))) n++;
        return n;
    }

    private BackpackMenu menu() {
        return p.containerMenu instanceof BackpackMenu m ? m : null;
    }

    private ItemStack shulker() {
        return new ItemStack(Items.SHULKER_BOX);
    }

    // ---- counting every item everywhere (inventory, cursor, worn, backpacks, shulkers) ----

    /** A key per kind of item; our own items are told apart from their vanilla base. */
    private static String label(ItemStack s) {
        if (BackpackData.isBackpack(s)) return "lumenbackpacks:backpack";
        for (String k : ModItems.POWER_BASES.keySet()) if (ModItems.isPower(s, k)) return "lumenbackpacks:power_" + k;
        return s.getItem().toString();
    }

    private static void count(ItemStack s, Map<String, Integer> into) {
        if (s.isEmpty()) return;
        into.merge(label(s), s.getCount(), Integer::sum);
        ItemContainerContents inner = s.get(DataComponents.CONTAINER);
        if (inner != null) inner.nonEmptyItemCopyStream().forEach(c -> count(c, into));
    }

    private Map<String, Integer> census() {
        Map<String, Integer> m = new TreeMap<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) count(p.getInventory().getItem(i), m);
        count(p.containerMenu.getCarried(), m);
        count(WornBackpack.get(p), m);
        return m;
    }

    private void run() {
        p = newPlayer("Tester");
        Config cfg = Config.INSTANCE;
        var inv = p.getInventory();

        // ---- 0. data pack content loaded: recipe, unlock advancement ----
        var recipe = server.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
                Identifier.parse("lumenbackpacks:backpack")));
        check(recipe.isPresent() && recipe.get().value().getType() == net.minecraft.world.item.crafting.RecipeType.CRAFTING, "the backpack recipe is loaded");
        check(server.getAdvancements().get(Identifier.parse("lumenbackpacks:recipes/backpack")) != null, "the recipe unlock advancement is loaded");

        // ---- 1. open a carried backpack ----
        ItemStack bag = ModItems.backpack();
        inv.setItem(10, bag);
        check(BackpackAccess.openFromInventory(p, 10) && menu() != null, "open a carried backpack");
        BackpackMenu m = menu();
        check(m.storageSlots() == cfg.rows * 9, "storage rows follow the config (" + cfg.rows + ")");
        check(m.slots.size() == m.storageSlots() + 9 + 36, "menu has storage + control row + 36 player slots");
        check(m.getType() == net.minecraft.world.inventory.MenuType.GENERIC_9x4, "the window is a vanilla chest menu type (3 rows + control row)");
        check(m instanceof net.minecraft.world.inventory.ChestMenu, "BackpackMenu is a ChestMenu");

        // ---- 2. shift-click moves items in, and the backpack stack saves on every change ----
        inv.setItem(11, new ItemStack(Items.DIAMOND, 17));
        int diamondMenuSlot = playerMenuSlot(m, 11);
        m.quickMoveStack(p, diamondMenuSlot);
        check(inv.getItem(11).isEmpty(), "shift-click empties the inventory slot");
        check(BackpackData.read(bag).get(0).is(Items.DIAMOND) && BackpackData.read(bag).get(0).getCount() == 17,
                "the backpack stack holds the diamonds right away (write-through)");

        // ---- 3. no backpack inside a backpack; the open one is frozen ----
        ItemStack second = ModItems.backpack();
        inv.setItem(12, second);
        m.quickMoveStack(p, playerMenuSlot(m, 12));
        check(inv.getItem(12) == second, "shift-click does not put a backpack inside the backpack");
        m.setCarried(second.copy());
        m.clicked(5, 0, ContainerInput.PICKUP, p);
        check(m.getSlot(5).getItem().isEmpty(), "clicking a backpack into a slot is refused");
        m.setCarried(ItemStack.EMPTY);
        m.clicked(playerMenuSlot(m, 10), 0, ContainerInput.PICKUP, p);
        check(m.getCarried().isEmpty() && inv.getItem(10) == bag, "the open backpack cannot be picked up");
        m.clicked(playerMenuSlot(m, 10), 0, ContainerInput.SWAP, p); // swap with hotbar 0 (button 0)
        check(inv.getItem(10) == bag, "the open backpack cannot be swapped away");

        // ---- 4. shulker boxes are allowed inside ----
        ItemStack box = shulker();
        inv.setItem(13, box);
        m.quickMoveStack(p, playerMenuSlot(m, 13));
        check(inv.getItem(13).isEmpty() && BackpackData.read(bag).stream().anyMatch(s -> s.is(Items.SHULKER_BOX)), "a shulker box goes inside");

        // ---- 5. power and tool slots obey their rules ----
        inv.setItem(14, new ItemStack(Items.STONE, 3));
        m.setCarried(new ItemStack(Items.STONE, 3));
        m.clicked(m.storageSlots() + BackpackView.C_POWER, 0, ContainerInput.PICKUP, p); // power slot
        check(m.getCarried().getCount() == 3 && !m.getSlot(m.storageSlots() + BackpackView.C_POWER).hasItem(), "stone is refused by the power slot");
        m.setCarried(ItemStack.EMPTY);
        inv.setItem(15, ModItems.power(ModItems.CORE));
        m.quickMoveStack(p, playerMenuSlot(m, 15));
        check(ModItems.isPower(BackpackData.powerItem(bag), ModItems.CORE), "shift-click sends the power core to the power slot");
        inv.setItem(16, new ItemStack(Items.IRON_PICKAXE));
        m.setCarried(inv.getItem(16).copy());
        m.clicked(m.storageSlots() + BackpackView.C_TOOL, 0, ContainerInput.PICKUP, p); // tool slot
        check(m.getSlot(m.storageSlots() + BackpackView.C_TOOL).getItem().is(Items.IRON_PICKAXE), "a pickaxe fits the tool slot");
        m.setCarried(ItemStack.EMPTY);
        inv.setItem(16, ItemStack.EMPTY);

        // ---- 6. container API: list and modify shulkers inside the backpack ----
        List<ItemContainerView> shulkers = ItemContainers.shulkersInBackpacks(p);
        check(shulkers.size() == 1, "API lists the shulker inside the backpack");
        ItemContainerView sv = shulkers.get(0);
        ItemStack rest = sv.insert(new ItemStack(Items.TOTEM_OF_UNDYING, 1));
        check(rest.isEmpty(), "API inserts into the shulker");
        // while the backpack is open the API goes through the live container
        ItemStack inBag = BackpackData.read(bag).stream().filter(s -> s.is(Items.SHULKER_BOX)).findFirst().orElseThrow();
        check(inBag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().anyMatch(s -> s.is(Items.TOTEM_OF_UNDYING)),
                "the saved backpack contents show the totem inside the shulker");
        check(m.getSlot(shulkerMenuSlot(m)).getItem().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .nonEmptyItemCopyStream().anyMatch(s -> s.is(Items.TOTEM_OF_UNDYING)), "the open menu shows the same totem (no desync)");
        List<ItemStack> took = ItemContainers.shulkersInBackpacks(p).get(0).extract(s -> s.is(Items.TOTEM_OF_UNDYING), 5);
        check(took.size() == 1 && took.get(0).getCount() == 1, "API extracts exactly what was inside");
        check(ItemContainers.shulkersInBackpacks(p).get(0).count(s -> true) == 0, "the shulker is empty again");
        ItemContainerView bv = ItemContainers.backpacksOf(p).get(0);
        bv.set(2, new ItemStack(Items.APPLE, 2));
        check(bv.get(2).is(Items.APPLE), "set accepts a normal stack");
        boolean refused = false;
        try {
            bv.set(1, ModItems.backpack());
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check(refused, "API refuses a backpack inside a backpack");

        // ---- 7. equip, open worn ----
        p.closeContainer();
        check(menu() == null, "menu closed");
        check(BackpackAccess.equip(p, 10), "equip from the inventory");
        check(WornBackpack.get(p) == bag && inv.getItem(10).isEmpty(), "same stack instance is worn, slot is empty");
        check(BackpackAccess.openWorn(p) && menu().data().worn(), "open the worn backpack");
        check(menu().ref() instanceof BackpackRef.Worn, "menu refers to the worn slot");
        check(!BackpackAccess.equip(p, 12) && inv.getItem(12) == second, "cannot wear a second backpack");
        p.closeContainer();

        // ---- 8. power lifecycle and persistent state ----
        PowerTicker.update(p, 20);
        check(ExamplePower.ID.equals(PowerTicker.activePower(p)), "the example power activates from the power slot");
        PowerTicker.update(p, 40);
        PowerState st = new PowerState(bag, ExamplePower.ID);
        check(st.getInt(ExamplePower.SECONDS, 0) == 2, "power state counted 2 ticks and lives on the backpack");
        ItemStack copy = bag.copy();
        check(new PowerState(copy, ExamplePower.ID).getInt(ExamplePower.SECONDS, 0) == 2, "power state moves with a copy of the backpack");
        // take the power item out
        var c = BackpackData.read(bag);
        c.set(BackpackLayout.POWER_SLOT, ItemStack.EMPTY);
        BackpackData.write(bag, c);
        PowerTicker.update(p, 60);
        check(PowerTicker.activePower(p) == null, "removing the power item stops the power");

        // ---- 9. skins ----
        check(Skins.all().size() >= 8, "the data pack reload listener loaded the built-in skins");
        Identifier ember = Identifier.parse("lumenbackpacks:ember");
        check(BackpackAccess.openWorn(p), "reopen");
        BackpackAccess.setAppearance(p, ember, "Mi mochila");
        check(ember.equals(BackpackData.skin(bag)) && bag.get(DataComponents.CUSTOM_NAME).getString().equals("Mi mochila"), "skin and name apply");
        BackpackAccess.setAppearance(p, Identifier.parse("nope:nothing"), "");
        check(ember.equals(BackpackData.skin(bag)) && bag.get(DataComponents.CUSTOM_NAME) == null, "unknown skin ignored, blank name clears");
        check(WornBackpack.get(p) == bag, "still worn after the look changed");
        p.closeContainer();

        // ---- 10. take off ----
        check(BackpackAccess.unequip(p) && WornBackpack.get(p).isEmpty() && countBackpacks(inv) == 2, "take off returns it to the inventory");
        check(BackpackAccess.equip(p, inv.findSlotMatchingItem(bag)), "wear again");

        // ---- 10a. nothing of ours is registered; vanilla-only behaviour ----
        noOwnRegistrations();
        windowAndEquip();

        // ---- 10b. the real powers ----
        powers();

        // ---- 11. fuzz: nothing is created or destroyed ----
        fuzz(bag);

        // ---- 11b. keepInventory: the worn backpack stays worn ----
        ServerPlayer keeper = newPlayer("Keeper");
        ItemStack keptBag = ModItems.backpack();
        WornBackpack.set(keeper, keptBag);
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, true, server);
        keeper.die(keeper.damageSources().generic());
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, false, server);
        check(WornBackpack.get(keeper) == keptBag, "keepInventory: the worn backpack is kept");

        // ---- 12. death: worn backpack drops as an item with its contents ----
        // (done last: it ends this player)
        ItemStack worn = WornBackpack.get(p);
        check(!worn.isEmpty(), "still wearing before death");
        Map<String, Integer> before = new TreeMap<>();
        count(worn, before);
        p.die(p.damageSources().generic());
        check(WornBackpack.get(p).isEmpty(), "nothing is worn after death");
        List<ItemEntity> drops = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(8),
                e -> BackpackData.isBackpack(e.getItem()));
        check(drops.size() >= 1, "the backpack dropped as an item entity");
        Map<String, Integer> after = new TreeMap<>();
        drops.stream().filter(d -> d.getItem() == worn).forEach(d -> count(d.getItem(), after));
        check(before.equals(after) && !before.isEmpty(), "the dropped backpack has all its contents " + before);
    }


    // ---- nothing registered, window buttons, both equip paths ----

    private void noOwnRegistrations() {
        for (var reg : List.<net.minecraft.core.Registry<?>>of(net.minecraft.core.registries.BuiltInRegistries.ITEM, net.minecraft.core.registries.BuiltInRegistries.MENU,
                net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE, net.minecraft.core.registries.BuiltInRegistries.BLOCK,
                net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE, net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE)) {
            boolean clean = reg.keySet().stream().noneMatch(k -> k.getNamespace().equals("lumenbackpacks"));
            check(clean, "no lumenbackpacks entries in " + reg.key().identifier());
        }
        check(server.registryAccess().registries().noneMatch(e -> e.key().identifier().getNamespace().equals("lumenbackpacks")),
                "no lumenbackpacks dynamic (data pack) registry either");
        ItemStack bag = ModItems.backpack();
        check(bag.is(Items.CHEST) && BackpackData.isBackpack(bag) && !BackpackData.isBackpack(new ItemStack(Items.CHEST)), "a backpack is a chest identified by custom_data");
        check(!bag.has(DataComponents.COOKING_FUEL), "a backpack is no furnace fuel");
        check(!bag.canBeHurtBy(p.damageSources().lava()) && !bag.canBeHurtBy(p.damageSources().inFire()) && bag.canBeHurtBy(p.damageSources().generic())
                && new ItemStack(Items.CHEST).canBeHurtBy(p.damageSources().lava()), "a backpack survives fire and lava, a plain chest does not");
        // vanilla recipes never match our items (a hopper recipe would eat the backpack and its contents)
        var hopperRows = List.of(new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT),
                new ItemStack(Items.IRON_INGOT), new ItemStack(Items.CHEST), new ItemStack(Items.IRON_INGOT),
                ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY);
        var plain = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, hopperRows);
        check(server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, plain, server.overworld()).isPresent(),
                "sanity: iron + a plain chest crafts a hopper");
        var withBag = new java.util.ArrayList<>(hopperRows);
        withBag.set(4, ModItems.backpack());
        check(server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                net.minecraft.world.item.crafting.CraftingInput.of(3, 3, withBag), server.overworld()).isEmpty(), "iron + a backpack crafts nothing");
        var power = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
        power.set(0, ModItems.power(ModItems.MAGNET));
        check(server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                net.minecraft.world.item.crafting.CraftingInput.of(3, 3, power), server.overworld()).isEmpty(), "a power item is never a recipe ingredient");
        // skins payload round trip
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
        dev.lumenmc.backpacks.net.SkinsPayload.CODEC.encode(buf, new dev.lumenmc.backpacks.net.SkinsPayload(Skins.all()));
        check(dev.lumenmc.backpacks.net.SkinsPayload.CODEC.decode(buf).skins().keySet().equals(Skins.all().keySet()), "the skins payload round trips");
    }

    /** Items in the control row, the window's buttons, and wearing from every path. */
    private void windowAndEquip() {
        ServerPlayer v = newPlayer("Vanilla");
        v.setPos(0.5, 100, 0.5);
        var inv = v.getInventory();
        ItemStack bag = ModItems.backpack();
        inv.setItem(0, bag);
        inv.setSelectedSlot(0);
        // -- right click in hand, no mod: free back slot = wear; Shift flips it to open
        v.setShiftKeyDown(true);
        check(BackpackAccess.useInHand(v, net.minecraft.world.InteractionHand.MAIN_HAND) && v.containerMenu instanceof BackpackMenu && !WornBackpack.has(v),
                "Shift + right click with the backpack in hand opens it");
        v.closeContainer();
        v.setShiftKeyDown(false);
        check(BackpackAccess.useInHand(v, net.minecraft.world.InteractionHand.MAIN_HAND) && WornBackpack.get(v) == bag && inv.getItem(0).isEmpty(),
                "right click with the backpack in hand wears it when the back slot is free");
        ItemStack second = ModItems.backpack();
        inv.setItem(0, second);
        check(BackpackAccess.useInHand(v, net.minecraft.world.InteractionHand.MAIN_HAND) && v.containerMenu instanceof BackpackMenu m0 && m0.serverContainer().owner() == second
                && WornBackpack.get(v) == bag, "with one worn, right click opens the carried one instead");
        v.closeContainer();
        // -- the same by right clicking a BLOCK: the chest is never placed
        var level = v.level();
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0);
        net.minecraft.core.BlockPos floor = new net.minecraft.core.BlockPos(0, top - 1, 0);
        check(!level.getBlockState(floor).isAir() && level.getBlockState(floor.above()).isAir(), "test floor found at y=" + (top - 1));
        BackpackAccess.unequip(v);
        inv.clearContent();
        inv.setItem(0, bag);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(floor).add(0, 0.5, 0), net.minecraft.core.Direction.UP, floor, false);
        var res = v.gameMode.useItemOn(v, level, v.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        check(level.getBlockState(floor.above()).isAir(), "right clicking a block with a backpack places no chest (" + res + ")");
        check(WornBackpack.get(v) == bag, "... and wears it instead");
        // -- command / inventory button path: toggle without a window
        check(BackpackAccess.toggleWear(v) && WornBackpack.get(v).isEmpty() && inv.contains(s -> s == bag), "toggleWear with no window takes the worn backpack off");
        check(BackpackAccess.toggleWear(v) && WornBackpack.get(v) == bag, "toggleWear with no window wears the carried one");
        check(server.getCommands().getDispatcher().getRoot().getChild("backpack") != null, "/backpack exists");
        server.getCommands().performPrefixedCommand(v.createCommandSourceStack(), "backpack");
        check(v.containerMenu instanceof BackpackMenu, "/backpack opens the worn backpack");
        // -- the window: buttons are fillers, never items
        BackpackMenu m = (BackpackMenu) v.containerMenu;
        int c0 = m.controlStart();
        int skinSlot = c0 + BackpackView.C_SKIN, wearSlot = c0 + BackpackView.C_WEAR, onOff = c0 + BackpackView.C_ONOFF, info = c0 + BackpackView.C_INFO;
        check(ModItems.isUiFiller(m.getSlot(skinSlot).getItem()) && m.getSlot(skinSlot).getItem().is(Items.CHEST), "the look button is a vanilla chest filler");
        check(m.getSlot(skinSlot).getItem().get(DataComponents.CUSTOM_MODEL_DATA).getString(0).startsWith("lumenbackpacks:"), "it carries the skin as model selector");
        check(!m.getSlot(info).mayPickup(v) && !m.getSlot(info).mayPlace(new ItemStack(Items.STONE)), "filler slots cannot be taken from or placed into");
        // skin button: left = next, right = previous; inventory untouched
        Identifier before = Skins.effective(BackpackData.skin(bag));
        var census0 = census(v);
        m.clicked(skinSlot, 0, ContainerInput.PICKUP, v);
        Identifier next = Skins.effective(BackpackData.skin(bag));
        check(!next.equals(before) && next.equals(Skins.list().cycle(before, 1)), "clicking the look button picks the next skin");
        check(BackpackData.skin(bag).equals(next) && bag.get(DataComponents.CUSTOM_MODEL_DATA).getString(0).equals(next.toString()), "skin and model selector agree");
        m.clicked(skinSlot, 1, ContainerInput.PICKUP, v);
        check(Skins.effective(BackpackData.skin(bag)).equals(before), "right click goes back");
        check(m.getCarried().isEmpty() && census(v).equals(census0), "button clicks pick nothing up");
        // a carried item is not dropped into a filler, shift-click and swap do nothing
        m.setCarried(new ItemStack(Items.STONE, 5));
        m.clicked(info, 0, ContainerInput.PICKUP, v);
        check(m.getCarried().getCount() == 5 && ModItems.isUiFiller(m.getSlot(info).getItem()), "an item cannot be put on a filler");
        m.setCarried(ItemStack.EMPTY);
        m.clicked(info, 0, ContainerInput.QUICK_MOVE, v);
        m.clicked(info, 0, ContainerInput.SWAP, v);
        m.clicked(info, 0, ContainerInput.CLONE, v);
        m.clicked(info, 0, ContainerInput.THROW, v);
        check(m.getCarried().isEmpty() && census(v).equals(census0), "shift-click / swap / clone / throw on a filler do nothing");
        // power switch button: needs a power, then toggles the saved state
        check(ModItems.isPower(m.getSlot(onOff).getItem(), "none") == false && m.getSlot(onOff).getItem().is(Items.STAINED_GLASS_PANE.gray()), "no power: the switch is an inert gray pane");
        v.closeContainer();
        setPower(bag, ModItems.MAGNET);
        BackpackAccess.openWorn(v);
        m = (BackpackMenu) v.containerMenu;
        check(m.getSlot(onOff).getItem().is(Items.STAINED_GLASS_PANE.lime()), "with a power the switch is green (ON)");
        m.clicked(onOff, 0, ContainerInput.PICKUP, v);
        check(m.getSlot(onOff).getItem().is(Items.STAINED_GLASS_PANE.red()) && !m.powerOn(), "clicking it turns the power OFF (red pane)");
        m.clicked(onOff, 0, ContainerInput.PICKUP, v);
        check(m.getSlot(onOff).getItem().is(Items.STAINED_GLASS_PANE.lime()) && m.powerOn(), "and ON again");
        // ender chest button only appears with that power
        check(!m.getSlot(c0 + BackpackView.C_ENDER).getItem().is(Items.ENDER_CHEST), "no ender chest button without the ender power");
        v.closeContainer();
        setPower(bag, ModItems.ENDERCHEST);
        BackpackAccess.openWorn(v);
        m = (BackpackMenu) v.containerMenu;
        check(m.getSlot(c0 + BackpackView.C_ENDER).getItem().is(Items.ENDER_CHEST), "with the ender power the ender chest button shows");
        m.clicked(c0 + BackpackView.C_ENDER, 0, ContainerInput.PICKUP, v);
        check(v.containerMenu != m && v.containerMenu.getSlot(0) != null && v.containerMenu instanceof net.minecraft.world.inventory.ChestMenu && !(v.containerMenu instanceof BackpackMenu),
                "clicking it opens the ender chest");
        v.closeContainer();
        setPower(bag, null);
        // wear button: take off (worn -> inventory), window reopens on the carried one
        BackpackAccess.openWorn(v);
        m = (BackpackMenu) v.containerMenu;
        m.clicked(m.controlStart() + BackpackView.C_WEAR, 0, ContainerInput.PICKUP, v);
        check(WornBackpack.get(v).isEmpty() && inv.contains(s -> s == bag) && v.containerMenu instanceof BackpackMenu mm && !mm.data().worn(),
                "the wear button takes it off and reopens the window on the carried backpack");
        BackpackMenu carriedMenu = (BackpackMenu) v.containerMenu;
        carriedMenu.clicked(carriedMenu.controlStart() + BackpackView.C_WEAR, 0, ContainerInput.PICKUP, v);
        check(WornBackpack.get(v) == bag && v.containerMenu instanceof BackpackMenu w && w.data().worn(), "and the same button wears it again");
        // the window keeps its fillers out of the inventory when it closes
        v.closeContainer();
        check(!inv.contains(ModItems::isUiFiller) && !ModItems.isUiFiller(v.containerMenu.getCarried()), "no filler item survives the window");
        // nesting: a shulker holding a backpack never goes in, even by the API
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(ModItems.backpack())));
        check(!ItemContainers.backpacksOf(v).get(0).canPlace(0, box), "the API refuses a shulker box that holds a backpack");
        check(!new net.minecraft.world.inventory.ShulkerBoxSlot(new net.minecraft.world.SimpleContainer(27), 0, 0, 0).mayPlace(ModItems.backpack()),
                "a shulker box window refuses a backpack");
        check(!net.minecraft.world.item.component.BundleContents.canItemBeInBundle(ModItems.backpack()), "a bundle refuses a backpack");
        check(net.minecraft.world.item.component.BundleContents.canItemBeInBundle(new ItemStack(Items.CHEST)), "a bundle still takes a plain chest");
        WornBackpack.set(v, ItemStack.EMPTY);
    }

    private Map<String, Integer> census(ServerPlayer who) {
        Map<String, Integer> m = new TreeMap<>();
        for (int i = 0; i < who.getInventory().getContainerSize(); i++) count(who.getInventory().getItem(i), m);
        count(who.containerMenu.getCarried(), m);
        count(WornBackpack.get(who), m);
        return m;
    }

    // ---- powers ----

    private ItemEntity spawnLoose(ServerPlayer who, ItemStack stack, double dx, double dz, int delay) {
        ItemEntity e = new ItemEntity(who.level(), who.getX() + dx, who.getY(), who.getZ() + dz, stack);
        e.setNoGravity(true);
        e.setDeltaMovement(0, 0, 0);
        if (delay <= 0) e.setNoPickUpDelay();
        else e.setPickUpDelay(delay);
        who.level().addFreshEntity(e);
        return e;
    }

    private static void setPower(ItemStack bag, String power) {
        var c = BackpackData.read(bag);
        c.set(BackpackLayout.POWER_SLOT, power == null ? ItemStack.EMPTY : ModItems.power(power));
        BackpackData.write(bag, c);
    }

    private static void put(ItemStack bag, int slot, ItemStack s) {
        var c = BackpackData.read(bag);
        c.set(slot, s);
        BackpackData.write(bag, c);
    }

    private ServerPlayer powerPlayer(String name, String power) {
        ServerPlayer q = newPlayer(name);
        q.setPos(8.5, 100, 8.5);
        ItemStack bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        setPower(bag, power);
        return q;
    }

    private static int invCount(ServerPlayer who, Item item) {
        return who.getInventory().countItem(item);
    }

    /** A burst of power activity inside the fuzz. Returns null when every conservation rule held, else the reason. */
    private String powerBurst(Random rnd) {
        p.getFoodData().setFoodLevel(4);
        ItemEntity gem = spawnLoose(p, new ItemStack(Items.EMERALD, 5), 0.5, 0.0, 0);
        Map<String, Integer> before = census();
        PowerTicker.update(p, 20 * (1 + rnd.nextInt(1000)));
        Map<String, Integer> after = census();
        gem.discard();
        for (var e : after.entrySet()) {
            int d = e.getValue() - before.getOrDefault(e.getKey(), 0);
            String k = e.getKey();
            boolean fine = d == 0 || (k.equals("minecraft:emerald") && d > 0 && d <= 5) || (k.equals("minecraft:apple") && d == -1);
            if (!fine) return k + " changed by " + d;
        }
        for (var e : before.entrySet()) {
            int d = after.getOrDefault(e.getKey(), 0) - e.getValue();
            if (d != 0 && !(e.getKey().equals("minecraft:apple") && d == -1) && !(e.getKey().equals("minecraft:emerald") && d > 0 && d <= 5)) return e.getKey() + " changed by " + d;
        }
        return null;
    }

    private void powers() {
        // keep autofeed fast and quiet for the tests
        var autoCfg = dev.lumenmc.backpacks.power.PowerRegistry.configOf(dev.lumenmc.backpacks.power.PowerRegistry.get(dev.lumenmc.backpacks.power.AutofeedPower.ID));
        autoCfg.addProperty("cooldownSeconds", 0);
        autoCfg.addProperty("message", false);

        // ---- registry: four real powers, each item maps to its power, configs written with defaults ----
        for (var pair : new Object[][]{{ModItems.MAGNET, dev.lumenmc.backpacks.power.MagnetPower.ID},
                {ModItems.AUTOFEED, dev.lumenmc.backpacks.power.AutofeedPower.ID},
                {ModItems.ENDERCHEST, dev.lumenmc.backpacks.power.EnderChestPower.ID},
                {ModItems.TOTEM, dev.lumenmc.backpacks.power.TotemPower.ID}}) {
            var pw = dev.lumenmc.backpacks.power.PowerRegistry.forItem(ModItems.power((String) pair[0]));
            check(pw != null && pw.id().equals(pair[1]) && Config.INSTANCE.powers.get(pw.id().toString()).get("enabled").getAsBoolean(),
                    "power item " + pair[1] + " maps to its power and has a config section");
        }

        // ---- MAGNET ----
        ServerPlayer q = powerPlayer("Magnet", ModItems.MAGNET);
        ItemStack qbag = WornBackpack.get(q);
        ItemEntity near = spawnLoose(q, new ItemStack(Items.DIAMOND, 3), 1.0, 0.0, 0);
        ItemEntity mid = spawnLoose(q, new ItemStack(Items.GOLD_INGOT, 2), 4.0, 0.0, 0);
        ItemEntity far = spawnLoose(q, new ItemStack(Items.IRON_INGOT, 2), 20.0, 0.0, 0);
        ItemEntity delayed = spawnLoose(q, new ItemStack(Items.COAL, 2), 1.0, 0.5, 40);
        ItemEntity reserved = spawnLoose(q, new ItemStack(Items.COPPER_INGOT, 2), 1.0, -0.5, 0);
        reserved.setTarget(UUID.randomUUID());
        ItemEntity thrown = spawnLoose(q, new ItemStack(Items.QUARTZ, 2), 0.0, 1.0, 0);
        thrown.setThrower(q);
        PowerTicker.update(q, 10);
        check(dev.lumenmc.backpacks.power.MagnetPower.ID.equals(PowerTicker.activePower(q)), "magnet activates from the power slot");
        check(invCount(q, Items.DIAMOND) == 3 && !near.isAlive(), "magnet: an item next to the player goes into the inventory");
        check(mid.isAlive() && mid.getDeltaMovement().x < -0.01, "magnet: an item at 4 blocks is pulled towards the player");
        check(far.isAlive() && far.getDeltaMovement().lengthSqr() == 0, "magnet: an item outside the radius is left alone");
        check(delayed.isAlive() && invCount(q, Items.COAL) == 0, "magnet: respects the pickup delay");
        check(reserved.isAlive() && invCount(q, Items.COPPER_INGOT) == 0, "magnet: leaves items reserved for another player");
        check(thrown.isAlive() && invCount(q, Items.QUARTZ) == 0, "magnet: ignores what the player threw (default)");
        mid.setPos(q.getX() + 0.5, q.getY(), q.getZ());
        PowerTicker.update(q, 20);
        check(invCount(q, Items.GOLD_INGOT) == 2 && !mid.isAlive(), "magnet: the pulled item is inserted once it arrives");
        // player switch and server config
        new dev.lumenmc.backpacks.power.PowerState(qbag, dev.lumenmc.backpacks.power.MagnetPower.ID).setBoolean(dev.lumenmc.backpacks.power.Powers.ENABLED, false);
        ItemEntity off = spawnLoose(q, new ItemStack(Items.REDSTONE, 4), 1.0, 0.0, 0);
        PowerTicker.update(q, 30);
        check(off.isAlive() && invCount(q, Items.REDSTONE) == 0, "magnet: the player's off switch stops it");
        new dev.lumenmc.backpacks.power.PowerState(qbag, dev.lumenmc.backpacks.power.MagnetPower.ID).remove(dev.lumenmc.backpacks.power.Powers.ENABLED);
        var magCfg = Config.INSTANCE.powers.get(dev.lumenmc.backpacks.power.MagnetPower.ID.toString());
        magCfg.addProperty("enabled", false);
        PowerTicker.update(q, 40);
        check(off.isAlive() && PowerTicker.activePower(q) == null, "magnet: disabled in the server config means no power at all");
        magCfg.addProperty("enabled", true);
        magCfg.addProperty("radius", 2.0);
        ItemEntity out = spawnLoose(q, new ItemStack(Items.LAPIS_LAZULI, 1), 3.0, 0.0, 0);
        PowerTicker.update(q, 50);
        check(invCount(q, Items.REDSTONE) == 4 && out.isAlive() && out.getDeltaMovement().lengthSqr() == 0, "magnet: radius comes from the config");
        magCfg.addProperty("radius", 6.0);
        // full inventory: nothing is pulled that cannot fit
        q.getInventory().clearContent();
        for (int i = 0; i < 36; i++) q.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        ItemEntity blocked = spawnLoose(q, new ItemStack(Items.EMERALD, 1), 3.0, 0.0, 0);
        PowerTicker.update(q, 60);
        check(blocked.isAlive() && blocked.getDeltaMovement().lengthSqr() == 0, "magnet: a full inventory pulls nothing");
        for (ItemEntity e : new ItemEntity[]{far, delayed, reserved, thrown, out, blocked}) e.discard();

        // ---- AUTOFEED ----
        q = powerPlayer("Feeder", ModItems.AUTOFEED);
        qbag = WornBackpack.get(q);
        put(qbag, 0, new ItemStack(Items.ROTTEN_FLESH, 5));
        put(qbag, 1, new ItemStack(Items.PUFFERFISH, 2));
        put(qbag, 2, new ItemStack(Items.GOLDEN_APPLE, 2));
        put(qbag, 3, new ItemStack(Items.BREAD, 4));
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.COOKED_BEEF, 6))));
        put(qbag, 4, box);
        q.getFoodData().setFoodLevel(20);
        PowerTicker.update(q, 20);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:cooked_beef") == 6 && countAll(qbag, "minecraft:bread") == 4,
                "autofeed: does not eat with a full stomach");
        q.getFoodData().setFoodLevel(15);
        PowerTicker.update(q, 40);
        check(q.getFoodData().getFoodLevel() == 15 && countAll(qbag, "minecraft:cooked_beef") == 6, "autofeed: 15/20 is above the default threshold of 14");
        q.getFoodData().setFoodLevel(14);
        PowerTicker.update(q, 60);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:cooked_beef") == 5 && countAll(qbag, "minecraft:bread") == 4,
                "autofeed: eats at the threshold, best saturation first, from a shulker inside the backpack (vanilla nutrition)");
        check(countAll(qbag, "minecraft:rotten_flesh") == 5 && countAll(qbag, "minecraft:pufferfish") == 2 && countAll(qbag, "minecraft:golden_apple") == 2,
                "autofeed: never touches rotten flesh, pufferfish or golden apples");
        // cooldown
        autoCfg.addProperty("cooldownSeconds", 3);
        q.getFoodData().setFoodLevel(5);
        PowerTicker.update(q, 80);
        check(q.getFoodData().getFoodLevel() == 5, "autofeed: the cooldown holds it back");
        autoCfg.addProperty("cooldownSeconds", 0);
        // player switch
        var feedState = new dev.lumenmc.backpacks.power.PowerState(qbag, dev.lumenmc.backpacks.power.AutofeedPower.ID);
        feedState.setBoolean(dev.lumenmc.backpacks.power.Powers.ENABLED, false);
        PowerTicker.update(q, 100);
        check(q.getFoodData().getFoodLevel() == 5, "autofeed: the off switch stops it");
        feedState.remove(dev.lumenmc.backpacks.power.Powers.ENABLED);
        // cheapest-first order and a reserved item
        autoCfg.addProperty("order", "cheapest");
        var reserve = new com.google.gson.JsonArray();
        reserve.add("minecraft:cooked_beef");
        autoCfg.add("reserve", reserve);
        put(qbag, 4, ItemStack.EMPTY);
        put(qbag, 5, new ItemStack(Items.COOKED_BEEF, 1));
        q.getFoodData().setFoodLevel(5);
        PowerTicker.update(q, 120);
        check(q.getFoodData().getFoodLevel() == 5 + 5 && countAll(qbag, "minecraft:bread") == 3 && countAll(qbag, "minecraft:cooked_beef") == 1,
                "autofeed: reserved last cooked beef is kept; bread is eaten instead");
        put(qbag, 3, ItemStack.EMPTY);
        q.getFoodData().setFoodLevel(5);
        PowerTicker.update(q, 140);
        check(q.getFoodData().getFoodLevel() == 5 && countAll(qbag, "minecraft:cooked_beef") == 1, "autofeed: with only the reserved food left it eats nothing");
        autoCfg.addProperty("order", "saturation");
        autoCfg.add("reserve", new com.google.gson.JsonArray());
        // golden apples only when switched on
        put(qbag, 5, ItemStack.EMPTY);
        q.getFoodData().setFoodLevel(5);
        PowerTicker.update(q, 160);
        check(countAll(qbag, "minecraft:golden_apple") == 2, "autofeed: golden apples stay by default");
        autoCfg.addProperty("allowGoldenApples", true);
        PowerTicker.update(q, 180);
        check(countAll(qbag, "minecraft:golden_apple") == 1, "autofeed: golden apples are eaten when the config allows it");
        autoCfg.addProperty("allowGoldenApples", false);
        // vanilla remainder (a bowl) is handled by the vanilla eating code
        q.getInventory().clearContent();
        put(qbag, 2, ItemStack.EMPTY);
        put(qbag, 0, ItemStack.EMPTY);
        put(qbag, 1, ItemStack.EMPTY);
        put(qbag, 5, new ItemStack(Items.MUSHROOM_STEW, 1));
        q.getFoodData().setFoodLevel(3);
        PowerTicker.update(q, 200);
        check(countAll(qbag, "minecraft:mushroom_stew") == 0 && invCount(q, Items.BOWL) == 1, "autofeed: eating soup leaves the bowl, like vanilla");
        // while the backpack window is open the live container is used
        put(qbag, 5, new ItemStack(Items.APPLE, 2));
        check(BackpackAccess.openWorn(q) && menu(q) != null, "autofeed test: window open");
        q.getFoodData().setFoodLevel(3);
        PowerTicker.update(q, 220);
        check(countAll(qbag, "minecraft:apple") == 1 && menu(q).getSlot(5).getItem().getCount() == 1, "autofeed: works through the open window without overwriting it");
        q.closeContainer();

        // food rules (pure)
        var rules = new dev.lumenmc.backpacks.power.FoodRules.Settings(dev.lumenmc.backpacks.power.FoodRules.Order.SATURATION,
                java.util.Set.of(), java.util.Set.of(), List.of(), false);
        check(dev.lumenmc.backpacks.power.FoodRules.edible(new ItemStack(Items.APPLE), rules), "food rules: an apple is food");
        check(!dev.lumenmc.backpacks.power.FoodRules.edible(new ItemStack(Items.DIAMOND), rules), "food rules: a diamond is not");
        for (Item bad : new Item[]{Items.PUFFERFISH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.ROTTEN_FLESH, Items.CHORUS_FRUIT, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE}) {
            check(!dev.lumenmc.backpacks.power.FoodRules.edible(new ItemStack(bad), rules), "food rules: " + bad + " is refused by default");
        }

        // ---- TOTEM source ----
        q = powerPlayer("Totemist", ModItems.TOTEM);
        qbag = WornBackpack.get(q);
        put(qbag, 0, new ItemStack(Items.TOTEM_OF_UNDYING));
        ItemStack tbox = new ItemStack(Items.SHULKER_BOX);
        tbox.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.TOTEM_OF_UNDYING))));
        put(qbag, 1, tbox);
        check(dev.lumenmc.backpacks.power.TotemPower.count(q) == 3, "totem: counts totems in the backpack and in its shulker boxes");
        ItemStack t1 = dev.lumenmc.backpacks.power.TotemPower.take(q);
        check(t1.is(Items.TOTEM_OF_UNDYING) && countAll(qbag, "minecraft:totem_of_undying") == 2 && dev.lumenmc.backpacks.power.TotemPower.count(q) == 2,
                "totem: taking one removes exactly one and saves");
        dev.lumenmc.backpacks.power.TotemPower.take(q);
        ItemStack t3 = dev.lumenmc.backpacks.power.TotemPower.take(q);
        check(t3.is(Items.TOTEM_OF_UNDYING) && countAll(qbag, "minecraft:totem_of_undying") == 0 && dev.lumenmc.backpacks.power.TotemPower.take(q).isEmpty(),
                "totem: the shulker's totems come out too; then nothing left");
        check(BackpackData.read(qbag).get(1).is(Items.SHULKER_BOX), "totem: the shulker box itself stays in the backpack");
        put(qbag, 0, new ItemStack(Items.TOTEM_OF_UNDYING));
        feedOff(qbag, dev.lumenmc.backpacks.power.TotemPower.ID, true);
        check(dev.lumenmc.backpacks.power.TotemPower.count(q) == 0, "totem: the off switch hides the totems");
        feedOff(qbag, dev.lumenmc.backpacks.power.TotemPower.ID, false);
        setPower(qbag, null);
        check(dev.lumenmc.backpacks.power.TotemPower.count(q) == 0, "totem: no power item, no source");
        setPower(qbag, ModItems.TOTEM);
        // through LumenTotemRefill itself (a real server: the mod is on the test classpath)
        try {
            Class<?> refill = Class.forName("dev.lumenmc.totemrefill.LumenTotemRefill");
            var f = refill.getDeclaredField("SOURCES");
            f.setAccessible(true);
            boolean registered = ((java.util.Collection<?>) f.get(null)).stream().anyMatch(x -> x.getClass().getName().contains("TotemBridge"));
            check(registered, "totem: the backpack source is registered in LumenTotemRefill");
            q.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
            boolean refilled = (boolean) refill.getMethod("refill", ServerPlayer.class).invoke(null, q);
            check(refilled && q.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && countAll(qbag, "minecraft:totem_of_undying") == 0,
                    "totem: LumenTotemRefill moves a backpack totem to the offhand");
        } catch (Throwable t) {
            t.printStackTrace();
            check(false, "totem: LumenTotemRefill integration (" + t + ")");
        }

        // ---- ENDER CHEST ----
        q = powerPlayer("Ender", ModItems.ENDERCHEST);
        qbag = WornBackpack.get(q);
        check(dev.lumenmc.backpacks.power.EnderChestPower.available(q), "ender: available with the power item in a worn backpack");
        check(BackpackAccess.powerAction(q, BackpackAccess.POWER_ENDER) && q.containerMenu instanceof net.minecraft.world.inventory.ChestMenu cm
                && cm.getContainer() == q.getEnderChestInventory(), "ender: the button opens the player's own ender chest");
        q.closeContainer();
        q.setShiftKeyDown(false);
        check(!dev.lumenmc.backpacks.power.EnderChestPower.openFromKey(q) && !(q.containerMenu instanceof net.minecraft.world.inventory.ChestMenu), "ender: the key without Shift does nothing special");
        q.setShiftKeyDown(true);
        check(dev.lumenmc.backpacks.power.EnderChestPower.openFromKey(q) && q.containerMenu instanceof net.minecraft.world.inventory.ChestMenu, "ender: Shift + key opens it");
        q.closeContainer();
        // items put in the chest survive and are the same container
        q.getEnderChestInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
        BackpackAccess.powerAction(q, BackpackAccess.POWER_ENDER);
        check(q.containerMenu.getSlot(0).getItem().is(Items.DIAMOND), "ender: contents are the real ender chest");
        q.closeContainer();
        q.setShiftKeyDown(false);
        // plain fallback (no LumenEnderChest rules)
        var enderCfg = Config.INSTANCE.powers.get(dev.lumenmc.backpacks.power.EnderChestPower.ID.toString());
        enderCfg.addProperty("useEnderChestMod", false);
        check(BackpackAccess.powerAction(q, BackpackAccess.POWER_ENDER) && q.containerMenu instanceof net.minecraft.world.inventory.ChestMenu, "ender: own minimal implementation works without the mod's rules");
        q.closeContainer();
        enderCfg.addProperty("useEnderChestMod", true);
        feedOff(qbag, dev.lumenmc.backpacks.power.EnderChestPower.ID, true);
        check(!BackpackAccess.powerAction(q, BackpackAccess.POWER_ENDER), "ender: the off switch refuses it");
        feedOff(qbag, dev.lumenmc.backpacks.power.EnderChestPower.ID, false);
        WornBackpack.take(q);
        check(!dev.lumenmc.backpacks.power.EnderChestPower.available(q) && !BackpackAccess.powerAction(q, BackpackAccess.POWER_ENDER), "ender: only with the backpack worn");
        WornBackpack.set(q, qbag);
        enderCfg.addProperty("enabled", false);
        check(!dev.lumenmc.backpacks.power.EnderChestPower.available(q), "ender: disabled in the server config");
        enderCfg.addProperty("enabled", true);

        // ---- window switch (data slot) and toggle request ----
        check(BackpackAccess.openWorn(q) && menu(q).powerOn(), "window: the power starts switched on");
        check(BackpackAccess.powerAction(q, BackpackAccess.POWER_TOGGLE) && !menu(q).powerOn()
                && !new dev.lumenmc.backpacks.power.PowerState(qbag, dev.lumenmc.backpacks.power.EnderChestPower.ID).getBoolean(dev.lumenmc.backpacks.power.Powers.ENABLED, true),
                "window: the toggle request turns the power off and the menu reflects it");
        BackpackAccess.powerAction(q, BackpackAccess.POWER_TOGGLE);
        check(menu(q).powerOn(), "window: toggling again turns it back on");
        check(ModItems.isPower(menu(q).powerItem(), ModItems.ENDERCHEST), "window: the menu knows the power item");
        check(!BackpackAccess.powerAction(q, 99), "window: unknown actions are ignored");
        q.closeContainer();
    }

    private static void feedOff(ItemStack bag, Identifier power, boolean off) {
        var st = new dev.lumenmc.backpacks.power.PowerState(bag, power);
        if (off) st.setBoolean(dev.lumenmc.backpacks.power.Powers.ENABLED, false);
        else st.remove(dev.lumenmc.backpacks.power.Powers.ENABLED);
    }

    private static int countAll(ItemStack bag, String itemId) {
        Map<String, Integer> m = new TreeMap<>();
        count(bag, m);
        return m.getOrDefault(itemId, 0);
    }

    private BackpackMenu menu(ServerPlayer who) {
        return who.containerMenu instanceof BackpackMenu m ? m : null;
    }

    private int playerMenuSlot(BackpackMenu m, int invSlot) {
        for (int i = 0; i < m.slots.size(); i++) {
            var s = m.slots.get(i);
            if (s.container == p.getInventory() && s.getContainerSlot() == invSlot) return i;
        }
        throw new IllegalStateException("no menu slot for inventory slot " + invSlot);
    }

    private int shulkerMenuSlot(BackpackMenu m) {
        for (int i = 0; i < m.storageSlots(); i++) if (m.getSlot(i).getItem().is(Items.SHULKER_BOX)) return i;
        throw new IllegalStateException("no shulker");
    }

    /** A random menu slot, except the two buttons that replace the window (wear / ender chest): those have their own tests. */
    private static int pickSlot(Random rnd, BackpackMenu m) {
        while (true) {
            int slot = rnd.nextInt(m.slots.size());
            int c = slot - m.controlStart();
            if (c == BackpackView.C_WEAR || c == BackpackView.C_ENDER) continue;
            return slot;
        }
    }

    @SafeVarargs
    private static java.util.function.Supplier<ItemStack>[] poolOf(java.util.function.Supplier<ItemStack>... s) {
        return s;
    }

    private void fuzz(ItemStack bag) {
        Random rnd = new Random(1234);
        var inv = p.getInventory();
        inv.clearContent();
        java.util.function.Supplier<ItemStack>[] pool = poolOf(
                () -> new ItemStack(Items.DIAMOND, 1 + new Random().nextInt(64)), () -> new ItemStack(Items.COBBLESTONE, 1 + new Random().nextInt(64)),
                () -> new ItemStack(Items.OAK_LOG, 1 + new Random().nextInt(64)), () -> new ItemStack(Items.IRON_PICKAXE),
                () -> new ItemStack(Items.DIAMOND_SWORD), () -> new ItemStack(Items.TOTEM_OF_UNDYING), () -> ModItems.power(ModItems.CORE),
                () -> new ItemStack(Items.APPLE, 1 + new Random().nextInt(64)), () -> new ItemStack(Items.EGG, 1 + new Random().nextInt(16)),
                () -> new ItemStack(Items.SHULKER_BOX), ModItems::backpack, () -> new ItemStack(Items.STICK, 1 + new Random().nextInt(64)),
                () -> ModItems.power(ModItems.MAGNET), () -> ModItems.power(ModItems.AUTOFEED), () -> ModItems.power(ModItems.ENDERCHEST),
                () -> ModItems.power(ModItems.TOTEM), () -> new ItemStack(Items.CHEST), () -> new ItemStack(Items.HEART_OF_THE_SEA),
                () -> {
                    ItemStack box = new ItemStack(Items.SHULKER_BOX); // vanilla lets a chest (our backpack) into a shulker; the rules must still catch it
                    box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(ModItems.backpack(), new ItemStack(Items.DIAMOND, 2))));
                    return box;
                });
        // the worn backpack gets reopened so the menu's reference is the worn slot; also fuzz a carried one in a second round
        for (int round = 0; round < 2; round++) {
            inv.clearContent();
            ItemStack target = bag;
            if (round == 0) {
                BackpackAccess.openWorn(p);
            } else {
                p.closeContainer();
                ItemStack carried = ModItems.backpack();
                inv.setItem(9, carried);
                BackpackAccess.openFromInventory(p, 9);
                target = carried;
            }
            BackpackMenu m = menu();
            check(m != null, "fuzz round " + round + ": menu open");
            for (int i = 0; i < 20; i++) {
                ItemStack s = pool[rnd.nextInt(pool.length)].get();
                if (s.is(Items.SHULKER_BOX) && ItemContainerContents.EMPTY.equals(s.get(DataComponents.CONTAINER)) && rnd.nextBoolean()) {
                    s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 5), ItemStack.EMPTY,
                            new ItemStack(Items.APPLE, 3))));
                }
                int slot = rnd.nextInt(36);
                if (slot == (round == 1 ? 9 : -1)) continue;
                inv.setItem(slot, s);
            }
            Map<String, Integer> start = census();
            ContainerInput[] inputs = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE,
                    ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.PICKUP_ALL};
            boolean ok = true;
            String badStep = null;
            for (int step = 0; step < 4000 && ok; step++) {
                int slotCount = m.slots.size();
                int slot = pickSlot(rnd, m);
                if (rnd.nextInt(25) == 0) {
                    // drag across three slots
                    int type = rnd.nextInt(2);
                    m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, type), ContainerInput.QUICK_CRAFT, p);
                    for (int k = 0; k < 3; k++) m.clicked(pickSlot(rnd, m), AbstractContainerMenu.getQuickcraftMask(1, type), ContainerInput.QUICK_CRAFT, p);
                    m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, type), ContainerInput.QUICK_CRAFT, p);
                } else {
                    ContainerInput in = inputs[rnd.nextInt(inputs.length)];
                    int button = in == ContainerInput.SWAP ? (rnd.nextInt(10) == 0 ? 40 : rnd.nextInt(9)) : rnd.nextInt(2);
                    m.clicked(slot, button, in, p);
                }
                if (step % 40 == 39) {
                    String why = powerBurst(rnd);
                    if (why != null) {
                        ok = false;
                        badStep = "step " + step + " power burst: " + why;
                    }
                    start = census(); // what the power legitimately moved or ate is the new baseline
                }
                if (step % 7 == 0 || step == 3999) {
                    Map<String, Integer> now = census();
                    if (!now.equals(start)) {
                        ok = false;
                        badStep = "step " + step + " start=" + start + " now=" + now;
                    }
                    // write-through: the stack always equals the live container
                    var saved = BackpackData.read(target);
                    var live = m.serverContainer().getItems();
                    for (int i = 0; i < BackpackLayout.TOTAL && ok; i++) {
                        if (!ItemStack.matches(saved.get(i), live.get(i))) {
                            ok = false;
                            badStep = "step " + step + " saved/live differ at slot " + i;
                        }
                    }
                    // no UI filler ever outside the window
                    if (ModItems.isUiFiller(m.getCarried())) {
                        ok = false;
                        badStep = "step " + step + " a filler item is on the cursor";
                    }
                    for (int i = 0; i < inv.getContainerSize() && ok; i++) {
                        if (ModItems.isUiFiller(inv.getItem(i))) {
                            ok = false;
                            badStep = "step " + step + " a filler item is in the inventory at " + i;
                        }
                    }
                    // no backpack ever inside the backpack (nor a shulker or bundle carrying one)
                    for (int i = 0; i < BackpackLayout.TOTAL && ok; i++) {
                        if (BackpackRules.holdsBackpack(saved.get(i), 0)) {
                            ok = false;
                            badStep = "step " + step + " backpack inside backpack at " + i;
                        }
                    }
                    if (!m.stillValid(p)) {
                        ok = false;
                        badStep = "step " + step + " menu became invalid";
                    }
                }
            }
            check(ok, "fuzz round " + round + ": 4000 random clicks, nothing created/lost, always saved, never nested" + (badStep == null ? "" : " :: " + badStep));
            // hand everything back to the inventory view so the next round starts clean
            m.setCarried(ItemStack.EMPTY);
            p.closeContainer();
            if (round == 0) {
                // keep the worn backpack's contents for the death check: they stay on it
            }
        }
        // restore: wear the original bag again for the death check
        inv.clearContent();
        if (WornBackpack.get(p) != bag) WornBackpack.set(p, bag);
    }
}
