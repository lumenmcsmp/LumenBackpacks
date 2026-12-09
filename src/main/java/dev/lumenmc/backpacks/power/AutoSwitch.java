package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackRules;
import dev.lumenmc.backpacks.BackpackSize;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.api.Backpacks;
import dev.lumenmc.backpacks.mixin.LivingEntityInvoker;
import dev.lumenmc.backpacks.mixin.ServerPlayerGameModeAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * AutoSwitch, server side. When mining or attacking starts, the best tool of the hotbar and the three tool slots of the worn backpack
 * ends up in the hand: a hotbar one by selecting its slot, a backpack one by EXCHANGING it with the held item (the held item waits in
 * that tool slot). When the player stops, the exchange is undone.
 *
 * <p>Nothing can be lost or duplicated: an exchange is two writes in the same tick, and both places (the inventory and the worn
 * backpack) are part of the same player file. A note on the backpack ({@code lumenbackpacks_swap}) says what to undo, so even a copy of
 * the player saved in the middle is put right on the next join. It is also undone before the player is saved, dies, leaves, opens or
 * clicks a window, changes slot, or the server stops.
 */
public final class AutoSwitch {
    private static final class Session {
        final ServerPlayer player;
        ItemStack borrowed = ItemStack.EMPTY; // how the borrowed tool looked, to find it again
        int previousSlot = -1; // hotbar slot to select again
        int selected = -1; // the slot we selected
        long lastUse;

