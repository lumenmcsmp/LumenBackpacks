package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.BackpackPower;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.PowerState;
import dev.lumenmc.backpacks.power.Powers;
import dev.lumenmc.backpacks.skin.Skins;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The backpack window. It is a vanilla {@link ChestMenu} (type {@code generic_9xN}), so any client can show it. Layout: the storage rows,
 * then one control row, then the player's inventory. Menu slot order: storage {@code 0..n-1}, control row {@code n..n+8}, player 36 slots.
 * <pre>
 * control row: [look] [wear/take off] [tool label] [TOOL] [power label] [POWER] [power on/off] [ender chest] [-]
 * </pre>
 * [TOOL] and [POWER] are real slots; the rest are vanilla filler items whose clicks the server turns into actions ({@link #clicked}).
 */
public class BackpackMenu extends ChestMenu {
    private final OpenData data;
    private final StackContainer container;
    private final @Nullable BackpackRef ref;
    private final @Nullable ServerPlayer owner;
    private final BackpackView view;
    private final int storage;
    private String uiSignature = "";

    public BackpackMenu(int id, Inventory inventory, OpenData data, StackContainer container, BackpackRef ref) {
        super(typeFor(data.rows() + 1), id, inventory, new BackpackView(container, data), data.rows() + 1);
        this.data = data;
        this.container = container;
        this.ref = ref;
        this.owner = inventory.player instanceof ServerPlayer sp ? sp : null;
        this.view = (BackpackView) getContainer();
        this.storage = data.storageSlots();
        refreshUi();
    }

    private static MenuType<ChestMenu> typeFor(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    /** ChestMenu builds plain slots in its constructor; swap each one for the slot with this window's rules. */
    @Override
    protected Slot addSlot(Slot slot) {
        if (slot.container instanceof BackpackView v) slot = new ViewSlot(v, slot.getContainerSlot(), slot.x, slot.y);
        else if (slot.container instanceof Inventory) slot = new PlayerSlot(this, slot.container, slot.getContainerSlot(), slot.x, slot.y);
        return super.addSlot(slot);
    }

    // ---- state ----

    /** The item in the power slot (empty when there is none or the slot is hidden). */
    public ItemStack powerItem() {
        return data.powerSlot() ? container.getItem(BackpackLayout.POWER_SLOT) : ItemStack.EMPTY;
    }

    /** The player's on/off switch for the power in the slot (true when none). */
    public boolean powerOn() {
        BackpackPower power = PowerRegistry.forItem(BackpackData.powerItem(container.owner()));
        return power == null || new PowerState(container.owner(), power.id()).getBoolean(Powers.ENABLED, true);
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

    /** First menu slot of the control row. */
    public int controlStart() {
        return storage;
    }

    /** The server container behind this menu (the backpack's own storage). */
    public StackContainer serverContainer() {
        return container;
    }

    public @Nullable BackpackRef ref() {
        return ref;
    }

    public BackpackView view() {
        return view;
    }

    private String lang() {
        return owner == null ? "en_us" : owner.clientInformation().language();
    }

    /** Rebuilds the filler items when what they show changed (skin, worn, power, switch). Cheap when nothing changed. */
    public void refreshUi() {
        ItemStack bag = container.owner();
        String lang = lang();
        Identifier skin = Skins.effective(BackpackData.skin(bag));
        if (skin == null) skin = LumenBackpacks.id("forest");
        boolean worn = ref instanceof BackpackRef.Worn;
        ItemStack power = powerItem();
        boolean on = powerOn();
        BackpackPower p = PowerRegistry.forItem(BackpackData.powerItem(bag));
        boolean ender = p != null && p.id().equals(EnderChestPower.ID) && worn && owner != null && EnderChestPower.available(owner);
        String sig = lang + "|" + skin + "|" + worn + "|" + on + "|" + ender + "|" + net.minecraft.world.item.ItemStack.hashItemAndComponents(power);
        if (sig.equals(uiSignature)) return;
        uiSignature = sig;
        view.setFiller(BackpackView.C_SKIN, UiItems.skin(lang, skin));
        view.setFiller(BackpackView.C_WEAR, UiItems.wear(lang, worn));
        view.setFiller(BackpackView.C_TOOL_LABEL, UiItems.toolLabel(lang));
        view.setFiller(BackpackView.C_POWER_LABEL, UiItems.powerLabel(lang));
        view.setFiller(BackpackView.C_TOOL, UiItems.disabled(lang));
        view.setFiller(BackpackView.C_POWER, UiItems.disabled(lang));
        view.setFiller(BackpackView.C_ONOFF, UiItems.switchItem(lang, power, on));
        view.setFiller(BackpackView.C_ENDER, UiItems.ender(lang, ender));
        view.setFiller(BackpackView.C_INFO, UiItems.pad(Items.STAINED_GLASS_PANE.gray()));
    }

    @Override
    public void broadcastChanges() {
        refreshUi();
        super.broadcastChanges();
    }

    @Override
    public void broadcastFullState() {
        refreshUi();
        super.broadcastFullState();
    }

    // ---- clicks ----

    /** Clicks on the control row's filler items run an action on the server; nothing is ever picked up from them. */
    @Override
    public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
        int c = slotIndex - storage;
        if (c >= 0 && c < BackpackLayout.COLUMNS && view.backingIndex(slotIndex) < 0 && input != ContainerInput.QUICK_CRAFT) {
            if (owner != null && player == owner && (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)) action(c, button);
            if (owner != null && owner.containerMenu == this) {
                refreshUi();
                broadcastFullState(); // the client guessed a pick-up; tell it what really happened
            }
            return;
        }
        super.clicked(slotIndex, button, input, player);
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
    }

    private void action(int control, int button) {
        switch (control) {
            case BackpackView.C_SKIN -> BackpackAccess.cycleSkin(owner, button == 1 ? -1 : 1);
            case BackpackView.C_WEAR -> BackpackAccess.toggleWear(owner);
            case BackpackView.C_ONOFF -> {
                if (!powerItem().isEmpty()) BackpackAccess.powerAction(owner, BackpackAccess.POWER_TOGGLE);
            }
            case BackpackView.C_ENDER -> BackpackAccess.powerAction(owner, BackpackAccess.POWER_ENDER);
            default -> {}
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (ref == null || owner == null) return true;
        ItemStack live = ref.get(owner);
        return !live.isEmpty() && live == container.owner() && player.isAlive();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int controlEnd = storage + BackpackLayout.COLUMNS;
        if (index < controlEnd) {
            if (!moveItemStackTo(stack, controlEnd, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (data.powerSlot() && PowerRegistry.isPowerItem(stack)) moveItemStackTo(stack, storage + BackpackView.C_POWER, storage + BackpackView.C_POWER + 1, false);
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
        container.save();
        // a filler item must never survive outside the window (creative clone, a bug): sweep the cursor and the inventory
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (ModItems.isUiFiller(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
    }

    public boolean isLockedSlot(Slot slot) {
        return slot instanceof PlayerSlot p && p.locked();
    }

    // ---- slots ----

    /** A slot of the view: storage, tool/power (real) or a filler (inert). Reports the backpack's own layout index. */
    private static final class ViewSlot extends Slot {
        private final int backing;
        private final int viewIndex;

        ViewSlot(BackpackView view, int index, int x, int y) {
            super(view, index, x, y);
            this.viewIndex = index;
            this.backing = view.backingIndex(index);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return backing >= 0 && BackpackRules.canPlace(backing, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return backing >= 0;
        }

        @Override
        public int getMaxStackSize() {
            return backing >= BackpackLayout.STORAGE_MAX ? 1 : super.getMaxStackSize();
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(getMaxStackSize(), stack.getMaxStackSize());
        }

        /** The layout index (storage 0.., power, tool); fillers report a number past the layout so nobody mistakes them for storage. */
        @Override
        public int getContainerSlot() {
            return backing >= 0 ? backing : 1000 + viewIndex;
        }
    }

    /** A player inventory slot; the one holding the open backpack is frozen. */
    private static final class PlayerSlot extends Slot {
        private final BackpackMenu menu;

        PlayerSlot(BackpackMenu menu, Container container, int index, int x, int y) {
            super(container, index, x, y);
            this.menu = menu;
        }

        boolean locked() {
            return menu.data != null && getContainerSlot() == menu.data.lockedSlot();
        }

        @Override
        public boolean mayPickup(Player player) {
            return !locked();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !locked();
        }
    }
}
