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
 * The backpack window. It is a vanilla {@link ChestMenu} (type {@code generic_9xN}), so any client can show it. Layout: up to five
 * storage rows, then one control row, then the player's inventory. Menu slot order: visible storage {@code 0..n-1}, control row
 * {@code n..n+8}, player 36 slots, where n = {@link #visibleStorageSlots()}. A backpack bigger than that scrolls: the visible slots are
 * a window over {@link #totalStorageSlots()} real slots (see {@link #scrollBy}); everything a click does acts on the real slot shown.
 * <pre>
 * control row: [look] [wear] [up] [rows X-Y of Z] [down] [TOOL] [POWER] [power on/off] [ender chest]
 * </pre>
 * [TOOL] and [POWER] are real slots; the rest are vanilla filler items whose clicks the server turns into actions ({@link #clicked}).
 * Scroll state lives only in this menu (never saved).
 */
public class BackpackMenu extends ChestMenu {
    private final OpenData data;
    private final StackContainer container;
    private final @Nullable BackpackRef ref;
    private final @Nullable ServerPlayer owner;
    private final BackpackView view;
    private final int storage;
    private final int total;
    private String uiSignature = "";
    private long scrollWindowStart = -1000;
    private int scrollsInWindow;

    public BackpackMenu(int id, Inventory inventory, OpenData data, StackContainer container, BackpackRef ref) {
        super(typeFor(data.visibleRows() + 1), id, inventory, new BackpackView(container, data), data.visibleRows() + 1);
        this.data = data;
        this.container = container;
        this.ref = ref;
        this.owner = inventory.player instanceof ServerPlayer sp ? sp : null;
        this.view = (BackpackView) getContainer();
        this.storage = data.visibleStorageSlots();
        this.total = data.totalStorageSlots();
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

    /** Storage slots the window shows at once: menu slots {@code 0..n-1}. Same as {@link #visibleStorageSlots()}. */
    public int storageSlots() {
        return storage;
    }

    /** Storage slots shown by the window right now (menu slots {@code 0..n-1}); the control row starts at this index. */
    public int visibleStorageSlots() {
        return storage;
    }

    /** All storage slots the backpack holds (27, 54, 81 or 108), shown or not. This is what the container API sees. */
    public int totalStorageSlots() {
        return total;
    }

    /** First storage row shown (0 = top). */
    public int scrollRow() {
        return view.scrollRow();
    }

    public int maxScroll() {
        return view.maxScroll();
    }

    /**
     * Scrolls the window by whole rows (clamped; negative = up). The menu slots then map to other real slots, so any drag in progress
     * is cancelled, the filler items are rebuilt and the whole window is resent. The cursor item is untouched (it belongs to the
     * player, not to a slot), so nothing is lost or duplicated. Returns whether the window moved.
     */
    public boolean scrollBy(int rows) {
        return scrollTo(view.scrollRow() + rows);
    }

    public boolean scrollTo(int row) {
        int before = view.scrollRow();
        if (!view.setScrollRow(row)) return false;
        if (before == view.scrollRow()) return false;
        resetQuickCraft();
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
        refreshUi();
        if (owner != null && owner.containerMenu == this) broadcastFullState();
        return true;
    }

    /**
     * A scroll request from the client mod (wheel). Validated here: this very menu is open for the player, the delta is one row, and at
     * most 20 requests per second are honoured.
     */
    public boolean handleWheel(ServerPlayer player, int containerId, int delta) {
        if (player != owner || owner.containerMenu != this || containerId != this.containerId) return false;
        if (delta != 1 && delta != -1) return false;
        long now = owner.level().getGameTime();
        if (now - scrollWindowStart >= 20 || now < scrollWindowStart) {
            scrollWindowStart = now;
            scrollsInWindow = 0;
        }
        if (++scrollsInWindow > 20) return false;
        return scrollBy(delta);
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
        String sig = lang + "|" + view.scrollRow() + "|" + skin + "|" + worn + "|" + on + "|" + ender + "|" + net.minecraft.world.item.ItemStack.hashItemAndComponents(power);
        if (sig.equals(uiSignature)) return;
        uiSignature = sig;
        view.setFiller(BackpackView.C_SKIN, UiItems.skin(lang, skin));
        view.setFiller(BackpackView.C_WEAR, UiItems.wear(lang, worn));
        view.setFiller(BackpackView.C_TOOL, UiItems.disabled(lang));
        view.setFiller(BackpackView.C_POWER, UiItems.disabled(lang));
        view.setFiller(BackpackView.C_ONOFF, UiItems.switchItem(lang, power, on));
        view.setFiller(BackpackView.C_ENDER, UiItems.ender(lang, ender));
        int first = view.scrollRow() + 1, shown = storage / BackpackLayout.COLUMNS, rows = total / BackpackLayout.COLUMNS;
        view.setFiller(BackpackView.C_UP, UiItems.scroll(lang, true, view.scrollRow() > 0));
        view.setFiller(BackpackView.C_DOWN, UiItems.scroll(lang, false, view.scrollRow() < view.maxScroll()));
        view.setFiller(BackpackView.C_INFO, UiItems.rows(lang, first, first + shown - 1, rows));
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
            if (owner != null && player == owner && (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)) action(c, button, input);
            if (owner != null && owner.containerMenu == this) {
                refreshUi();
                broadcastFullState(); // the client guessed a pick-up; tell it what really happened
            }
            return;
        }
        if (input == ContainerInput.PICKUP && slotIndex >= 0 && slotIndex < storage + BackpackLayout.COLUMNS) {
            int b = view.backingIndex(slotIndex);
            if (b >= 0 && !getCarried().isEmpty() && !BackpackSize.fits(container.getItems(), b, getCarried())) tooHeavy();
        }
        super.clicked(slotIndex, button, input, player);
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
    }

    private void tooHeavy() {
        if (owner != null) BackpackAccess.msg(owner, "lumenbackpacks.msg.too_heavy");
    }

    private void action(int control, int button, ContainerInput input) {
        switch (control) {
            case BackpackView.C_SKIN -> BackpackAccess.cycleSkin(owner, button == 1 ? -1 : 1);
            case BackpackView.C_WEAR -> BackpackAccess.toggleWear(owner);
            case BackpackView.C_UP -> scrollBy(-step(button, input));
            case BackpackView.C_DOWN -> scrollBy(step(button, input));
            case BackpackView.C_ONOFF -> {
                if (!powerItem().isEmpty()) BackpackAccess.powerAction(owner, BackpackAccess.POWER_TOGGLE);
            }
            case BackpackView.C_ENDER -> BackpackAccess.powerAction(owner, BackpackAccess.POWER_ENDER);
            default -> {}
        }
    }

    /** Left click = one row, right click = a page, Shift = the very end. */
    private int step(int button, ContainerInput input) {
        if (input == ContainerInput.QUICK_MOVE) return BackpackLayout.STORAGE_MAX;
        return button == 1 ? storage / BackpackLayout.COLUMNS : 1;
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
            if (!stack.isEmpty()) insertIntoStorage(stack);
            if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    /**
     * Shift-click into the backpack: fills the WHOLE storage (hidden rows too), merging into existing stacks first, then empty slots.
     * Changes {@code stack} in place (what is left stays in it). Every change is written through.
     */
    private void insertIntoStorage(ItemStack stack) {
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int i = 0; i < total && !stack.isEmpty(); i++) {
                if (!BackpackRules.canPlace(i, stack)) return;
                ItemStack in = container.getItem(i);
                if (pass == 0) {
                    if (in.isEmpty() || !ItemStack.isSameItemSameComponents(in, stack)) continue;
                    int room = Math.min(in.getMaxStackSize(), container.getMaxStackSize()) - in.getCount();
                    if (room <= 0) continue;
                    int moved = Math.min(room, stack.getCount());
                    in.grow(moved);
                    stack.shrink(moved);
                    container.setChanged();
                } else if (in.isEmpty()) {
                    if (!BackpackSize.fits(container.getItems(), i, stack)) {
                        tooHeavy();
                        return;
                    }
                    int moved = Math.min(stack.getCount(), Math.min(stack.getMaxStackSize(), container.getMaxStackSize()));
                    container.setItem(i, stack.split(moved));
                }
            }
        }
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
        private final BackpackView view;
        private final int viewIndex;

        ViewSlot(BackpackView view, int index, int x, int y) {
            super(view, index, x, y);
            this.view = view;
            this.viewIndex = index;
        }

        /** The real layout index behind this slot right now (it changes when the window scrolls), or -1 for a filler. */
        private int backing() {
            return view.backingIndex(viewIndex);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            int b = backing();
            return b >= 0 && BackpackRules.canPlace(b, stack) && BackpackSize.fits(view.contents(), b, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return backing() >= 0;
        }

        @Override
        public int getMaxStackSize() {
            return backing() >= BackpackLayout.STORAGE_MAX ? 1 : super.getMaxStackSize();
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(getMaxStackSize(), stack.getMaxStackSize());
        }

        /** The layout index (storage 0.., power, tool); fillers report a number past the layout so nobody mistakes them for storage. */
        @Override
        public int getContainerSlot() {
            int b = backing();
            return b >= 0 ? b : 1000 + viewIndex;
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