        Session(ServerPlayer player) {
            this.player = player;
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    /** The player picked another slot during a hotbar switch: going back to the tool's slot leads to the slot they had before. */
    private static final class Choice {
        final ServerPlayer player;
        final int tool, back;
        final Item item;
        long holdUntil; // while they keep mining/attacking, their choice is respected: no switching
        boolean jump; // the tool slot was selected again: go back once vanilla has applied it

        Choice(ServerPlayer player, int tool, int back, long holdUntil) {
            this.player = player;
            this.tool = tool;
            this.back = back;
            this.item = player.getInventory().getItem(tool).getItem();
            this.holdUntil = holdUntil;
        }
    }

    private static final Map<UUID, Choice> OVERRIDES = new HashMap<>();

    private AutoSwitch() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!OVERRIDES.isEmpty()) for (Choice o : new ArrayList<>(OVERRIDES.values())) jumpBack(o.player);
            if (SESSIONS.isEmpty()) return;
            for (Session s : new ArrayList<>(SESSIONS.values())) tick(s.player, server.getTickCount());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> restore(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            finish(handler.getPlayer());
            OVERRIDES.remove(handler.getPlayer().getUUID());
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p) OVERRIDES.remove(p.getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) finish(p);
            SESSIONS.clear();
            OVERRIDES.clear();
        });
    }

    private static JsonObject config() {
        return PowerRegistry.configOf(PowerRegistry.get(AutoSwitchPower.ID));
    }

    private static boolean wants(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.getAbilities().instabuild || p.containerMenu != p.inventoryMenu || p.isUsingItem()) return false;
        if (Opts.bool(config(), "pauseWhenSneaking", false) && p.isShiftKeyDown()) return false;
        return Backpacks.isActive(p, dev.lumenmc.backpacks.api.Upgrade.AUTOSWITCH);
    }

    // ---- triggers ----

    /** The player started breaking the block at {@code pos}. */
    public static void onMine(ServerPlayer p, BlockPos pos) {
        if (!p.isWithinBlockInteractionRange(pos, 1.0)) return;
        BlockState state = p.level().getBlockState(pos);
        // instant and unbreakable blocks need no tool: leave things as they are
        if (state.isAir() || state.getDestroySpeed(p.level(), pos) <= 0) {
            touch(p);
            return;
        }
        if (held(p) || !SESSIONS.containsKey(p.getUUID()) && !wants(p)) return;
        JsonObject cfg = config();
        if (!Opts.bool(cfg, "blocks", true)) return;
        boolean enchants = Opts.bool(cfg, "preferSilkTouchAndFortune", true);
        int min = Opts.integer(cfg, "minDurability", 5, 0, 10_000);
        choose(p, held -> {
            ToolRules.Rank base = ToolRules.nearlyBroken(held, min) ? ToolRules.Rank.NONE : ToolRules.rank(held, state, enchants);
            return stack -> {
                if (ToolRules.nearlyBroken(stack, min)) return null;
                ToolRules.Rank r = ToolRules.rank(stack, state, enchants);
                return ToolRules.useful(stack, state, r) && r.compareTo(base) > 0 ? r : null;
            };
        });
    }

    /** The player is about to hit the entity. */
    public static void onAttack(ServerPlayer p, net.minecraft.world.entity.Entity target) {
        if (!(target instanceof LivingEntity living) || target instanceof ArmorStand) return;
        if (held(p) || !SESSIONS.containsKey(p.getUUID()) && !wants(p)) return;
        JsonObject cfg = config();
        if (!Opts.bool(cfg, "weapons", true)) return;
        int min = Opts.integer(cfg, "minDurability", 5, 0, 10_000);
        choose(p, held -> {
            double base = ToolRules.nearlyBroken(held, min) ? 0 : ToolRules.weapon(held, living);
            boolean keep = ToolRules.special(held);
            return stack -> {
                if (keep || ToolRules.nearlyBroken(stack, min)) return null;
                double dps = ToolRules.weapon(stack, living);
                return dps > base + 1.0E-6 ? new ToolRules.Rank(true, 0, (float) dps) : null;
            };
        });
    }

    // ---- choosing ----

    /**
     * Undoes a previous exchange, then picks again from the real state. {@code rule} gets the held item and returns how to rank the
     * candidates (null = not better than what is held).
     */
    private static void choose(ServerPlayer p, Function<ItemStack, Function<ItemStack, ToolRules.Rank>> rule) {
        ItemStack before = p.getMainHandItem();
        exchangeBack(p);
        Inventory inv = p.getInventory();
        if (wants(p)) {
            int hand = inv.getSelectedSlot();
            ItemStack held = inv.getItem(hand);
            // a totem in the main hand is protecting the player: never move it away
            if (!held.is(Items.TOTEM_OF_UNDYING)) pick(p, hand, held, rule.apply(held));
        }
        touch(p);
        if (p.getMainHandItem() != before) sync(p);
    }

    private static void pick(ServerPlayer p, int hand, ItemStack held, Function<ItemStack, ToolRules.Rank> rank) {
        Inventory inv = p.getInventory();
        ToolRules.Rank best = null;
        int hotbar = -1, tool = -1;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (i == hand) continue;
            ToolRules.Rank r = rank.apply(inv.getItem(i));
            if (r != null && (best == null || r.compareTo(best) > 0)) {
                best = r;
                hotbar = i;
            }
        }
        ItemStack bag = WornBackpack.get(p);
        List<ItemStack> contents = BackpackData.read(bag);
        // the held item has to be able to wait in the tool slot
        boolean canStash = Config.INSTANCE.toolSlot && !BackpackRules.holdsBackpack(held, 0);
        for (int n = 0; canStash && n < BackpackLayout.TOOL_SLOTS; n++) {
            int i = BackpackLayout.toolSlot(n);
            ToolRules.Rank r = contents.get(i).isEmpty() ? null : rank.apply(contents.get(i));
            if (r != null && (best == null || r.compareTo(best) > 0) && BackpackSize.fits(contents, i, held)) {
                best = r;
                tool = i;
            }
        }
        if (best == null) return;
        Session s = SESSIONS.computeIfAbsent(p.getUUID(), k -> new Session(p));
        if (tool >= 0) {
            ItemStack taken = contents.get(tool);
            contents.set(tool, held.copy());
            CompoundTag note = new CompoundTag();
            note.putString("owner", p.getUUID().toString());
            note.putInt("hand", hand);
            note.putInt("tool", tool);
            note.putString("item", BuiltInRegistries.ITEM.getKey(taken.getItem()).toString());
            BackpackData.write(bag, contents);
            BackpackData.setSwap(bag, note);
            inv.setItem(hand, taken);
            s.borrowed = taken.copy();
        } else {
            if (s.previousSlot < 0) s.previousSlot = hand;
            s.selected = hotbar;
            OVERRIDES.remove(p.getUUID()); // a new switch replaces what was remembered
            select(p, hotbar);
        }
    }

    private static void select(ServerPlayer p, int slot) {
        p.getInventory().setSelectedSlot(slot);
        p.connection.send(new ClientboundSetHeldSlotPacket(slot));
    }

    /** Applies the new item's attributes now (Efficiency, attack damage) instead of next tick, and tells the client. */
    private static void sync(ServerPlayer p) {
        ((LivingEntityInvoker) p).lumenbackpacks$detectEquipmentUpdates();
        p.inventoryMenu.broadcastChanges();
    }

    private static void touch(ServerPlayer p) {
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) s.lastUse = p.level().getServer().getTickCount();
    }

    // ---- undoing ----

    /** One check: undo when the player stopped mining/attacking, or at once when the borrowed tool broke. Public for the headless test. */
    public static void tick(ServerPlayer p, int now) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        var mode = (ServerPlayerGameModeAccessor) p.gameMode;
        if (mode.lumenbackpacks$destroying() || mode.lumenbackpacks$delayedDestroy()) s.lastUse = now;
        CompoundTag note = BackpackData.swap(WornBackpack.get(p));
        boolean broke = !note.isEmpty() && p.getInventory().getItem(note.getIntOr("hand", 0)).isEmpty();
        if (broke || now - s.lastUse >= delay() || now < s.lastUse) finish(p);
    }

    /** Ends the session: the exchange is undone and (config) the previous hotbar slot selected again. */
    public static void finish(ServerPlayer p) {
        ItemStack before = p.getMainHandItem();
        exchangeBack(p);
        Session s = SESSIONS.remove(p.getUUID());
        if (s != null && s.previousSlot >= 0 && p.getInventory().getSelectedSlot() == s.selected && Opts.bool(config(), "returnToPrevious", true)) {
            select(p, s.previousSlot);
        }
        if (p.getMainHandItem() != before) sync(p);
    }

    /**
     * The player picked another slot (called before vanilla applies it): undo the exchange and leave them where they chose. After a
     * hotbar switch the tool's slot is remembered, and selecting it again leads back to the previous slot (on the next tick).
     */
    public static void onSlotChange(ServerPlayer p, int slot) {
        int current = p.getInventory().getSelectedSlot();
        if (slot == current) return; // the client confirming our own choice
        restore(p);
        Choice o = OVERRIDES.get(p.getUUID());
        if (o != null) o.jump = slot == o.tool;
        Session s = SESSIONS.remove(p.getUUID());
        if (s != null && s.previousSlot >= 0 && current == s.selected && slot != s.previousSlot && Opts.bool(config(), "returnToPrevious", true)) {
            OVERRIDES.put(p.getUUID(), new Choice(p, s.selected, s.previousSlot, p.level().getServer().getTickCount() + delay()));
        }
    }

    /** Selects the previous slot again when the player went back to the tool's slot. Public for the headless test. */
    public static void jumpBack(ServerPlayer p) {
        Choice o = OVERRIDES.get(p.getUUID());
        if (o == null || !o.jump) return;
        o.jump = false;
        if (p.getInventory().getSelectedSlot() != o.tool) return;
        OVERRIDES.remove(p.getUUID());
        // the tool left that slot (the player reorganised): forget about it
        if (!p.isAlive() || p.containerMenu != p.inventoryMenu || !p.getInventory().getItem(o.tool).is(o.item)) return;
        ItemStack before = p.getMainHandItem();
        select(p, o.back);
        if (p.getMainHandItem() != before) sync(p);
    }

    /** True while the player's own choice of slot is being respected (they have not stopped mining/attacking since). */
    private static boolean held(ServerPlayer p) {
        Choice o = OVERRIDES.get(p.getUUID());
        if (o == null) return false;
        long now = p.level().getServer().getTickCount();
        if (now >= o.holdUntil) return false;
        o.holdUntil = now + delay();
        return true;
    }

    private static int delay() {
        return Opts.integer(config(), "returnDelayTicks", 30, 1, 1200);
    }

    /** Lets the headless test pretend the player stopped for a while. */
    public static void release(ServerPlayer p) {
        Choice o = OVERRIDES.get(p.getUUID());
        if (o != null) o.holdUntil = 0;
    }

    /**
     * The tool belt wheel: puts the tool of tool slot {@code n} (0..4) in the main hand, EXCHANGING it with what is held, the same swap
     * AutoSwitch does but kept (the player chose it, so it is not undone later). A held item that cannot wait in a tool slot goes to a
     * free inventory slot instead; an empty tool slot takes the held tool away. Nothing is created or lost: every path is a move.
     * Needs the worn backpack, tool slots on, no window open. Returns whether anything moved.
     */
    public static boolean takeTool(ServerPlayer p, int n) {
        if (n < 0 || n >= BackpackLayout.TOOL_SLOTS || !Config.INSTANCE.toolSlot) return false;
        if (!p.isAlive() || p.isSpectator() || p.containerMenu != p.inventoryMenu || p.isUsingItem()) return false;
        ItemStack bag = WornBackpack.get(p);
        if (bag.isEmpty() || !BackpackData.isBackpack(bag)) return false;
        restore(p); // a pending AutoSwitch exchange is undone first, so the slots are what they look like
        finish(p);
        Inventory inv = p.getInventory();
        int hand = inv.getSelectedSlot();
        ItemStack before = inv.getItem(hand);
        ItemStack held = before;
        List<ItemStack> contents = BackpackData.read(bag);
        int slot = BackpackLayout.toolSlot(n);
        ItemStack tool = contents.get(slot);
        if (tool.isEmpty() && held.isEmpty()) return false;
        if (held.is(Items.TOTEM_OF_UNDYING) && tool.isEmpty()) return false; // a totem is never put away by accident
        boolean waits = held.isEmpty() || held.getCount() <= 1 && BackpackRules.canPlace(slot, held) && BackpackSize.fits(contents, slot, held); // a tool slot holds one
        if (!waits) {
            int free = inv.getFreeSlot();
            if (free < 0 || free >= Inventory.INVENTORY_SIZE || tool.isEmpty()) return false; // nowhere for the held item
            inv.setItem(free, held);
            contents.set(slot, ItemStack.EMPTY);
            inv.setItem(hand, tool);
        } else {
            contents.set(slot, held);
            inv.setItem(hand, tool);
        }
        BackpackData.write(bag, contents);
        sync(p);
        return true;
    }

    /**
     * The player object was replaced (leaving the End, respawn): whatever the old object remembers is dropped and a pending exchange is
     * undone on the NEW player. The old object must never touch the shared stacks: its inventory is a separate list, so undoing there
     * would copy the borrowed tool into the backpack while the new inventory still holds it, and lose what waited in the tool slot.
     */
    public static void replaced(ServerPlayer old, ServerPlayer fresh) {
        SESSIONS.remove(old.getUUID());
        OVERRIDES.remove(old.getUUID());
        restore(fresh);
    }

    /** Undoes a pending exchange without moving the hotbar selection (used right before the player touches the inventory). */
    public static void restore(ServerPlayer p) {
        ItemStack before = p.getMainHandItem();
        exchangeBack(p);
        if (p.getMainHandItem() != before) sync(p);
    }

    private static void exchangeBack(ServerPlayer p) {
        for (ItemStack bag : Backpacks.held(p)) {
            CompoundTag note = BackpackData.swap(bag);
            if (!note.isEmpty() && note.getStringOr("owner", "").equals(p.getUUID().toString())) exchangeBack(p, bag, note);
        }
    }

    private static void exchangeBack(ServerPlayer p, ItemStack bag, CompoundTag note) {
        int hand = note.getIntOr("hand", -1), tool = note.getIntOr("tool", -1);
        BackpackData.setSwap(bag, new CompoundTag());
        if (hand < 0 || hand >= Inventory.getSelectionSize() || !BackpackRules.isToolSlot(tool)) {
            LumenBackpacks.LOGGER.warn("Ignoring a broken AutoSwitch note on {}'s backpack", p.getGameProfile().name());
            return;
        }
        Inventory inv = p.getInventory();
        List<ItemStack> contents = BackpackData.read(bag);
        ItemStack waiting = contents.get(tool);
        Session s = SESSIONS.get(p.getUUID());
        int found = find(inv, hand, s == null ? ItemStack.EMPTY : s.borrowed, note.getStringOr("item", ""));
        if (found >= 0) {
            ItemStack borrowed = inv.getItem(found);
            contents.set(tool, borrowed.copy());
            int to = found != hand && inv.getItem(hand).isEmpty() ? hand : found;
            inv.setItem(found, ItemStack.EMPTY);
            inv.setItem(to, waiting);
        } else if (!waiting.isEmpty()) {
            // the tool is gone (broke, dropped, stored elsewhere): just give back what was in the hand
            int to = inv.getItem(hand).isEmpty() ? hand : inv.getFreeSlot();
            if (to < 0) return; // inventory full: it stays in the tool slot, where the player can take it
            contents.set(tool, ItemStack.EMPTY);
            inv.setItem(to, waiting);
        }
        BackpackData.write(bag, contents);
    }

    /** Where the borrowed tool is now: the hand it went to first, else anywhere in the inventory with the same look. -1 when gone. */
    private static int find(Inventory inv, int hand, ItemStack borrowed, String itemId) {
        ItemStack there = inv.getItem(hand);
        if (!there.isEmpty() && BuiltInRegistries.ITEM.getKey(there.getItem()).toString().equals(itemId)) return hand;
        if (borrowed.isEmpty()) return -1;
        ItemStack look = undamaged(borrowed);
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (!inv.getItem(i).isEmpty() && ItemStack.isSameItemSameComponents(undamaged(inv.getItem(i)), look)) return i;
        }
        return -1;
    }

    private static ItemStack undamaged(ItemStack s) {
        ItemStack c = s.copy();
        if (c.isDamageableItem()) c.setDamageValue(0);
        return c;
    }
}
