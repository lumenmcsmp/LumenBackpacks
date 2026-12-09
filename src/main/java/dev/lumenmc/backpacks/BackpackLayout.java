package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * Slot layout of the backpack's saved contents (the vanilla {@code minecraft:container} component, 118 slots used). Layout 3:
 * <ul>
 * <li>{@code 0..107} storage ({@link #STORAGE_MAX}). How many of them a backpack really has is its <b>effective size</b>: 27, 54, 81
 * or 108 ({@link #effectiveSize});</li>
 * <li>{@code 108} retired (the single power slot of layout 2): empty, except for the odd item nothing else could take;</li>
 * <li>{@code 109..111} the three tool slots;</li>
 * <li>{@code 112..116} the five upgrade slots, one per {@code api.Upgrade};</li>
 * <li>{@code 117} the ability slot: one vanilla item that gives its {@code ability.Ability} while the backpack is worn.</li>
 * </ul>
 * The indexes are fixed, so growing the storage never moves anything.
 * The chest window shows at most {@link #VISIBLE_ROWS} storage rows (+ one control row); the rest is reached by scrolling. In this code
 * "visible" always means what the window shows now, "total"/"effective" means what the backpack holds.
 * Layout 1 (0.1 - 0.3, power/tool at 45/46) and layout 2 (0.4, power at 108) are converted by {@link BackpackData#read}.
 */
public final class BackpackLayout {
    public static final int COLUMNS = 9;
    /** Storage sizes are multiples of this (three rows). */
    public static final int STEP = 27;
    public static final int STORAGE_MIN = STEP;
    public static final int STORAGE_MAX = 108;
    public static final int DEFAULT_STORAGE = 54;
    /** Storage rows the vanilla chest window can show (6 rows minus the control row). */
    public static final int VISIBLE_ROWS = 5;
    /**
     * The single power slot of layout 2. Nothing is stored there any more (see {@code api.Upgrade#slot()}).
     * @deprecated kept so mods built against 0.4 still compile
     */
    @Deprecated
    public static final int POWER_SLOT = STORAGE_MAX;
    /** First tool slot. */
    public static final int TOOL_SLOT = STORAGE_MAX + 1;
    public static final int TOOL_SLOTS = 3;
    /** First upgrade slot. */
    public static final int UPGRADE_SLOT = TOOL_SLOT + TOOL_SLOTS;
    public static final int UPGRADE_SLOTS = 5;
    public static final int ABILITY_SLOT = UPGRADE_SLOT + UPGRADE_SLOTS;
    public static final int TOTAL = ABILITY_SLOT + 1;
    /** Where power/tool lived before layout 2. */
    public static final int LEGACY_POWER_SLOT = 45;
    public static final int LEGACY_TOOL_SLOT = 46;
    public static final int LAYOUT_VERSION = 3;

    private BackpackLayout() {}

    /** Nearest multiple of 27 inside 27..108 (ties go up). */
    public static int roundConfig(int slots) {
        int r = Math.round(slots / (float) STEP) * STEP;
        return Math.max(STORAGE_MIN, Math.min(STORAGE_MAX, r));
    }

    /** True when the value is already a valid size. */
    public static boolean isValidSize(int slots) {
        return slots >= STORAGE_MIN && slots <= STORAGE_MAX && slots % STEP == 0;
    }

    /** The smallest valid size that holds every occupied storage slot (27 at least). */
    public static int neededSize(List<ItemStack> contents) {
        for (int i = Math.min(contents.size(), STORAGE_MAX) - 1; i >= 0; i--) {
            if (!contents.get(i).isEmpty()) return Math.max(STORAGE_MIN, (i / STEP + 1) * STEP);
        }
        return STORAGE_MIN;
    }

    /** Effective size = max(configured, what the items need). Lowering the config never trims a full backpack. */
    public static int effectiveSize(int configuredSlots, List<ItemStack> contents) {
        return Math.max(roundConfig(configuredSlots), neededSize(contents));
    }

    /** Effective size of a backpack stack with the current server config. */
    public static int effectiveSize(ItemStack backpack) {
        return effectiveSize(Config.INSTANCE.storageSlots, BackpackData.read(backpack));
    }

    /** Storage rows the window shows for a backpack of this size. */
    public static int visibleRows(int effectiveSize) {
        return Math.min(VISIBLE_ROWS, effectiveSize / COLUMNS);
    }

    /** How many rows the window can scroll down (0 when everything fits). */
    public static int maxScroll(int effectiveSize) {
        return Math.max(0, effectiveSize / COLUMNS - VISIBLE_ROWS);
    }
}
