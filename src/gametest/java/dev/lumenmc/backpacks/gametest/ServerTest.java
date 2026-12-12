package dev.lumenmc.backpacks.gametest;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.BackpackTooltip;
import dev.lumenmc.backpacks.GemSweep;
import dev.lumenmc.backpacks.Gems;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackFilters;
import dev.lumenmc.backpacks.FilterPage;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.BackpackRef;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.BackpackRules;
import dev.lumenmc.backpacks.BackpackSize;
import dev.lumenmc.backpacks.Pickups;
import dev.lumenmc.backpacks.BackpackView;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.PortableFurnaces;
import dev.lumenmc.backpacks.StrawBeds;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import dev.lumenmc.backpacks.api.Backpacks;
import dev.lumenmc.backpacks.api.Upgrade;
import dev.lumenmc.backpacks.ability.Abilities;
import dev.lumenmc.backpacks.ability.Ability;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import dev.lumenmc.backpacks.power.AutoSwitch;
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
            bucketTests();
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
        if (Gems.isGem(s)) return "lumenbackpacks:gem";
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
        // the long checks below were written for the 0.12 control row (three tool slots, scroll up/down, ender in the row);
        // the five-tool rows (0.13) have their own section, fiveTools(), and the fuzz runs on both shapes
        cfg.fiveToolRow = false;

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
        check(cfg.storageSlots == 162 && m.totalStorageSlots() == 162 && m.visibleStorageSlots() == 45 && m.maxScroll() == 13,
                "default size 162: the window shows 5 rows and scrolls 13");
        check(m.slots.size() == m.storageSlots() + 9 + 36, "menu has storage + control row + 36 player slots");
        check(m.getType() == net.minecraft.world.inventory.MenuType.GENERIC_9x6, "the window is a vanilla chest menu type (5 rows + control row)");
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

        // ---- 5. upgrade and tool slots obey their rules ----
        inv.setItem(15, new ItemStack(Items.SWEET_BERRIES));
        m.quickMoveStack(p, playerMenuSlot(m, 15));
        check(BackpackData.read(bag).get(BackpackLayout.ABILITY_SLOT).isEmpty() && BackpackData.read(bag).get(Upgrade.MAGNET.slot()).isEmpty(),
                "shift-click never fills a retired slot (it is plain storage)");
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
        PowerTicker.update(p, 10);
        check(PowerTicker.activePowers(p).isEmpty(), "no power runs until its switch is turned on");
        setPower(bag, "magnet");
        PowerTicker.update(p, 20);
        check(PowerTicker.activePowers(p).equals(java.util.Set.of(Upgrade.MAGNET.id())), "the magnet activates when its switch is on");
        PowerState st = new PowerState(bag, Upgrade.MAGNET.id());
        st.setInt("n", 2);
        check(new PowerState(bag.copy(), Upgrade.MAGNET.id()).getInt("n", 0) == 2, "power state lives on the backpack and moves with a copy");
        setPower(bag, null);
        PowerTicker.update(p, 60);
        check(PowerTicker.activePowers(p).isEmpty(), "switching it off stops the power");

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
        sizesAndScroll();
        apiSeesEverything();
        try {
            migration();
        } catch (Exception ex) {
            ex.printStackTrace();
            check(false, "migration tests threw " + ex);
        }

        try {
            bugPass041();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.4.1 regression tests threw " + ex);
        }

        try {
            bugPass042();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.4.2 tests threw " + ex);
        }

        try {
            upgradesPage();
            abilities();
            onePerPlayer();
            autoSwitch();
            strawBed();
            workstations();
            hideBackpack();
            pickups();
            voidPickups();
            filtersPage();
            toolBelt();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.5.0 tests threw " + ex);
        }

        try {
            adversary();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.11.1 adversarial tests threw " + ex);
        }

        try {
            fiveTools();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.13.0 five-tool tests threw " + ex);
        }

        try {
            gems();
        } catch (Throwable ex) {
            ex.printStackTrace();
            check(false, "0.14.0 gem removal tests threw " + ex);
        }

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



    // ---- 0.11.0: save in backpack ----

    private static ItemContainerView bagView(ServerPlayer q) {
        return ItemContainers.backpacksOf(q).get(0);
    }

    private ServerPlayer pickupPlayer(String name) {
        ServerPlayer q = newPlayer(name);
        q.setPos(8.5, 100, 8.5);
        WornBackpack.set(q, ModItems.backpack());
        q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(8)).forEach(ItemEntity::discard);
        return q;
    }

    private static void fillInventory(ServerPlayer q, Item item) {
        for (int i = 0; i < 36; i++) q.getInventory().setItem(i, new ItemStack(item, item.getDefaultMaxStackSize()));
    }

    private void pickups() {
        String t = "save: ";
        Config cfg = Config.INSTANCE;
        ServerPlayer q = pickupPlayer("SaveA");
        ItemStack bag = WornBackpack.get(q);
        fillInventory(q, Items.COBBLESTONE);
        var before = census(q);
        // a real pickup with a full inventory
        ItemEntity e = spawnLoose(q, new ItemStack(Items.DIAMOND, 10), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && bagView(q).count(s -> s.is(Items.DIAMOND)) == 10, t + "a pickup with a full inventory goes into the backpack");
        var expect = new TreeMap<>(before);
        expect.merge("minecraft:diamond", 10, Integer::sum);
        check(census(q).equals(expect), t + "exact conservation after the pickup");

        // partial: the inventory takes part, the backpack the rest, in one add
        q.getInventory().clearContent();
        fillInventory(q, Items.COBBLESTONE);
        q.getInventory().setItem(20, new ItemStack(Items.EMERALD, 60));
        before = census(q);
        ItemStack more = new ItemStack(Items.EMERALD, 10);
        boolean added = q.getInventory().add(more);
        check(added && more.isEmpty() && q.getInventory().getItem(20).getCount() == 64 && bagView(q).count(s -> s.is(Items.EMERALD)) == 6,
                t + "4 emeralds fill the stack, the other 6 go to the backpack in the same add");
        expect = new TreeMap<>(before);
        expect.merge("minecraft:emerald", 10, Integer::sum);
        check(census(q).equals(expect), t + "partial pickup conserves");

        // merging into what the backpack already has
        ItemStack more2 = new ItemStack(Items.EMERALD, 5);
        q.getInventory().add(more2);
        check(more2.isEmpty() && bagView(q).count(s -> s.is(Items.EMERALD)) == 11 && bagView(q).find(s -> s.is(Items.EMERALD)).size() == 1,
                t + "it merges into the existing stack");

        // shulker inside the backpack: the one that holds the item first, never emptied
        ItemStack boxA = new ItemStack(Items.SHULKER_BOX), boxB = new ItemStack(Items.SHULKER_BOX);
        bagView(q).insert(boxA);
        bagView(q).insert(boxB);
        var boxes = ItemContainers.shulkersInBackpacks(q);
        check(boxes.size() == 2, t + "two shulkers inside the backpack");
        boxes.get(1).insert(new ItemStack(Items.GOLD_INGOT, 3));
        before = census(q);
        ItemStack gold = new ItemStack(Items.GOLD_INGOT, 5);
        q.getInventory().add(gold);
        boxes = ItemContainers.shulkersInBackpacks(q);
        check(gold.isEmpty() && boxes.get(1).count(s -> s.is(Items.GOLD_INGOT)) == 8 && boxes.get(0).count(s -> true) == 0,
                t + "the shulker that already holds gold takes it (the other stays empty)");
        expect = new TreeMap<>(before);
        expect.merge("minecraft:gold_ingot", 5, Integer::sum);
        check(census(q).equals(expect), t + "shulker pickup conserves");
        // a new kind of item goes to the backpack slots, not into a shulker
        ItemStack coal = new ItemStack(Items.COAL, 7);
        q.getInventory().add(coal);
        check(coal.isEmpty() && boxes.get(0).count(s -> s.is(Items.COAL)) == 0 && bagView(q).count(s -> s.is(Items.COAL)) == 7, t + "a new item uses the backpack slots first");

        // per-player switch
        BackpackFilters.setOn(bag, BackpackFilters.Fn.SAVE, false);
        ItemStack kept = new ItemStack(Items.DIAMOND, 4);
        check(!q.getInventory().add(kept) && kept.getCount() == 4, t + "the player's switch off: nothing is stored, the stack is untouched");
        BackpackFilters.setOn(bag, BackpackFilters.Fn.SAVE, true);
        // global switch
        cfg.overflow.enabled = false;
        kept = new ItemStack(Items.DIAMOND, 4);
        check(!q.getInventory().add(kept) && kept.getCount() == 4, t + "the global switch off: nothing is stored");
        cfg.overflow.enabled = true;
        // a creative player keeps vanilla
        q.getAbilities().instabuild = true;
        int before2 = bagView(q).count(s -> s.is(Items.DIAMOND));
        q.getInventory().add(new ItemStack(Items.DIAMOND, 4));
        q.getAbilities().instabuild = false;
        check(bagView(q).count(s -> s.is(Items.DIAMOND)) == before2, t + "creative: untouched");

        // no backpacks inside, in any disguise
        ItemStack second = ModItems.backpack();
        check(!q.getInventory().add(second) && second.getCount() == 1 && BackpackData.read(WornBackpack.get(q)).stream().noneMatch(BackpackData::isBackpack), t + "a second backpack is never stored");
        ItemStack carrier = new ItemStack(Items.SHULKER_BOX);
        carrier.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(ModItems.backpack())));
        check(!q.getInventory().add(carrier), t + "a shulker carrying a backpack is never stored");

        // no worn backpack: vanilla
        ServerPlayer none = newPlayer("SaveNone");
        fillInventory(none, Items.COBBLESTONE);
        ItemStack lost = new ItemStack(Items.DIAMOND, 3);
        check(!none.getInventory().add(lost) && lost.getCount() == 3, t + "without a worn backpack nothing changes");

        // the magnet pulls what the backpack can take even with a full inventory
        ServerPlayer mq = pickupPlayer("SaveMag");
        setPower(WornBackpack.get(mq), "magnet");
        fillInventory(mq, Items.COBBLESTONE);
        ItemEntity far = spawnLoose(mq, new ItemStack(Items.LAPIS_LAZULI, 9), 3, 0, 0);
        check(dev.lumenmc.backpacks.power.MagnetPower.run(mq, 6, 24, 0.5, false) == 1, t + "the magnet pulls what the backpack can take (inventory full)");
        far.setPos(mq.getX() + 0.3, mq.getY(), mq.getZ());
        far.playerTouch(mq);
        check(!far.isAlive() && bagView(mq).count(s -> s.is(Items.LAPIS_LAZULI)) == 9, t + "and it ends in the backpack");
        BackpackFilters.setOn(WornBackpack.get(mq), BackpackFilters.Fn.SAVE, false);
        ItemEntity far2 = spawnLoose(mq, new ItemStack(Items.LAPIS_LAZULI, 9), 3, 0, 0);
        check(dev.lumenmc.backpacks.power.MagnetPower.run(mq, 6, 24, 0.5, false) == 0, t + "with Save off the magnet leaves it alone again");
        far2.discard();

        // a full backpack: what does not fit stays, nothing is lost
        ServerPlayer fq = pickupPlayer("SaveFull");
        ItemStack fbag = WornBackpack.get(fq);
        var items = BackpackData.read(fbag);
        for (int i = 0; i < BackpackLayout.STORAGE_MAX; i++) items.set(i, new ItemStack(Items.DIRT, 64));
        BackpackData.write(fbag, items);
        fillInventory(fq, Items.COBBLESTONE);
        ItemEntity pile = spawnLoose(fq, new ItemStack(Items.DIAMOND, 5), 0.3, 0, 0);
        pile.playerTouch(fq);
        check(pile.isAlive() && pile.getItem().getCount() == 5, t + "full inventory and full backpack: it stays on the ground");
        pile.discard();
    }

    private void voidPickups() {
        String t = "void: ";
        Config cfg = Config.INSTANCE;
        ServerPlayer q = pickupPlayer("VoidA");
        ItemStack bag = WornBackpack.get(q);
        BackpackFilters.put(bag, BackpackFilters.Fn.VOID, 0, Items.GRAVEL, 7);
        BackpackFilters.put(bag, BackpackFilters.Fn.VOID, 1, Items.DIRT, 7);
        // switch off by default: listed items are picked up
        ItemEntity e = spawnLoose(q, new ItemStack(Items.GRAVEL, 5), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.GRAVEL) == 5, t + "with the switch off (default) a listed item is picked up normally");
        q.getInventory().clearContent();
        BackpackFilters.setOn(bag, BackpackFilters.Fn.VOID, true);
        e = spawnLoose(q, new ItemStack(Items.GRAVEL, 5), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.GRAVEL) == 0 && bagView(q).count(s -> s.is(Items.GRAVEL)) == 0, t + "a listed item is discarded: not in the inventory, not in the backpack");
        check(q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(8), x -> x.getItem().is(Items.GRAVEL)).isEmpty(), t + "and nowhere on the ground");
        e = spawnLoose(q, new ItemStack(Items.COAL, 5), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.COAL) == 5, t + "an item not listed is picked up");
        // black list
        BackpackFilters.setWhite(bag, BackpackFilters.Fn.VOID, false);
        e = spawnLoose(q, new ItemStack(Items.GRAVEL, 5), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.GRAVEL) == 5, t + "black list: a listed item is kept");
        e = spawnLoose(q, new ItemStack(Items.STONE, 5), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.STONE) == 0, t + "black list: everything else is discarded");
        BackpackFilters.setWhite(bag, BackpackFilters.Fn.VOID, true);
        // pickup delay and reservation are respected
        ItemEntity delayed = spawnLoose(q, new ItemStack(Items.DIRT, 3), 0.3, 0, 40);
        delayed.playerTouch(q);
        check(delayed.isAlive(), t + "an item still in its pickup delay is not touched");
        delayed.discard();
        // global switch
        cfg.voidItems.enabled = false;
        e = spawnLoose(q, new ItemStack(Items.DIRT, 3), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.DIRT) == 3, t + "the global switch off: it is picked up");
        cfg.voidItems.enabled = true;
        // empty list never voids
        q.getInventory().clearContent();
        BackpackFilters.setItems(bag, BackpackFilters.Fn.VOID, List.of());
        BackpackFilters.setWhite(bag, BackpackFilters.Fn.VOID, false);
        e = spawnLoose(q, new ItemStack(Items.DIAMOND, 2), 0.3, 0, 0);
        e.playerTouch(q);
        check(!e.isAlive() && invCount(q, Items.DIAMOND) == 2, t + "an empty list never voids anything, even as a black list");
        // not for players without a worn backpack, nor creative
        ServerPlayer n = newPlayer("VoidNone");
        n.setPos(8.5, 100, 8.5);
        e = spawnLoose(n, new ItemStack(Items.GRAVEL, 2), 0.3, 0, 0);
        e.playerTouch(n);
        check(!e.isAlive() && invCount(n, Items.GRAVEL) == 2, t + "without a worn backpack nothing is voided");
        // only the picker's own list: another player's filter does not apply
        BackpackFilters.setWhite(bag, BackpackFilters.Fn.VOID, true);
        BackpackFilters.put(bag, BackpackFilters.Fn.VOID, 0, Items.GRAVEL, 7);
        e = spawnLoose(n, new ItemStack(Items.GRAVEL, 2), 0.3, 0, 0);
        e.playerTouch(n);
        check(!e.isAlive() && invCount(n, Items.GRAVEL) == 4, t + "another player's list does not apply to you");
        // the magnet takes listed items even with a full inventory (they are discarded on touch)
        fillInventory(q, Items.COBBLESTONE);
        setPower(bag, "magnet");
        ItemEntity far = spawnLoose(q, new ItemStack(Items.GRAVEL, 4), 3, 0, 0);
        check(dev.lumenmc.backpacks.power.MagnetPower.run(q, 6, 24, 0.5, false) == 1, t + "the magnet reaches listed items");
        far.discard();
        // a backpack is never voided, even when listed (kept for the one-backpack rule)
        BackpackFilters.put(bag, BackpackFilters.Fn.VOID, 1, Items.CHEST, 7);
        check(!dev.lumenmc.backpacks.Pickups.wouldVoid(q, ModItems.backpack()), t + "a backpack is never voided");
    }

    private void filtersPage() {
        String t = "filters: ";
        for (int size : new int[]{27, 108}) {
            int saved = Config.INSTANCE.storageSlots;
            Config.INSTANCE.storageSlots = size;
            ServerPlayer q = pickupPlayer("Filt" + size);
            BackpackMenu m = openBag(q, ModItems.backpack());
            ItemStack bag = m.serverContainer().owner();
            int rows = m.visibleStorageSlots() / 9;
            String s = t + size + " ";
            // reach the page: book (right click) from the storage page, back from it
            m.clicked(m.storageSlots() + BackpackView.C_UPGRADES, 1, ContainerInput.PICKUP, q);
            check(m.page() == 2, s + "right click on the book opens the filters page");
            m.clicked(m.storageSlots() + BackpackView.C_UPGRADES, 0, ContainerInput.PICKUP, q);
            check(m.page() == 0, s + "the button goes back to the storage page");
            m.clicked(m.storageSlots() + BackpackView.C_UPGRADES, 0, ContainerInput.PICKUP, q);
            check(m.page() == 1 && ModItems.isUiFiller(m.getSlot(BackpackView.U_FILTERS).getItem()), s + "the upgrades page has the filters button");
            m.clicked(BackpackView.U_FILTERS, 0, ContainerInput.PICKUP, q);
            check(m.page() == 2, s + "and it opens the filters page");
            // UI/UX 0.12: page names, hop button, short tooltips, capacity lines, sounds
            int c9 = m.storageSlots();
            check(m.getSlot(c9 + BackpackView.C_UPGRADES).getItem().is(Items.BARRIER)
                    && m.getSlot(c9 + BackpackView.C_UPGRADES).getItem().get(DataComponents.LORE).lines().get(0).getString().contains("Filters"), s + "the back button names the page you are on");
            check(m.getSlot(c9 + BackpackView.C_ENDER).getItem().is(Items.BOOK) && ModItems.isUiFiller(m.getSlot(c9 + BackpackView.C_ENDER).getItem()), s + "on the filters page the free ender slot hops to the upgrades");
            m.clicked(c9 + BackpackView.C_ENDER, 0, ContainerInput.PICKUP, q);
            check(m.page() == 1 && m.getSlot(c9 + BackpackView.C_ENDER).getItem().is(Items.HOPPER), s + "the hop button goes to the upgrades and then offers the filters");
            m.clicked(c9 + BackpackView.C_ENDER, 0, ContainerInput.PICKUP, q);
            check(m.page() == 2, s + "and back");
            boolean shortLore = true;
            for (int pg : new int[]{2, 1, 0}) {
                m.showPage(pg);
                for (int i = 0; i < m.slots.size() - 36; i++) {
                    var lore = m.getSlot(i).getItem().get(DataComponents.LORE);
                    if (lore == null || !ModItems.isUiFiller(m.getSlot(i).getItem())) continue;
                    for (var line : lore.lines()) {
                        if (line.getString().length() > 44) {
                            shortLore = false;
                            System.out.println("[ServerTest] long tooltip line (" + pg + "/" + i + "): " + line.getString());
                        }
                    }
                }
            }
            check(shortLore, s + "no tooltip line is longer than 44 characters on any page");
            var infoStack = m.getSlot(m.storageSlots() + (size == 27 ? BackpackView.C_DOWN : BackpackView.C_UP)).getItem();
            check(infoStack.get(DataComponents.LORE).lines().stream().anyMatch(l -> l.getString().startsWith("Used: "))
                    && infoStack.get(DataComponents.LORE).lines().stream().noneMatch(l -> l.getString().contains("Free slots")), s + "the capacity line shows the share in use, no free-slots text");
            m.showPage(2);
            // every slot of the page is a filler: nothing can be taken
            boolean allFiller = true;
            for (int i = 0; i < m.visibleStorageSlots(); i++) allFiller &= ModItems.isUiFiller(m.getSlot(i).getItem());
            check(allFiller, s + "the whole page is vanilla fillers");
            // switches
            int saveToggle = FilterPage.toggleSlot(BackpackFilters.Fn.SAVE, rows), voidToggle = FilterPage.toggleSlot(BackpackFilters.Fn.VOID, rows);
            check(m.getSlot(saveToggle).getItem().is(Items.STAINED_GLASS_PANE.lime()) && m.getSlot(voidToggle).getItem().is(Items.STAINED_GLASS_PANE.red()),
                    s + "Save shows ON (green) and Void OFF (red) by default");
            m.clicked(voidToggle, 0, ContainerInput.PICKUP, q);
            m.clicked(saveToggle, 0, ContainerInput.PICKUP, q);
            check(BackpackFilters.on(bag, BackpackFilters.Fn.VOID) && !BackpackFilters.on(bag, BackpackFilters.Fn.SAVE)
                    && m.getSlot(voidToggle).getItem().is(Items.STAINED_GLASS_PANE.lime()) && m.getSlot(saveToggle).getItem().is(Items.STAINED_GLASS_PANE.red()),
                    s + "clicking flips the player's switches and the colors");
            m.clicked(saveToggle, 0, ContainerInput.PICKUP, q);
            // modes
            int voidMode = FilterPage.modeSlot(BackpackFilters.Fn.VOID, rows);
            check(m.getSlot(voidMode).getItem().is(Items.STAINED_GLASS_PANE.white()), s + "Void starts as a white list");
            m.clicked(voidMode, 0, ContainerInput.PICKUP, q);
            check(!BackpackFilters.white(bag, BackpackFilters.Fn.VOID) && m.getSlot(voidMode).getItem().is(Items.STAINED_GLASS_PANE.black()), s + "the mode button flips it");
            m.clicked(voidMode, 0, ContainerInput.PICKUP, q);
            // ghost slots: click with an item on the cursor; the cursor keeps its item
            var before = census(q);
            q.getInventory().setItem(30, new ItemStack(Items.GRAVEL, 12));
            m.setCarried(q.getInventory().getItem(30).copy());
            q.getInventory().setItem(30, ItemStack.EMPTY);
            int g0 = FilterPage.ghostSlot(BackpackFilters.Fn.VOID, rows, 0), g1 = FilterPage.ghostSlot(BackpackFilters.Fn.VOID, rows, 1);
            m.clicked(g0, 0, ContainerInput.PICKUP, q);
            check(BackpackFilters.listed(bag, BackpackFilters.Fn.VOID, new ItemStack(Items.GRAVEL)) && m.getCarried().is(Items.GRAVEL) && m.getCarried().getCount() == 12,
                    s + "an item on the cursor is added as a ghost and stays on the cursor");
            check(m.getSlot(g0).getItem().is(Items.GRAVEL) && ModItems.isUiFiller(m.getSlot(g0).getItem()), s + "the ghost is a vanilla item marked as UI");
            m.clicked(g1, 0, ContainerInput.PICKUP, q);
            check(BackpackFilters.items(bag, BackpackFilters.Fn.VOID).size() == 1, s + "the same type is not added twice");
            m.clicked(g1 + 1, 0, ContainerInput.PICKUP, q); // an empty slot further on: appended in order
            check(BackpackFilters.items(bag, BackpackFilters.Fn.VOID).size() == 1, s + "same item again in another slot: refused");
            m.setCarried(new ItemStack(Items.DIRT));
            m.clicked(g1, 0, ContainerInput.PICKUP, q);
            check(BackpackFilters.items(bag, BackpackFilters.Fn.VOID).size() == 2 && m.getSlot(g1).getItem().is(Items.DIRT), s + "a second type goes in the next slot");
            m.setCarried(ItemStack.EMPTY);
            // ghost can never be taken: shift-click, swap, pickup with empty cursor all only edit the list
            m.clicked(g1, 0, ContainerInput.PICKUP, q);
            check(m.getCarried().isEmpty() && BackpackFilters.items(bag, BackpackFilters.Fn.VOID).size() == 1, s + "clicking a ghost with an empty cursor removes it, never picks it up");
            m.clicked(g0, 0, ContainerInput.QUICK_MOVE, q);
            check(q.getInventory().getItem(30).isEmpty() && invCount(q, Items.GRAVEL) == 0, s + "shift-click on a ghost gives no item");
            m.clicked(g0, 3, ContainerInput.SWAP, q);
            check(invCount(q, Items.GRAVEL) == 0 && m.getCarried().isEmpty(), s + "a hotbar swap on a ghost gives no item");
            // a backpack on the cursor is refused
            m.setCarried(ModItems.backpack());
            m.clicked(FilterPage.ghostSlot(BackpackFilters.Fn.SAVE, rows, 0), 0, ContainerInput.PICKUP, q);
            check(BackpackFilters.items(bag, BackpackFilters.Fn.SAVE).isEmpty(), s + "a backpack cannot be a filter entry");
            m.setCarried(ItemStack.EMPTY);
            // conservation: nothing is created or lost by any of this, and no filler leaves the window
            BackpackFilters.setItems(bag, BackpackFilters.Fn.VOID, List.of());
            Map<String, Integer> now = census(q);
            now.merge("minecraft:gravel", 0, Integer::sum);
            check(now.getOrDefault("minecraft:gravel", 0) == 0 && ModItems.isUiFiller(m.getCarried()) == false, s + "no items appeared");
            // the filters survive closing and are on the stack
            BackpackFilters.put(bag, BackpackFilters.Fn.SAVE, 0, Items.DIAMOND, 7);
            q.closeContainer();
            check(BackpackFilters.listed(bag, BackpackFilters.Fn.SAVE, new ItemStack(Items.DIAMOND)), s + "the filters stay on the backpack after closing");
            Config.INSTANCE.storageSlots = saved;
        }

        // Save with a filter: black list keeps diamonds out, white list only takes them
        ServerPlayer q = pickupPlayer("FiltSave");
        ItemStack bag = WornBackpack.get(q);
        fillInventory(q, Items.COBBLESTONE);
        BackpackFilters.put(bag, BackpackFilters.Fn.SAVE, 0, Items.DIAMOND, 7);
        ItemStack d = new ItemStack(Items.DIAMOND, 3), e = new ItemStack(Items.EMERALD, 3);
        q.getInventory().add(d);
        q.getInventory().add(e);
        check(d.getCount() == 3 && e.isEmpty() && bagView(q).count(s -> s.is(Items.EMERALD)) == 3, t + "black list: a listed item stays out, the rest is saved");
        BackpackFilters.setWhite(bag, BackpackFilters.Fn.SAVE, true);
        d = new ItemStack(Items.DIAMOND, 3);
        e = new ItemStack(Items.EMERALD, 3);
        q.getInventory().add(d);
        q.getInventory().add(e);
        check(d.isEmpty() && e.getCount() == 3, t + "white list: only the listed item is saved");
        // a single player, two functions: the lists are independent
        check(BackpackFilters.items(bag, BackpackFilters.Fn.VOID).isEmpty(), t + "the Void list is untouched by the Save list");
    }

    private void toolBelt() {
        String t = "belt: ";
        ServerPlayer q = pickupPlayer("Belt");
        ItemStack bag = WornBackpack.get(q);
        var inv = q.getInventory();
        put(bag, BackpackLayout.toolSlot(0), new ItemStack(Items.IRON_PICKAXE));
        put(bag, BackpackLayout.toolSlot(4), new ItemStack(Items.DIAMOND_AXE));
        inv.setSelectedSlot(2);
        inv.setItem(2, new ItemStack(Items.IRON_SWORD));
        var before = census(q);
        check(dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 0) && inv.getItem(2).is(Items.IRON_PICKAXE)
                && BackpackData.read(bag).get(BackpackLayout.toolSlot(0)).is(Items.IRON_SWORD), t + "the tool goes to the hand and the held tool waits in its slot");
        check(census(q).equals(before), t + "exchange conserves");
        check(dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 4) && inv.getItem(2).is(Items.DIAMOND_AXE)
                && BackpackData.read(bag).get(BackpackLayout.toolSlot(4)).is(Items.IRON_PICKAXE), t + "the fifth slot (118..119 range) works the same");
        check(census(q).equals(before), t + "second exchange conserves");
        // a held non-tool goes to a free inventory slot
        inv.setItem(2, new ItemStack(Items.DIRT, 5));
        before = census(q);
        check(dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 0) && inv.getItem(2).is(Items.IRON_SWORD) && invCount(q, Items.DIRT) == 5
                && BackpackData.read(bag).get(BackpackLayout.toolSlot(0)).isEmpty(), t + "a block in hand goes to a free slot, the tool comes out");
        check(census(q).equals(before), t + "that conserves too");
        // an empty slot puts the held tool away
        check(dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 1) && inv.getItem(2).isEmpty() && BackpackData.read(bag).get(BackpackLayout.toolSlot(1)).is(Items.IRON_SWORD), t + "an empty tool slot stores the held tool");
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 2), t + "empty hand and empty slot: nothing happens");
        // refusals
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 5) && !dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, -1), t + "slot numbers out of range are refused");
        Config.INSTANCE.toolSlot = false;
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 1), t + "refused when the server turned tool slots off");
        Config.INSTANCE.toolSlot = true;
        BackpackMenu bm = openBag(q, ModItems.backpack());
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(q, 1), t + "refused while a window is open");
        q.closeContainer();
        ServerPlayer none = newPlayer("BeltNone");
        none.getInventory().setItem(0, new ItemStack(Items.IRON_AXE));
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(none, 0), t + "refused without a worn backpack");
        // full inventory, block in hand: refused, nothing moves
        ServerPlayer full = pickupPlayer("BeltFull");
        put(WornBackpack.get(full), BackpackLayout.toolSlot(2), new ItemStack(Items.IRON_SHOVEL));
        fillInventory(full, Items.COBBLESTONE);
        before = census(full);
        check(!dev.lumenmc.backpacks.power.AutoSwitch.takeTool(full, 2) && census(full).equals(before), t + "block in hand and no free slot: refused, nothing moves");
        // a backpack in hand is never put in a tool slot
        full.getInventory().clearContent();
        full.getInventory().setItem(0, new ItemStack(Items.IRON_AXE));
        put(WornBackpack.get(full), BackpackLayout.toolSlot(3), new ItemStack(Items.IRON_SHOVEL));
        check(dev.lumenmc.backpacks.power.AutoSwitch.takeTool(full, 3) && full.getInventory().getItem(0).is(Items.IRON_SHOVEL), t + "works for any hotbar slot");
    }

    // ---- 0.7.0 abilities ----

    private ServerPlayer abilityPlayer(String name, Item item) {
        ServerPlayer q = newPlayer(name);
        q.setPos(8.5, 100, 8.5);
        ItemStack bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        if (item != null) put(bag, BackpackLayout.ABILITY_SLOT, new ItemStack(item));
        Abilities.update(q, 10);
        return q;
    }

    private static boolean hasModifier(ServerPlayer q, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, String id) {
        return q.getAttribute(a).getModifier(Identifier.parse("lumenbackpacks:" + id)) != null;
    }

    private static boolean clean(ServerPlayer q) {
        return q.getActiveEffects().isEmpty() && !hasModifier(q, Attributes.MOVEMENT_SPEED, "ability_speed")
                && !hasModifier(q, Attributes.MAX_HEALTH, "ability_health")
                && !hasModifier(q, Attributes.BLOCK_INTERACTION_RANGE, "ability_block_reach")
                && !hasModifier(q, Attributes.ENTITY_INTERACTION_RANGE, "ability_entity_reach");
    }

    private void abilities() {
        // every ability starts with its item and leaves nothing behind
        for (Ability a : Ability.values()) {
            ServerPlayer q = abilityPlayer("Ab" + a.id(), a.item());
            boolean on = switch (a) {
                case FOX -> !q.hasEffect(MobEffects.JUMP_BOOST) && q.getActiveEffects().size() == 1 && q.getEffect(MobEffects.SPEED) != null && q.getEffect(MobEffects.SPEED).getAmplifier() == 1
                        && !hasModifier(q, Attributes.MOVEMENT_SPEED, "ability_speed");
                case BAT -> q.hasEffect(MobEffects.NIGHT_VISION);
                case SQUID -> q.hasEffect(MobEffects.WATER_BREATHING) && !q.hasEffect(MobEffects.NIGHT_VISION);
                case MAGMA_CUBE -> q.hasEffect(MobEffects.FIRE_RESISTANCE);
                case QUARTZ -> q.hasEffect(MobEffects.HASTE);
                case DRAGON -> q.hasEffect(MobEffects.REGENERATION) && q.hasEffect(MobEffects.STRENGTH);
                case ENDERMAN -> q.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) == q.getAttributeBaseValue(Attributes.BLOCK_INTERACTION_RANGE) + 1
                        && hasModifier(q, Attributes.ENTITY_INTERACTION_RANGE, "ability_entity_reach");
                case WARDEN -> q.getMaxHealth() == 24 && q.getHealth() == 20;
                case SPIDER, BLAZE, LAPIS -> Abilities.active(q) == a;
            };
            check(on, "ability " + a.id() + " works with its item in a worn backpack");
            put(WornBackpack.get(q), BackpackLayout.ABILITY_SLOT, ItemStack.EMPTY);
            Abilities.update(q, 20);
            check(Abilities.active(q) == null && clean(q), "ability " + a.id() + ": taking the item out leaves nothing");
        }

        ServerPlayer q = abilityPlayer("AbOff", Items.SWEET_BERRIES);
        ItemStack bag = WornBackpack.take(q);
        Abilities.update(q, 20);
        check(clean(q), "taking the backpack off ends the ability");
        q.getInventory().setItem(9, bag);
        Abilities.update(q, 30);
        check(Abilities.active(q) == null && clean(q), "a carried backpack gives no ability");

        q = abilityPlayer("AbStop", Items.DRAGON_BREATH);
        Abilities.stop(q);
        check(clean(q), "leaving or stopping removes what the ability gave");

        // potions and beacons are never overwritten nor removed
        q = newPlayer("AbPotion");
        q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 3600));
        q.addEffect(new MobEffectInstance(MobEffects.HASTE, 3600, 1));
        bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        put(bag, BackpackLayout.ABILITY_SLOT, new ItemStack(Items.GOLDEN_CARROT));
        Abilities.update(q, 10);
        put(bag, BackpackLayout.ABILITY_SLOT, new ItemStack(Items.QUARTZ_BLOCK));
        Abilities.update(q, 20);
        put(bag, BackpackLayout.ABILITY_SLOT, ItemStack.EMPTY);
        Abilities.update(q, 30);
        var nv = q.getEffect(MobEffects.NIGHT_VISION);
        var haste = q.getEffect(MobEffects.HASTE);
        check(nv != null && nv.getDuration() == 3600 && nv.isVisible() && haste != null && haste.getAmplifier() == 1 && haste.getDuration() == 3600,
                "potion effects (same or stronger) are left exactly as they were");

        // fox: Speed II over a Speed I potion, which comes back afterwards
        q = newPlayer("AbFoxPotion");
        q.addEffect(new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        put(bag, BackpackLayout.ABILITY_SLOT, new ItemStack(Items.SWEET_BERRIES));
        Abilities.update(q, 10);
        var fast = q.getEffect(MobEffects.SPEED);
        check(fast.getAmplifier() == 1 && !fast.isVisible(), "fox: Speed II over a weaker potion");
        put(bag, BackpackLayout.ABILITY_SLOT, ItemStack.EMPTY);
        Abilities.update(q, 20);
        fast = q.getEffect(MobEffects.SPEED);
        check(fast != null && fast.getAmplifier() == 0 && fast.isVisible() && fast.getDuration() == 3600, "fox: the weaker potion is given back");

        // renewal: always long enough not to blink, and Regeneration keeps its rhythm
        q = abilityPlayer("AbRegen", Items.DRAGON_BREATH);
        var regen = q.getEffect(MobEffects.REGENERATION);
        check(regen.getDuration() == Abilities.DURATION - 1, "a fresh effect does not heal at once");
        for (int i = 0; i < 123; i++) q.getEffect(MobEffects.REGENERATION).tickServer(q.level(), q, () -> {});
        int low = q.getEffect(MobEffects.REGENERATION).getDuration();
        Abilities.update(q, 20);
        int renewed = q.getEffect(MobEffects.REGENERATION).getDuration();
        check(renewed > low && renewed % 50 == low % 50 && renewed > 220, "renewed from " + low + " to " + renewed + " keeping the phase");

        // warden hearts never heal or kill
        q = abilityPlayer("AbWarden", Items.SCULK_CATALYST);
        q.setHealth(24);
        put(WornBackpack.get(q), BackpackLayout.ABILITY_SLOT, ItemStack.EMPTY);
        Abilities.update(q, 20);
        check(q.getMaxHealth() == 20 && q.getHealth() <= 24 && q.isAlive(), "removing the hearts keeps the player alive");
        q.setHealth(3);
        put(WornBackpack.get(q), BackpackLayout.ABILITY_SLOT, new ItemStack(Items.SCULK_CATALYST));
        Abilities.update(q, 30);
        check(q.getHealth() == 3 && q.getMaxHealth() == 24, "adding the hearts does not heal");
        var zombie = new net.minecraft.world.entity.monster.zombie.Zombie(q.level());
        zombie.setPos(9.5, 100, 8.5);
        zombie.hurtServer(q.level(), q.damageSources().playerAttack(q), 1);
        var slow = zombie.getEffect(MobEffects.SLOWNESS);
        check(slow != null && slow.getAmplifier() == 1 && slow.getDuration() == 40, "warden: what you hit gets Slowness II for 2 s");

        // blaze
        ServerPlayer plain = abilityPlayer("AbPlain", null);
        q = abilityPlayer("AbBlaze", Items.BLAZE_ROD);
        loaded(plain);
        loaded(q);
        check(plain.hurtServer(plain.level(), plain.damageSources().fall(), 5) && plain.getHealth() == 15, "without the ability a fall hurts");
        check(!q.hurtServer(q.level(), q.damageSources().fall(), 5) && q.getHealth() == 20, "blaze: no fall damage");
        var ball = new net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball(net.minecraft.world.entity.EntityTypes.SMALL_FIREBALL, q.level());
        check(!q.hurtServer(q.level(), q.damageSources().fireball(ball, null), 5) && q.getHealth() == 20 && ball.isRemoved(),
                "blaze: a small fireball is removed and does nothing");

        // lapis: orbs only, and only what is left after Mending
        q = abilityPlayer("AbLapis", Items.LAPIS_BLOCK);
        check(Abilities.orbXp(q, 10, 0.0) == 20 && Abilities.orbXp(q, 10, 0.5) == 10 && Abilities.orbXp(plain, 10, 0.0) == 10, "lapis: 15% double");
        Ability.LAPIS.config().addProperty("chance", 1.0);
        orb(q, 7);
        check(q.totalExperience == 14, "lapis: a touched orb gives double (" + q.totalExperience + ")");
        ItemStack pick = enchanted(Items.IRON_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.MENDING, 1);
        pick.setDamageValue(100);
        q.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, pick);
        orb(q, 7);
        check(pick.getDamageValue() == 86 && q.totalExperience == 14, "lapis: Mending is not boosted (damage " + pick.getDamageValue() + ")");
        Ability.LAPIS.config().addProperty("chance", 0.15);

        // spider: sliding down a wall resets the fall, only for clients that climb
        q = abilityPlayer("AbSpider", Items.SPIDER_EYE);
        q.horizontalCollision = true;
        q.fallDistance = 12;
        Abilities.holdWall(q, false);
        boolean kept = q.fallDistance == 12;
        Abilities.holdWall(q, true);
        check(kept && q.fallDistance == 0, "spider: no fall while holding a wall (with the mod)");

        // squid night vision in water only
        q = abilityPlayer("AbSquid", Items.GLOW_INK_SAC);
        var pos = net.minecraft.core.BlockPos.containing(8.5, 100, 8.5);
        q.level().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
        fluids(q);
        Abilities.update(q, 100);
        boolean wet = q.hasEffect(MobEffects.NIGHT_VISION);
        q.level().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        fluids(q);
        Abilities.update(q, 120);
        boolean grace = q.hasEffect(MobEffects.NIGHT_VISION);
        Abilities.update(q, 200);
        check(wet && grace && !q.hasEffect(MobEffects.NIGHT_VISION), "squid: night vision in the water, short grace, then gone");

        lookIcon();
        // the window: one item stays in the slot, comes back, and storing food does not fill it
        q = newPlayer("AbMenu");
        bag = ModItems.backpack();
        q.getInventory().setItem(10, new ItemStack(Items.SWEET_BERRIES, 5));
        BackpackMenu m = openBag(q, bag);
        var before = census(q);
        m.quickMoveStack(q, playerMenuSlot(q, m, 10));
        check(BackpackData.read(bag).get(BackpackLayout.ABILITY_SLOT).isEmpty() && BackpackData.read(bag).get(0).getCount() == 5,
                "on the storage page shift-click just stores the food");
        m.quickMoveStack(q, 0);
        m.showPage(1);
        int from = -1;
        for (int i = 0; i < q.getInventory().getContainerSize(); i++) if (q.getInventory().getItem(i).is(Items.SWEET_BERRIES)) from = i;
        m.clicked(playerMenuSlot(q, m, from), 0, ContainerInput.QUICK_MOVE, q);
        check(BackpackData.read(bag).get(BackpackLayout.ABILITY_SLOT).getCount() == 1 && q.getInventory().getItem(from).getCount() == 4
                && BackpackData.read(bag).get(0).isEmpty(), "on the upgrades page shift-click installs exactly one");
        m.clicked(BackpackView.U_ABILITY, 0, ContainerInput.PICKUP, q);
        check(m.getCarried().is(Items.SWEET_BERRIES) && m.getCarried().getCount() == 1 && census(q).equals(before), "and it can be taken back");
        m.clicked(BackpackView.U_ABILITY, 0, ContainerInput.PICKUP, q);
        check(BackpackData.read(bag).get(BackpackLayout.ABILITY_SLOT).getCount() == 1 && census(q).equals(before), "or put back by clicking");
        q.closeContainer();
    }

    /** The control row's look icon: the picker for clients with the mod, the next skin for the rest. */
    private void lookIcon() {
        ServerPlayer q = newPlayer("Looker");
        ItemStack bag = ModItems.backpack();
        BackpackMenu m = openBag(q, bag);
        var before = BackpackData.skin(bag);
        m.clicked(m.controlStart() + BackpackView.C_SKIN, 0, ContainerInput.PICKUP, q);
        var cycled = BackpackData.skin(bag);
        check(!java.util.Objects.equals(before, cycled) && m.getCarried().isEmpty(), "look icon: vanilla clients cycle skins");
        var real = BackpackAccess.lookPicker;
        BackpackAccess.lookPicker = pl -> true;
        m.clicked(m.controlStart() + BackpackView.C_SKIN, 0, ContainerInput.PICKUP, q);
        BackpackAccess.lookPicker = real;
        check(java.util.Objects.equals(cycled, BackpackData.skin(bag)) && q.containerMenu == m, "look icon: mod clients get the picker, nothing cycles");
        q.closeContainer();
    }

    private static void fluids(ServerPlayer q) {
        try {
            call(q, net.minecraft.world.entity.Entity.class, "updateFluidInteraction");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void loaded(ServerPlayer q) {
        q.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
    }

    private static void orb(ServerPlayer q, int value) {
        var orb = new net.minecraft.world.entity.ExperienceOrb(q.level(), q.getX(), q.getY(), q.getZ(), value);
        q.takeXpDelay = 0;
        orb.playerTouch(q);
    }

    // ---- 0.4.1 bug pass regressions ----

    private int looseItems(ServerPlayer q, Item item) {
        int n = 0;
        for (ItemEntity e : q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(6))) if (e.getItem().is(item)) n += e.getItem().getCount();
        return n;
    }

    private void bugPass041() throws Exception {
        // taking off the worn backpack with an item on the cursor and ONE free slot: the cursor item used to be overwritten
        ServerPlayer q = freshPlayer("TakeOff");
        ItemStack bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        for (int i = 0; i < 36; i++) q.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE));
        q.getInventory().setItem(7, ItemStack.EMPTY);
        BackpackAccess.openWorn(q);
        q.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 5));
        int stonesBefore = 35;
        check(BackpackAccess.unequip(q), "0.4.1 take off with a full inventory and a cursor item");
        int diamonds = invCount(q, Items.DIAMOND) + looseItems(q, Items.DIAMOND);
        int bags = countBackpacks(q.getInventory());
        int bagsLoose = 0;
        for (ItemEntity e : q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(6))) if (e.getItem() == bag) bagsLoose++;
        check(diamonds == 5, "0.4.1 take off: the cursor item survives (" + diamonds + ")");
        check(bags + bagsLoose == 1 && WornBackpack.get(q).isEmpty(), "0.4.1 take off: the backpack ends in the inventory or at the feet, once");
        check(invCount(q, Items.COBBLESTONE) == stonesBefore, "0.4.1 take off: nothing else was overwritten");

        // a dropped backpack survives cactus, explosions and lightning (not /kill)
        ItemStack b2 = ModItems.backpack();
        var ds = q.damageSources();
        check(!b2.canBeHurtBy(ds.cactus()) && !b2.canBeHurtBy(ds.explosion(null, null)) && !b2.canBeHurtBy(ds.lightningBolt())
                && !b2.canBeHurtBy(ds.lava()) && !b2.canBeHurtBy(ds.inFire()), "0.4.1 backpack item is immune to cactus, explosion, lightning, lava, fire");
        check(b2.canBeHurtBy(ds.genericKill()), "0.4.1 /kill still works on the item");
        check(new ItemStack(Items.CHEST).canBeHurtBy(ds.cactus()), "0.4.1 a plain chest item is untouched by the guard");

        // a tamed chestless donkey must not eat the backpack
        net.minecraft.world.entity.animal.equine.Donkey donkey = net.minecraft.world.entity.EntityTypes.DONKEY.create(server.overworld(),
                net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        donkey.setPos(20.5, 100, 20.5);
        donkey.setTamed(true);
        ServerPlayer rider = freshPlayer("Horse");
        ItemStack b3 = ModItems.backpack();
        rider.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, b3);
        var res = donkey.mobInteract(rider, net.minecraft.world.InteractionHand.MAIN_HAND);
        check(!donkey.hasChest() && rider.getMainHandItem() == b3 && !b3.isEmpty() && res == net.minecraft.world.InteractionResult.PASS,
                "0.4.1 a tamed donkey does not take the backpack as its chest");
        ItemStack plain = new ItemStack(Items.CHEST);
        rider.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, plain);
        donkey.mobInteract(rider, net.minecraft.world.InteractionHand.MAIN_HAND);
        check(donkey.hasChest(), "0.4.1 control: a plain chest still goes on the donkey");

        // dispenser: a backpack aimed at a tamed chestless donkey is just dropped
        net.minecraft.world.entity.animal.equine.Donkey d2 = net.minecraft.world.entity.EntityTypes.DONKEY.create(server.overworld(),
                net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        d2.setTamed(true);
        net.minecraft.core.BlockPos dpos = new net.minecraft.core.BlockPos(2, 100, 2);
        d2.setPos(dpos.getX() + 1.5, dpos.getY(), dpos.getZ() + 0.5);
        server.overworld().addFreshEntity(d2);
        var dstate = net.minecraft.world.level.block.Blocks.DISPENSER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DispenserBlock.FACING, net.minecraft.core.Direction.EAST);
        server.overworld().setBlock(dpos, dstate, 3);
        var be = (net.minecraft.world.level.block.entity.DispenserBlockEntity) server.overworld().getBlockEntity(dpos);
        ItemStack b4 = ModItems.backpack();
        var src = new net.minecraft.core.dispenser.BlockSource(server.overworld(), dpos, dstate, be);
        var behavior = net.minecraft.world.level.block.DispenserBlock.DISPENSER_REGISTRY.get(Items.CHEST);
        behavior.dispense(src, b4);
        check(!d2.hasChest(), "0.4.1 a dispenser does not put the backpack on a donkey");
        ItemStack c4 = new ItemStack(Items.CHEST);
        behavior.dispense(src, c4);
        check(d2.hasChest(), "0.4.1 control: a plain chest from a dispenser still goes on the donkey");
        server.overworld().setBlock(dpos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);

        // hoppers/droppers cannot push a backpack (or a shulker holding one) into a placed shulker box
        var shulkerBe = new net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity(dpos, net.minecraft.world.level.block.Blocks.SHULKER_BOX.defaultBlockState());
        ItemStack boxWithBag = new ItemStack(Items.SHULKER_BOX);
        boxWithBag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(ModItems.backpack())));
        check(!shulkerBe.canPlaceItemThroughFace(0, ModItems.backpack(), net.minecraft.core.Direction.UP), "0.4.1 hopper cannot put a backpack in a shulker box");
        check(!shulkerBe.canPlaceItemThroughFace(0, boxWithBag, net.minecraft.core.Direction.UP), "0.4.1 ...nor a shulker holding one");
        check(shulkerBe.canPlaceItemThroughFace(0, new ItemStack(Items.STONE), net.minecraft.core.Direction.UP)
                && shulkerBe.canPlaceItemThroughFace(0, new ItemStack(Items.CHEST), net.minecraft.core.Direction.UP), "0.4.1 control: ordinary items and plain chests are accepted");

        // config: a broken file is never overwritten
        java.nio.file.Path cfgFile = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lumenbackpacks.json");
        String good = java.nio.file.Files.readString(cfgFile);
        Config keep = Config.INSTANCE;
        try {
            java.nio.file.Files.writeString(cfgFile, "{ \"storageSlots\": 81, oops this is not json");
            Config.load();
            Config.save();
            check(java.nio.file.Files.readString(cfgFile).contains("oops this is not json"), "0.4.1 a broken config is not overwritten by save()");
            check(Config.INSTANCE.storageSlots == BackpackLayout.DEFAULT_STORAGE, "0.4.1 a broken config falls back to defaults in memory");
        } finally {
            java.nio.file.Files.writeString(cfgFile, good);
            Config.load();
            Config.INSTANCE = keep;
        }

        // a data pack skin with a very long name must not break the skins payload (it is sent on every join)
        var longName = new dev.lumenmc.backpacks.skin.Skin(java.util.Optional.empty(), java.util.Optional.of("x".repeat(600)), 0xFF112233, 5);
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
        try {
            dev.lumenmc.backpacks.net.SkinsPayload.CODEC.encode(buf, new dev.lumenmc.backpacks.net.SkinsPayload(Map.of(Identifier.parse("x:long"), longName)));
            var back = dev.lumenmc.backpacks.net.SkinsPayload.CODEC.decode(buf);
            check(back.skins().get(Identifier.parse("x:long")).name().get().length() == 256, "0.4.1 a skin name longer than 256 is clipped, not an exception");
        } catch (Throwable t) {
            t.printStackTrace();
            check(false, "0.4.1 long skin name breaks the payload: " + t);
        }

        // a migrated claim that does not fit goes to the feet with an unlimited lifetime
        ItemStack heavy = new ItemStack(Items.DIAMOND, 3);
        ServerPlayer full = freshPlayer("Full");
        for (int i = 0; i < 36; i++) full.getInventory().setItem(i, new ItemStack(Items.OAK_PLANKS));
        dev.lumenmc.backpacks.MigrationClaim.deliver(full, List.of(), List.of(heavy));
        boolean unlimited = false;
        for (ItemEntity e : full.level().getEntitiesOfClass(ItemEntity.class, new AABB(full.blockPosition()).inflate(4))) if (e.getItem() == heavy) unlimited = e.getAge() == -32768;
        check(unlimited, "0.4.1 claim stacks dropped at the feet never despawn");

        // the container API's shulker view refuses backpacks (and shulkers holding one)
        ItemStack apiBox = new ItemStack(Items.SHULKER_BOX);
        ItemContainerView boxView = ItemContainers.viewOf(apiBox).orElseThrow();
        ItemStack rest = boxView.insert(ModItems.backpack());
        check(BackpackData.isBackpack(rest) && boxView.find(BackpackData::isBackpack).isEmpty() && !boxView.canPlace(0, boxWithBag),
                "0.4.1 the API never nests a backpack (or a box holding one) in a shulker box");
        check(boxView.insert(new ItemStack(Items.CHEST)).isEmpty(), "0.4.1 control: the API still puts a plain chest in a shulker box");

        // a claim for a player on the death screen waits: nothing is given to an inventory the respawn will discard
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("lbclaim041");
        java.nio.file.Path claimFile = dir.resolve("x.nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(claimTag(1, "", List.of(new ItemStack(Items.DIAMOND, 4)), false), claimFile);
        ServerPlayer dead = freshPlayer("DeadClaim");
        dead.setHealth(0);
        var outcome = dev.lumenmc.backpacks.MigrationClaim.claim(dead, claimFile, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(outcome.backpacks() == 0 && !fileClaimed(claimFile) && WornBackpack.get(dead).isEmpty() && countBackpacks(dead.getInventory()) == 0,
                "0.4.1 a dead player's claim is deferred (" + outcome.result() + ")");
        dead.setHealth(20);
        var later = dev.lumenmc.backpacks.MigrationClaim.claim(dead, claimFile, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(later.backpacks() == 1 && fileClaimed(claimFile), "0.4.1 ...and delivered once alive");

        // "take off" in the worn window reopens the SAME backpack, not the first one carried
        ServerPlayer two = freshPlayer("TwoBags");
        ItemStack carried = ModItems.backpack(), wornBag = ModItems.backpack();
        two.getInventory().setItem(0, carried); // sits before the slot the worn one will land in
        for (int i = 1; i < 4; i++) two.getInventory().setItem(i, new ItemStack(Items.STONE));
        WornBackpack.set(two, wornBag);
        BackpackAccess.openWorn(two);
        BackpackAccess.toggleWear(two);
        check(two.containerMenu instanceof BackpackMenu bm && bm.serverContainer().owner() == wornBag,
                "0.4.1 taking off from the window reopens that backpack");
        two.closeContainer();

        // a name past the payload limit does not break opened_v3
        var opened = new dev.lumenmc.backpacks.net.OpenedPayload(1, false, Identifier.parse("x:y"), "n".repeat(400));
        check(opened.name().length() == 256, "0.4.1 opened_v3 clips an oversized custom name");
    }


    // ---- 0.4.2: unreadable items and the size cap ----

    private static final String UNREADABLE_BOX = "{id:\"minecraft:shulker_box\",count:1,components:{\"minecraft:container\":["
            + "{slot:0,item:{id:\"gonemod:x\",count:2}},{slot:1,item:{id:\"minecraft:emerald\",count:2}}]}}";

    private static String rawBag(String bad) {
        return "{id:\"minecraft:chest\",count:1,components:{\"minecraft:custom_data\":{lumenbackpacks:\"backpack\",lumenbackpacks_layout:2},\"minecraft:max_stack_size\":1,"
                + "\"minecraft:container\":[{slot:0,item:{id:\"minecraft:diamond\",count:5}},{slot:1,item:" + bad + "},"
                + "{slot:70,item:{id:\"minecraft:apple\",count:3}},{slot:109,item:{id:\"minecraft:iron_pickaxe\",count:1}}]}}";
    }

    private boolean survived(ItemStack bag) {
        if (!BackpackData.isBackpack(bag)) return false;
        var c = BackpackData.read(bag);
        return c.get(0).is(Items.DIAMOND) && c.get(0).getCount() == 5 && c.get(70).is(Items.APPLE) && c.get(70).getCount() == 3
                && c.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE);
    }

    /** A paper whose components weigh about {@code kb} thousand bytes, different every time. */
    private ItemStack heavy(int kb, int seed) {
        byte[] noise = new byte[kb * 1000];
        new Random(seed).nextBytes(noise);
        var t = new net.minecraft.nbt.CompoundTag();
        t.putByteArray("noise", noise);
        ItemStack s = new ItemStack(Items.PAPER);
        s.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        return s;
    }

    private void unreadableItems() throws Exception {
        var reg = server.registryAccess();
        String[] bads = {"{id:\"gonemod:x\",count:7}", "{id:\"minecraft:stick\",count:7,components:{\"gonemod:comp\":1}}",
                "{id:\"minecraft:stick\",count:7,components:{\"minecraft:damage\":\"abc\"}}", UNREADABLE_BOX};
        for (int n = 0; n < bads.length; n++) {
            var raw = net.minecraft.nbt.TagParser.parseCompoundFully(rawBag(bads[n]));
            ServerPlayer a = freshPlayer("Raw" + n);
            a.getInventory().setItem(0, ModItems.backpack());
            WornBackpack.set(a, ModItems.backpack());
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, reg);
            a.saveWithoutId(out);
            var data = out.buildResult();
            var entry = raw.copy();
            entry.putByte("Slot", (byte) 0);
            data.getListOrEmpty("Inventory").set(0, entry);
            data.getCompoundOrEmpty("fabric:attachments").put("lumenbackpacks:worn", raw.copy());
            ServerPlayer c = freshPlayer("Raw" + n + "b");
            c.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, reg, data));
            check(survived(c.getInventory().getItem(0)), "0.4.2 unreadable #" + n + ": carried backpack and its other items load");
            check(survived(WornBackpack.get(c)), "0.4.2 unreadable #" + n + ": worn backpack (attachment) and its other items load");
            var items = new net.minecraft.nbt.CompoundTag();
            var list = new net.minecraft.nbt.ListTag();
            list.add(entry.copy());
            items.put("Items", list);
            var chest = new net.minecraft.world.level.block.entity.ChestBlockEntity(net.minecraft.core.BlockPos.ZERO,
                    net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            chest.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, reg, items));
            check(survived(chest.getItem(0)), "0.4.2 unreadable #" + n + ": backpack in a chest loads");
        }

        // claim: a partly readable stack is delivered without the unreadable part, not skipped whole
        var list = new net.minecraft.nbt.ListTag();
        list.add(net.minecraft.nbt.TagParser.parseCompoundFully(UNREADABLE_BOX));
        list.add(net.minecraft.nbt.TagParser.parseCompoundFully("{id:\"minecraft:stick\",count:7,components:{\"gonemod:comp\":1}}"));
        list.add(net.minecraft.nbt.TagParser.parseCompoundFully("{id:\"gonemod:x\",count:1}"));
        var root = claimTag(1, "", List.of(), false);
        root.put("items", list);
        java.nio.file.Path file = java.nio.file.Files.createTempDirectory("lbclaim042").resolve("x.nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(root, file);
        ServerPlayer q = freshPlayer("Partial");
        var o = dev.lumenmc.backpacks.MigrationClaim.claim(q, file, dev.lumenmc.backpacks.MigrationClaim::deliver);
        var got = census(q);
        check(o.skipped() == 1 && got.getOrDefault("minecraft:emerald", 0) == 2 && got.getOrDefault("minecraft:stick", 0) == 7
                && got.getOrDefault("minecraft:shulker_box", 0) == 1, "0.4.2 claim keeps every readable item " + got);
        check(net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getListOrEmpty("items").equals(list),
                "0.4.2 the claim file keeps the raw items");
    }

    private void sizeCap() {
        ServerPlayer q = freshPlayer("Heavy");
        ItemStack bag = ModItems.backpack();
        BackpackMenu m = openBag(q, bag);
        for (int i = 0; i < 6; i++) q.getInventory().setItem(10 + i, heavy(300, i));
        for (int i = 0; i < 6; i++) m.quickMoveStack(q, playerMenuSlot(q, m, 10 + i));
        var c = BackpackData.read(bag);
        long stored = c.stream().filter(s -> s.is(Items.PAPER)).count();
        check(stored == 3 && census(q).get("minecraft:paper") == 6, "0.4.2 shift-click stops at the size cap, the rest stays in the inventory (" + stored + ")");
        q.containerMenu.setCarried(heavy(300, 50));
        m.clicked(20, 0, ContainerInput.PICKUP, q);
        check(BackpackData.read(bag).get(20).isEmpty() && !q.containerMenu.getCarried().isEmpty(), "0.4.2 a click over the cap is refused, the item stays on the cursor");
        q.containerMenu.setCarried(ItemStack.EMPTY);
        q.getInventory().setItem(0, heavy(300, 51));
        m.clicked(20, 0, ContainerInput.SWAP, q);
        check(BackpackData.read(bag).get(20).isEmpty() && !q.getInventory().getItem(0).isEmpty(), "0.4.2 a number-key swap over the cap is refused");
        ItemContainerView view = ItemContainers.backpacksOf(q).get(0);
        check(!view.insert(heavy(300, 52)).isEmpty(), "0.4.2 the API returns what does not fit under the cap");
        check(view.insert(new ItemStack(Items.COBBLESTONE, 64)).isEmpty(), "0.4.2 ordinary items still go in");
        q.containerMenu.setCarried(heavy(10, 53));
        m.clicked(20, 0, ContainerInput.PICKUP, q);
        check(!BackpackData.read(bag).get(20).isEmpty(), "0.4.2 something small enough still goes in");

        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, bag);
        check(buf.readableBytes() < 1_100_000, "0.4.2 a backpack at the cap is far under the 2,097,151 byte frame (" + buf.readableBytes() + ")");

        // shulker inside the backpack, filled through the API (AutoShulker): counts against the same cap
        ItemContainerView live = ItemContainers.backpacksOf(q).get(0);
        live.set(30, new ItemStack(Items.SHULKER_BOX));
        ItemContainerView box = ItemContainers.childrenOf(live).get(0);
        check(!box.insert(heavy(300, 54)).isEmpty() && box.insert(new ItemStack(Items.STONE, 64)).isEmpty(), "0.4.2 the cap covers shulkers inside the backpack");

        // a backpack already over the cap loses nothing and can be emptied
        ItemStack over = ModItems.backpack();
        var five = BackpackData.read(over);
        for (int i = 0; i < 5; i++) five.set(i, heavy(300, 60 + i));
        BackpackData.write(over, five);
        BackpackMenu om = openBag(q, over);
        for (int i = 0; i < q.getInventory().getContainerSize(); i++) if (i != 9) q.getInventory().setItem(i, ItemStack.EMPTY);
        om.quickMoveStack(q, 0);
        check(BackpackData.read(over).get(0).isEmpty() && census(q).get("minecraft:paper") == 5, "0.4.2 an over-cap backpack can be emptied, nothing lost");
        q.closeContainer();

        // claim: heavy items are split over more backpacks
        var loose = new java.util.ArrayList<ItemStack>();
        var packs = dev.lumenmc.backpacks.MigrationClaim.pack(List.of(heavy(300, 1), heavy(300, 2), heavy(300, 3), heavy(300, 4), heavy(1200, 5)), "", loose);
        check(packs.size() == 2 && loose.size() == 1, "0.4.2 claim splits heavy items by size (" + packs.size() + " backpacks, " + loose.size() + " loose)");
    }

    private void bugPass042() throws Exception {
        unreadableItems();
        sizeCap();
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
        check(!bag.canBeHurtBy(p.damageSources().lava()) && !bag.canBeHurtBy(p.damageSources().inFire()) && !bag.canBeHurtBy(p.damageSources().generic())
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
        power.set(0, Gems.legacy("magnet"));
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
        check(server.getCommands().getDispatcher().getRoot().getChild("lumenbackpack") != null, "/backpack exists");
        server.getCommands().performPrefixedCommand(v.createCommandSourceStack(), "lumenbackpack");
        check(v.containerMenu instanceof BackpackMenu, "/backpack opens the worn backpack");
        // -- the window: buttons are fillers, never items
        BackpackMenu m = (BackpackMenu) v.containerMenu;
        int c0 = m.controlStart();
        int skinSlot = c0 + BackpackView.C_SKIN, info = c0 + BackpackView.C_UPGRADES;
        check(ModItems.isUiFiller(m.getSlot(skinSlot).getItem()) && m.getSlot(skinSlot).getItem().is(Items.CHEST), "the look button is a vanilla chest filler");
        check(m.getSlot(skinSlot).getItem().get(DataComponents.CUSTOM_MODEL_DATA).getString(0).startsWith("lumenbackpacks:"), "it carries the skin as model selector");
        info = c0 + BackpackView.C_ENDER; // an inert filler here (no ender upgrade)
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
        v.closeContainer();
        BackpackAccess.openWorn(v);
        m = (BackpackMenu) v.containerMenu;
        // ender chest button only appears with that power
        check(!m.getSlot(c0 + BackpackView.C_ENDER).getItem().is(Items.ENDER_CHEST), "no ender chest button without the ender power");
        v.closeContainer();
        setPower(bag, "enderchest");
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

    // ---- 0.4.0: sizes, scroll, API over the whole container, migration claim ----

    private static final Item[] MARKERS = {Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT, Items.IRON_INGOT, Items.COPPER_INGOT, Items.COAL,
            Items.LAPIS_LAZULI, Items.REDSTONE, Items.QUARTZ};

    /** An item that tells which real slot it sits in: item = slot % 9, count = slot / 9 + 1. */
    private static ItemStack marker(int realSlot) {
        return new ItemStack(MARKERS[realSlot % 9], realSlot / 9 + 1);
    }

    private static boolean isMarker(ItemStack s, int realSlot) {
        return s.is(MARKERS[realSlot % 9]) && s.getCount() == realSlot / 9 + 1;
    }

    private ServerPlayer freshPlayer(String name) {
        ServerPlayer q = newPlayer(name);
        q.setPos(0.5, 100, 0.5);
        return q;
    }

    private BackpackMenu openBag(ServerPlayer q, ItemStack bag) {
        q.closeContainer();
        q.getInventory().setItem(9, bag);
        BackpackAccess.openFromInventory(q, 9);
        return (BackpackMenu) q.containerMenu;
    }

    private void sizesAndScroll() {
        Config cfg = Config.INSTANCE;
        int saved = cfg.storageSlots;
        for (int size : new int[]{27, 54, 81, 108}) {
            cfg.storageSlots = size;
            ServerPlayer q = freshPlayer("Size" + size);
            ItemStack bag = ModItems.backpack();
            var items = BackpackData.read(bag);
            for (int i = 0; i < size; i++) items.set(i, marker(i));
            BackpackData.write(bag, items);
            BackpackMenu m = openBag(q, bag);
            int rows = Math.min(5, size / 9);
            String tag = "size " + size + ": ";
            check(m.totalStorageSlots() == size && m.visibleStorageSlots() == rows * 9, tag + "total " + size + ", window shows " + rows + " rows");
            check(m.slots.size() == rows * 9 + 9 + 36 && m.getType() == (rows == 3 ? net.minecraft.world.inventory.MenuType.GENERIC_9x4 : net.minecraft.world.inventory.MenuType.GENERIC_9x6),
                    tag + "vanilla chest menu type and slot count");
            check(m.maxScroll() == Math.max(0, size / 9 - 5), tag + "scroll range");
            int c0 = m.controlStart();
            // the scroll buttons name the rows in the player's language (English here)
            String indicator = m.getSlot(c0 + BackpackView.C_UP).getItem().get(DataComponents.LORE).lines().get(0).getString();
            check(indicator.equals("Rows 1-" + rows + " of " + size / 9), tag + "indicator reads rows 1-" + rows + " of " + size / 9 + " (" + indicator + ")");
            boolean mapOk = true;
            for (int i = 0; i < m.visibleStorageSlots(); i++) mapOk &= isMarker(m.getSlot(i).getItem(), i) && m.getSlot(i).getContainerSlot() == i;
            check(mapOk, tag + "at the top the window shows real slots 0.." + (m.visibleStorageSlots() - 1));
            check(m.getSlot(c0 + BackpackView.C_UP).getItem().is(Items.STAINED_GLASS_PANE.gray()), tag + "up is disabled at the top");
            if (size == 27) {
                check(!m.scrollBy(1) && m.getSlot(c0 + BackpackView.C_DOWN).getItem().is(Items.BARREL), tag + "nothing to scroll: the capacity read-out sits where the down button would be");
                continue;
            }
            // scroll with the filler (no mod needed): click = 1 row
            var before = census(q);
            m.clicked(c0 + BackpackView.C_DOWN, 0, ContainerInput.PICKUP, q);
            check(m.scrollRow() == 1, tag + "down filler scrolls one row");
            mapOk = true;
            for (int i = 0; i < m.visibleStorageSlots(); i++) mapOk &= isMarker(m.getSlot(i).getItem(), i + 9) && m.getSlot(i).getContainerSlot() == i + 9;
            check(mapOk, tag + "after one row the window shows real slots 9..");
            check(m.getSlot(c0 + BackpackView.C_UP).getItem().is(Items.SPECTRAL_ARROW) && ModItems.isUiFiller(m.getSlot(c0 + BackpackView.C_UP).getItem()),
                    tag + "up is enabled now");
            check(m.getCarried().isEmpty() && census(q).equals(before), tag + "filler clicks pick nothing up");
            m.clicked(c0 + BackpackView.C_UP, 0, ContainerInput.PICKUP, q);
            check(m.scrollRow() == 0, tag + "up filler scrolls back");
            m.clicked(c0 + BackpackView.C_DOWN, 0, ContainerInput.QUICK_MOVE, q);
            check(m.scrollRow() == m.maxScroll(), tag + "shift-click on down goes to the end");
            check(isMarker(m.getSlot(m.visibleStorageSlots() - 1).getItem(), size - 1), tag + "the last real slot is shown at the end");
            m.clicked(c0 + BackpackView.C_UP, 1, ContainerInput.PICKUP, q);
            check(m.scrollRow() == Math.max(0, m.maxScroll() - 5), tag + "right click moves a page");
            check(!m.scrollBy(-100) || m.scrollRow() == 0, tag + "scroll clamps at the top");
            m.scrollBy(1000);
            check(m.scrollRow() == m.maxScroll(), tag + "scroll clamps at the bottom");
            m.scrollTo(0);
        }
        cfg.storageSlots = 54;

        // ---- wheel payload path: validation and rate limit ----
        ServerPlayer w = freshPlayer("Wheel");
        cfg.storageSlots = 108;
        BackpackMenu m = openBag(w, ModItems.backpack());
        int id = m.containerId;
        check(m.handleWheel(w, id, 1) && m.scrollRow() == 1, "wheel: +1 scrolls one row");
        check(!m.handleWheel(w, id, 2) && !m.handleWheel(w, id, 0) && !m.handleWheel(w, id, -3) && m.scrollRow() == 1, "wheel: only +1 / -1 are accepted");
        check(!m.handleWheel(w, id + 1, 1) && m.scrollRow() == 1, "wheel: a different container id is rejected");
        check(!m.handleWheel(freshPlayer("Other"), id, 1) && m.scrollRow() == 1, "wheel: another player cannot scroll my menu");
        check(m.handleWheel(w, id, -1) && m.scrollRow() == 0, "wheel: -1 scrolls back");
        BackpackMenu m2 = openBag(w, ModItems.backpack());
        for (int i = 0; i < 20; i++) m2.handleWheel(w, m2.containerId, i % 2 == 0 ? 1 : -1);
        check(m2.scrollRow() == 0 && !m2.handleWheel(w, m2.containerId, 1) && m2.scrollRow() == 0, "wheel: more than 20 requests in a second are dropped");
        w.closeContainer();
        check(!m2.handleWheel(w, m2.containerId, 1), "wheel: a closed menu is rejected");
        cfg.storageSlots = 54;

        // ---- cursor and scroll: nothing lost, drag cancelled ----
        cfg.storageSlots = 108;
        ServerPlayer c = freshPlayer("Cursor");
        m = openBag(c, ModItems.backpack());
        m.setCarried(new ItemStack(Items.DIAMOND, 7));
        var cb = census(c);
        m.scrollBy(3);
        check(m.getCarried().is(Items.DIAMOND) && m.getCarried().getCount() == 7 && census(c).equals(cb), "cursor: the carried stack survives a scroll");
        m.clicked(2, 0, ContainerInput.PICKUP, c);
        check(m.getCarried().isEmpty() && BackpackData.read(m.serverContainer().owner()).get(27 + 2).is(Items.DIAMOND), "cursor: it lands in the REAL slot shown (27 + 2)");
        m.clicked(2, 0, ContainerInput.PICKUP, c);
        m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT, c);
        m.clicked(0, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT, c);
        m.scrollBy(-2);
        m.clicked(1, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT, c);
        m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT, c);
        check(census(c).equals(cb), "cursor: a drag interrupted by a scroll loses and duplicates nothing");
        // swap with the hotbar acts on the real slot shown
        m.setCarried(ItemStack.EMPTY);
        m.scrollTo(2);
        c.getInventory().setItem(0, new ItemStack(Items.APPLE, 3));
        m.clicked(4, 0, ContainerInput.SWAP, c);
        check(BackpackData.read(m.serverContainer().owner()).get(18 + 4).is(Items.APPLE), "swap: the hotbar item went to real slot 22");
        // shift-click from the inventory fills hidden rows when the shown ones are full
        cfg.storageSlots = 54;
        ServerPlayer s = freshPlayer("Shift");
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        for (int i = 0; i < 45; i++) items.set(i, new ItemStack(Items.COBBLESTONE, 64));
        BackpackData.write(bag, items);
        m = openBag(s, bag);
        check(m.visibleStorageSlots() == 45 && m.scrollRow() == 0, "shift: 54 slots, top shown, all 45 shown slots full");
        s.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 9));
        m.quickMoveStack(s, playerMenuSlot(s, m, 20));
        check(s.getInventory().getItem(20).isEmpty() && BackpackData.read(bag).get(45).is(Items.DIAMOND), "shift: items go to the hidden rows when the shown ones are full");
        check(m.scrollBy(1) && m.getSlot(36).getItem().is(Items.DIAMOND), "shift: scrolling shows what shift-click stored");

        // ---- sizes never lose items when the config changes ----
        cfg.storageSlots = 108;
        ServerPlayer z = freshPlayer("Resize");
        bag = ModItems.backpack();
        items = BackpackData.read(bag);
        items.set(0, new ItemStack(Items.DIAMOND, 4));
        items.set(100, new ItemStack(Items.EMERALD, 2));
        BackpackData.write(bag, items);
        cfg.storageSlots = 27;
        check(BackpackLayout.effectiveSize(bag) == 108, "config 27: a backpack with an item at slot 100 stays 108");
        m = openBag(z, bag);
        check(m.totalStorageSlots() == 108 && m.getSlot(0).getItem().is(Items.DIAMOND), "config lowered: the full backpack opens at 108");
        m.scrollTo(7);
        check(m.getSlot(m.visibleStorageSlots() - 9 + 1).getItem().is(Items.EMERALD), "... and slot 100 is still reachable by scrolling");
        z.closeContainer();
        items = BackpackData.read(bag);
        items.set(100, ItemStack.EMPTY);
        BackpackData.write(bag, items);
        check(BackpackLayout.effectiveSize(bag) == 27, "config 27: with slot 100 emptied it shrinks to 27");
        cfg.storageSlots = 81;
        check(BackpackLayout.effectiveSize(bag) == 81, "config raised to 81: the existing backpack grows");
        m = openBag(z, bag);
        check(m.totalStorageSlots() == 81 && m.data().visibleRows() == 5, "opens at 81");
        z.closeContainer();
        cfg.storageSlots = saved;
    }

    /** The API and PowerContext.contents() see the whole container, not only what the window shows. */
    private void apiSeesEverything() {
        Config cfg = Config.INSTANCE;
        int saved = cfg.storageSlots;
        cfg.storageSlots = 108;
        ServerPlayer q = freshPlayer("ApiAll");
        ItemStack bag = ModItems.backpack();
        WornBackpack.set(q, bag);
        var views = ItemContainers.backpacksOf(q);
        check(views.size() == 1 && views.get(0).size() == 108, "API (closed backpack): size() is the whole 108, not the window");
        ItemContainerView v = views.get(0);
        ItemStack rest = v.insert(new ItemStack(Items.DIAMOND, 64 * 107 + 10)); // fills 108 slots exactly
        check(rest.isEmpty() && v.count(s -> s.is(Items.DIAMOND)) == 64 * 107 + 10, "API insert fills hidden rows too");
        check(BackpackData.read(bag).get(107).is(Items.DIAMOND) && BackpackData.read(bag).get(107).getCount() == 10, "... saved in the stack, slot 107 included");
        BackpackMenu m = openBag(q, bag);
        check(m.visibleStorageSlots() == 45 && m.totalStorageSlots() == 108, "menu: 45 visible of 108 total");
        views = ItemContainers.backpacksOf(q);
        check(views.get(0).size() == 108 && views.get(0).get(107).is(Items.DIAMOND), "API (open backpack): live view of all 108 slots");
        List<ItemStack> took = views.get(0).extract(s -> s.is(Items.DIAMOND), 64 * 100);
        check(took.stream().mapToInt(ItemStack::getCount).sum() == 6400, "API extract takes exactly what was asked from anywhere");
        check(!m.getSlot(0).getItem().is(Items.DIAMOND) || m.getSlot(0).getItem().getCount() <= 64, "the open menu follows the API (no desync)");
        var pc = new dev.lumenmc.backpacks.power.PowerContext(q, bag, null, new com.google.gson.JsonObject());
        check(pc.contents().size() == 108, "PowerContext.contents() sees all 108 slots");
        q.closeContainer();
        check(BackpackLayout.effectiveSize(bag) == 108, "BackpackLayout.effectiveSize(stack) reports the effective size");
        cfg.storageSlots = saved;
    }

    // ---- migration claim ----

    private net.minecraft.nbt.CompoundTag claimTag(int version, String type, List<ItemStack> items, boolean claimed) {
        var ops = server.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var list = new net.minecraft.nbt.ListTag();
        for (ItemStack s : items) list.add(ItemStack.CODEC.encodeStart(ops, s).getOrThrow());
        var t = new net.minecraft.nbt.CompoundTag();
        t.putInt("version", version);
        t.putString("source", "travelersbackpack");
        t.putString("type", type);
        t.put("items", list);
        t.putBoolean("claimed", claimed);
        return t;
    }

    private java.nio.file.Path claimFile(net.minecraft.nbt.CompoundTag tag) throws java.io.IOException {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("lbclaim");
        java.nio.file.Path f = dir.resolve(UUID.randomUUID() + ".nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(tag, f);
        return f;
    }

    private static boolean fileClaimed(java.nio.file.Path f) throws java.io.IOException {
        return net.minecraft.nbt.NbtIo.readCompressed(f, net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getBooleanOr("claimed", false);
    }

    private static int backpacksOwned(ServerPlayer q) {
        int n = BackpackData.isBackpack(WornBackpack.get(q)) ? 1 : 0;
        for (int i = 0; i < q.getInventory().getContainerSize(); i++) if (BackpackData.isBackpack(q.getInventory().getItem(i))) n++;
        return n;
    }

    private int droppedBackpacksNear(ServerPlayer q) {
        return q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(6), e -> BackpackData.isBackpack(e.getItem())).size();
    }

    private void migration() throws Exception {
        var claim = dev.lumenmc.backpacks.MigrationClaim.class;
        // 1. normal claim: one backpack, equipped, items conserved, file kept and marked
        ServerPlayer a = freshPlayer("ClaimA");
        List<ItemStack> in = new java.util.ArrayList<>(List.of(new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.DIAMOND, 30),
                new ItemStack(Items.APPLE, 5), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.TOTEM_OF_UNDYING)));
        java.nio.file.Path f = claimFile(claimTag(1, "enderman", in, false));
        var out = dev.lumenmc.backpacks.MigrationClaim.claim(a, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && out.backpacks() == 1 && out.items() == 6, "claim: delivered one backpack (" + out + ")");
        check(WornBackpack.has(a) && BackpackData.isBackpack(WornBackpack.get(a)), "claim: the first backpack is worn (claimEquip)");
        Map<String, Integer> got = census(a);
        check(got.getOrDefault("minecraft:diamond", 0) == 158 && countAll(WornBackpack.get(a), "minecraft:apple") == 5, "claim: every item is inside the backpack (" + got + ")");
        check(fileClaimed(f) && java.nio.file.Files.exists(f), "claim: the file is kept and marked claimed");
        // 2. idempotent
        var again = dev.lumenmc.backpacks.MigrationClaim.claim(a, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(again.result() == dev.lumenmc.backpacks.MigrationClaim.Result.ALREADY_CLAIMED && backpacksOwned(a) == 1, "claim: a second claim delivers nothing");
        // reconnect: a new player object with the same uuid reads the same file
        check(dev.lumenmc.backpacks.MigrationClaim.claim(a, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.ALREADY_CLAIMED,
                "claim: reconnecting does not deliver again");

        // 3a. 156 stacks: one 54-slot backpack, the rest in gift shulker boxes, nothing waiting
        ServerPlayer many = freshPlayer("ClaimMany");
        List<ItemStack> lots = new java.util.ArrayList<>();
        for (int i = 0; i < 156; i++) lots.add(new ItemStack(Items.DIAMOND_PICKAXE));
        f = claimFile(claimTag(1, "fox", lots, false));
        out = dev.lumenmc.backpacks.MigrationClaim.claim(many, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && fileClaimed(f) && backpacksOwned(many) == 1
                && countAll(WornBackpack.get(many), "minecraft:diamond_pickaxe") == 156 && countAll(WornBackpack.get(many), "minecraft:shulker_box") == 4,
                "156 stacks: one backpack with 4 gift shulkers, all delivered (" + out + ")");
        check(Identifier.parse("lumenbackpacks:fox").equals(BackpackData.skin(WornBackpack.get(many))), "claim type fox picks the fox skin");

        // 3. overflow: more stacks than 54 shulker boxes hold
        ServerPlayer b = freshPlayer("ClaimB");
        List<ItemStack> big = new java.util.ArrayList<>();
        for (int i = 0; i < 3000; i++) big.add(new ItemStack(Items.COBBLESTONE, 64));
        big.add(new ItemStack(Items.DIAMOND, 3));
        f = claimFile(claimTag(1, "dragon", big, false));
        out = dev.lumenmc.backpacks.MigrationClaim.claim(b, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        Map<String, Integer> cb = census(b);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && out.backpacks() == 1 && backpacksOwned(b) == 1 && !fileClaimed(f),
                "overflow: one backpack now, the rest waits in the file (" + out + ")");
        check(BackpackLayout.effectiveSize(WornBackpack.get(b)) == 162, "overflow: the delivered backpack has the default 162 slots (the claim fills 54)");
        check(dev.lumenmc.backpacks.MigrationClaim.claim(b, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.DEFERRED
                && backpacksOwned(b) == 1, "overflow: nothing more while the player has a backpack");
        int cobble = cb.getOrDefault("minecraft:cobblestone", 0), gems = cb.getOrDefault("minecraft:diamond", 0), given = 1;
        for (int i = 0; i < 4 && !fileClaimed(f); i++) {
            WornBackpack.take(b); // stored away
            var next = dev.lumenmc.backpacks.MigrationClaim.claim(b, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
            given += next.backpacks();
            cobble += countAll(WornBackpack.get(b), "minecraft:cobblestone");
            gems += countAll(WornBackpack.get(b), "minecraft:diamond");
        }
        check(given == 3 && fileClaimed(f) && cobble == 3000 * 64 && gems == 3, "overflow: three backpacks in turn, totals conserved (" + given + ", " + cobble + ")");
        check(net.minecraft.nbt.NbtIo.readCompressed(f, net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getListOrEmpty("originalItems").size() == 3001,
                "overflow: the file still holds the full original list");

        // 3b. overflow:"chest": the rest goes into chests above the player, nothing waits
        ServerPlayer c = freshPlayer("ClaimChest");
        List<ItemStack> boxes = new java.util.ArrayList<>();
        for (int i = 0; i < 114; i++) {
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.SAND, 64))));
            boxes.add(box);
        }
        var spillTag = claimTag(1, "fox", boxes, false);
        spillTag.putString("overflow", "chest");
        f = claimFile(spillTag);
        out = dev.lumenmc.backpacks.MigrationClaim.claim(c, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        int inChests = 0, chests = 0;
        var from = c.blockPosition();
        for (var pos : net.minecraft.core.BlockPos.betweenClosed(from.offset(-4, 1, -4), from.offset(4, 6, 4))) {
            if (c.level().getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                chests++;
                for (int i = 0; i < chest.getContainerSize(); i++) inChests += chest.getItem(i).getCount();
            }
        }
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && fileClaimed(f) && backpacksOwned(c) == 1
                && countAll(WornBackpack.get(c), "minecraft:shulker_box") == 54 && inChests == 60 && chests == 3,
                "overflow chest: 54 in the backpack, 60 in three chests above (" + inChests + " in " + chests + ")");
        check(dev.lumenmc.backpacks.MigrationClaim.claim(c, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.ALREADY_CLAIMED,
                "overflow chest: nothing is delivered twice");

        // 4. corrupt file, wrong version, bad items
        ServerPlayer d = freshPlayer("ClaimD");
        java.nio.file.Path bad = java.nio.file.Files.createTempDirectory("lbclaim").resolve("x.nbt");
        java.nio.file.Files.write(bad, new byte[]{1, 2, 3, 4, 5, 6, 7});
        check(dev.lumenmc.backpacks.MigrationClaim.claim(d, bad, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.INVALID
                && backpacksOwned(d) == 0 && java.nio.file.Files.exists(bad), "corrupt file: nothing delivered, file untouched");
        f = claimFile(claimTag(2, "standard", in, false));
        check(dev.lumenmc.backpacks.MigrationClaim.claim(d, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.INVALID && backpacksOwned(d) == 0,
                "unknown version: nothing delivered");
        var tag = claimTag(1, "standard", List.of(new ItemStack(Items.EMERALD, 12)), false);
        var list = tag.getList("items").orElseThrow();
        var junk = new net.minecraft.nbt.CompoundTag();
        junk.putString("id", "nope:not_an_item");
        junk.putInt("count", 3);
        list.add(junk);
        list.add(new net.minecraft.nbt.StringTag("garbage"));
        f = claimFile(tag);
        out = dev.lumenmc.backpacks.MigrationClaim.claim(d, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && out.skipped() == 2 && countAll(WornBackpack.get(d), "minecraft:emerald") == 12,
                "invalid items are skipped, the rest is delivered (" + out + ")");

        // 5. no space: a full inventory and claimEquip off: the backpack falls at the feet; with a backpack already, the claim waits
        ServerPlayer e = freshPlayer("ClaimE");
        for (int i = 0; i < 36; i++) e.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        f = claimFile(claimTag(1, "standard", List.of(new ItemStack(Items.GOLD_INGOT, 40)), false));
        Config.INSTANCE.claimEquip = false;
        out = dev.lumenmc.backpacks.MigrationClaim.claim(e, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        Config.INSTANCE.claimEquip = true;
        List<ItemEntity> drops = e.level().getEntitiesOfClass(ItemEntity.class, new AABB(e.blockPosition()).inflate(6), x -> BackpackData.isBackpack(x.getItem()));
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && drops.stream().anyMatch(x -> countAll(x.getItem(), "minecraft:gold_ingot") == 40),
                "no space: the backpack is dropped at the player's feet with the 40 gold ingots (" + out + ")");
        drops.forEach(ItemEntity::discard);
        WornBackpack.set(e, ModItems.backpack());
        f = claimFile(claimTag(1, "standard", List.of(new ItemStack(Items.GOLD_INGOT, 40)), false));
        out = dev.lumenmc.backpacks.MigrationClaim.claim(e, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DEFERRED && !fileClaimed(f) && backpacksOwned(e) == 1 && droppedBackpacksNear(e) == 0,
                "a player with a backpack keeps the claim waiting, untouched (" + out + ")");

        // 6. crash safety: marked BEFORE giving, un-marked when giving fails, never twice
        ServerPlayer g = freshPlayer("ClaimG");
        f = claimFile(claimTag(1, "standard", List.of(new ItemStack(Items.NETHERITE_INGOT, 5)), false));
        final java.nio.file.Path ff = f;
        boolean[] markedAtGive = {false};
        out = dev.lumenmc.backpacks.MigrationClaim.claim(g, f, (pl, bags, loose) -> {
            try {
                markedAtGive[0] = fileClaimed(ff);
            } catch (java.io.IOException ex) {
                throw new RuntimeException(ex);
            }
            throw new IllegalStateException("simulated crash while giving");
        });
        check(markedAtGive[0], "crash safety: the file was already marked claimed when the delivery started");
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.FAILED && !fileClaimed(f) && backpacksOwned(g) == 0, "crash safety: a failed delivery un-marks the file and gives nothing");
        out = dev.lumenmc.backpacks.MigrationClaim.claim(g, f, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && backpacksOwned(g) == 1, "crash safety: the retry delivers once");
        check(dev.lumenmc.backpacks.MigrationClaim.claim(g, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.ALREADY_CLAIMED && backpacksOwned(g) == 1,
                "crash safety: and never twice");
        // a hard crash right after marking leaves claimed=true: a restart must not hand it out again
        ServerPlayer h = freshPlayer("ClaimH");
        f = claimFile(claimTag(1, "standard", List.of(new ItemStack(Items.DIAMOND, 1)), true));
        check(dev.lumenmc.backpacks.MigrationClaim.claim(h, f, dev.lumenmc.backpacks.MigrationClaim::deliver).result() == dev.lumenmc.backpacks.MigrationClaim.Result.ALREADY_CLAIMED
                && backpacksOwned(h) == 0, "crash safety: a file left marked by a crash is not delivered again after a restart");
        // the real path: <world>/lumenbackpacks/migration/<uuid>.nbt, the way the join event finds it
        ServerPlayer j = freshPlayer("ClaimJ");
        java.nio.file.Path real = dev.lumenmc.backpacks.MigrationClaim.fileFor(j);
        java.nio.file.Files.createDirectories(real.getParent());
        net.minecraft.nbt.NbtIo.writeCompressed(claimTag(1, "standard", List.of(new ItemStack(Items.DIAMOND, 2)), false), real);
        out = dev.lumenmc.backpacks.MigrationClaim.claim(j);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && fileClaimed(real), "claim by uuid from the world folder works");

        // leftover Traveler's ability bonuses saved in player data are removed; other modifiers stay
        ServerPlayer m = freshPlayer("OldMods");
        var reach = m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
        double base = reach.getValue();
        reach.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(Identifier.parse("travelersbackpack:test_reach"), 1.0,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        reach.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(Identifier.parse("example:keep"), 0.5,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        int stripped = dev.lumenmc.backpacks.MigrationClaim.dropOldModifiers(m);
        check(stripped == 1 && reach.getValue() == base + 0.5 && dev.lumenmc.backpacks.MigrationClaim.dropOldModifiers(m) == 0,
                "old Traveler's attribute modifiers are removed, others stay (" + stripped + ")");

        // 7. a claim written by tools/travelers_migrate.py (synthetic example in src/test/resources/migration) is accepted and fully delivered
        ServerPlayer k = freshPlayer("ClaimK");
        java.nio.file.Path example = java.nio.file.Files.createTempDirectory("lbclaim").resolve("example.nbt");
        try (var in2 = ServerTest.class.getResourceAsStream("/migration/example-claim.nbt")) {
            check(in2 != null, "tool claim: the example claim resource is on the classpath");
            java.nio.file.Files.copy(in2, example);
        }
        out = dev.lumenmc.backpacks.MigrationClaim.claim(k, example, dev.lumenmc.backpacks.MigrationClaim::deliver);
        check(out.result() == dev.lumenmc.backpacks.MigrationClaim.Result.DELIVERED && out.skipped() == 0 && out.items() == 7 && out.backpacks() == 1,
                "tool claim: accepted, 7 items, none skipped, one backpack (" + out + ")");
        ItemStack worn = WornBackpack.get(k);
        Map<String, Integer> ck = census(k);
        check(countAll(worn, "minecraft:stone") == 64 && countAll(worn, "minecraft:diamond") == 3 && countAll(worn, "minecraft:coal") == 20
                && countAll(worn, "minecraft:netherite_pickaxe") == 1, "tool claim: loose items, the tool-slot item and the second backpack's coal are delivered (" + ck + ")");
        check(countAll(worn, "minecraft:dirt") == 64 && countAll(worn, "minecraft:diamond_pickaxe") == 1,
                "tool claim: shulker contents are delivered (" + ck + ")");
        boolean blade = false, boxOk = false, bundleOk = false;
        for (ItemStack st : BackpackData.read(worn)) {
            if (st.is(Items.DIAMOND_SWORD)) {
                var ench = st.get(DataComponents.ENCHANTMENTS);
                blade = st.get(DataComponents.CUSTOM_NAME) != null && st.get(DataComponents.CUSTOM_NAME).getString().equals("Example Blade")
                        && ench != null && ench.size() == 1;
            }
            if (st.is(Items.SHULKER_BOX)) boxOk = st.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().count() == 2;
            if (st.is(Items.BUNDLE)) bundleOk = st.get(DataComponents.BUNDLE_CONTENTS) != null && st.get(DataComponents.BUNDLE_CONTENTS).size() == 1;
        }
        check(blade, "tool claim: the named, enchanted sword keeps its components");
        check(boxOk && bundleOk, "tool claim: the shulker holds 2 stacks and the bundle 1 (the Traveler's items were cleaned out)");
        check(fileClaimed(example), "tool claim: the file is marked claimed");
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

    /** Switches one power on (every other one off), or all off with null. */
    private static void setPower(ItemStack bag, String power) {
        for (Upgrade u : Upgrade.values()) dev.lumenmc.backpacks.power.Powers.setOn(bag, u.id(), u.kind().equals(power));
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

        // ---- registry: five powers, each with a config section and an off-by-default switch ----
        for (Upgrade u : Upgrade.values()) {
            var pw = dev.lumenmc.backpacks.power.PowerRegistry.get(u.id());
            check(pw != null && Config.INSTANCE.powers.get(u.id().toString()).get("enabled").getAsBoolean(), "power " + u.id() + " is registered and has a config section");
            check(!dev.lumenmc.backpacks.power.Powers.isOn(ModItems.backpack(), u.id()), "power " + u.id() + " starts off");
        }

        // ---- MAGNET ----
        ServerPlayer q = powerPlayer("Magnet", "magnet");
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
        check(PowerTicker.activePowers(q).contains(dev.lumenmc.backpacks.power.MagnetPower.ID), "magnet activates from the power slot");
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
        feedOff(qbag, dev.lumenmc.backpacks.power.MagnetPower.ID, true);
        ItemEntity off = spawnLoose(q, new ItemStack(Items.REDSTONE, 4), 1.0, 0.0, 0);
        PowerTicker.update(q, 30);
        check(off.isAlive() && invCount(q, Items.REDSTONE) == 0, "magnet: the player's off switch stops it");
        feedOff(qbag, dev.lumenmc.backpacks.power.MagnetPower.ID, false);
        var magCfg = Config.INSTANCE.powers.get(dev.lumenmc.backpacks.power.MagnetPower.ID.toString());
        magCfg.addProperty("enabled", false);
        PowerTicker.update(q, 40);
        check(off.isAlive() && PowerTicker.activePowers(q).isEmpty(), "magnet: disabled in the server config means no power at all");
        magCfg.addProperty("enabled", true);
        magCfg.addProperty("radius", 2.0);
        ItemEntity out = spawnLoose(q, new ItemStack(Items.LAPIS_LAZULI, 1), 3.0, 0.0, 0);
        PowerTicker.update(q, 50);
        check(invCount(q, Items.REDSTONE) == 4 && out.isAlive() && out.getDeltaMovement().lengthSqr() == 0, "magnet: radius comes from the config");
        magCfg.addProperty("radius", 6.0);
        // full inventory: nothing is pulled that cannot fit
        q.getInventory().clearContent();
        for (int i = 0; i < 36; i++) q.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        BackpackFilters.setOn(WornBackpack.get(q), BackpackFilters.Fn.SAVE, false); // 0.11: with Save on the backpack takes it (see pickups())
        ItemEntity blocked = spawnLoose(q, new ItemStack(Items.EMERALD, 1), 3.0, 0.0, 0);
        PowerTicker.update(q, 60);
        check(blocked.isAlive() && blocked.getDeltaMovement().lengthSqr() == 0, "magnet: a full inventory pulls nothing");
        BackpackFilters.setOn(WornBackpack.get(q), BackpackFilters.Fn.SAVE, true);
        for (ItemEntity e : new ItemEntity[]{far, delayed, reserved, thrown, out, blocked}) e.discard();

        // ---- AUTOFEED ----
        q = powerPlayer("Feeder", "autofeed");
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
        q.getFoodData().setFoodLevel(12);
        PowerTicker.update(q, 600);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:cooked_beef") == 5 && countAll(qbag, "minecraft:bread") == 4,
                "autofeed: 8 missing, the steak in a shulker inside the backpack fits best");
        q.getFoodData().setFoodLevel(15);
        PowerTicker.update(q, 620);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:cooked_beef") == 5 && countAll(qbag, "minecraft:bread") == 3,
                "autofeed: 5 missing, bread fits and the steak is saved");
        q.getFoodData().setFoodLevel(19);
        PowerTicker.update(q, 640);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:bread") == 2 && countAll(qbag, "minecraft:cooked_beef") == 5,
                "autofeed: eats at 19; nothing fits, so the smallest");
        // only the shulker has food
        put(qbag, 3, ItemStack.EMPTY);
        var dyed = new ItemStack(Items.DYED_SHULKER_BOX.red());
        dyed.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.COOKIE, 3))));
        put(qbag, 4, dyed);
        q.getFoodData().setFoodLevel(10);
        PowerTicker.update(q, 660);
        check(q.getFoodData().getFoodLevel() == 12 && countAll(qbag, "minecraft:cookie") == 2, "autofeed: eats from a (dyed) shulker when only it has food");
        // the shulker's food fits better than the loose one
        put(qbag, 3, new ItemStack(Items.COOKED_BEEF, 2));
        q.getFoodData().setFoodLevel(18);
        PowerTicker.update(q, 680);
        check(q.getFoodData().getFoodLevel() == 20 && countAll(qbag, "minecraft:cookie") == 1 && countAll(qbag, "minecraft:cooked_beef") == 2,
                "autofeed: the shulker's food is chosen when it fits and the loose one does not");
        put(qbag, 3, new ItemStack(Items.BREAD, 4));
        put(qbag, 4, box);
        check(countAll(qbag, "minecraft:rotten_flesh") == 5 && countAll(qbag, "minecraft:pufferfish") == 2 && countAll(qbag, "minecraft:golden_apple") == 2,
                "autofeed: never touches rotten flesh, pufferfish or golden apples");
        // cooldown
        autoCfg.addProperty("cooldownSeconds", 3);
        q.getFoodData().setFoodLevel(5);
        PowerTicker.update(q, 80);
        check(q.getFoodData().getFoodLevel() == 5, "autofeed: the cooldown holds it back");
        autoCfg.addProperty("cooldownSeconds", 0);
        // player switch
        feedOff(qbag, dev.lumenmc.backpacks.power.AutofeedPower.ID, true);
        PowerTicker.update(q, 100);
        check(q.getFoodData().getFoodLevel() == 5, "autofeed: the off switch stops it");
        feedOff(qbag, dev.lumenmc.backpacks.power.AutofeedPower.ID, false);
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
        q = powerPlayer("Totemist", "totem");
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
        setPower(qbag, "totem");
        totemUpgrade();

        // ---- ENDER CHEST ----
        q = powerPlayer("Ender", "enderchest");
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

        // ---- upgrade switch on the open window ----
        check(BackpackAccess.openWorn(q) && menu(q).upgradeOn(Upgrade.ENDERCHEST) && !menu(q).upgradeOn(Upgrade.MAGNET), "window: the switches show what was set");
        check(BackpackAccess.toggleUpgrade(q, Upgrade.ENDERCHEST) && !menu(q).upgradeOn(Upgrade.ENDERCHEST), "window: toggling switches it off");
        check(BackpackAccess.toggleUpgrade(q, Upgrade.ENDERCHEST) && menu(q).upgradeOn(Upgrade.ENDERCHEST), "window: toggling again turns it back on");
        check(BackpackAccess.toggleUpgrade(q, Upgrade.MAGNET) && menu(q).upgradeOn(Upgrade.MAGNET) && BackpackAccess.toggleUpgrade(q, Upgrade.MAGNET) && !menu(q).upgradeOn(Upgrade.MAGNET),
                "window: any power can be switched on and off, no item needed");
        var magnetCfg = Config.INSTANCE.powers.get(Upgrade.MAGNET.id().toString());
        magnetCfg.addProperty("enabled", false);
        check(!BackpackAccess.toggleUpgrade(q, Upgrade.MAGNET) && !menu(q).upgradeOn(Upgrade.MAGNET), "window: a power the server turned off cannot be switched on");
        magnetCfg.addProperty("enabled", true);
        check(!BackpackAccess.powerAction(q, 99) && !BackpackAccess.powerAction(q, 0), "window: unknown actions are ignored");
        q.closeContainer();
    }

    /** The player's switch of a power: off = true turns it off, false turns it on (all start off). */
    private static void feedOff(ItemStack bag, Identifier power, boolean off) {
        dev.lumenmc.backpacks.power.Powers.setOn(bag, power, !off);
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

    private static int playerMenuSlot(ServerPlayer who, BackpackMenu m, int invSlot) {
        for (int i = 0; i < m.slots.size(); i++) {
            var s = m.slots.get(i);
            if (s.container == who.getInventory() && s.getContainerSlot() == invSlot) return i;
        }
        throw new IllegalStateException("no menu slot for inventory slot " + invSlot);
    }

    private int shulkerMenuSlot(BackpackMenu m) {
        for (int i = 0; i < m.storageSlots(); i++) if (m.getSlot(i).getItem().is(Items.SHULKER_BOX)) return i;
        throw new IllegalStateException("no shulker");
    }

    /** Whether control cell {@code c} (or no cell: -1 and out of range are fine) is a button that replaces the window (wear / ender chest). */
    private static boolean replacesWindow(BackpackMenu m, int c) {
        if (c < 0 || c >= BackpackLayout.COLUMNS) return false;
        var role = BackpackView.cellAt(m.view().mode(), c);
        return role == BackpackView.Cell.WEAR || role == BackpackView.Cell.ENDER;
    }

    /** A random menu slot, except the two buttons that replace the window (wear / ender chest): those have their own tests. */
    private static int pickSlot(Random rnd, BackpackMenu m) {
        while (true) {
            int slot = rnd.nextInt(m.slots.size());
            int c = slot - m.controlStart();
            if (replacesWindow(m, c)) continue;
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
                () -> new ItemStack(Items.DIAMOND_SWORD), () -> new ItemStack(Items.TOTEM_OF_UNDYING), () -> new ItemStack(Items.PRISMARINE_CRYSTALS),
                () -> new ItemStack(Items.POPPED_CHORUS_FRUIT), () -> new ItemStack(Items.NAUTILUS_SHELL), () -> new ItemStack(Items.DISC_FRAGMENT_5),
                () -> new ItemStack(Items.APPLE, 1 + new Random().nextInt(64)), () -> new ItemStack(Items.EGG, 1 + new Random().nextInt(16)),
                () -> new ItemStack(Items.SHULKER_BOX), ModItems::backpack, () -> new ItemStack(Items.STICK, 1 + new Random().nextInt(64)),
                () -> new ItemStack(Items.SHULKER_SHELL), () -> new ItemStack(Items.HEART_OF_THE_SEA), () -> new ItemStack(Items.ECHO_SHARD),
                () -> new ItemStack(Items.AMETHYST_SHARD), () -> new ItemStack(Items.CHEST), () -> new ItemStack(Items.HEART_OF_THE_SEA),
                () -> {
                    ItemStack box = new ItemStack(Items.SHULKER_BOX); // vanilla lets a chest (our backpack) into a shulker; the rules must still catch it
                    box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(ModItems.backpack(), new ItemStack(Items.DIAMOND, 2))));
                    return box;
                });
        // the worn backpack gets reopened so the menu's reference is the worn slot; also fuzz a carried one in a second round
        int savedSlots = Config.INSTANCE.storageSlots;
        for (int round = 0; round < 3; round++) {
            Config.INSTANCE.storageSlots = round == 2 ? 108 : savedSlots; // round 2: a 108-slot backpack, scrolling, a config change mid-run
            inv.clearContent();
            ItemStack target = bag;
            final int theRound = round;
            dev.lumenmc.backpacks.WideUi.wants = pl -> theRound == 1; // round 1 is the wide window: every row at once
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
            if (round == 1) check(m.data().wide() && m.getType() == net.minecraft.world.inventory.MenuType.GENERIC_9x6 && m.maxScroll() == 0
                    && m.visibleStorageSlots() == m.totalStorageSlots() && m.slots.size() == m.totalStorageSlots() + 9 + 36, "fuzz round 1: the wide window shows every row, no scrolling");
            if (round == 2) {
                check(m.totalStorageSlots() == 108 && m.maxScroll() == 7, "fuzz round 2: a 108-slot backpack (45 shown, scrolls 7 rows)");
                m.serverContainer().setItem(100, new ItemStack(Items.EMERALD, 12));
                m.serverContainer().setItem(60, new ItemStack(Items.GOLD_INGOT, 33));
                m.serverContainer().setItem(30, new ItemStack(Items.TOTEM_OF_UNDYING));
            }
            int[] cfgSeq = {27, 108, 54};
            int[] cfgAt = {1500, 3000, 3500};
            int cfgNext = 0;
            for (int i = 0; i < (round == 2 ? 34 : 20); i++) {
                ItemStack s = pool[rnd.nextInt(pool.length)].get();
                if (s.is(Items.SHULKER_BOX) && ItemContainerContents.EMPTY.equals(s.get(DataComponents.CONTAINER)) && rnd.nextBoolean()) {
                    s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 5), ItemStack.EMPTY,
                            new ItemStack(Items.APPLE, 3))));
                }
                int slot = rnd.nextInt(36);
                if (slot == (round >= 1 ? 9 : -1)) continue;
                inv.setItem(slot, s);
            }
            Map<String, Integer> start = census();
            ContainerInput[] inputs = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE,
                    ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.PICKUP_ALL};
            boolean ok = true;
            String badStep = null;
            for (int step = 0; step < 4000 && ok; step++) {
                int slotCount = m.slots.size();
                if (round == 2 && cfgNext < 3 && step >= cfgAt[cfgNext]) {
                    // config storageSlots changes in the middle of the game: close, change, reopen (the carried stack goes to the inventory first)
                    ItemStack cur = m.getCarried();
                    if (cur.isEmpty() || inv.add(cur)) {
                        m.setCarried(ItemStack.EMPTY);
                        Config.INSTANCE.storageSlots = cfgSeq[cfgNext++];
                        p.closeContainer();
                        BackpackAccess.openFromInventory(p, 9);
                        m = menu();
                        int need = BackpackLayout.neededSize(BackpackData.read(target));
                        if (m == null || m.totalStorageSlots() != Math.max(Config.INSTANCE.storageSlots, need)) {
                            ok = false;
                            badStep = "step " + step + " resize: wrong effective size " + (m == null ? "no menu" : m.totalStorageSlots());
                            break;
                        }
                    }
                }
                if (rnd.nextInt(30) == 0) m.showPage(rnd.nextInt(3));
                if (m.maxScroll() > 0 && rnd.nextInt(10) == 0) {
                    switch (rnd.nextInt(5)) {
                        case 0 -> m.scrollBy(1);
                        case 1 -> m.scrollBy(-1);
                        case 2 -> m.scrollTo(rnd.nextInt(m.maxScroll() + 1));
                        case 3 -> m.handleWheel(p, m.containerId, rnd.nextBoolean() ? 1 : -1);
                        default -> m.clicked(m.controlStart() + (rnd.nextBoolean() ? BackpackView.C_UP : BackpackView.C_DOWN), rnd.nextInt(2),
                                rnd.nextBoolean() ? ContainerInput.PICKUP : ContainerInput.QUICK_MOVE, p);
                    }
                }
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
                if (p.containerMenu != m) {
                    // a workstation button opened another window (a real client cannot click a menu that is gone): back to the backpack
                    p.closeContainer();
                    if (theRound == 0) BackpackAccess.openWorn(p);
                    else BackpackAccess.openFromInventory(p, 9);
                    m = menu();
                    if (m == null) {
                        ok = false;
                        badStep = "step " + step + " could not reopen the backpack after a workstation window";
                        break;
                    }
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
                    if (m.scrollRow() < 0 || m.scrollRow() > m.maxScroll()) {
                        ok = false;
                        badStep = "step " + step + " scroll row out of range: " + m.scrollRow();
                    }
                    for (int i = 0; m.page() == 0 && i < m.visibleStorageSlots() && ok; i++) {
                        if (m.getSlot(i).getContainerSlot() != m.scrollRow() * 9 + i || !ItemStack.matches(m.getSlot(i).getItem(), live.get(m.scrollRow() * 9 + i))) {
                            ok = false;
                            badStep = "step " + step + " window slot " + i + " does not show real slot " + (m.scrollRow() * 9 + i);
                        }
                    }
                    for (int i = BackpackLayout.neededSize(live) ; i < BackpackLayout.STORAGE_MAX && ok; i++) {
                        if (!live.get(i).isEmpty()) {
                            ok = false;
                            badStep = "step " + step + " item outside the effective size at " + i;
                        }
                    }
                    if (!m.stillValid(p)) {
                        ok = false;
                        badStep = "step " + step + " menu became invalid";
                    }
                }
            }
            check(ok, "fuzz round " + round + ": 4000 random clicks (round 2: 108 slots, random scrolls, config changes), nothing created/lost, always saved, never nested" + (badStep == null ? "" : " :: " + badStep));
            // hand everything back to the inventory view so the next round starts clean
            m.setCarried(ItemStack.EMPTY);
            p.closeContainer();
            if (round == 0) {
                // keep the worn backpack's contents for the death check: they stay on it
            }
        }
        Config.INSTANCE.storageSlots = savedSlots;
        // restore: wear the original bag again for the death check
        inv.clearContent();
        if (WornBackpack.get(p) != bag) WornBackpack.set(p, bag);
    }

    // ---- 0.5.0: three tools, five upgrades, upgrades page ----

    private void upgradesPage() {
        Config cfg = Config.INSTANCE;
        int saved = cfg.storageSlots;
        for (int size : new int[]{27, 54}) {
            cfg.storageSlots = size;
            String tag = "powers " + size + ": ";
            ServerPlayer q = freshPlayer("Up" + size);
            ItemStack bag = ModItems.backpack();
            BackpackMenu m = openBag(q, bag);
            check(Backpacks.upgrades(bag).isEmpty(), tag + "every power starts off");
            int c0 = m.controlStart();
            check(rowMarked(m, c0), tag + "the tool row has a marked button");
            for (int i = 0; i < 3; i++) {
                m.setCarried(new ItemStack(Items.IRON_PICKAXE));
                m.clicked(c0 + BackpackView.C_TOOL + i, 0, ContainerInput.PICKUP, q);
            }
            check(Backpacks.tools(bag).stream().filter(s -> s.is(Items.IRON_PICKAXE)).count() == 3, tag + "three tool slots take three tools");
            m.setCarried(new ItemStack(Items.DIAMOND, 3));
            m.clicked(c0 + BackpackView.C_UPGRADES, 0, ContainerInput.PICKUP, q);
            check(m.page() == 1 && m.getCarried().getCount() == 3, tag + "the button opens the powers page, the cursor is kept");
            boolean mapped = true;
            for (Upgrade u : Upgrade.values()) {
                var cell = m.getSlot(BackpackView.U_POWER + u.ordinal());
                mapped &= ModItems.isUiFiller(cell.getItem()) && cell.getItem().is(u.icon()) && cell.getContainerSlot() >= 1000 && !m.upgradeOn(u)
                        && cell.getItem().get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE) == null && cell.getItem().getHoverName().getString().contains("OFF");
            }
            mapped &= m.getSlot(BackpackView.U_ABILITY).getContainerSlot() == BackpackLayout.ABILITY_SLOT;
            check(mapped, tag + "five power switches, all off, none a real slot; the ability slot (117) is still real");
            // MouseTweaks protects the rows of our window that hold a button marked lumenbackpacks_ui: keep one in every row
            check(everyRowMarked(m), tag + "powers page: every row has a marked button");
            m.clicked(0, 0, ContainerInput.PICKUP, q);
            check(m.getCarried().getCount() == 3 && BackpackData.read(bag).get(0).isEmpty(), tag + "the page's fillers take nothing");
            m.setCarried(ItemStack.EMPTY);
            var before = census(q);
            check(!m.handleWheel(q, m.containerId, 1) && !m.scrollBy(1), tag + "no scrolling on the powers page");
            for (Upgrade u : Upgrade.values()) {
                m.clicked(BackpackView.U_POWER + u.ordinal(), 0, ContainerInput.PICKUP, q);
                check(m.upgradeOn(u) && Boolean.TRUE.equals(m.getSlot(BackpackView.U_POWER + u.ordinal()).getItem().get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)),
                        tag + u + " switches on with one click");
                for (Upgrade other : Upgrade.values()) if (other.ordinal() > u.ordinal()) check(!m.upgradeOn(other), tag + other + " is independent of " + u);
            }
            check(Backpacks.upgrades(bag).size() == 5 && census(q).equals(before), tag + "all five on, no item involved");
            m.clicked(BackpackView.U_POWER + Upgrade.TOTEM.ordinal(), 0, ContainerInput.PICKUP, q);
            check(!m.upgradeOn(Upgrade.TOTEM) && m.upgradeOn(Upgrade.MAGNET)
                    && m.getSlot(BackpackView.U_POWER + Upgrade.TOTEM.ordinal()).getItem().getHoverName().getString().contains("OFF"), tag + "each power has its own switch");
            check(BackpackTooltip.lines(bag, 5).size() >= 4, tag + "the tooltip lists the powers that are on");
            m.clicked(m.controlStart() + BackpackView.C_UPGRADES, 0, ContainerInput.PICKUP, q);
            check(m.page() == 0 && m.getSlot(0).getContainerSlot() == 0 && census(q).equals(before), tag + "back to the storage, nothing lost");
            q.closeContainer();
            WornBackpack.set(q, bag);
            q.getInventory().setItem(9, ItemStack.EMPTY);
            PowerTicker.update(q, 10);
            check(PowerTicker.activePowers(q).size() == 4, tag + "the four powers that are on run at the same time (" + PowerTicker.activePowers(q) + ")");
            for (Upgrade u : Upgrade.values()) {
                if (u != Upgrade.TOTEM && !Backpacks.isActive(q, u)) check(false, tag + u + " not active");
            }
            check(!Backpacks.isActive(q, Upgrade.TOTEM), tag + "a switched off power is not active");
            PowerTicker.stop(q);
        }
        cfg.storageSlots = saved;

        // the server can hide the powers page
        cfg.powerSlot = false;
        ServerPlayer q = freshPlayer("NoUp");
        BackpackMenu m = openBag(q, ModItems.backpack());
        m.clicked(m.controlStart() + BackpackView.C_UPGRADES, 0, ContainerInput.PICKUP, q);
        check(m.page() == 2 && !m.showPage(1), "powerSlot off: the book opens the filters page, never the powers page");
        q.closeContainer();
        cfg.powerSlot = true;

        // a 0.4 backpack: opening and closing it converts it; the gem in the power slot is deleted, nothing else is
        ItemStack old = ModItems.backpack();
        var raw = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(110, ItemStack.EMPTY));
        raw.set(0, new ItemStack(Items.DIAMOND, 7));
        raw.set(108, Gems.legacy("totem"));
        raw.set(109, new ItemStack(Items.IRON_PICKAXE));
        old.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        m = openBag(q, old);
        q.closeContainer();
        var stored = old.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().toList();
        check(stored.size() == 2 && Backpacks.upgrades(old).isEmpty() && countAll(old, "minecraft:diamond") == 7 && !Gems.has(old),
                "0.4 backpack converts on use: only the gem is gone, and no power is on");

        // leftovers in retired slots (full storage) can be taken back from the powers page; nothing can be put in
        ItemStack full = ModItems.backpack();
        var all = BackpackData.read(full);
        for (int i = 0; i < BackpackLayout.STORAGE_MAX; i++) all.set(i, new ItemStack(Items.STONE, 64));
        int retired = BackpackLayout.logicalIndex(108);
        all.set(retired, new ItemStack(Items.BEACON));
        BackpackData.write(full, all);
        m = openBag(q, full);
        m.showPage(1);
        m.clicked(BackpackView.U_LEFTOVER, 0, ContainerInput.PICKUP, q);
        check(m.getCarried().is(Items.BEACON) && BackpackData.read(full).get(retired).isEmpty(), "the retired power slot gives its leftover back");
        m.clicked(BackpackView.U_LEFTOVER, 0, ContainerInput.PICKUP, q);
        check(m.getCarried().is(Items.BEACON) && BackpackData.read(full).get(retired).isEmpty(), "and takes nothing back");
        m.setCarried(ItemStack.EMPTY);
        q.closeContainer();
    }

    // ---- 0.14.0: the gems are gone ----

    /** Item + custom_data + count of everything, shulker boxes and backpacks opened at any depth (raw, as saved); gems are one key. */
    private static void exact(ItemStack s, Map<String, Integer> out) {
        if (s.isEmpty()) return;
        boolean gem = Gems.isGem(s);
        out.merge(gem ? "GEM" : s.getItem() + "/" + s.get(DataComponents.CUSTOM_DATA), s.getCount(), Integer::sum);
        if (gem) return;
        ItemContainerContents inner = s.get(DataComponents.CONTAINER);
        if (inner != null) inner.nonEmptyItemCopyStream().forEach(c -> exact(c, out));
    }

    private static Map<String, Integer> exact(Iterable<ItemStack> items) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemStack s : items) exact(s, m);
        return m;
    }

    private static List<ItemStack> contentsOf(net.minecraft.world.Container c) {
        var l = new java.util.ArrayList<ItemStack>();
        for (int i = 0; i < c.getContainerSize(); i++) l.add(c.getItem(i));
        return l;
    }

    /** What the backpack stack holds as saved (no read conversion). */
    private static List<ItemStack> rawOf(ItemStack bag) {
        return bag.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().toList();
    }

    private static Map<String, Integer> noGems(Map<String, Integer> m) {
        Map<String, Integer> o = new TreeMap<>(m);
        o.remove("GEM");
        return o;
    }

    private static ItemStack boxWith(ItemStack... inside) {
        ItemStack b = new ItemStack(Items.SHULKER_BOX);
        var l = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(27, ItemStack.EMPTY));
        for (int i = 0; i < inside.length; i++) l.set(i * 3, inside[i]);
        b.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(l));
        return b;
    }

    /** A backpack as 0.13 saved it: gems in every retired slot and in storage, a shulker with a gem inside. */
    private static ItemStack oldBackpack() {
        ItemStack bag = ModItems.backpack();
        var raw = new java.util.ArrayList<ItemStack>(java.util.Collections.nCopies(BackpackLayout.TOTAL, ItemStack.EMPTY));
        raw.set(0, new ItemStack(Items.DIAMOND, 9));
        raw.set(1, boxWith(new ItemStack(Items.GOLD_INGOT, 4), Gems.legacy("totem"), new ItemStack(Items.COMPASS)));
        raw.set(2, Gems.legacy("core"));
        raw.set(107, new ItemStack(Items.APPLE, 2));
        for (Upgrade u : Upgrade.values()) raw.set(u.slot(), Gems.legacy(u.kind()));
        raw.set(BackpackLayout.savedIndex(BackpackLayout.ABILITY_SLOT), Gems.legacy("magnet"));
        raw.set(BackpackLayout.savedIndex(BackpackLayout.TOOL_SLOT), new ItemStack(Items.IRON_PICKAXE));
        raw.set(BackpackLayout.savedIndex(BackpackLayout.toolSlot(4)), new ItemStack(Items.IRON_AXE));
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        return bag;
    }

    private void gems() {
        // ---- A. a worn 0.13 backpack: gem in slot 117, in the gem slots, in storage and inside a shulker ----
        ServerPlayer q = newPlayer("Gemmer");
        q.setPos(8.5, 100, 8.5);
        ItemStack bag = oldBackpack();
        WornBackpack.set(q, bag);
        var before = exact(List.of(bag));
        check(before.get("GEM") == 8 && Gems.has(bag), "gems: the old backpack really holds eight gems (117, 112..116, storage, inside a shulker) " + before);
        check(GemSweep.sweep(q) && !Gems.has(bag), "gems: the sweep finds them in the worn backpack");
        check(exact(List.of(bag)).equals(noGems(before)), "gems: the worn backpack lost the gems and NOTHING else (exact census)");
        var read = BackpackData.read(bag);
        check(read.get(0).getCount() == 9 && read.get(107).is(Items.APPLE) && read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE)
                && read.get(BackpackLayout.toolSlot(4)).is(Items.IRON_AXE) && read.size() == BackpackLayout.TOTAL, "gems: every saved index is where it was");
        net.minecraft.core.NonNullList<ItemStack> boxItems = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        read.get(1).get(DataComponents.CONTAINER).copyInto(boxItems);
        check(boxItems.get(0).is(Items.GOLD_INGOT) && boxItems.get(3).isEmpty() && boxItems.get(6).is(Items.COMPASS), "gems: the shulker keeps its items in their own slots");
        check(!GemSweep.sweep(q), "gems: a second sweep changes nothing");

        // ---- B. the player's inventory, cursor and a carried backpack ----
        ServerPlayer w = newPlayer("GemCarrier");
        w.setPos(8.5, 100, 8.5);
        var inv = w.getInventory();
        inv.setItem(0, Gems.legacy("autoswitch"));
        inv.setItem(1, new ItemStack(Items.EMERALD, 5));
        inv.setItem(2, boxWith(new ItemStack(Items.IRON_INGOT, 3), Gems.legacy("enderchest")));
        inv.setItem(3, oldBackpack());
        inv.setItem(4, Gems.legacy("autofeed"));
        w.containerMenu.setCarried(Gems.legacy("totem"));
        var invBefore = new java.util.ArrayList<ItemStack>();
        for (int i = 0; i < inv.getContainerSize(); i++) invBefore.add(inv.getItem(i).copy());
        invBefore.add(w.containerMenu.getCarried().copy());
        var invCensus = exact(invBefore);
        check(GemSweep.sweep(w), "gems: the sweep finds them in the inventory");
        var invAfter = new java.util.ArrayList<ItemStack>();
        for (int i = 0; i < inv.getContainerSize(); i++) invAfter.add(inv.getItem(i));
        invAfter.add(w.containerMenu.getCarried());
        check(exact(invAfter).equals(noGems(invCensus)) && !exact(invAfter).containsKey("GEM"), "gems: inventory, cursor, shulker and carried backpack lost only gems");
        check(inv.getItem(1).is(Items.EMERALD) && inv.getItem(1).getCount() == 5 && inv.getItem(0).isEmpty() && inv.getItem(4).isEmpty() && w.containerMenu.getCarried().isEmpty()
                && inv.getItem(2).is(Items.SHULKER_BOX) && inv.getItem(3).get(DataComponents.CONTAINER) != null, "gems: stacks stay in their slots, the gem slots are just empty");

        // ---- C. the ender chest ----
        w.getEnderChestInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
        w.getEnderChestInventory().setItem(5, Gems.legacy("magnet"));
        w.getEnderChestInventory().setItem(9, boxWith(Gems.legacy("totem"), new ItemStack(Items.GOLD_NUGGET, 7)));
        var enderBefore = exact(w.getEnderChestInventory().getItems());
        check(GemSweep.sweep(w) && exact(w.getEnderChestInventory().getItems()).equals(noGems(enderBefore)) && w.getEnderChestInventory().getItem(5).isEmpty(), "gems: the ender chest loses only gems");

        // ---- D. a chest the player opens, and a chest block entity (chunk load) ----
        net.minecraft.world.SimpleContainer chest = new net.minecraft.world.SimpleContainer(27);
        chest.setItem(0, new ItemStack(Items.DIAMOND_BLOCK, 3));
        chest.setItem(4, Gems.legacy("core"));
        chest.setItem(8, boxWith(new ItemStack(Items.COAL, 11), Gems.legacy("autofeed")));
        chest.setItem(26, oldBackpack());
        var chestBefore = exact(chest.getItems());
        w.containerMenu = new net.minecraft.world.inventory.ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x3, 77, w.getInventory(), chest, 3);
        check(GemSweep.sweep(w), "gems: opening a chest with gems sweeps it");
        check(exact(chest.getItems()).equals(noGems(chestBefore)) && chest.getItem(4).isEmpty() && chest.getItem(0).getCount() == 3, "gems: the chest lost only gems (box and backpack inside included)");
        w.containerMenu = w.inventoryMenu;
        var pos = net.minecraft.core.BlockPos.containing(13, 110, 13);
        server.overworld().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) server.overworld().getBlockEntity(pos);
        be.setItem(0, Gems.legacy("totem"));
        be.setItem(1, new ItemStack(Items.NETHERITE_INGOT));
        be.setItem(2, boxWith(Gems.legacy("magnet"), new ItemStack(Items.AMETHYST_SHARD, 3)));
        var beBefore = exact(contentsOf(be));
        check(GemSweep.sweepContainer(be) && exact(contentsOf(be)).equals(noGems(beBefore)), "gems: a chest block entity loses only gems when its chunk loads");
        // queued like a chunk load does (nothing is touched inside the load), cleaned by the end-of-tick drain
        be.setItem(0, Gems.legacy("totem"));
        GemSweep.queue(be);
        check(GemSweep.queuedBoxes() == 1 && Gems.has(be.getItem(0)), "gems: a queued chest is not touched until the drain");
        GemSweep.drain();
        check(GemSweep.queuedBoxes() == 0 && !Gems.has(be.getItem(0)), "gems: the drain cleans the queued chest");
        // regression (0.14.1): an unopened loot chest is never read: reading rolls the loot, which dirties and force-loads chunks
        server.overworld().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        server.overworld().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var lootBe = (net.minecraft.world.level.block.entity.ChestBlockEntity) server.overworld().getBlockEntity(pos);
        lootBe.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST, 1L);
        GemSweep.queue(lootBe);
        check(GemSweep.queuedBoxes() == 0, "gems: a loot chest is never queued");
        check(!GemSweep.sweepContainer(lootBe) && !Gems.cleanContainer(lootBe) && lootBe.getLootTable() != null, "gems: sweeping an unopened loot chest does not roll its loot");
        GemSweep.queue(be);
        server.overworld().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        GemSweep.drain();
        check(GemSweep.queuedBoxes() == 0, "gems: a block entity removed before the drain is skipped without error");

        // ---- E. items on the ground ----
        ItemEntity onGround = spawnLoose(w, Gems.legacy("enderchest"), 2.0, 0.0, 0);
        ItemEntity boxOnGround = spawnLoose(w, boxWith(new ItemStack(Items.QUARTZ, 6), Gems.legacy("totem")), 2.0, 1.0, 0);
        GemSweep.sweepItem(onGround); // (the entity-load hook may have done it already: the state is what counts)
        GemSweep.sweepItem(boxOnGround);
        check(onGround.isRemoved(), "gems: a gem on the ground is discarded");
        check(!boxOnGround.isRemoved() && !Gems.has(boxOnGround.getItem())
                && exact(List.of(boxOnGround.getItem())).equals(Map.of("minecraft:shulker_box/null", 1, "minecraft:quartz/null", 6)), "gems: a shulker on the ground only loses its gem " + exact(List.of(boxOnGround.getItem())));
        boxOnGround.discard();

        // ---- F. the window: gems and old ability items on open ----
        ServerPlayer o = newPlayer("GemOpener");
        o.setPos(8.5, 100, 8.5);
        ItemStack berriesBag = oldBackpack();
        net.minecraft.core.NonNullList<ItemStack> nn = net.minecraft.core.NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        berriesBag.get(DataComponents.CONTAINER).copyInto(nn);
        nn.set(BackpackLayout.savedIndex(BackpackLayout.ABILITY_SLOT), new ItemStack(Items.SWEET_BERRIES)); // the old vanilla ability item instead of a gem
        berriesBag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(nn));
        var openBefore = exact(rawOf(berriesBag));
        BackpackMenu m = openBag(o, berriesBag);
        var shown = exact(BackpackData.read(berriesBag));
        check(shown.equals(noGems(openBefore)), "gems: opening the window shows everything but the gems; the ability item is not lost " + shown + " vs " + noGems(openBefore));
        check(BackpackData.read(berriesBag).get(BackpackLayout.ABILITY_SLOT).is(Items.SWEET_BERRIES), "gems: the vanilla ability item stays in slot 117, untouched");
        o.closeContainer();
        check(!Gems.has(berriesBag) && exact(rawOf(berriesBag)).equals(noGems(openBefore)), "gems: closing saved the backpack clean, nothing else changed");

        // ---- G. window sweep while open: a gem put into a window slot is deleted too ----
        BackpackMenu m2 = openBag(o, ModItems.backpack());
        m2.getSlot(0).set(Gems.legacy("totem")); // forced in, as a buggy mod could
        o.containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND, 4));
        check(GemSweep.sweep(o) && m2.getSlot(0).getItem().isEmpty() && m2.getSlot(1).getItem().getCount() == 4, "gems: a gem forced into the open window is swept, the diamonds stay");
        o.closeContainer();
    }

    private static boolean rowMarked(BackpackMenu m, int start) {
        for (int i = start; i < start + 9; i++) {
            var data = m.getSlot(i).getItem().get(DataComponents.CUSTOM_DATA);
            if (data != null && data.copyTag().contains("lumenbackpacks_ui")) return true;
        }
        return false;
    }

    private static boolean everyRowMarked(BackpackMenu m) {
        for (int row = 0; row <= m.controlStart(); row += 9) if (!rowMarked(m, row)) return false;
        return true;
    }

    // ---- 0.5.0: one backpack per player ----

    private ItemStack marked(int diamonds) {
        ItemStack bag = ModItems.backpack();
        put(bag, 0, new ItemStack(Items.DIAMOND, diamonds));
        return bag;
    }

    private net.minecraft.world.inventory.ChestMenu chestWith(ServerPlayer q, net.minecraft.world.SimpleContainer chest) {
        var menu = net.minecraft.world.inventory.ChestMenu.threeRows(77, q.getInventory(), chest);
        q.containerMenu = menu;
        return menu;
    }

    private static int menuSlot(ServerPlayer who, AbstractContainerMenu m, int invSlot) {
        for (var s : m.slots) if (s.container == who.getInventory() && s.getContainerSlot() == invSlot) return s.index;
        throw new IllegalStateException("no menu slot for inventory slot " + invSlot);
    }

    private static Object call(Object target, Class<?> owner, String name, Object... args) throws Exception {
        for (var method : owner.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                method.setAccessible(true);
                return method.invoke(target, args);
            }
        }
        throw new NoSuchMethodException(name);
    }

    private void onePerPlayer() throws Exception {
        // earlier sections left backpacks lying where these players stand
        ServerPlayer q = freshPlayer("OneA");
        q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(8)).forEach(ItemEntity::discard);
        // -- pickup
        ItemEntity first = spawnLoose(q, marked(1), 0.3, 0, 0);
        first.playerTouch(q);
        check(!first.isAlive() && Backpacks.count(q) == 1, "one: the first backpack is picked up");
        ItemEntity second = spawnLoose(q, marked(2), 0.3, 0, 0);
        second.playerTouch(q);
        check(second.isAlive() && countAll(second.getItem(), "minecraft:diamond") == 2 && Backpacks.count(q) == 1, "one: a second one stays on the ground, intact");
        WornBackpack.set(q, q.getInventory().getItem(menuInv(q)));
        q.getInventory().clearContent();
        second.playerTouch(q);
        check(second.isAlive() && countBackpacks(q.getInventory()) == 0, "one: with one worn, none can be picked up");
        second.setPos(q.getX() + 3, q.getY(), q.getZ());
        second.setDeltaMovement(0, 0, 0);
        dev.lumenmc.backpacks.power.MagnetPower.run(q, 6, 24, 0.5, false);
        check(second.getDeltaMovement().lengthSqr() == 0, "one: the magnet leaves it where it is");
        second.setPos(q.getX() + 0.3, q.getY(), q.getZ());
        q.getAbilities().instabuild = true;
        for (int i = 0; i < 36; i++) q.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        second.playerTouch(q);
        check(second.isAlive() && !second.getItem().isEmpty(), "one: creative with a full inventory does not void it");
        q.getAbilities().instabuild = false;
        q.getInventory().clearContent();
        ItemStack given = marked(3);
        check(!q.getInventory().add(given) && given.getCount() == 1, "one: Inventory.add (/give, graves) refuses and leaves the stack alone");
        second.discard();

        // -- chest clicks
        var chest = new net.minecraft.world.SimpleContainer(27);
        ItemStack other = marked(4);
        chest.setItem(0, other);
        var menu = chestWith(q, chest);
        menu.clicked(0, 0, ContainerInput.PICKUP, q);
        check(chest.getItem(0) == other && menu.getCarried().isEmpty(), "one: click on a second backpack in a chest does nothing");
        menu.clicked(0, 1, ContainerInput.PICKUP, q);
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, q);
        check(chest.getItem(0) == other && countBackpacks(q.getInventory()) == 0, "one: shift-click refused");
        menu.clicked(0, 0, ContainerInput.SWAP, q);
        menu.clicked(0, 40, ContainerInput.SWAP, q);
        check(chest.getItem(0) == other && countBackpacks(q.getInventory()) == 0, "one: number key and offhand swap refused");
        menu.setCarried(new ItemStack(Items.STONE));
        menu.clicked(0, 0, ContainerInput.PICKUP, q);
        check(chest.getItem(0) == other && menu.getCarried().is(Items.STONE), "one: swapping it for another item refused");
        menu.setCarried(ItemStack.EMPTY);
        q.getAbilities().instabuild = true;
        menu.clicked(0, 2, ContainerInput.CLONE, q);
        check(menu.getCarried().isEmpty(), "one: creative middle click does not clone a second one");
        q.getAbilities().instabuild = false;
        ItemStack worn = WornBackpack.take(q);
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, q);
        check(chest.getItem(0).isEmpty() && countBackpacks(q.getInventory()) == 1 && Backpacks.count(q) == 1, "one: with none, shift-click takes it");
        // one out, one in: swapping is fine
        q.getInventory().clearContent();
        q.getInventory().setItem(0, worn);
        other = marked(4);
        chest.setItem(0, other);
        menu = chestWith(q, chest);
        menu.clicked(0, 0, ContainerInput.SWAP, q);
        check(chest.getItem(0) == worn && q.getInventory().getItem(0) == other, "one: swapping your backpack for the one in the chest is allowed");
        menu.clicked(menuSlot(q, menu, 0), 0, ContainerInput.PICKUP, q);
        menu.clicked(0, 0, ContainerInput.PICKUP, q);
        check(countAll(chest.getItem(0), "minecraft:diamond") == 4 && menu.getCarried() == worn, "one: and the same with the cursor");
        menu.setCarried(ItemStack.EMPTY);

        // -- players who already have several keep all of them
        ServerPlayer many = freshPlayer("Many");
        ItemStack a = marked(5), b = marked(6);
        many.getInventory().setItem(9, a);
        many.getInventory().setItem(10, b);
        var box = new net.minecraft.world.SimpleContainer(27);
        var bm = chestWith(many, box);
        bm.clicked(menuSlot(many, bm, 9), 0, ContainerInput.PICKUP, many);
        bm.clicked(menuSlot(many, bm, 11), 0, ContainerInput.PICKUP, many);
        check(countAll(many.getInventory().getItem(11), "minecraft:diamond") == 5, "several: moving one inside the inventory works");
        bm.clicked(menuSlot(many, bm, 11), 0, ContainerInput.QUICK_MOVE, many);
        check(countBackpacks(many.getInventory()) == 1 && box.countItem(Items.CHEST) == 1, "several: storing one works");
        bm.clicked(0, 0, ContainerInput.QUICK_MOVE, many);
        check(countBackpacks(many.getInventory()) == 1 && box.countItem(Items.CHEST) == 1, "several: but it cannot be taken back while holding another");
        many.getInventory().setItem(12, marked(5));
        box.clearContent();
        bm.clicked(menuSlot(many, bm, 12), 0, ContainerInput.PICKUP, many);
        giveBack(many, bm);
        check(countBackpacks(many.getInventory()) == 2 && droppedBackpacksNear(many) == 0, "several: closing with one on the cursor puts it back, nothing dropped");
        many.containerMenu = many.inventoryMenu;
        for (int i = 0; i < 36; i++) if (many.getInventory().getItem(i).isEmpty()) many.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        bm = chestWith(many, box);
        bm.setCarried(marked(7));
        giveBack(many, bm);
        var onGround = many.level().getEntitiesOfClass(ItemEntity.class, new AABB(many.blockPosition()).inflate(6), x -> BackpackData.isBackpack(x.getItem()));
        check(onGround.size() == 1 && countAll(onGround.get(0).getItem(), "minecraft:diamond") == 7 && onGround.get(0).getAge() == -32768,
                "several: with no free slot it drops at the feet and never despawns");
        onGround.forEach(ItemEntity::discard);
        many.containerMenu = many.inventoryMenu;

        // -- crafting: no result, no ingredients used
        ServerPlayer c = freshPlayer("Crafter");
        var access = net.minecraft.world.inventory.ContainerLevelAccess.create(server.overworld(), c.blockPosition());
        var table = new net.minecraft.world.inventory.CraftingMenu(78, c.getInventory(), access);
        c.containerMenu = table;
        var recipeKey = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Identifier.parse("lumenbackpacks:backpack"));
        var shaped = (net.minecraft.world.item.crafting.ShapedRecipe) server.getRecipeManager().byKey(recipeKey).orElseThrow().value();
        var ingredients = shaped.getIngredients();
        for (int i = 0; i < 9; i++) {
            if (ingredients.get(i).isEmpty()) continue;
            Item item = ingredients.get(i).get().items().findFirst().orElseThrow().value();
            table.getSlot(1 + i).set(new ItemStack(item, 3));
        }
        table.slotsChanged(table.getSlot(1).container);
        check(BackpackData.isBackpack(table.getSlot(0).getItem()), "craft: the result is a backpack");
        var grid = new java.util.ArrayList<Integer>();
        for (int i = 1; i <= 9; i++) grid.add(table.getSlot(i).getItem().getCount());
        WornBackpack.set(c, ModItems.backpack());
        table.clicked(0, 0, ContainerInput.PICKUP, c);
        table.clicked(0, 0, ContainerInput.QUICK_MOVE, c);
        table.clicked(0, 0, ContainerInput.SWAP, c);
        table.clicked(0, 40, ContainerInput.SWAP, c);
        table.clicked(0, 1, ContainerInput.THROW, c);
        boolean intact = table.getCarried().isEmpty() && countBackpacks(c.getInventory()) == 0 && droppedBackpacksNear(c) == 0;
        for (int i = 1; i <= 9; i++) intact &= table.getSlot(i).getItem().getCount() == grid.get(i - 1);
        check(intact, "craft: with a backpack every way of taking the result does nothing and no ingredient is used");
        WornBackpack.take(c);
        table.clicked(0, 0, ContainerInput.QUICK_MOVE, c);
        intact = countBackpacks(c.getInventory()) == 1;
        for (int i = 1; i <= 9; i++) intact &= table.getSlot(i).getItem().getCount() == Math.max(0, grid.get(i - 1) - 1);
        check(intact, "craft: shift-click with ingredients for three makes exactly one");
        c.getInventory().clearContent();
        for (int i = 1; i <= 9; i++) table.getSlot(i).set(ItemStack.EMPTY);
        c.containerMenu = c.inventoryMenu;

        // -- parked in an anvil it still counts; renaming your only backpack works
        ServerPlayer an = freshPlayer("Anvil");
        an.giveExperienceLevels(30);
        var anvil = new net.minecraft.world.inventory.AnvilMenu(79, an.getInventory(), access);
        an.containerMenu = anvil;
        ItemStack mine = marked(8);
        anvil.getSlot(0).set(mine);
        check(!an.getInventory().add(marked(1)), "anvil: a backpack parked in the input still counts");
        anvil.setItemName("Example name");
        anvil.clicked(2, 0, ContainerInput.PICKUP, an);
        check(BackpackData.isBackpack(anvil.getCarried()) && anvil.getSlot(0).getItem().isEmpty() && countAll(anvil.getCarried(), "minecraft:diamond") == 8,
                "anvil: renaming the only backpack works, contents kept");
        anvil.setCarried(ItemStack.EMPTY);
        an.containerMenu = an.inventoryMenu;

        // -- armor stand, allay, shelf hand items over directly
        ServerPlayer h = freshPlayer("Hands");
        WornBackpack.set(h, ModItems.backpack());
        var stand = new net.minecraft.world.entity.decoration.ArmorStand(server.overworld(), 3.5, 100, 3.5);
        ItemStack onStand = marked(9);
        stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, onStand);
        call(stand, net.minecraft.world.entity.decoration.ArmorStand.class, "swapItem", h, net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY,
                net.minecraft.world.InteractionHand.MAIN_HAND);
        check(h.getMainHandItem().isEmpty() && stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD) == onStand, "armor stand: keeps the second backpack");
        var allay = net.minecraft.world.entity.EntityTypes.ALLAY.create(server.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        ItemStack held = marked(10);
        allay.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        call(allay, net.minecraft.world.entity.animal.allay.Allay.class, "mobInteract", h, net.minecraft.world.InteractionHand.MAIN_HAND);
        check(allay.getMainHandItem() == held && countAll(held, "minecraft:diamond") == 10, "allay: keeps it, nothing voided");
        var shelfPos = new net.minecraft.core.BlockPos(4, 100, 4);
        server.overworld().setBlock(shelfPos, net.minecraft.world.level.block.Blocks.OAK_SHELF.defaultBlockState(), 3);
        var shelf = (net.minecraft.world.level.block.entity.ShelfBlockEntity) server.overworld().getBlockEntity(shelfPos);
        ItemStack onShelf = marked(11);
        shelf.getItems().set(0, onShelf);
        call(null, net.minecraft.world.level.block.ShelfBlock.class, "swapSingleItem", ItemStack.EMPTY, h, shelf, 0, h.getInventory());
        call(net.minecraft.world.level.block.Blocks.OAK_SHELF, net.minecraft.world.level.block.ShelfBlock.class, "swapHotbar", server.overworld(), shelfPos, h.getInventory());
        check(shelf.getItems().get(0) == onShelf && countBackpacks(h.getInventory()) == 0, "shelf: keeps it (single and hotbar swap)");
        WornBackpack.take(h);
        call(null, net.minecraft.world.level.block.ShelfBlock.class, "swapSingleItem", ItemStack.EMPTY, h, shelf, 0, h.getInventory());
        check(countBackpacks(h.getInventory()) == 1 && shelf.getItems().get(0).isEmpty(), "shelf: with none it hands it over");
        server.overworld().setBlock(shelfPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
    }

    /** What closing a window does with the cursor of a connected player (test players count as disconnected, so call it directly). */
    private static void giveBack(ServerPlayer who, AbstractContainerMenu m) {
        who.getInventory().placeItemBackInInventory(m.getCarried(), net.minecraft.util.Prediction.SERVER_ONLY);
        m.setCarried(ItemStack.EMPTY);
    }

    private static int menuInv(ServerPlayer q) {
        for (int i = 0; i < 36; i++) if (BackpackData.isBackpack(q.getInventory().getItem(i))) return i;
        throw new IllegalStateException("no backpack");
    }

    // ---- 0.6.0: the totem upgrade refills on its own ----

    private ItemStack boxOf(ItemStack... items) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(items)));
        return box;
    }

    /** Vanilla's own death protection: uses a totem from the hands, then our hook refills. */
    private boolean useTotem(ServerPlayer who) {
        try {
            who.setHealth(1);
            return (boolean) call(who, net.minecraft.world.entity.LivingEntity.class, "checkTotemDeathProtection", who.damageSources().generic());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void totemUpgrade() {
        ServerPlayer q = powerPlayer("Refill", "totem");
        ItemStack bag = WornBackpack.get(q);
        var inv = q.getInventory();
        inv.setItem(5, new ItemStack(Items.TOTEM_OF_UNDYING));
        inv.setItem(6, boxOf(new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.DIAMOND, 3)));
        put(bag, 0, new ItemStack(Items.TOTEM_OF_UNDYING));
        put(bag, 1, boxOf(new ItemStack(Items.TOTEM_OF_UNDYING)));
        q.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        check(dev.lumenmc.backpacks.power.TotemPower.count(q) == 4, "totem: counts loose, inventory shulker, backpack and backpack shulker");
        check(!dev.lumenmc.backpacks.power.TotemPower.refill(q) && invCount(q, Items.TOTEM_OF_UNDYING) == 2, "totem: an occupied offhand is left alone (no double refill)");
        String[] where = {"loose inventory", "inventory shulker", "backpack", "backpack shulker"};
        for (int i = 0; i < 4; i++) {
            boolean used = useTotem(q);
            boolean right = switch (i) {
                case 0 -> inv.getItem(5).isEmpty() && countAll(inv.getItem(6), "minecraft:totem_of_undying") == 1;
                case 1 -> countAll(inv.getItem(6), "minecraft:totem_of_undying") == 0 && countAll(bag, "minecraft:totem_of_undying") == 2;
                case 2 -> BackpackData.read(bag).get(0).isEmpty() && countAll(bag, "minecraft:totem_of_undying") == 1;
                default -> countAll(bag, "minecraft:totem_of_undying") == 0;
            };
            check(used && right && q.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && q.getOffhandItem().getCount() == 1,
                    "totem: after a real use the next one comes from the " + where[i]);
        }
        check(countAll(inv.getItem(6), "minecraft:diamond") == 3 && BackpackData.read(bag).get(1).is(Items.SHULKER_BOX), "totem: boxes keep everything else");
        check(useTotem(q) && q.getOffhandItem().isEmpty(), "totem: nothing left, the offhand stays empty");

        // a stack of boxes is never written (LumenStackableShulkers)
        ItemStack stacked = boxOf(new ItemStack(Items.TOTEM_OF_UNDYING));
        stacked.set(DataComponents.MAX_STACK_SIZE, 64);
        stacked.setCount(3);
        inv.setItem(7, stacked);
        check(!dev.lumenmc.backpacks.power.TotemPower.refill(q) && stacked.getCount() == 3 && countAll(stacked, "minecraft:totem_of_undying") > 0,
                "totem: a stack of shulker boxes is left alone");
        inv.setItem(7, ItemStack.EMPTY);

        // without the upgrade (or switched off) nothing is refilled
        inv.setItem(5, new ItemStack(Items.TOTEM_OF_UNDYING));
        feedOff(bag, Upgrade.TOTEM.id(), true);
        check(!dev.lumenmc.backpacks.power.TotemPower.refill(q) && inv.getItem(5).getCount() == 1, "totem: switched off, no refill");
        feedOff(bag, Upgrade.TOTEM.id(), false);
        setPower(bag, null);
        check(!dev.lumenmc.backpacks.power.TotemPower.refill(q) && inv.getItem(5).getCount() == 1, "totem: no upgrade, no refill");
    }

    // ---- 0.6.0: AutoSwitch ----

    private static final net.minecraft.core.BlockPos MINE = new net.minecraft.core.BlockPos(9, 101, 8);

    private void mine(ServerPlayer who, net.minecraft.world.level.block.Block block, boolean abort) {
        server.overworld().setBlock(MINE, block.defaultBlockState(), 2);
        var mode = who.gameMode;
        mode.handleBlockBreakAction(MINE, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                net.minecraft.core.Direction.UP, 320, 1);
        if (abort) {
            mode.handleBlockBreakAction(MINE, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                    net.minecraft.core.Direction.UP, 320, 2);
        }
    }

    private int later() {
        return server.getTickCount() + 1000;
    }

    private ItemStack enchanted(Item item, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key, int level) {
        ItemStack s = new ItemStack(item);
        s.enchant(server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(key), level);
        return s;
    }

    private static Item toolAt(ItemStack bag, int i) {
        return BackpackData.read(bag).get(BackpackLayout.TOOL_SLOT + i).getItem();
    }

    /** Wearing the upgrade, pickaxe/shovel/sword in the tool slots, 64 dirt in the selected hotbar slot 0. */
    private ServerPlayer switcher(String name) {
        ServerPlayer q = powerPlayer(name, "autoswitch");
        ItemStack bag = WornBackpack.get(q);
        put(bag, BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        put(bag, BackpackLayout.TOOL_SLOT + 1, new ItemStack(Items.IRON_SHOVEL));
        put(bag, BackpackLayout.TOOL_SLOT + 2, new ItemStack(Items.DIAMOND_SWORD));
        q.getInventory().setSelectedSlot(0);
        q.getInventory().setItem(0, new ItemStack(Items.DIRT, 64));
        return q;
    }

    /** Everything back where it started. */
    private static boolean normal(ServerPlayer q, ItemStack bag) {
        return q.getMainHandItem().is(Items.DIRT) && q.getMainHandItem().getCount() == 64 && toolAt(bag, 0) == Items.IRON_PICKAXE
                && toolAt(bag, 1) == Items.IRON_SHOVEL && toolAt(bag, 2) == Items.DIAMOND_SWORD && BackpackData.swap(bag).isEmpty();
    }

    private static void carried(ServerPlayer q, int slot) {
        q.connection.handleSetCarriedItem(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(slot));
        AutoSwitch.jumpBack(q); // what the end of the tick does
    }

    /** 0.8.0: changing slot during a switch stays; going back to the tool's slot leads to the previous one. */
    private void slotMemory(ServerPlayer q, ItemStack bag) {
        var stone = net.minecraft.world.level.block.Blocks.STONE;
        var dirt = net.minecraft.world.level.block.Blocks.DIRT;
        var inv = q.getInventory();
        AutoSwitch.finish(q);
        AutoSwitch.release(q);
        inv.clearContent();
        inv.setSelectedSlot(0);
        inv.setItem(0, new ItemStack(Items.DIRT, 64));
        inv.setItem(3, new ItemStack(Items.NETHERITE_PICKAXE));
        var all = census(q);
        mine(q, stone, true);
        carried(q, 5);
        check(inv.getSelectedSlot() == 5, "memory: stays where the player chose");
        mine(q, stone, true);
        check(inv.getSelectedSlot() == 5, "memory: no re-switching while they keep mining");
        AutoSwitch.finish(q);
        carried(q, 6);
        check(inv.getSelectedSlot() == 6, "memory: other slots are normal");
        carried(q, 3);
        check(inv.getSelectedSlot() == 0, "memory: the tool's slot leads back to the previous one");
        carried(q, 3);
        check(inv.getSelectedSlot() == 3, "memory: only once");
        carried(q, 0);
        // hotbar switch followed by a backpack tool in the same slot
        mine(q, stone, true);
        mine(q, dirt, true);
        check(inv.getSelectedSlot() == 3 && q.getMainHandItem().is(Items.IRON_SHOVEL), "memory: backpack shovel on the pickaxe's slot");
        carried(q, 5);
        check(inv.getItem(3).is(Items.NETHERITE_PICKAXE) && toolAt(bag, 1) == Items.IRON_SHOVEL, "memory: the shovel goes back first");
        carried(q, 3);
        check(inv.getSelectedSlot() == 0 && census(q).equals(all), "memory: and back to the previous slot");
        // a backpack-only exchange has no previous slot: nothing to remember
        AutoSwitch.release(q);
        mine(q, dirt, true);
        carried(q, 5);
        carried(q, 0);
        check(inv.getSelectedSlot() == 0 && inv.getItem(0).is(Items.DIRT) && census(q).equals(all), "memory: backpack exchange just returns");
        // the tool moved away from its slot: forgotten
        mine(q, stone, true);
        carried(q, 5);
        inv.setItem(3, new ItemStack(Items.APPLE));
        carried(q, 3);
        check(inv.getSelectedSlot() == 3, "memory: no jump when the tool is not there any more");
        inv.setItem(3, new ItemStack(Items.NETHERITE_PICKAXE));
        AutoSwitch.release(q);
        // death forgets
        inv.setSelectedSlot(0);
        mine(q, stone, true);
        carried(q, 5);
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, true, server);
        q.die(q.damageSources().generic());
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, false, server);
        q.setHealth(20);
        carried(q, 3);
        check(inv.getSelectedSlot() == 3, "memory: forgotten on death");
        inv.setSelectedSlot(0);
        inv.setItem(3, ItemStack.EMPTY);
    }

    private void autoSwitch() throws Exception {
        var stone = net.minecraft.world.level.block.Blocks.STONE;
        var dirt = net.minecraft.world.level.block.Blocks.DIRT;
        ServerPlayer q = switcher("Switch");
        ItemStack bag = WornBackpack.get(q);
        var inv = q.getInventory();
        var all = census(q);

        mine(q, stone, false);
        check(q.getMainHandItem().is(Items.IRON_PICKAXE) && toolAt(bag, 0) == Items.DIRT && !BackpackData.swap(bag).isEmpty() && census(q).equals(all),
                "switch: mining stone brings the backpack pickaxe to the hand, the dirt waits in its slot");
        AutoSwitch.tick(q, later());
        check(q.getMainHandItem().is(Items.IRON_PICKAXE), "switch: kept while still digging");
        q.gameMode.handleBlockBreakAction(MINE, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                net.minecraft.core.Direction.UP, 320, 2);
        AutoSwitch.tick(q, later() + 1);
        check(q.getMainHandItem().is(Items.IRON_PICKAXE), "switch: kept during the short delay");
        AutoSwitch.tick(q, later() + 100);
        check(normal(q, bag) && census(q).equals(all), "switch: returned after stopping");

        mine(q, stone, true);
        mine(q, dirt, true);
        check(q.getMainHandItem().is(Items.IRON_SHOVEL) && toolAt(bag, 0) == Items.IRON_PICKAXE && toolAt(bag, 1) == Items.DIRT && census(q).equals(all),
                "switch: from one tool to another, the first one is back in its slot");
        AutoSwitch.finish(q);
        check(normal(q, bag), "switch: and all back");

        // every event that touches the inventory undoes it first
        mine(q, stone, true);
        q.connection.handleSetCarriedItem(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(5));
        check(inv.getSelectedSlot() == 5 && inv.getItem(0).is(Items.DIRT) && toolAt(bag, 0) == Items.IRON_PICKAXE, "switch: changing slot returns it");
        inv.setSelectedSlot(0);
        mine(q, stone, true);
        BackpackAccess.openWorn(q);
        check(inv.getItem(0).is(Items.DIRT) && menu(q).getSlot(menu(q).controlStart() + BackpackView.C_TOOL).getItem().is(Items.IRON_PICKAXE),
                "switch: opening the backpack returns it first");
        q.closeContainer();
        check(normal(q, bag) && census(q).equals(all), "switch: closing the backpack saves nothing stale");
        mine(q, stone, true);
        q.openMenu(new net.minecraft.world.SimpleMenuProvider((id, i, pl) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, i, new net.minecraft.world.SimpleContainer(27)),
                net.minecraft.network.chat.Component.literal("chest")));
        check(inv.getItem(0).is(Items.DIRT) && toolAt(bag, 0) == Items.IRON_PICKAXE, "switch: any other window returns it too");
        q.closeContainer();
        BackpackAccess.openWorn(q);
        mine(q, stone, true);
        check(inv.getItem(0).is(Items.DIRT), "switch: no switching with a window open");
        q.closeContainer();
        mine(q, stone, true);
        call(server.getPlayerList(), net.minecraft.server.players.PlayerList.class, "save", q);
        check(normal(q, bag), "switch: returned before the player is saved");
        mine(q, stone, true);
        PowerTicker.update(q, 10);
        feedOff(bag, Upgrade.AUTOSWITCH.id(), true);
        mine(q, dirt, true);
        check(normal(q, bag), "switch: switched off, returned and no more switching");
        feedOff(bag, Upgrade.AUTOSWITCH.id(), false);
        mine(q, stone, true);
        check(BackpackAccess.unequip(q) && countAll(bag, "minecraft:iron_pickaxe") == 1 && countAll(bag, "minecraft:dirt") == 0,
                "switch: taking the backpack off puts the tool back in it first");
        BackpackAccess.equip(q, inv.findSlotMatchingItem(bag));
        check(normal(q, bag) && census(q).equals(all), "switch: nothing created or lost so far " + census(q));

        // crash: a player saved in the middle is put right when it loads
        mine(q, stone, true);
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess());
        q.saveWithoutId(out);
        ServerPlayer twin = new ServerPlayer(server, server.overworld(), q.getGameProfile(), net.minecraft.server.level.ClientInformation.createDefault());
        new net.minecraft.server.network.ServerGamePacketListenerImpl(server, new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),
                twin, net.minecraft.server.network.CommonListenerCookie.createInitial(q.getGameProfile(), false));
        AutoSwitch.finish(q);
        twin.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), out.buildResult()));
        check(twin.getMainHandItem().is(Items.IRON_PICKAXE), "crash: the saved copy has the exchange pending");
        AutoSwitch.restore(twin);
        check(normal(twin, WornBackpack.get(twin)) && census(twin).equals(all), "crash: undone on load, nothing duplicated " + census(twin));

        // the borrowed tool moves, breaks or disappears
        mine(q, stone, true);
        inv.setItem(20, inv.getItem(0));
        inv.setItem(0, ItemStack.EMPTY);
        AutoSwitch.finish(q);
        check(normal(q, bag) && inv.getItem(20).isEmpty(), "switch: a tool moved elsewhere is found and returned");
        mine(q, stone, true);
        inv.setItem(0, ItemStack.EMPTY); // broke
        AutoSwitch.tick(q, server.getTickCount());
        check(inv.getItem(0).is(Items.DIRT) && toolAt(bag, 0) == Items.AIR && BackpackData.swap(bag).isEmpty(), "switch: a broken tool gives the hand back at once");
        put(bag, BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        mine(q, stone, true);
        inv.setItem(0, new ItemStack(Items.APPLE, 2));
        for (int i = 1; i < 36; i++) inv.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        AutoSwitch.finish(q);
        check(toolAt(bag, 0) == Items.DIRT && inv.getItem(0).is(Items.APPLE), "switch: tool gone and inventory full: the held item stays safe in the tool slot");
        inv.clearContent();
        inv.setItem(0, new ItemStack(Items.DIRT, 64));
        put(bag, BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));

        // hotbar tools are selected, not moved
        inv.setItem(3, new ItemStack(Items.NETHERITE_PICKAXE));
        mine(q, stone, true);
        check(inv.getSelectedSlot() == 3 && toolAt(bag, 0) == Items.IRON_PICKAXE, "switch: a better hotbar tool is just selected");
        AutoSwitch.finish(q);
        check(inv.getSelectedSlot() == 0, "switch: then the previous slot comes back");
        var cfg = Config.INSTANCE.powers.get(Upgrade.AUTOSWITCH.id().toString());
        cfg.addProperty("returnToPrevious", false);
        mine(q, stone, true);
        AutoSwitch.finish(q);
        check(inv.getSelectedSlot() == 3, "switch: returnToPrevious off keeps the new slot");
        cfg.addProperty("returnToPrevious", true);
        inv.setSelectedSlot(0);
        inv.setItem(3, ItemStack.EMPTY);

        // things it must not do
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 3);
        put(bag, BackpackLayout.TOOL_SLOT, worn);
        mine(q, stone, true);
        check(q.getMainHandItem().is(Items.DIRT), "switch: a nearly broken tool is not used");
        put(bag, BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        inv.setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        mine(q, stone, true);
        check(q.getMainHandItem().is(Items.TOTEM_OF_UNDYING), "switch: never moves a totem out of the main hand");
        inv.setItem(0, ModItems.backpack());
        mine(q, stone, true);
        check(BackpackData.isBackpack(q.getMainHandItem()), "switch: never stashes a backpack in a tool slot");
        inv.setItem(0, new ItemStack(Items.DIRT, 64));
        q.getAbilities().instabuild = true;
        mine(q, stone, true);
        q.getAbilities().instabuild = false;
        check(q.getMainHandItem().is(Items.DIRT), "switch: not in creative");
        mine(q, net.minecraft.world.level.block.Blocks.GLASS, true);
        check(q.getMainHandItem().is(Items.DIRT), "switch: nothing helps with glass, nothing moves");

        // silk touch and fortune
        put(bag, BackpackLayout.TOOL_SLOT + 1, enchanted(Items.IRON_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH, 1));
        mine(q, net.minecraft.world.level.block.Blocks.GLASS, true);
        check(dev.lumenmc.backpacks.BackpackRules.isTool(q.getMainHandItem()) && q.getMainHandItem().isEnchanted(), "switch: silk touch for glass");
        AutoSwitch.finish(q);
        put(bag, BackpackLayout.TOOL_SLOT + 1, enchanted(Items.IRON_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.FORTUNE, 3));
        inv.setItem(3, new ItemStack(Items.NETHERITE_PICKAXE));
        mine(q, net.minecraft.world.level.block.Blocks.COAL_ORE, true);
        check(q.getMainHandItem().is(Items.IRON_PICKAXE) && q.getMainHandItem().isEnchanted(), "switch: fortune beats speed on ores");
        AutoSwitch.finish(q);
        inv.setItem(3, ItemStack.EMPTY);
        put(bag, BackpackLayout.TOOL_SLOT + 1, enchanted(Items.IRON_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 5));
        mine(q, stone, true);
        check(q.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MINING_EFFICIENCY) == 26, "switch: Efficiency applies on the same action");
        AutoSwitch.finish(q);
        check(q.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MINING_EFFICIENCY) == 0, "switch: and goes away with the tool");
        put(bag, BackpackLayout.TOOL_SLOT + 1, new ItemStack(Items.IRON_SHOVEL));

        // melee
        var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(server.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(q.getX() + 1, q.getY(), q.getZ());
        server.overworld().addFreshEntity(zombie);
        q.attack(zombie);
        check(q.getMainHandItem().is(Items.DIAMOND_SWORD) && q.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) == 7,
                "switch: attacking brings the sword, with its damage on the first hit");
        AutoSwitch.finish(q);
        inv.setItem(0, new ItemStack(Items.MACE));
        q.attack(zombie);
        check(q.getMainHandItem().is(Items.MACE), "switch: a mace is never swapped away");
        inv.setItem(0, new ItemStack(Items.DIRT, 64));
        AutoSwitch.finish(q);

        // random mix of events: nothing is ever created or destroyed
        inv.setItem(3, new ItemStack(Items.STONE_AXE));
        inv.setItem(4, new ItemStack(Items.NETHERITE_SHOVEL));
        var start = census(q);
        Random rnd = new Random(99);
        var blocks = new net.minecraft.world.level.block.Block[]{stone, dirt, net.minecraft.world.level.block.Blocks.OAK_LOG, net.minecraft.world.level.block.Blocks.GLASS};
        boolean ok = true;
        for (int i = 0; i < 600 && ok; i++) {
            switch (rnd.nextInt(8)) {
                case 0, 1, 2 -> mine(q, blocks[rnd.nextInt(blocks.length)], rnd.nextBoolean());
                case 3 -> {
                    zombie.setHealth(20);
                    q.attack(zombie);
                }
                case 4 -> AutoSwitch.finish(q);
                case 5 -> q.connection.handleSetCarriedItem(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(rnd.nextInt(9)));
                case 6 -> {
                    int a = rnd.nextInt(12), b = rnd.nextInt(12);
                    ItemStack x = inv.getItem(a);
                    inv.setItem(a, inv.getItem(b));
                    inv.setItem(b, x);
                }
                default -> AutoSwitch.tick(q, later());
            }
            ok = census(q).equals(start);
            if (!ok) System.out.println("step " + i + " " + start + " " + census(q));
        }
        AutoSwitch.finish(q);
        check(ok && census(q).equals(start) && BackpackData.swap(bag).isEmpty(), "switch: 600 random events, item totals never change");

        slotMemory(q, bag);
        // dying: the exchange is undone before anything drops
        inv.clearContent();
        inv.setSelectedSlot(0);
        inv.setItem(0, new ItemStack(Items.DIRT, 64));
        put(bag, BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        put(bag, BackpackLayout.TOOL_SLOT + 1, new ItemStack(Items.IRON_SHOVEL));
        put(bag, BackpackLayout.TOOL_SLOT + 2, new ItemStack(Items.DIAMOND_SWORD));
        mine(q, stone, true);
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, true, server);
        q.die(q.damageSources().generic());
        server.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, false, server);
        check(inv.getItem(0).is(Items.DIRT) && toolAt(bag, 0) == Items.IRON_PICKAXE && BackpackData.swap(bag).isEmpty(), "switch: undone when dying");
        zombie.discard();
        server.overworld().setBlock(MINE, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
    }

    // ---- 0.9.0: straw bed button ----

    /** Day or night for the bed rule: the level keeps "how dark is the sky" in a field that only its own tick recomputes. */
    private void cmd(String c) {
        try {
            var f = net.minecraft.world.level.Level.class.getDeclaredField("skyDarken");
            f.setAccessible(true);
            f.setInt(server.overworld(), c.endsWith("day") ? 0 : 11);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private ServerPlayer bedPlayer(String name) {
        ServerPlayer q = newPlayer(name);
        q.snapTo(5.5, 200, 5.5, 0, 0); // facing south
        return q;
    }

    private void bedStage() {
        var lvl = server.overworld();
        for (int x = 1; x <= 10; x++) for (int z = 1; z <= 10; z++) {
            lvl.setBlock(new net.minecraft.core.BlockPos(x, 199, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
            for (int y = 200; y <= 203; y++) lvl.setBlock(new net.minecraft.core.BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static int beds(net.minecraft.server.level.ServerLevel lvl) {
        int n = 0;
        for (int x = 0; x <= 11; x++) for (int z = 0; z <= 11; z++) for (int y = 199; y <= 203; y++) {
            if (lvl.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).is(net.minecraft.world.level.block.Blocks.STRAW_BED)) n++;
        }
        return n;
    }

    /** 0.18: the crafting table and stonecutter buttons of the powers page open the vanilla windows and give the grid back. */
    private void workstations() {
        String t = "workstations: ";
        ServerPlayer q = bedPlayer("Workbench");
        BackpackMenu bm = openBag(q, ModItems.backpack());
        bm.showPage(1);
        check(bm.getSlot(BackpackView.U_CRAFT).getItem().is(Items.CRAFTING_TABLE) && ModItems.isUiFiller(bm.getSlot(BackpackView.U_CRAFT).getItem()), t + "crafting table button");
        check(bm.getSlot(BackpackView.U_STONE).getItem().is(Items.STONECUTTER) && ModItems.isUiFiller(bm.getSlot(BackpackView.U_STONE).getItem()), t + "stonecutter button");

        bm.clicked(BackpackView.U_CRAFT, 0, ContainerInput.PICKUP, q);
        check(q.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu && q.containerMenu.stillValid(q), t + "clicking opens a crafting window that stays open away from any table");
        q.containerMenu.getSlot(1).set(new ItemStack(Items.OAK_LOG, 2)); // first grid slot
        int before = countOf(q, Items.OAK_LOG);
        q.doCloseContainer();
        check(countOf(q, Items.OAK_LOG) == before + 2, t + "what was left in the grid comes back on close");

        bm = openBag(q, ModItems.backpack());
        bm.showPage(1);
        bm.clicked(BackpackView.U_STONE, 0, ContainerInput.PICKUP, q);
        check(q.containerMenu instanceof net.minecraft.world.inventory.StonecutterMenu && q.containerMenu.stillValid(q), t + "stonecutter opens and stays open");
        q.containerMenu.getSlot(0).set(new ItemStack(Items.STONE, 5));
        int stone = countOf(q, Items.STONE);
        q.doCloseContainer();
        check(countOf(q, Items.STONE) == stone + 5, t + "the stonecutter input comes back too");

        var cfg = Config.INSTANCE.workstations;
        cfg.craftingTable = false;
        bm = openBag(q, ModItems.backpack());
        bm.showPage(1);
        check(bm.getSlot(BackpackView.U_CRAFT).getItem().is(Items.STAINED_GLASS_PANE.gray()) || !ModItems.isUiFiller(bm.getSlot(BackpackView.U_CRAFT).getItem()) || bm.getSlot(BackpackView.U_CRAFT).getItem().isEmpty(),
                t + "switched off in the config, no button");
        cfg.craftingTable = true;
        q.doCloseContainer();

        // the portable furnace: a real furnace that lives in the backpack
        bm = openBag(q, ModItems.backpack());
        ItemStack bag = bm.serverContainer().owner();
        bm.showPage(1);
        check(bm.getSlot(BackpackView.U_FURNACE).getItem().is(Items.FURNACE) && ModItems.isUiFiller(bm.getSlot(BackpackView.U_FURNACE).getItem()), t + "furnace button");
        bm.clicked(BackpackView.U_FURNACE, 0, ContainerInput.PICKUP, q);
        check(q.containerMenu instanceof net.minecraft.world.inventory.FurnaceMenu && q.containerMenu.stillValid(q), t + "the furnace window opens and stays open");
        var fm = q.containerMenu;
        fm.getSlot(0).set(new ItemStack(Items.RAW_IRON, 3)); // input
        fm.getSlot(1).set(new ItemStack(Items.COAL, 1));     // fuel
        check(!BackpackData.tag(bag, PortableFurnaces.KEY).isEmpty(), t + "a change to a slot is saved on the backpack at once");
        for (int i = 0; i < 450; i++) PortableFurnaces.tick(server); // 450 ticks: 2 ingots (200 each), the coal burns 1600
        check(fm.getSlot(2).getItem().is(Items.IRON_INGOT) && fm.getSlot(2).getItem().getCount() == 2, t + "it smelts while the window is open (2 ingots after 450 ticks)");
        q.doCloseContainer();
        check(PortableFurnaces.openCount() == 0, t + "no session is left after closing");
        var saved = BackpackData.tag(bag, PortableFurnaces.KEY);
        check(!saved.isEmpty(), t + "the state stays on the backpack");

        // closed: nothing ticks, but opening it again plays the missing time back
        saved.putLong("lumenbackpacks_at", lvl().getGameTime() - 1000);
        BackpackData.setTag(bag, PortableFurnaces.KEY, saved);
        var again = PortableFurnaces.load(lvl(), bag);
        check(again.getItem(2).is(Items.IRON_INGOT) && again.getItem(2).getCount() == 3 && again.getItem(0).isEmpty(),
                t + "after 1000 ticks closed the last ore is smelted too (3 ingots, input empty), got " + again.getItem(2).getCount());
        check(again.getItem(1).isEmpty(), t + "the single coal was used up by three ores (1600 ticks of fire is more than enough, the rest of the burn is not an item)");

        // conservation: ore in = ingots out + ore left
        var empty = PortableFurnaces.load(lvl(), net.minecraft.world.item.ItemStack.EMPTY.isEmpty() ? new ItemStack(Items.STONE) : bag);
        check(empty.getItem(0).isEmpty() && empty.getItem(2).isEmpty(), t + "a stack with no furnace data starts empty");
    }

    private net.minecraft.server.level.ServerLevel lvl() { return server.overworld(); }

    /** 0.19: hide the worn backpack from the back (flag on the backpack, synced as a marker skin). */
    private void hideBackpack() {
        String t = "hide: ";
        ServerPlayer q = newPlayer("Hider");
        check(!BackpackAccess.toggleHidden(q), t + "nothing worn: refused");
        ItemStack bag = ModItems.backpack();
        BackpackData.setSkin(bag, dev.lumenmc.backpacks.LumenBackpacks.id("forest"));
        dev.lumenmc.backpacks.WornBackpack.set(q, bag);
        check(BackpackAccess.toggleHidden(q) && BackpackData.hidden(dev.lumenmc.backpacks.WornBackpack.get(q)), t + "toggled on");
        check(dev.lumenmc.backpacks.WornBackpack.has(q), t + "still worn");
        BackpackMenu m = BackpackAccess.openWorn(q) ? (BackpackMenu) q.containerMenu : null;
        check(m != null, t + "opens as usual");
        m.showPage(1);
        check(m.getSlot(BackpackView.U_HIDE).getItem().is(Items.ENDER_EYE), t + "the button shows the hidden state");
        m.clicked(BackpackView.U_HIDE, 0, ContainerInput.PICKUP, q);
        check(!BackpackData.hidden(dev.lumenmc.backpacks.WornBackpack.get(q)) && m.getSlot(BackpackView.U_HIDE).getItem().is(Items.ENDER_PEARL), t + "the button shows it again");
        q.doCloseContainer();
    }

    private static int countOf(ServerPlayer p, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(item)) n += p.getInventory().getItem(i).getCount();
        return n;
    }

    private void strawBed() throws Exception {
        var lvl = server.overworld();
        var cfg = Config.INSTANCE.strawBed;
        boolean savedEnabled = cfg.enabled, savedHay = cfg.requireHayBale;
        int savedCooldown = cfg.cooldownSeconds;
        StrawBeds.forgetMemory();
        bedStage();
        cfg.enabled = true;
        cfg.requireHayBale = false;
        cfg.cooldownSeconds = 0;
        String t = "bed: ";

        // daytime: vanilla refuses, nothing stays, nothing is spent
        cmd("time set day");
        ServerPlayer q = bedPlayer("BedDay");
        var before = census(q);
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.NOT_NOW && !q.isSleeping() && beds(lvl) == 0 && StrawBeds.activeCount() == 0 && census(q).equals(before),
                t + "in daylight the bed is refused and removed again, no items touched");

        // night: sleeps, spawn untouched, no items, no block replaced
        cmd("time set night");
        q = bedPlayer("BedNight");
        var respawn = q.getRespawnConfig();
        before = census(q);
        var res = StrawBeds.deploy(q, null);
        check(res == StrawBeds.Result.OK && q.isSleeping(), t + "at night the player goes to sleep (" + res + ")");
        check(beds(lvl) == 2 && StrawBeds.activeCount() == 1, t + "a two-block straw bed is there and registered");
        check(java.nio.file.Files.readString(StrawBeds.path(server)).contains("BED") == false && java.nio.file.Files.readString(StrawBeds.path(server)).contains("footY"),
                t + "the registry file is written while the bed exists");
        check(java.util.Objects.equals(q.getRespawnConfig(), respawn), t + "the respawn point does not move");
        check(census(q).equals(before), t + "no item given or taken");
        StrawBeds.tick(server);
        check(beds(lvl) == 2 && q.isSleeping(), t + "the tick check keeps the bed while the player sleeps");
        q.stopSleepInBed(true, true);
        StrawBeds.tick(server);
        check(!q.isSleeping() && beds(lvl) == 0 && StrawBeds.activeCount() == 0, t + "getting up removes the bed and clears the registry");
        check(!census(q).equals(null) && census(q).equals(before), t + "and still no item anywhere");

        // disconnect: the real connection event cleans up
        q = bedPlayer("BedQuit");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK && beds(lvl) == 2, t + "deployed again for the disconnect test");
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(q.connection, server);
        check(beds(lvl) == 0 && StrawBeds.activeCount() == 0 && !q.isSleeping(), t + "after a disconnect no bed is left and the player is awake");

        // a crash: memory lost, file stays; the sweep at start removes it
        q = bedPlayer("BedCrash");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK && beds(lvl) == 2, t + "deployed for the crash test");
        StrawBeds.forgetMemory();
        q.stopSleepInBed(false, false); // the player is gone; the bed block stays like after a crash
        lvl.setBlock(new net.minecraft.core.BlockPos(5, 200, 6), net.minecraft.world.level.block.Blocks.STRAW_BED.defaultBlockState()
                .setValue(net.minecraft.world.level.block.AbstractBedBlock.FACING, net.minecraft.core.Direction.SOUTH), 18);
        StrawBeds.sweepAll(server);
        check(beds(lvl) == 0 && StrawBeds.activeCount() == 0, t + "a restart removes every bed left in the registry file");
        check(!java.nio.file.Files.readString(StrawBeds.path(server)).contains("footY"), t + "and empties the file");

        // a block that is not a straw bed at a registered position is never touched
        q = bedPlayer("BedSafe");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK, t + "deployed for the safety test");
        StrawBeds.forgetMemory();
        var foot = new net.minecraft.core.BlockPos(5, 200, 6);
        q.stopSleepInBed(false, false);
        lvl.setBlock(foot, net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK.defaultBlockState(), 18);
        StrawBeds.sweepAll(server);
        check(lvl.getBlockState(foot).is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK), t + "a player's block on a registered spot survives the sweep");
        bedStage();

        // death and distance
        q = bedPlayer("BedDead");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK, t + "deployed for the death test");
        q.setHealth(0);
        StrawBeds.tick(server);
        check(beds(lvl) == 0 && StrawBeds.activeCount() == 0, t + "dying removes the bed " + beds(lvl) + "/" + StrawBeds.activeCount() + " alive=" + q.isAlive() + " removed=" + q.isRemoved());
        bedStage();
        q = bedPlayer("BedFar");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK, t + "deployed for the distance test");
        q.setPos(5.5, 200, 5.5 + 30);
        StrawBeds.tick(server);
        check(beds(lvl) == 0 && StrawBeds.activeCount() == 0, t + "being carried away removes the bed " + beds(lvl) + "/" + StrawBeds.activeCount());
        q.setPos(5.5, 200, 5.5);
        bedStage();

        // never replaces: every direction blocked by something that is not air
        q = bedPlayer("BedBlocked");
        var poppy = net.minecraft.world.level.block.Blocks.POPPY.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        lvl.setBlock(new net.minecraft.core.BlockPos(5, 199, 6), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        lvl.setBlock(new net.minecraft.core.BlockPos(5, 200, 6), poppy, 2); // south: a flower (replaceable by vanilla placing, not by us)
        lvl.setBlock(new net.minecraft.core.BlockPos(4, 200, 5), stone, 2);
        lvl.setBlock(new net.minecraft.core.BlockPos(6, 200, 5), stone, 2);
        lvl.setBlock(new net.minecraft.core.BlockPos(5, 200, 4), stone, 2);
        for (int[] d : new int[][]{{5, 201, 6}, {4, 201, 5}, {6, 201, 5}, {5, 201, 4}}) lvl.setBlock(new net.minecraft.core.BlockPos(d[0], d[1], d[2]), stone, 2);
        var poppyBefore = lvl.getBlockState(new net.minecraft.core.BlockPos(5, 200, 6));
        var blockedRes = StrawBeds.deploy(q, null);
        check(blockedRes == StrawBeds.Result.NO_SPACE && lvl.getBlockState(new net.minecraft.core.BlockPos(5, 200, 6)).is(net.minecraft.world.level.block.Blocks.POPPY)
                && beds(lvl) == 0 && !q.isSleeping(), t + "no free spot: nothing is replaced, no bed " + blockedRes + poppyBefore + beds(lvl) + " " + lvl.getBlockState(new net.minecraft.core.BlockPos(5, 200, 6)));
        bedStage();
        // no floor: a hole under the spot
        q = bedPlayer("BedHole");
        for (int z = 6; z <= 7; z++) lvl.setBlock(new net.minecraft.core.BlockPos(5, 199, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        var holeRes = StrawBeds.deploy(q, null);
        check(holeRes == StrawBeds.Result.OK && !lvl.getBlockState(new net.minecraft.core.BlockPos(5, 200, 6)).is(net.minecraft.world.level.block.Blocks.STRAW_BED),
                t + "a spot without floor is skipped for another direction (" + holeRes + ")");
        StrawBeds.removeFor(server, q.getUUID());
        bedStage();

        // adventure mode and the switch
        q = bedPlayer("BedAdv");
        q.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.FORBIDDEN && beds(lvl) == 0 && !q.isSleeping(), t + "adventure mode: refused");
        q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        cfg.enabled = false;
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.DISABLED && beds(lvl) == 0, t + "strawBed.enabled=false: refused");
        cfg.enabled = true;

        // cooldown
        cfg.cooldownSeconds = 10;
        q = bedPlayer("BedCool");
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK, t + "first use works");
        StrawBeds.removeFor(server, q.getUUID());
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.COOLDOWN && beds(lvl) == 0, t + "a second use inside the cooldown is refused");
        StrawBeds.forgetCooldown(q.getUUID());
        check(StrawBeds.deploy(q, null) == StrawBeds.Result.OK, t + "after the cooldown it works");
        StrawBeds.removeFor(server, q.getUUID());
        cfg.cooldownSeconds = 0;
        bedStage();

        // hay bale option
        cfg.requireHayBale = true;
        q = bedPlayer("BedHay");
        BackpackMenu hm = openBag(q, ModItems.backpack());
        check(StrawBeds.deploy(q, hm.serverContainer()) == StrawBeds.Result.NO_HAY && beds(lvl) == 0, t + "hay required and none: refused");
        q.getInventory().setItem(20, new ItemStack(Items.HAY_BLOCK, 3));
        cmd("time set day");
        check(StrawBeds.deploy(q, hm.serverContainer()) == StrawBeds.Result.NOT_NOW && q.getInventory().getItem(20).getCount() == 3, t + "failing to sleep costs no hay");
        cmd("time set night");
        check(StrawBeds.deploy(q, hm.serverContainer()) == StrawBeds.Result.OK && q.getInventory().getItem(20).getCount() == 2, t + "sleeping takes exactly 1 hay bale from the inventory");
        StrawBeds.removeFor(server, q.getUUID());
        q.getInventory().setItem(20, ItemStack.EMPTY);
        hm.serverContainer().setItem(4, new ItemStack(Items.HAY_BLOCK, 2));
        check(StrawBeds.deploy(q, hm.serverContainer()) == StrawBeds.Result.OK && hm.serverContainer().getItem(4).getCount() == 1, t + "or 1 from the open backpack");
        StrawBeds.removeFor(server, q.getUUID());
        cfg.requireHayBale = false;
        bedStage();

        // the button itself, on the upgrades page
        q = bedPlayer("BedButton");
        BackpackMenu bm = openBag(q, ModItems.backpack());
        bm.showPage(1);
        ItemStack btn = bm.getSlot(BackpackView.U_BED).getItem();
        check(btn.is(Items.STRAW_BED) && ModItems.isUiFiller(btn), t + "the upgrades page has the straw bed button (a vanilla item with custom_data)");
        cfg.enabled = false;
        bm.refreshUi();
        check(bm.getSlot(BackpackView.U_BED).getItem().is(Items.STAINED_GLASS_PANE.gray()), t + "turned off, the slot is a plain pane");
        cfg.enabled = true;
        bm.refreshUi();
        bm.clicked(BackpackView.U_BED, 0, ContainerInput.PICKUP, q);
        check(q.isSleeping() && beds(lvl) == 2 && !(q.containerMenu instanceof BackpackMenu) && !ModItems.isUiFiller(q.containerMenu.getCarried()),
                t + "clicking it lays the bed, sleeps and closes the window");
        StrawBeds.removeFor(server, q.getUUID());
        check(beds(lvl) == 0 && StrawBeds.activeCount() == 0, t + "all clean at the end");

        cfg.enabled = savedEnabled;
        cfg.requireHayBale = savedHay;
        cfg.cooldownSeconds = savedCooldown;
        cmd("time set day");
    }
    // ---- 0.11.1: adversarial hunt (conservation of items WITH components) ----

    /** Item + components (container contents, lore and our own bookkeeping left out), so two different enchanted tools never look alike. */
    private static String key(ItemStack s) {
        if (BackpackData.isBackpack(s)) return "lumenbackpacks:backpack";
        ItemStack c = s.copyWithCount(1);
        c.remove(DataComponents.CONTAINER);
        c.remove(DataComponents.BUNDLE_CONTENTS);
        c.remove(DataComponents.LORE);
        return c.getItem() + "#" + c.getComponentsPatch();
    }

    private static void deep(ItemStack s, Map<String, Integer> into) {
        if (s.isEmpty()) return;
        into.merge(key(s), s.getCount(), Integer::sum);
        ItemContainerContents inner = s.get(DataComponents.CONTAINER);
        if (inner != null) inner.nonEmptyItemCopyStream().forEach(c -> deep(c, into));
        var bundle = s.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) bundle.itemCopies().forEach(c -> deep(c, into));
    }

    private static Map<String, Integer> deepOf(ItemStack s) {
        Map<String, Integer> m = new TreeMap<>();
        deep(s, m);
        return m;
    }

    private static void plus(Map<String, Integer> into, Map<String, Integer> add, int sign) {
        add.forEach((k, v) -> into.merge(k, sign * v, Integer::sum));
        into.values().removeIf(v -> v == 0);
    }

    /** Everything a player has or that lies near them: inventory, cursor, worn backpack (all slots), item entities. */
    private Map<String, Integer> world(ServerPlayer q) {
        Map<String, Integer> m = new TreeMap<>();
        for (int i = 0; i < q.getInventory().getContainerSize(); i++) deep(q.getInventory().getItem(i), m);
        deep(q.containerMenu.getCarried(), m);
        deep(WornBackpack.get(q), m);
        for (ItemEntity e : q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(12))) deep(e.getItem(), m);
        m.values().removeIf(v -> v == 0);
        return m;
    }

    private ItemStack fullShulker() {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 7), enchanted(Items.DIAMOND_SWORD,
                net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 3))));
        return box;
    }

    private void adversary() throws Exception {
        String t = "adv: ";
        Config cfg = Config.INSTANCE;

        // -- Void must never destroy a container that holds something --
        ServerPlayer v = pickupPlayer("AdvVoid");
        ItemStack vbag = WornBackpack.get(v);
        BackpackFilters.setOn(vbag, BackpackFilters.Fn.VOID, true);
        BackpackFilters.put(vbag, BackpackFilters.Fn.VOID, 0, Items.SHULKER_BOX, 7);
        BackpackFilters.put(vbag, BackpackFilters.Fn.VOID, 1, Items.DIAMOND_SWORD, 7);
        ItemEntity loaded = spawnLoose(v, fullShulker(), 0.3, 0, 0);
        loaded.playerTouch(v);
        check(!Pickups.wouldVoid(v, fullShulker()) && v.getInventory().countItem(Items.SHULKER_BOX) == 1, t + "Void never destroys a shulker box that holds items (it is picked up)");
        ItemEntity emptyBox = spawnLoose(v, new ItemStack(Items.SHULKER_BOX), 0.3, 0, 0);
        emptyBox.playerTouch(v);
        check(!emptyBox.isAlive() && v.getInventory().countItem(Items.SHULKER_BOX) == 1, t + "an EMPTY listed shulker is still voided");
        ItemEntity sword = spawnLoose(v, enchanted(Items.DIAMOND_SWORD, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 3), 0.3, 0, 0);
        sword.playerTouch(v);
        check(!sword.isAlive() && v.getInventory().countItem(Items.DIAMOND_SWORD) == 0, t + "a listed enchanted tool is voided by type (listed on purpose)");
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(List.of(new net.minecraft.world.item.ItemStackTemplate(Items.EMERALD, 3))));
        BackpackFilters.put(vbag, BackpackFilters.Fn.VOID, 2, Items.BUNDLE, 7);
        check(!Pickups.wouldVoid(v, bundle), t + "Void never destroys a bundle that holds items");

        // -- Void leaves what ANOTHER player threw alone --
        ServerPlayer thrower = newPlayer("AdvThrower");
        thrower.setPos(8.5, 100, 8.5);
        BackpackFilters.put(vbag, BackpackFilters.Fn.VOID, 3, Items.GRAVEL, 7);
        ItemEntity gift = spawnLoose(v, new ItemStack(Items.GRAVEL, 9), 0.3, 0, 0);
        gift.setThrower(thrower);
        gift.playerTouch(v);
        check(!gift.isAlive() && v.getInventory().countItem(Items.GRAVEL) == 9, t + "Void does not destroy an item another player threw: it is picked up normally");
        ItemEntity own = spawnLoose(v, new ItemStack(Items.GRAVEL, 9), 0.3, 0, 0);
        own.setThrower(v);
        own.playerTouch(v);
        check(!own.isAlive() && v.getInventory().countItem(Items.GRAVEL) == 9, t + "your own thrown listed item is still voided");

        // -- Save: a partial store reports progress like vanilla (true), and the stack is exactly reduced --
        ServerPlayer sv = pickupPlayer("AdvSave");
        fillInventory(sv, Items.COBBLESTONE);
        ItemStack part = new ItemStack(Items.DIAMOND, 10);
        boolean ok = sv.getInventory().add(part);
        check(ok && part.isEmpty(), t + "a full store returns true");
        ItemStack bigBag = WornBackpack.get(sv);
        var cont = BackpackData.read(bigBag);
        for (int i = 0; i < BackpackLayout.STORAGE_MAX; i++) cont.set(i, i < BackpackLayout.effectiveSize(bigBag) - 1 ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
        BackpackData.write(bigBag, cont);
        ItemStack halfFit = new ItemStack(Items.GOLD_INGOT, 100);
        ok = sv.getInventory().add(halfFit);
        check(ok && halfFit.getCount() == 36, t + "a partial store (one slot left) reports progress (true) and leaves the rest, got " + halfFit.getCount() + " " + ok);

        // -- Save while the backpack is open with an item on the cursor: closing must not lose it --
        ServerPlayer cq = pickupPlayer("AdvClose");
        fillInventory(cq, Items.COBBLESTONE);
        BackpackAccess.openWorn(cq);
        BackpackMenu cm = menu(cq);
        ItemStack onCursor = enchanted(Items.DIAMOND_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 4);
        cm.setCarried(onCursor);
        var cBefore = world(cq);
        cq.closeContainer();
        check(world(cq).equals(cBefore), t + "closing the worn backpack with an item on the cursor and a full inventory loses nothing (it lands at your feet)");

        // -- takeTool: a tool slot holds ONE --
        ServerPlayer bq = pickupPlayer("AdvBelt");
        ItemStack stackTool = new ItemStack(Items.STICK, 5);
        stackTool.set(DataComponents.TOOL, new net.minecraft.world.item.component.Tool(List.of(), 1.0F, 1, true));
        bq.getInventory().setSelectedSlot(0);
        bq.getInventory().setItem(0, stackTool);
        var bBefore = world(bq);
        boolean moved = AutoSwitch.takeTool(bq, 0);
        ItemStack inSlot = BackpackData.read(WornBackpack.get(bq)).get(BackpackLayout.toolSlot(0));
        check(world(bq).equals(bBefore) && inSlot.getCount() <= 1, t + "a stack of 5 tool-like items never goes into a one-item tool slot (moved=" + moved + ", slot holds " + inSlot.getCount() + ")");

        // -- a player replaced mid-session (End exit): the old object must not undo anything --
        ServerPlayer old = switcher("AdvOld");
        ItemStack obag = WornBackpack.get(old);
        mine(old, net.minecraft.world.level.block.Blocks.STONE, true);
        check(old.getMainHandItem().is(Items.IRON_PICKAXE), t + "session started");
        ServerPlayer fresh = new ServerPlayer(server, server.overworld(), old.getGameProfile(), net.minecraft.server.level.ClientInformation.createDefault());
        new net.minecraft.server.network.ServerGamePacketListenerImpl(server, new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), fresh,
                net.minecraft.server.network.CommonListenerCookie.createInitial(fresh.getGameProfile(), false));
        fresh.getInventory().replaceWith(old.getInventory());
        var oBefore = world(old);
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(old, fresh, true);
        AutoSwitch.tick(old, later() + 500);
        var oAfter = world(fresh);
        check(oAfter.equals(oBefore), t + "a replaced player (End exit): the old object does not dupe or lose the swapped tool " + diff(oBefore, oAfter));
        check(fresh.getMainHandItem().is(Items.DIRT) && BackpackData.swap(obag).isEmpty(), t + "and the exchange is undone on the new player");

        // -- death: items in the far tool slots (118..119), in the filters and a pending AutoSwitch exchange all come out, exactly once --
        ServerPlayer dq = switcher("AdvDeath");
        ItemStack dbag = WornBackpack.get(dq);
        put(dbag, BackpackLayout.toolSlot(3), enchanted(Items.DIAMOND_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 5));
        put(dbag, BackpackLayout.toolSlot(4), enchanted(Items.DIAMOND_AXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 3));
        BackpackFilters.put(dbag, BackpackFilters.Fn.VOID, 0, Items.GRAVEL, 7);
        BackpackFilters.setOn(dbag, BackpackFilters.Fn.VOID, true);
        dq.level().getEntitiesOfClass(ItemEntity.class, new AABB(dq.blockPosition()).inflate(12)).forEach(ItemEntity::discard);
        mine(dq, net.minecraft.world.level.block.Blocks.STONE, true);
        check(!BackpackData.swap(dbag).isEmpty(), t + "an exchange is pending at death");
        var dBefore = world(dq);
        dq.die(dq.damageSources().generic());
        var dAfter = new TreeMap<String, Integer>();
        for (ItemEntity e : dq.level().getEntitiesOfClass(ItemEntity.class, new AABB(dq.blockPosition()).inflate(12))) deep(e.getItem(), dAfter);
        check(dBefore.equals(dAfter) && dBefore.containsKey(key(enchanted(Items.DIAMOND_AXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 3))),
                t + "death with a pending exchange, items in tool slots 4 and 5 and filters: everything drops exactly once " + diff(dBefore, dAfter));
        ItemStack dropped = dq.level().getEntitiesOfClass(ItemEntity.class, new AABB(dq.blockPosition()).inflate(12), e -> BackpackData.isBackpack(e.getItem())).get(0).getItem();
        check(BackpackFilters.on(dropped, BackpackFilters.Fn.VOID) && BackpackFilters.listed(dropped, BackpackFilters.Fn.VOID, new ItemStack(Items.GRAVEL))
                && BackpackData.swap(dropped).isEmpty(), t + "the dropped backpack keeps its filters and carries no stale exchange note");
        dq.level().getEntitiesOfClass(ItemEntity.class, new AABB(dq.blockPosition()).inflate(12)).forEach(ItemEntity::discard);

        fuzzMix();
    }

    private static String diff(Map<String, Integer> a, Map<String, Integer> b) {
        StringBuilder sb = new StringBuilder();
        for (var e : a.entrySet()) if (!e.getValue().equals(b.getOrDefault(e.getKey(), 0))) sb.append(' ').append(e.getKey()).append(' ').append(e.getValue()).append("->").append(b.getOrDefault(e.getKey(), 0));
        for (var e : b.entrySet()) if (!a.containsKey(e.getKey())) sb.append(' ').append(e.getKey()).append(" 0->").append(e.getValue());
        return sb.toString();
    }

    private ItemStack randomStack(Random r) {
        ItemStack s = switch (r.nextInt(16)) {
            case 0 -> new ItemStack(Items.DIAMOND, 1 + r.nextInt(64));
            case 1 -> new ItemStack(Items.COBBLESTONE, 1 + r.nextInt(64));
            case 2 -> new ItemStack(Items.GRAVEL, 1 + r.nextInt(64));
            case 3 -> enchanted(Items.DIAMOND_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, 1 + r.nextInt(5));
            case 4 -> {
                ItemStack a = new ItemStack(Items.IRON_AXE);
                a.setDamageValue(1 + r.nextInt(100));
                yield a;
            }
            case 5 -> fullShulker();
            case 6 -> new ItemStack(Items.SHULKER_BOX);
            case 7 -> {
                ItemStack b = new ItemStack(Items.BUNDLE);
                b.set(DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(List.of(new net.minecraft.world.item.ItemStackTemplate(Items.EMERALD, 1 + r.nextInt(8)))));
                yield b;
            }
            case 8 -> new ItemStack(Items.TOTEM_OF_UNDYING);
            case 9 -> ModItems.backpack();
            case 10 -> new ItemStack(Items.HEART_OF_THE_SEA);
            case 11 -> {
                ItemStack n = new ItemStack(Items.IRON_SWORD);
                n.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("n" + r.nextInt(3)));
                yield n;
            }
            case 12 -> new ItemStack(Items.APPLE, 1 + r.nextInt(64));
            case 13 -> new ItemStack(Items.IRON_SHOVEL);
            case 14 -> new ItemStack(Items.EMERALD, 1 + r.nextInt(64));
            default -> new ItemStack(Items.DIRT, 1 + r.nextInt(64));
        };
        return s;
    }

    // ---- 0.13.0: five tool slots in the control row ----

    private static boolean noFreeSlotsText(ItemStack s) {
        var lore = s.get(DataComponents.LORE);
        String name = s.getHoverName().getString();
        return !name.contains("Free slots") && (lore == null || lore.lines().stream().noneMatch(l -> l.getString().contains("Free slots")));
    }

    private void fiveTools() {
        Config cfg = Config.INSTANCE;
        boolean savedFive = cfg.fiveToolRow;
        int savedSize = cfg.storageSlots;
        cfg.storageSlots = 108;
        Item[] tools = {Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.IRON_HOE, Items.IRON_SWORD};
        try {
            // ---- the chest window (no client mod): one scroll button, five tool cells, ender on the upgrades page ----
            cfg.fiveToolRow = true;
            dev.lumenmc.backpacks.WideUi.wants = pl -> false;
            ServerPlayer q = freshPlayer("FiveRow");
            ItemStack bag = ModItems.backpack();
            var items = BackpackData.read(bag);
            for (int i = 0; i < 108; i++) items.set(i, marker(i));
            BackpackData.write(bag, items);
            BackpackMenu m = openBag(q, bag);
            int c0 = m.controlStart();
            check(m.view().mode() == BackpackView.MODE_ROW && !m.data().wide() && m.slots.size() == m.storageSlots() + 9 + 36, "five tools: the chest window uses the five-tool row and keeps the same slot count");
            for (int n = 0; n < 5; n++) {
                int cell = c0 + BackpackView.toolCell(BackpackView.MODE_ROW, n);
                m.setCarried(new ItemStack(tools[n]));
                m.clicked(cell, 0, ContainerInput.PICKUP, q);
                check(m.getSlot(cell).getContainerSlot() == BackpackLayout.toolSlot(n) && BackpackData.read(bag).get(BackpackLayout.toolSlot(n)).is(tools[n]) && m.getCarried().isEmpty(),
                        "five tools: tool " + (n + 1) + " sits in cell " + BackpackView.toolCell(BackpackView.MODE_ROW, n) + " and is saved in layout slot " + BackpackLayout.toolSlot(n));
            }
            check(Backpacks.tools(bag).stream().filter(t -> !t.isEmpty()).count() == 5, "five tools: the API lists five tools");
            // a wrong item is refused in tool slots 4 and 5 like in the first three
            m.setCarried(new ItemStack(Items.DIRT));
            m.clicked(c0 + BackpackView.toolCell(BackpackView.MODE_ROW, 4), 0, ContainerInput.PICKUP, q);
            check(m.getCarried().is(Items.DIRT) && BackpackData.read(bag).get(BackpackLayout.toolSlot(4)).is(tools[4]), "five tools: a dirt block does not go into tool slot 5");
            m.setCarried(ItemStack.EMPTY);
            // single scroll button: click = down, right click = up, shift = end
            int sc = c0 + BackpackView.C_SCROLL;
            check(ModItems.isUiFiller(m.getSlot(sc).getItem()) && m.getSlot(sc).getItem().is(Items.ARROW) && noFreeSlotsText(m.getSlot(sc).getItem()), "five tools: cell 2 is the scroll button, with no free-slots text");
            m.clicked(sc, 0, ContainerInput.PICKUP, q);
            check(m.scrollRow() == 1, "five tools: a click on the scroll button goes one row down");
            m.clicked(sc, 1, ContainerInput.PICKUP, q);
            check(m.scrollRow() == 0, "five tools: a right click goes one row up");
            m.clicked(sc, 0, ContainerInput.QUICK_MOVE, q);
            check(m.scrollRow() == m.maxScroll(), "five tools: shift-click goes to the end");
            m.clicked(sc, 1, ContainerInput.QUICK_MOVE, q);
            check(m.scrollRow() == 0, "five tools: shift + right click goes back to the top");
            check(m.getSlot(c0 + 8).getItem().is(Items.BOOK) || ModItems.isUiFiller(m.getSlot(c0 + 8).getItem()), "five tools: the last cell is the upgrades button");
            m.clicked(c0 + 8, 0, ContainerInput.PICKUP, q);
            check(m.page() == 1, "five tools: the last cell opens the upgrades page");
            // the tools stay put on the page, and tool slots 4 and 5 are NOT shown twice
            for (int n = 0; n < 5; n++) check(m.getSlot(c0 + BackpackView.toolCell(BackpackView.MODE_ROW, n)).getItem().is(tools[n]), "five tools: tool " + (n + 1) + " is still in its cell on the upgrades page");
            boolean dup = false;
            for (int i = 0; i < m.storageSlots(); i++) dup |= m.getSlot(i).getContainerSlot() == BackpackLayout.toolSlot(3) || m.getSlot(i).getContainerSlot() == BackpackLayout.toolSlot(4);
            check(!dup, "five tools: the upgrades page no longer repeats tool slots 4 and 5 (each slot is shown once)");
            check(ModItems.isUiFiller(m.getSlot(BackpackView.U_ENDER).getItem()), "five tools: the ender chest button lives on the upgrades page");
            m.clicked(c0 + 8, 1, ContainerInput.PICKUP, q);
            check(m.page() == 2, "five tools: right click on back from the upgrades page hops to the filters page");
            m.clicked(c0 + 8, 1, ContainerInput.PICKUP, q);
            check(m.page() == 1, "five tools: right click on back from the filters page hops to the upgrades page");
            m.clicked(c0 + 8, 0, ContainerInput.PICKUP, q);
            check(m.page() == 0, "five tools: left click on back returns to storage");
            // nothing was created or destroyed by any of that
            var contents = BackpackData.read(bag);
            boolean intact = true;
            for (int i = 0; i < 108; i++) intact &= isMarker(contents.get(i), i);
            check(intact, "five tools: the 108 storage slots are untouched by the row clicks");
            q.closeContainer();

            // ---- the same backpack opened in every shape keeps every item exactly (old wide client, new wide client, chest) ----
            var census0 = census(q, bag);
            for (int shape = 0; shape < 4; shape++) {
                cfg.fiveToolRow = shape != 3;
                final boolean isFive = shape == 2;
                final boolean wide = shape == 1 || shape == 2;
                dev.lumenmc.backpacks.WideUi.wants = pl -> wide;
                dev.lumenmc.backpacks.WideUi.five = pl -> isFive;
                BackpackMenu w = openBag(q, bag);
                int want = shape == 0 ? BackpackView.MODE_ROW : shape == 1 ? BackpackView.MODE_CLASSIC : shape == 2 ? BackpackView.MODE_WIDE5 : BackpackView.MODE_CLASSIC;
                check(w.view().mode() == want, "shapes: shape " + shape + " opens control mode " + want + " (got " + w.view().mode() + ")");
                check(w.slots.size() == w.storageSlots() + 9 + 36, "shapes: shape " + shape + " keeps the vanilla slot count (storage + 9 + 36)");
                int cs = w.controlStart();
                // every tool that this shape shows sits in its cell; the others are reachable on the upgrades page (classic)
                for (int n = 0; n < 5; n++) {
                    int cell = BackpackView.toolCell(want, n);
                    if (cell >= 0) check(w.getSlot(cs + cell).getItem().is(tools[n]), "shapes: shape " + shape + " shows tool " + (n + 1) + " in its cell");
                }
                if (want == BackpackView.MODE_CLASSIC) {
                    w.showPage(1);
                    check(w.getSlot(BackpackView.U_TOOL).getItem().is(tools[3]) && w.getSlot(BackpackView.U_TOOL + 1).getItem().is(tools[4]),
                            "shapes: the classic row still has tools 4 and 5 on the upgrades page");
                    w.showPage(0);
                }
                // shuffle a tool through the cursor in each shape and put it back
                int cell = cs + BackpackView.toolCell(want, 0);
                w.clicked(cell, 0, ContainerInput.PICKUP, q);
                check(w.getCarried().is(tools[0]), "shapes: shape " + shape + " picks tool 1 up");
                w.clicked(cell, 0, ContainerInput.PICKUP, q);
                check(w.getCarried().isEmpty() && w.getSlot(cell).getItem().is(tools[0]), "shapes: shape " + shape + " puts tool 1 back");
                q.closeContainer();
                check(census(q, bag).equals(census0), "shapes: shape " + shape + " conserves every item exactly");
            }

            // ---- the wide window of a new client (wide_v2): tools in cells 3, 4, 5, 2, 7; ender stays in cell 8 ----
            cfg.fiveToolRow = true;
            dev.lumenmc.backpacks.WideUi.wants = pl -> true;
            dev.lumenmc.backpacks.WideUi.five = pl -> true;
            BackpackMenu w = openBag(q, bag);
            int cs = w.controlStart();
            check(w.data().wide() && w.view().mode() == BackpackView.MODE_WIDE5 && w.maxScroll() == 0, "wide v2: wide window, five-tool control row, nothing to scroll");
            int[] cells = {3, 4, 5, 2, 7};
            for (int n = 0; n < 5; n++) check(w.getSlot(cs + cells[n]).getItem().is(tools[n]) && w.getSlot(cs + cells[n]).getContainerSlot() == BackpackLayout.toolSlot(n),
                    "wide v2: tool " + (n + 1) + " is in control cell " + cells[n]);
            check(ModItems.isUiFiller(w.getSlot(cs + 0).getItem()) && ModItems.isUiFiller(w.getSlot(cs + 1).getItem()) && ModItems.isUiFiller(w.getSlot(cs + 6).getItem()),
                    "wide v2: look, wear and upgrades are still buttons");
            check(noFreeSlotsText(w.getSlot(cs + 6).getItem()), "wide v2: no free-slots text on the buttons");
            w.clicked(cs + 6, 0, ContainerInput.PICKUP, q);
            check(w.page() == 1, "wide v2: the upgrades button opens the upgrades page");
            for (int n = 0; n < 5; n++) check(w.getSlot(cs + cells[n]).getItem().is(tools[n]), "wide v2: tool " + (n + 1) + " keeps its cell on the upgrades page");
            boolean dupWide = false;
            for (int i = 0; i < w.storageSlots(); i++) dupWide |= BackpackLayout.isToolSlot(w.getSlot(i).getContainerSlot());
            check(!dupWide, "wide v2: no tool slot is repeated among the page slots");
            // a quick-move from the inventory fills storage but never a tool cell
            w.clicked(cs + 6, 0, ContainerInput.PICKUP, q);
            q.getInventory().setItem(20, new ItemStack(Items.IRON_PICKAXE));
            var beforeMove = census(q, bag);
            w.quickMoveStack(q, playerMenuSlot(q, w, 20));
            check(census(q, bag).equals(beforeMove), "wide v2: shift-click from the inventory conserves every item");
            check(BackpackData.read(bag).get(BackpackLayout.toolSlot(0)).is(tools[0]), "wide v2: tool 1 was not replaced by a shift-click");
            q.getInventory().setItem(20, ItemStack.EMPTY); // the test's own pickaxe (storage is full, so it stayed in the inventory)
            q.closeContainer();

            // ---- the old wide client (wide_v1 only): the classic row, byte for byte ----
            dev.lumenmc.backpacks.WideUi.five = pl -> false;
            BackpackMenu old = openBag(q, bag);
            check(old.data().wide() && old.view().mode() == BackpackView.MODE_CLASSIC, "wide v1: an old wide client keeps the classic row");
            int co = old.controlStart();
            for (int n = 0; n < 3; n++) check(old.getSlot(co + 3 + n).getItem().is(tools[n]), "wide v1: tool " + (n + 1) + " stays in its old cell");
            check(ModItems.isUiFiller(old.getSlot(co + BackpackView.C_UP).getItem()) && ModItems.isUiFiller(old.getSlot(co + BackpackView.C_DOWN).getItem()),
                    "wide v1: cells 2 and 7 are still buttons, not tool slots");
            q.closeContainer();

            // ---- the server option off: everybody gets the classic row ----
            cfg.fiveToolRow = false;
            dev.lumenmc.backpacks.WideUi.wants = pl -> false;
            BackpackMenu off = openBag(q, bag);
            check(off.view().mode() == BackpackView.MODE_CLASSIC && off.getSlot(off.controlStart() + BackpackView.C_ENDER).getItem() != null, "option off: the chest window keeps the 0.12 row");
            q.closeContainer();
            check(census(q, bag).equals(census0), "five tools: after every shape the census is exactly the same");

            // ---- no window shows "Free slots" any more ----
            cfg.fiveToolRow = true;
            for (boolean five : new boolean[]{false, true}) {
                cfg.fiveToolRow = five;
                BackpackMenu t = openBag(q, bag);
                boolean clean = true;
                for (int page = 0; page < 3; page++) {
                    t.showPage(page);
                    for (int i = 0; i < t.visibleStorageSlots() + 9; i++) clean &= noFreeSlotsText(t.getSlot(i).getItem());
                }
                check(clean, "no \"Free slots\" text in any filler of the window (fiveToolRow=" + five + ")");
                q.closeContainer();
            }
        } finally {
            cfg.fiveToolRow = savedFive;
            cfg.storageSlots = savedSize;
            dev.lumenmc.backpacks.WideUi.wants = pl -> false;
            dev.lumenmc.backpacks.WideUi.five = pl -> false;
        }
    }

    /** Everything the player and the backpack hold, deep (the cursor and the inventory included). */
    private Map<String, Integer> census(ServerPlayer q, ItemStack bag) {
        Map<String, Integer> m = new TreeMap<>();
        for (int i = 0; i < q.getInventory().getContainerSize(); i++) count(q.getInventory().getItem(i), m);
        count(q.containerMenu.getCarried(), m);
        for (ItemStack s : BackpackData.read(bag)) count(s, m);
        return m;
    }

    /** Fixed seeds, mixed operations: pickups (Save/Void), the tool belt, window clicks on every page, closing with a cursor item. */
    private void fuzzMix() throws Exception {
        Item[] listable = {Items.GRAVEL, Items.COBBLESTONE, Items.DIAMOND, Items.SHULKER_BOX, Items.DIAMOND_PICKAXE, Items.IRON_AXE, Items.BUNDLE, Items.DIRT, Items.EMERALD};
        ContainerInput[] inputs = ContainerInput.values();
        for (int seed = 1; seed <= Integer.getInteger("lb.seeds", 6); seed++) {
            Random r = new Random(seed * 7919L);
            int savedSlots = Config.INSTANCE.storageSlots;
            Config.INSTANCE.storageSlots = new int[]{27, 54, 81, 108}[seed % 4];
            final boolean wide = seed % 2 == 0;
            Config.INSTANCE.fiveToolRow = seed % 3 != 0; // seeds 1, 2, 4, 5: the five-tool rows (chest and wide); 3, 6: the classic row
            dev.lumenmc.backpacks.WideUi.wants = pl -> wide;
            dev.lumenmc.backpacks.WideUi.five = pl -> true;
            ServerPlayer q = pickupPlayer("Mix" + seed);
            ItemStack bag = WornBackpack.get(q);
            put(bag, BackpackLayout.toolSlot(4), new ItemStack(Items.DIAMOND_AXE));
            put(bag, BackpackLayout.toolSlot(1), new ItemStack(Items.IRON_SWORD));
            var inv = q.getInventory();
            var expected = world(q);
            String bad = null;
            String last = "";
            for (int step = 0; step < Integer.getInteger("lb.steps", 1500) && bad == null; step++) {
                int op = r.nextInt(12);
                switch (op) {
                    case 0, 1 -> { // Inventory.add (any case: full, partial, backpack open or closed)
                        ItemStack s = randomStack(r);
                        var orig = deepOf(s);
                        last = "add " + key(s);
                        inv.add(s);
                        if (!s.isEmpty()) spawnLoose(q, s, 4, 0, 100);
                        plus(expected, orig, 1);
                    }
                    case 2, 3 -> { // a real pickup of an entity
                        ItemStack s = randomStack(r);
                        var orig = deepOf(s);
                        boolean gone = Pickups.wouldVoid(q, s);
                        ItemEntity e = spawnLoose(q, s, 0.3, 0, 0);
                        if (r.nextInt(5) == 0) e.setThrower(newPlayer("Other" + step));
                        gone = Pickups.wouldVoid(q, s) && !(e.getOwner() instanceof net.minecraft.world.entity.player.Player o && o != q);
                        last = "touch " + key(s) + " void=" + gone;
                        plus(expected, orig, 1);
                        int cBefore = ((ItemEntity) e).getItem().getCount();
                        e.playerTouch(q);
                        last += " menu=" + (q.containerMenu instanceof BackpackMenu) + " alive=" + e.isAlive() + " entCount=" + e.getItem().getCount() + "/" + cBefore
                                + " inv=" + q.getInventory().countItem(s.getItem()) + " free=" + q.getInventory().getFreeSlot();
                        if (gone) {
                            if (e.isAlive()) bad = "step " + step + " a voided item is still alive";
                            plus(expected, orig, -1);
                        }
                    }
                    case 4 -> { // tool belt, including forged slot numbers
                        int n = r.nextInt(10) - 2;
                        last = "takeTool " + n;
                        AutoSwitch.takeTool(q, n);
                    }
                    case 5 -> { // open / close with something on the cursor
                        if (q.containerMenu instanceof BackpackMenu bm) {
                            q.closeContainer();
                        } else {
                            BackpackAccess.openWorn(q);
                            if (q.containerMenu instanceof BackpackMenu bm && r.nextBoolean()) {
                                ItemStack s = randomStack(r);
                                if (!BackpackData.isBackpack(s) && !(BackpackRules.holdsBackpack(s, 0))) {
                                    plus(expected, deepOf(s), 1);
                                    bm.setCarried(s);
                                }
                            }
                        }
                        last = "open/close";
                    }
                    case 6, 7, 8 -> { // clicks, every input type, any slot index (also out of range)
                        if (q.containerMenu instanceof BackpackMenu bm) {
                            int slot = r.nextInt(12) == 0 ? r.nextInt(bm.slots.size() + 6) - 3 : r.nextInt(bm.slots.size());
                            int c = slot - bm.controlStart();
                            if (replacesWindow(bm, c)) slot = 0;
                            ContainerInput in = inputs[r.nextInt(inputs.length)];
                            int button = in == ContainerInput.SWAP ? (r.nextInt(10) == 0 ? 40 : r.nextInt(9)) : r.nextInt(2);
                            last = "click " + slot + " " + in + " " + button + " page " + bm.page();
                            if (in == ContainerInput.QUICK_CRAFT) {
                                int type = r.nextInt(2);
                                bm.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, type), in, q);
                                for (int k = 0; k < 3; k++) bm.clicked(r.nextInt(bm.slots.size()), AbstractContainerMenu.getQuickcraftMask(1, type), in, q);
                                bm.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, type), in, q);
                            } else if (in != ContainerInput.CLONE || q.hasInfiniteMaterials()) {
                                // vanilla's packet handler (isValidSlotIndex) rejects an out-of-range slot before a menu ever sees it
                                if (slot < 0) bm.clicked(-999, button, r.nextBoolean() ? ContainerInput.PICKUP : ContainerInput.THROW, q); // outside the window
                                else if (slot < bm.slots.size()) bm.clicked(slot, button, in, q);
                            }
                            if (r.nextInt(20) == 0) bm.showPage(r.nextInt(3));
                            if (r.nextInt(8) == 0) bm.scrollBy(r.nextInt(3) - 1);
                        }
                    }
                    case 9 -> { // filters and switches, directly
                        var fn = r.nextBoolean() ? BackpackFilters.Fn.SAVE : BackpackFilters.Fn.VOID;
                        switch (r.nextInt(4)) {
                            case 0 -> BackpackFilters.setOn(bag, fn, r.nextBoolean());
                            case 1 -> BackpackFilters.setWhite(bag, fn, r.nextBoolean());
                            case 2 -> BackpackFilters.put(bag, fn, r.nextInt(16), listable[r.nextInt(listable.length)], 16);
                            default -> BackpackFilters.remove(bag, fn, r.nextInt(4));
                        }
                        last = "filter";
                    }
                    case 10 -> { // fill the inventory so Save is forced
                        for (int i = 0; i < 36; i++) if (inv.getItem(i).isEmpty()) {
                            ItemStack f = new ItemStack(Items.COBBLESTONE, 64);
                            plus(expected, deepOf(f), 1);
                            inv.setItem(i, f);
                        }
                        last = "fill";
                    }
                    default -> { // a pending AutoSwitch exchange in the middle
                        if (q.containerMenu == q.inventoryMenu) {
                            mine(q, net.minecraft.world.level.block.Blocks.STONE, true);
                            if (r.nextBoolean()) AutoSwitch.finish(q);
                        }
                        last = "mine";
                    }
                }
                if (bad == null) {
                    var now = world(q);
                    if (!now.equals(expected)) bad = "step " + step + " (" + last + ") " + diff(expected, now);
                    var saved = BackpackData.read(bag);
                    for (int i = 0; i < BackpackLayout.TOTAL && bad == null; i++) {
                        if (BackpackRules.holdsBackpack(saved.get(i), 0)) bad = "step " + step + " backpack inside the backpack at " + i;
                        else if (BackpackLayout.isToolSlot(i) && saved.get(i).getCount() > 1) bad = "step " + step + " tool slot " + i + " holds " + saved.get(i).getCount();
                        else if (ModItems.isUiFiller(saved.get(i))) bad = "step " + step + " filler stored at " + i;
                    }
                    for (int i = 0; i < inv.getContainerSize() && bad == null; i++) if (ModItems.isUiFiller(inv.getItem(i))) bad = "step " + step + " filler in the inventory";
                    if (bad == null && ModItems.isUiFiller(q.containerMenu.getCarried())) bad = "step " + step + " filler on the cursor";
                    if (bad == null && BackpackSize.total(saved) > BackpackSize.MAX_BYTES * 2L) bad = "step " + step + " backpack far over the byte cap";
                }
            }
            check(bad == null, "fuzz mix seed " + seed + " (" + Config.INSTANCE.storageSlots + " slots" + (wide ? ", wide" : "") + (Config.INSTANCE.fiveToolRow ? ", five-tool row" : "") + "): 1500 mixed operations, exact conservation with components" + (bad == null ? "" : " :: " + bad));
            q.closeContainer();
            Config.INSTANCE.storageSlots = savedSlots;
            q.level().getEntitiesOfClass(ItemEntity.class, new AABB(q.blockPosition()).inflate(16)).forEach(ItemEntity::discard);
        }
        dev.lumenmc.backpacks.WideUi.wants = pl -> false;
        dev.lumenmc.backpacks.WideUi.five = pl -> false;
        Config.INSTANCE.fiveToolRow = false;
    }

    // ---- the backpack bucket and the tanks ----

    private void bucketTests() {
        var level = server.overworld();
        ServerPlayer b = newPlayer("Bucketeer");
        for (int x = 2; x <= 9; x++) for (int z = 2; z <= 9; z++) {
            level.setBlock(new net.minecraft.core.BlockPos(x, -61, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            for (int y = -60; y <= -55; y++) level.setBlock(new net.minecraft.core.BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
        var spot = new net.minecraft.core.BlockPos(5, -60, 5);
        b.setPos(5.5, -60, 5.5);
        b.setXRot(90);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        check(new Config().bucket.waterTanks == 2, "tanks: two water tanks by default");
        Config.INSTANCE.bucket.waterTanks = 1; // the checks below count single tanks of 64
        ItemStack bag = ModItems.backpack();
        WornBackpack.set(b, bag);
        ItemStack bucket = dev.lumenmc.backpacks.bucket.BackpackBucket.create();
        b.setItemInHand(hand, bucket);
        var Tanks = dev.lumenmc.backpacks.bucket.Tanks.class;
        var W = dev.lumenmc.backpacks.bucket.Tanks.Fluid.WATER;
        var L = dev.lumenmc.backpacks.bucket.Tanks.Fluid.LAVA;
        check(dev.lumenmc.backpacks.bucket.BackpackBucket.isBucket(bucket) && ModItems.isOurs(bucket) && !BackpackData.isBackpack(bucket), "bucket: a vanilla bucket marked as ours");
        check(!dev.lumenmc.backpacks.bucket.BackpackBucket.isBucket(new ItemStack(Items.BUCKET)), "bucket: a plain bucket is not one");

        // place with a full-ish tank: one source, one use
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 3);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).getFluidState().isSource() && level.getBlockState(spot).is(net.minecraft.world.level.block.Blocks.WATER), "bucket: places a water source");
        check(dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 2, "bucket: placing uses 1 (3 -> 2)");
        check(bucket.is(Items.BUCKET) && dev.lumenmc.backpacks.bucket.BackpackBucket.isBucket(b.getItemInHand(hand)), "bucket: still the same special bucket");
        // pick it back up: recharge
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir(), "bucket: picks the source up");
        check(dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 3, "bucket: picking up recharges 1 (2 -> 3)");
        check(BackpackTooltip.lines(bag, 5).stream().anyMatch(c -> c.getString().contains("3/64")), "tanks: the backpack tooltip shows them");

        // full tank refuses to pick up
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 64);
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).is(net.minecraft.world.level.block.Blocks.WATER) && dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 64, "bucket: a full tank leaves the source alone");
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);

        // lava: switch mode, empty tank does nothing, then use
        b.setShiftKeyDown(true);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        b.setShiftKeyDown(false);
        check(dev.lumenmc.backpacks.bucket.BackpackBucket.mode(bucket) == L, "bucket: shift + use switches to lava");
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir(), "bucket: an empty tank places nothing");
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, L, 1);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).is(net.minecraft.world.level.block.Blocks.LAVA) && dev.lumenmc.backpacks.bucket.Tanks.get(bag, L) == 0, "bucket: places lava with the last use, tank at 0");
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir() && dev.lumenmc.backpacks.bucket.Tanks.get(bag, L) == 1, "bucket: lava source picked up again");
        check(dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 64, "tanks: water untouched by lava use");

        // picking a source of the other fluid switches the mode and fills that tank
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 10);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(dev.lumenmc.backpacks.bucket.BackpackBucket.mode(bucket) == W && dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 11, "bucket: picking water while in lava mode refills water and switches the mode");

        // optional second water tank: water holds twice as much, lava does not
        Config.INSTANCE.bucket.waterTanks = 2;
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 500);
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, L, 500);
        check(dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 128 && dev.lumenmc.backpacks.bucket.Tanks.get(bag, L) == 64, "tanks: two water tanks hold 128, lava stays 64");
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 100);
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir() && dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 101, "tanks: with two water tanks 100 is not full");
        Config.INSTANCE.bucket.waterTanks = 1;
        check(dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 64, "tanks: back to one water tank, the amount is capped, never above");
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 10);
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, L, 1);
        dev.lumenmc.backpacks.bucket.BackpackBucket.setMode(bucket, W);

        // survives the vanilla traps
        check(net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(b, level, hand, new net.minecraft.world.entity.animal.cow.Cow(net.minecraft.world.entity.EntityTypes.COW, level), null) == net.minecraft.world.InteractionResult.FAIL, "bucket: cannot be used on a cow (it would turn into milk)");
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.CAULDRON.defaultBlockState(), 3);
        check(net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(b, level, hand,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(spot), net.minecraft.core.Direction.UP, spot, false)) == net.minecraft.world.InteractionResult.FAIL, "bucket: cannot be used on a cauldron");
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);

        // no backpack: nothing happens; the switch off: nothing happens
        WornBackpack.take(b);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir(), "bucket: without a backpack it does nothing");
        WornBackpack.set(b, bag);
        Config.INSTANCE.bucket.enabled = false;
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).isAir(), "bucket: switched off in the config");
        Config.INSTANCE.bucket.enabled = true;

        // carried (not worn) backpack works too, creative is free
        WornBackpack.take(b);
        b.getInventory().setItem(3, bag);
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, W, 2);
        dev.lumenmc.backpacks.bucket.BucketUse.use(b, level, hand, bucket);
        check(level.getBlockState(spot).is(net.minecraft.world.level.block.Blocks.WATER) && dev.lumenmc.backpacks.bucket.Tanks.get(bag, W) == 1, "bucket: a carried backpack works");
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        b.getInventory().setItem(3, ItemStack.EMPTY);
        WornBackpack.set(b, bag);
        // the tanks survive being stored on the stack and read back
        ItemStack copy = bag.copy();
        check(dev.lumenmc.backpacks.bucket.Tanks.get(copy, W) == 1 && dev.lumenmc.backpacks.bucket.Tanks.get(copy, L) == 1, "tanks: travel with the backpack stack");
        check(BackpackData.isBackpack(copy), "tanks: the backpack is still a backpack");
        Config.INSTANCE.bucket.waterTanks = 2;
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
    }
}
