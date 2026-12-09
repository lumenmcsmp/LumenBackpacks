package dev.lumenmc.backpacks.client;

import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;

/**
 * The client half of the wide backpack window: a chest menu with the same slot count as the server's, whose slots sit where
 * {@link WideLayout} says. Slots a page does not use are inactive (hidden, not clickable). Only built for a window the server announced.
 */
final class WideMenu extends ChestMenu {
    /** Read by {@link #addSlot} while the super constructor builds the slots (the fields of this class do not exist yet). */
    private static WideLayout building;

    /** Sprite names of the empty tool slots, in tool order. */
    static final String[] TOOL_ICONS = {"pickaxe", "axe", "shovel", "hoe", "sword"};

    private WideLayout layout;

    private WideMenu(int id, Inventory inventory, int rows, WideLayout layout) {
        super(MenuType.GENERIC_9x6, id, inventory, new SimpleContainer(rows * 9), rows);
        this.layout = layout;
    }

    static WideMenu create(int id, Inventory inventory, int rows, WideLayout layout) {
        building = layout;
        try {
            return new WideMenu(id, inventory, rows, layout);
        } finally {
            building = null;
        }
    }

    private static final class WideSlot extends Slot {
        private final boolean active;
        private final Identifier icon;

        WideSlot(Container container, int slot, WideLayout.Pos pos, int tool) {
            super(container, slot, pos.x(), pos.y());
            this.active = pos.active();
            this.icon = tool < 0 ? null : Identifier.withDefaultNamespace("container/slot/" + TOOL_ICONS[tool]);
        }

        /** The faint tool icon an empty tool slot shows (vanilla's smithing sprites), so the five tool slots are told apart. */
        @Override
        public Identifier getNoItemIcon() {
            return icon;
        }

        @Override
        public boolean isActive() {
            return active;
        }
    }

    @Override
    protected Slot addSlot(Slot slot) {
        WideLayout l = building;
        if (l == null) return super.addSlot(slot);
        return super.addSlot(new WideSlot(slot.container, slot.getContainerSlot(), l.of(slots.size()), l.toolAt(slots.size())));
    }

    WideLayout layout() {
        return layout;
    }

    /** Lays the slots out for another page (swaps the slot objects; the items live in the containers, so nothing moves). */
    void showPage(int page) {
        relayout(layout.withPage(page));
    }

    /** Scrolls the visible rows of the storage page (client only; the menu and its items are untouched). */
    boolean scrollRows(int delta) {
        WideLayout next = layout.withScroll(layout.scroll() + delta);
        if (layout.page() != 0 || next.scroll() == layout.scroll()) return false;
        relayout(next);
        return true;
    }

    private void relayout(WideLayout next) {
        layout = next;
        for (int i = 0; i < slots.size(); i++) {
            Slot old = slots.get(i);
            Slot fresh = new WideSlot(old.container, old.getContainerSlot(), layout.of(i), layout.toolAt(i));
            fresh.index = old.index;
            slots.set(i, fresh);
        }
    }
}
