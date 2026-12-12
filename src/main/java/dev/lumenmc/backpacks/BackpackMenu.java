package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.ability.Ability;
import dev.lumenmc.backpacks.api.Upgrade;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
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
 * control row (classic): [look] [wear] [up] [TOOL] [TOOL] [TOOL] [upgrades] [down] [ender chest]
 * control row (five tools, see {@link BackpackView#MODE_ROW}): [look] [wear] [scroll] [TOOL x5] [upgrades]
 * </pre>
 * Page 2 is the filters page ({@link FilterPage}): the Save and Void switches, their white/black list mode and their ghost item slots. The
 * book opens the upgrades page (right click: the filters page, or left click when the server has no upgrades page).
 * The powers page (switches of the powers and the abilities) also has the straw bed button (top left, {@link StrawBeds}). The upgrades button swaps the storage rows for the upgrades page ({@link BackpackView}) in the same window, and back.
 * [TOOL] are real slots; the rest are vanilla filler items whose clicks the server turns into actions ({@link #clicked}).
 * Scroll position and page live only in this menu (never saved).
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
    private UiItems.Fill fill = new UiItems.Fill(0, 0, 0);
    private long fillAt = Long.MIN_VALUE;
    private int dataPct;

    public BackpackMenu(int id, Inventory inventory, OpenData data, StackContainer container, BackpackRef ref) {
        super(data.wide() ? MenuType.GENERIC_9x6 : typeFor(data.visibleRows() + 1), id, inventory, new BackpackView(container, data), data.visibleRows() + 1);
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

    /** The player's on/off switch of a power (off until they turn it on). */
    public boolean upgradeOn(Upgrade upgrade) {
        return Powers.isOn(container.owner(), upgrade.id());
    }


    /** 0 = storage rows, 1 = upgrades page. */
    public int page() {
        return view.page();
    }

    /** Switches page. Same rules as scrolling: a drag is cancelled, the cursor is untouched, the window is resent. */
    public boolean showPage(int page) {
        if (!view.setPage(page)) return false;
        sound(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, 1.0f);
        remapped();
        if (owner != null && data.wide()) WideUi.page(owner, containerId, page);
        return true;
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
        if (view.page() != 0 || !view.setScrollRow(row)) return false;
        remapped();
        return true;
    }

    /** A quiet sound only for the player of this window: what a button click did is heard, not just seen (both window kinds). */
    private void sound(net.minecraft.sounds.SoundEvent event, float pitch) {
        if (owner == null) return;
        owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(event), net.minecraft.sounds.SoundSource.PLAYERS,
                owner.getX(), owner.getY(), owner.getZ(), 0.5f, pitch, owner.getRandom().nextLong()));
    }

    private void click(boolean high) {
        sound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), high ? 1.3f : 0.8f);
    }

    private void remapped() {
        resetQuickCraft();
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
        refreshUi();
        if (owner != null && owner.containerMenu == this) broadcastFullState();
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

    /** Rebuilds the filler items when what they show changed (page, skin, worn, upgrades, switches). Cheap when nothing changed. */
    public void refreshUi() {
        ItemStack bag = container.owner();
        String lang = lang();
        Identifier skin = Skins.effective(BackpackData.skin(bag));
        if (skin == null) skin = LumenBackpacks.id("forest");
        boolean worn = ref instanceof BackpackRef.Worn;
        boolean ender = worn && owner != null && EnderChestPower.available(owner);
        fill = fill(bag);
        StringBuilder sig = new StringBuilder(lang).append('|').append(view.page()).append('|').append(view.scrollRow()).append('|')
                .append(skin).append('|').append(worn).append('|').append(ender)
                .append('|').append(Config.INSTANCE.strawBed.enabled).append(Config.INSTANCE.strawBed.requireHayBale)
                .append(Config.INSTANCE.workstations.craftingTable).append(Config.INSTANCE.workstations.stonecutter).append(Config.INSTANCE.workstations.furnace).append(BackpackData.hidden(bag));
        for (Upgrade u : Upgrade.values()) sig.append('|').append(upgradeOn(u)).append(PowerRegistry.isEnabled(u.id()));
        sig.append('|').append(ItemStack.hashItemAndComponents(container.getItem(BackpackLayout.ABILITY_SLOT)));
        for (Ability a : Ability.values()) sig.append(a.enabled());
        sig.append('|').append(BackpackData.tag(bag, BackpackFilters.KEY).hashCode()).append(Config.INSTANCE.overflow.enabled).append(Config.INSTANCE.voidItems.enabled);
        if (sig.toString().equals(uiSignature)) return;
        uiSignature = sig.toString();

        int first = view.scrollRow() + 1, shown = storage / BackpackLayout.COLUMNS, rows = total / BackpackLayout.COLUMNS;
        boolean paging = view.page() == 0;
        int mode = view.mode();
        int hop = hopTarget();
        for (int c = 0; c < BackpackLayout.COLUMNS; c++) {
            int at = storage + c;
            switch (BackpackView.cellAt(mode, c)) {
                case SKIN -> view.setFiller(at, UiItems.skin(lang, skin));
                case WEAR -> view.setFiller(at, UiItems.wear(lang, worn));
                case UP -> view.setFiller(at, UiItems.scroll(lang, true, paging && view.scrollRow() > 0, first, first + shown - 1, rows, fill));
                // with nothing to scroll the down button is the capacity read-out instead of a dead gray pane
                case DOWN -> view.setFiller(at, view.maxScroll() == 0 ? UiItems.info(lang, fill)
                        : UiItems.scroll(lang, false, paging && view.scrollRow() < view.maxScroll(), first, first + shown - 1, rows, fill));
                case SCROLL -> view.setFiller(at, view.maxScroll() == 0 ? UiItems.info(lang, fill)
                        : UiItems.scrollBoth(lang, paging, first, first + shown - 1, rows, fill));
                case TOOL -> view.setFiller(at, UiItems.disabled(lang));
                case UPGRADES -> view.setFiller(at, paging ? (data.powerSlot() ? UiItems.upgrades(lang) : UiItems.filters(lang))
                        : UiItems.back(lang, view.page(), mode == BackpackView.MODE_ROW && hop >= 0));
                // the ender slot: the ender chest when it can be opened, else a shortcut to the filters / the other page
                case ENDER -> view.setFiller(at, ender || hop < 0 ? UiItems.ender(lang, ender) : UiItems.otherPage(lang, hop));
            }
        }
        if (paging) return;

        for (int i = 0; i < storage; i++) view.setFiller(i, UiItems.pad(Items.STAINED_GLASS_PANE.gray()));
        if (view.page() == 2) {
            fillFilters(lang, bag);
            return;
        }
        view.setFiller(BackpackView.U_FILTERS, UiItems.filters(lang));
        view.setFiller(BackpackView.U_ABILITY_LABEL, UiItems.abilityLabel(lang, container.getItem(BackpackLayout.ABILITY_SLOT)));
        for (Upgrade u : Upgrade.values()) {
            view.setFiller(BackpackView.U_POWER + u.ordinal(), UiItems.powerToggle(lang, u, upgradeOn(u), !PowerRegistry.isEnabled(u.id())));
        }
        if (worn) view.setFiller(BackpackView.U_HIDE, UiItems.hide(lang, BackpackData.hidden(bag)));
        if (Config.INSTANCE.workstations.craftingTable) view.setFiller(BackpackView.U_CRAFT, UiItems.craftingTable(lang));
        if (Config.INSTANCE.workstations.stonecutter) view.setFiller(BackpackView.U_STONE, UiItems.stonecutter(lang));
        if (Config.INSTANCE.workstations.furnace) view.setFiller(BackpackView.U_FURNACE, UiItems.furnace(lang));
        if (Config.INSTANCE.strawBed.enabled) view.setFiller(BackpackView.U_BED, UiItems.strawBed(lang, Config.INSTANCE.strawBed.requireHayBale));
        if (mode == BackpackView.MODE_ROW) view.setFiller(BackpackView.U_ENDER, UiItems.ender(lang, ender));
    }

    /** Page the otherwise unused ender slot jumps to: filters from storage and upgrades, upgrades from filters (-1: none). */
    private int hopTarget() {
        return view.page() == 2 ? (data.powerSlot() ? 1 : -1) : 2;
    }

    /** Free storage slots and the share in use (slots, or the share of the network cap when that is fuller). The byte count is re-measured at most twice a second. */
    private UiItems.Fill fill(ItemStack bag) {
        int free = 0;
        var items = container.getItems();
        for (int i = 0; i < total && i < items.size(); i++) if (items.get(i).isEmpty()) free++;
        long now = owner == null ? 0 : owner.level().getGameTime();
        if (owner != null && (now - fillAt >= 10 || now < fillAt)) {
            fillAt = now;
            dataPct = (int) Math.min(100, BackpackSize.total(items) * 100 / BackpackSize.MAX_BYTES);
        }
        int slotsPct = total == 0 ? 0 : (total - free) * 100 / total;
        return new UiItems.Fill(free, total, Math.max(slotsPct, dataPct));
    }

    private void fillFilters(String lang, ItemStack bag) {
        int rows = storage / BackpackLayout.COLUMNS;
        for (BackpackFilters.Fn f : BackpackFilters.Fn.values()) {
            boolean serverOff = f == BackpackFilters.Fn.SAVE ? !Config.INSTANCE.overflow.enabled : !Config.INSTANCE.voidItems.enabled;
            var ids = BackpackFilters.items(bag, f);
            view.setFiller(FilterPage.toggleSlot(f, rows), UiItems.fnSwitch(lang, f, BackpackFilters.on(bag, f), serverOff, ids.isEmpty()));
            view.setFiller(FilterPage.modeSlot(f, rows), UiItems.fnMode(lang, f, BackpackFilters.white(bag, f)));
            for (int i = 0; i < FilterPage.capacity(rows); i++) {
                var item = i < ids.size() ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(ids.get(i)) : java.util.Optional.<net.minecraft.world.item.Item>empty();
                view.setFiller(FilterPage.ghostSlot(f, rows, i), item.isPresent() ? UiItems.ghost(lang, item.get()) : UiItems.ghostEmpty(lang));
            }
        }
    }

    /** A click on the filters page: the switches, the list modes and the ghost slots (the item on the cursor is never taken). */
    private void filterAction(int slot, int button, ContainerInput input) {
        FilterPage.Cell c = FilterPage.at(slot, storage / BackpackLayout.COLUMNS);
        if (c == null) return;
        switch (c.kind()) {
            case TOGGLE -> {
                if (BackpackAccess.toggleFilter(owner, c.fn())) click(BackpackFilters.on(container.owner(), c.fn()));
            }
            case MODE -> {
                if (BackpackAccess.toggleFilterMode(owner, c.fn())) click(BackpackFilters.white(container.owner(), c.fn()));
            }
            case GHOST -> {
                ItemStack held = getCarried();
                if (held.isEmpty() || ModItems.isUiFiller(held)) {
                    BackpackFilters.remove(container.owner(), c.fn(), c.index());
                    click(false);
                } else if (!BackpackData.isBackpack(held)) {
                    BackpackFilters.put(container.owner(), c.fn(), c.index(), held.getItem(), FilterPage.capacity(storage / BackpackLayout.COLUMNS));
                    click(true);
                }
            }
        }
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

    /** Clicks on filler items run an action on the server; nothing is ever picked up from them. */
    @Override
    public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
        boolean inView = slotIndex >= 0 && slotIndex < view.getContainerSize();
        if (inView && view.backingIndex(slotIndex) < 0 && input != ContainerInput.QUICK_CRAFT) {
            if (owner != null && player == owner && (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)) action(slotIndex, button, input);
            if (owner != null && owner.containerMenu == this) {
                refreshUi();
                broadcastFullState(); // the client guessed a pick-up; tell it what really happened
            }
            return;
        }
        if (input == ContainerInput.PICKUP && inView) {
            int b = view.backingIndex(slotIndex);
            if (b >= 0 && !getCarried().isEmpty() && !BackpackSize.fits(container.getItems(), b, getCarried())) tooHeavy();
        }
        super.clicked(slotIndex, button, input, player);
        if (ModItems.isUiFiller(getCarried())) setCarried(ItemStack.EMPTY);
    }

    private void tooHeavy() {
        if (owner != null) BackpackAccess.msg(owner, "lumenbackpacks.msg.too_heavy");
    }

    private void action(int slot, int button, ContainerInput input) {
        if (slot < storage) {
            if (view.page() == 2) {
                filterAction(slot, button, input);
                return;
            }
            if (view.page() == 1 && slot == BackpackView.U_FILTERS) {
                showPage(2);
                return;
            }
            int u = slot - BackpackView.U_POWER;
            if (view.page() == 1 && u >= 0 && u < Upgrade.values().length) {
                if (BackpackAccess.toggleUpgrade(owner, Upgrade.values()[u])) click(upgradeOn(Upgrade.values()[u]));
                else sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f); // the server turned it off
            }
            else if (view.page() == 1 && slot == BackpackView.U_ENDER && view.mode() == BackpackView.MODE_ROW) {
                if (worn() && owner != null && EnderChestPower.available(owner)) BackpackAccess.powerAction(owner, BackpackAccess.POWER_ENDER);
            }
            else if (view.page() == 1 && slot == BackpackView.U_CRAFT && Config.INSTANCE.workstations.craftingTable) {
                if (owner != null) Workstations.openCrafting(owner);
            }
            else if (view.page() == 1 && slot == BackpackView.U_STONE && Config.INSTANCE.workstations.stonecutter) {
                if (owner != null) Workstations.openStonecutter(owner);
            }
            else if (view.page() == 1 && slot == BackpackView.U_HIDE && worn()) {
                BackpackAccess.toggleHidden(owner);
            }
            else if (view.page() == 1 && slot == BackpackView.U_FURNACE && Config.INSTANCE.workstations.furnace) {
                if (owner != null) PortableFurnaces.open(owner, container.owner());
            }
            else if (view.page() == 1 && slot == BackpackView.U_BED && Config.INSTANCE.strawBed.enabled) {
                if (StrawBeds.deploy(owner, container) == StrawBeds.Result.OK) owner.closeContainer();
            }
            return;
        }
        switch (BackpackView.cellAt(view.mode(), slot - storage)) {
            case SKIN -> {
                BackpackAccess.look(owner, button == 1 ? -1 : 1);
                click(button != 1);
            }
            case WEAR -> {
                if (BackpackAccess.toggleWear(owner)) sound(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0f);
            }
            case UP -> {
                if (scrollBy(-step(button, input))) click(true);
            }
            case DOWN -> {
                if (scrollBy(step(button, input))) click(false);
            }
            case SCROLL -> { // left click = down, right click = up
                if (scrollBy((button == 1 ? -1 : 1) * (input == ContainerInput.QUICK_MOVE ? BackpackLayout.STORAGE_MAX : 1))) click(button != 1);
            }
            case UPGRADES -> {
                if (view.page() != 0) {
                    if (view.mode() == BackpackView.MODE_ROW && button == 1 && hopTarget() >= 0) showPage(hopTarget());
                    else showPage(0);
                } else showPage(data.powerSlot() && button != 1 ? 1 : 2); // right click: filters
            }
            case ENDER -> {
                if (worn() && owner != null && EnderChestPower.available(owner) || hopTarget() < 0) BackpackAccess.powerAction(owner, BackpackAccess.POWER_ENDER);
                else showPage(hopTarget());
            }
            default -> {}
        }
    }

    private boolean worn() {
        return ref instanceof BackpackRef.Worn;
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
            // vanilla items: only on the upgrades page, or storing food would fill the ability slot by itself. Returning EMPTY stops
            // vanilla from calling again, so the rest of the stack stays in the inventory.
            if (view.page() == 1 && Ability.of(stack) != null && container.getItem(BackpackLayout.ABILITY_SLOT).isEmpty()
                    && BackpackSize.fits(container.getItems(), BackpackLayout.ABILITY_SLOT, stack)) {
                container.setItem(BackpackLayout.ABILITY_SLOT, stack.split(1));
                if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
                else slot.setChanged();
                return ItemStack.EMPTY;
            }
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

    /** A slot of the view: storage, tool, upgrade (real) or a filler (inert). Reports the backpack's own layout index. */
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

        /** The layout index (storage, tools, upgrades); fillers report a number past the layout so nobody mistakes them for storage. */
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
