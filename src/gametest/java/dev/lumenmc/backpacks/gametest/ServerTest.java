package dev.lumenmc.backpacks.gametest;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.BackpackRef;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.ModItems;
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

    private BackpackMenu menu() {
        return p.containerMenu instanceof BackpackMenu m ? m : null;
    }

    private ItemStack shulker() {
        return new ItemStack(Items.SHULKER_BOX);
    }

    // ---- counting every item everywhere (inventory, cursor, worn, backpacks, shulkers) ----

    private static void count(ItemStack s, Map<String, Integer> into) {
        if (s.isEmpty()) return;
        into.merge(s.getItem().toString(), s.getCount(), Integer::sum);
        ItemContainerContents inner = s.get(DataComponents.CONTAINER);
        if (inner != null) inner.nonEmptyItemCopyStream().forEach(c -> count(c, into));
        ItemContainerContents bag = s.get(dev.lumenmc.backpacks.ModComponents.CONTENTS);
        if (bag != null) bag.nonEmptyItemCopyStream().forEach(c -> count(c, into));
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
        ItemStack bag = new ItemStack(ModItems.BACKPACK);
        inv.setItem(10, bag);
        check(BackpackAccess.openFromInventory(p, 10) && menu() != null, "open a carried backpack");
        BackpackMenu m = menu();
        check(m.storageSlots() == cfg.rows * 9, "storage rows follow the config (" + cfg.rows + ")");
        check(m.slots.size() == m.storageSlots() + 2 + 36, "menu has storage + tool + power + 36 player slots");

        // ---- 2. shift-click moves items in, and the backpack stack saves on every change ----
        inv.setItem(11, new ItemStack(Items.DIAMOND, 17));
        int diamondMenuSlot = playerMenuSlot(m, 11);
        m.quickMoveStack(p, diamondMenuSlot);
        check(inv.getItem(11).isEmpty(), "shift-click empties the inventory slot");
        check(BackpackData.read(bag).get(0).is(Items.DIAMOND) && BackpackData.read(bag).get(0).getCount() == 17,
                "the backpack stack holds the diamonds right away (write-through)");

        // ---- 3. no backpack inside a backpack; the open one is frozen ----
        ItemStack second = new ItemStack(ModItems.BACKPACK);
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
        m.clicked(m.storageSlots() + 1, 0, ContainerInput.PICKUP, p); // power slot (last extra)
        check(m.getCarried().getCount() == 3 && !m.getSlot(m.storageSlots() + 1).hasItem(), "stone is refused by the power slot");
        m.setCarried(ItemStack.EMPTY);
        inv.setItem(15, new ItemStack(ModItems.POWER_CORE));
        m.quickMoveStack(p, playerMenuSlot(m, 15));
        check(BackpackData.powerItem(bag).is(ModItems.POWER_CORE), "shift-click sends the power core to the power slot");
        inv.setItem(16, new ItemStack(Items.IRON_PICKAXE));
        m.setCarried(inv.getItem(16).copy());
        m.clicked(m.storageSlots(), 0, ContainerInput.PICKUP, p); // tool slot
        check(m.getSlot(m.storageSlots()).getItem().is(Items.IRON_PICKAXE), "a pickaxe fits the tool slot");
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
            bv.set(1, new ItemStack(ModItems.BACKPACK));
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
        check(Skins.all(server.registryAccess()).size() >= 8, "the data pack registry has the built-in skins");
        Identifier ember = Identifier.parse("lumenbackpacks:ember");
        check(BackpackAccess.openWorn(p), "reopen");
        BackpackAccess.setAppearance(p, ember, "Mi mochila");
        check(ember.equals(BackpackData.skin(bag)) && bag.get(DataComponents.CUSTOM_NAME).getString().equals("Mi mochila"), "skin and name apply");
        BackpackAccess.setAppearance(p, Identifier.parse("nope:nothing"), "");
        check(ember.equals(BackpackData.skin(bag)) && bag.get(DataComponents.CUSTOM_NAME) == null, "unknown skin ignored, blank name clears");
        check(WornBackpack.get(p) == bag, "still worn after the look changed");
        p.closeContainer();

        // ---- 10. take off ----
        check(BackpackAccess.unequip(p) && WornBackpack.get(p).isEmpty() && inv.countItem(ModItems.BACKPACK) == 2, "take off returns it to the inventory");
        check(BackpackAccess.equip(p, inv.findSlotMatchingItem(bag)), "wear again");

        // ---- 11. fuzz: nothing is created or destroyed ----
        fuzz(bag);

        // ---- 11b. keepInventory: the worn backpack stays worn ----
        ServerPlayer keeper = newPlayer("Keeper");
        ItemStack keptBag = new ItemStack(ModItems.BACKPACK);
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
                e -> e.getItem().getItem() == ModItems.BACKPACK);
        check(drops.size() >= 1, "the backpack dropped as an item entity");
        Map<String, Integer> after = new TreeMap<>();
        drops.stream().filter(d -> d.getItem() == worn).forEach(d -> count(d.getItem(), after));
        check(before.equals(after) && !before.isEmpty(), "the dropped backpack has all its contents " + before);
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

    private void fuzz(ItemStack bag) {
        Random rnd = new Random(1234);
        var inv = p.getInventory();
        inv.clearContent();
        Item[] pool = {Items.DIAMOND, Items.COBBLESTONE, Items.OAK_LOG, Items.IRON_PICKAXE, Items.DIAMOND_SWORD, Items.TOTEM_OF_UNDYING,
                ModItems.POWER_CORE, Items.APPLE, Items.EGG, Items.SHULKER_BOX, ModItems.BACKPACK, Items.STICK};
        // the worn backpack gets reopened so the menu's reference is the worn slot; also fuzz a carried one in a second round
        for (int round = 0; round < 2; round++) {
            inv.clearContent();
            ItemStack target = bag;
            if (round == 0) {
                BackpackAccess.openWorn(p);
            } else {
                p.closeContainer();
                ItemStack carried = new ItemStack(ModItems.BACKPACK);
                inv.setItem(9, carried);
                BackpackAccess.openFromInventory(p, 9);
                target = carried;
            }
            BackpackMenu m = menu();
            check(m != null, "fuzz round " + round + ": menu open");
            for (int i = 0; i < 20; i++) {
                Item it = pool[rnd.nextInt(pool.length)];
                ItemStack s = new ItemStack(it, it.getDefaultMaxStackSize() == 1 ? 1 : 1 + rnd.nextInt(it.getDefaultMaxStackSize()));
                if (it == Items.SHULKER_BOX && rnd.nextBoolean()) {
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
                int slot = rnd.nextInt(slotCount);
                if (rnd.nextInt(25) == 0) {
                    // drag across three slots
                    int type = rnd.nextInt(2);
                    m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, type), ContainerInput.QUICK_CRAFT, p);
                    for (int k = 0; k < 3; k++) m.clicked(rnd.nextInt(slotCount), AbstractContainerMenu.getQuickcraftMask(1, type), ContainerInput.QUICK_CRAFT, p);
                    m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, type), ContainerInput.QUICK_CRAFT, p);
                } else {
                    ContainerInput in = inputs[rnd.nextInt(inputs.length)];
                    int button = in == ContainerInput.SWAP ? (rnd.nextInt(10) == 0 ? 40 : rnd.nextInt(9)) : rnd.nextInt(2);
                    m.clicked(slot, button, in, p);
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
                    // no backpack ever inside the backpack
                    for (int i = 0; i < BackpackLayout.TOTAL && ok; i++) {
                        if (BackpackData.isBackpack(saved.get(i))) {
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
