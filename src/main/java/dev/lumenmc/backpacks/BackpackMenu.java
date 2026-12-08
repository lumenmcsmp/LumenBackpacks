package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.BackpackPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.PowerState;
import dev.lumenmc.backpacks.power.Powers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The backpack window: storage rows, an optional power slot and tool slot, then the player's inventory.
 * Menu slot order: storage (0..n-1), power (n), tool (n+1), then the 36 player slots.
 */
public class BackpackMenu extends AbstractContainerMenu {
    private static final int HEADER = 20;

    private final OpenData data;
    private final Container container;
    private final @Nullable BackpackRef ref;
    private final @Nullable ServerPlayer owner;
    private final int storage;
    private final int extras;
    private final int playerStart;
    private final DataSlot powerOn;
    private int powerSlotIndex = -1;

    /** Client side: a plain container the server fills in. */
    public BackpackMenu(int id, Inventory inventory, OpenData data) {
        this(id, inventory, data, new SimpleContainer(BackpackLayout.TOTAL), null, null);
    }

    /** Server side: the container writes through to the backpack stack on every change. */
    public BackpackMenu(int id, Inventory inventory, OpenData data, StackContainer container, BackpackRef ref) {
        this(id, inventory, data, container, ref, inventory.player instanceof ServerPlayer sp ? sp : null);
    }

    private BackpackMenu(int id, Inventory inventory, OpenData data, Container container, @Nullable BackpackRef ref, @Nullable ServerPlayer owner) {
        super(ModMenus.BACKPACK, id);
        this.data = data;
        this.container = container;
        this.ref = ref;
        this.owner = owner;
        this.storage = data.storageSlots();
        for (int i = 0; i < storage; i++) {
            addSlot(new BackpackSlot(container, i, 8 + (i % 9) * 18, HEADER + 18 + (i / 9) * 18));
        }
        int extra = 0;
        if (data.toolSlot()) { addSlot(new BackpackSlot(container, BackpackLayout.TOOL_SLOT, 134, HEADER - 1)); extra++; }
        if (data.powerSlot()) { powerSlotIndex = slots.size(); addSlot(new BackpackSlot(container, BackpackLayout.POWER_SLOT, 152, HEADER - 1)); extra++; }
        this.extras = extra;
        // the window's on/off button shows the player's switch for the power in the slot; the server computes it, vanilla syncs it
        this.powerOn = container instanceof StackContainer sc ? new DataSlot() {
            @Override
            public int get() {
                BackpackPower power = PowerRegistry.forItem(BackpackData.powerItem(sc.owner()));
                return power == null || new PowerState(sc.owner(), power.id()).getBoolean(Powers.ENABLED, true) ? 1 : 0;
            }

            @Override
            public void set(int value) {}
        } : DataSlot.standalone();
        addDataSlot(powerOn);
        this.playerStart = slots.size();
        int top = HEADER + 18 + data.rows() * 18 + 13;
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            int idx = col + row * 9 + 9;
            addSlot(new PlayerSlot(inventory, idx, 8 + col * 18, top + row * 18, idx == data.lockedSlot()));
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new PlayerSlot(inventory, col, 8 + col * 18, top + 58, col == data.lockedSlot()));
        }
    }

    /** The item in the power slot (empty when there is none or the slot is hidden). */
    public ItemStack powerItem() {
        return powerSlotIndex < 0 ? ItemStack.EMPTY : slots.get(powerSlotIndex).getItem();
    }

    /** The player's on/off switch for the power in the slot (true when none). */
    public boolean powerOn() {
        return powerOn.get() != 0;
    }

    public OpenData data() {
        return data;
    }

    public Container container() {
        return container;
    }

    public int storageSlots() {
        return storage;
    }

    /** The server container behind this menu, or null on the client. */
    public @Nullable StackContainer serverContainer() {
        return container instanceof StackContainer sc ? sc : null;
    }

    public @Nullable BackpackRef ref() {
        return ref;
    }

    /** Where the player's inventory starts in the menu slot list (for the screen's layout). */
    public int imageHeight() {
        return HEADER + 18 + data.rows() * 18 + 13 + 58 + 24;
    }

    @Override
    public boolean stillValid(Player player) {
        if (ref == null || owner == null) return true;
        ItemStack live = ref.get(owner);
        StackContainer sc = serverContainer();
        return sc != null && !live.isEmpty() && live == sc.owner() && player.isAlive();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int backpackEnd = storage + extras;
        if (index < backpackEnd) {
            if (!moveItemStackTo(stack, playerStart, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (data.powerSlot() && PowerRegistry.isPowerItem(stack)) moveItemStackTo(stack, backpackEnd - 1, backpackEnd, false);
            if (!stack.isEmpty()) moveItemStackTo(stack, 0, storage, false);
            if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (container instanceof StackContainer sc) sc.save();
    }

    /** A slot of the backpack's own contents. */
    private static final class BackpackSlot extends Slot {
        BackpackSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return BackpackRules.canPlace(getContainerSlot(), stack);
        }

        @Override
        public int getMaxStackSize() {
            return getContainerSlot() >= BackpackLayout.STORAGE_MAX ? 1 : super.getMaxStackSize();
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(getMaxStackSize(), stack.getMaxStackSize());
        }
    }

    /** A player inventory slot; the one holding the open backpack is frozen. */
    private static final class PlayerSlot extends Slot {
        private final boolean locked;

        PlayerSlot(Container container, int index, int x, int y, boolean locked) {
            super(container, index, x, y);
            this.locked = locked;
        }

        @Override
        public boolean mayPickup(Player player) {
            return !locked;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !locked;
        }

        public boolean isLocked() {
            return locked;
        }
    }

    public boolean isLockedSlot(Slot slot) {
        return slot instanceof PlayerSlot p && p.isLocked();
    }
}
