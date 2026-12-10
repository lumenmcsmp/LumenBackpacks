package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * Slot layout of the backpack's contents as the code sees it (the saved vanilla {@code minecraft:container} component is the same slots in
 * another order, see {@link #savedIndex}). Layout 3:
 * <ul>
 * <li>{@code 0..215} storage ({@link #STORAGE_MAX}). How many of them a backpack really has is its <b>effective size</b>: 27, 54, 81, 108, 135,
 * 162, 189 or 216 ({@link #effectiveSize});</li>
 * <li>{@code 108} retired (the single power slot of layout 2);</li>
 * <li>{@code 109..111} the first three tool slots (the other two are {@code 118..119});</li>
 * <li>{@code 112..116} retired (0.14.0): the five gem slots of the powers. Powers are per-player switches now and the gems are deleted
 * wherever they turn up ({@link Gems});</li>
 * <li>{@code 117} the ability slot: one vanilla item that gives its {@code ability.Ability} while the backpack is worn (unchanged);</li>
 * <li>{@code 118..119} tool slots 4 and 5.</li>
 * </ul>
 * The indexes are fixed, so growing the storage never moves anything, and the retired slots stay in the saved layout ({@link #TOTAL} is
 * still 120) so no saved index changes. They accept nothing; what an older version left in one (108, 112..116) is moved out by {@code BackpackData#read}.
 * The chest window shows at most {@link #VISIBLE_ROWS} storage rows (+ one control row); the rest is reached by scrolling. In this code
 * "visible" always means what the window shows now, "total"/"effective" means what the backpack holds.
 * Layout 1 (0.1 - 0.3, power/tool at 45/46) and layout 2 (0.4, power at 108) are converted by {@link BackpackData#read}.
 */
public final class BackpackLayout {
    public static final int COLUMNS = 9;
    /** Storage sizes are multiples of this (three rows). */
    public static final int STEP = 27;
    public static final int STORAGE_MIN = STEP;
    public static final int STORAGE_MAX = 216;
    public static final int DEFAULT_STORAGE = 162;
    /** Storage slots a backpack of layout 3 (0.15 and older) had: saved indexes 0..107 never moved, the rest is saved after them. */
    public static final int SAVED_BASE_STORAGE = 108;
    /** First saved index of the storage past {@link #SAVED_BASE_STORAGE} (saved 108..119 stay the fixed slots of layout 3). */
    public static final int SAVED_EXTRA_START = 120;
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
    /** The first three tool slots; two more sit after the ability slot ({@link #EXTRA_TOOL_SLOT}) so no saved index ever moves. */
    public static final int BASE_TOOL_SLOTS = 3;
    public static final int TOOL_SLOTS = 5;
    /** First upgrade slot. */
    public static final int UPGRADE_SLOT = TOOL_SLOT + BASE_TOOL_SLOTS;
    public static final int UPGRADE_SLOTS = 5;
    public static final int ABILITY_SLOT = UPGRADE_SLOT + UPGRADE_SLOTS;
    /** Tool slots 4 and 5. */
    public static final int EXTRA_TOOL_SLOT = ABILITY_SLOT + 1;
    public static final int TOTAL = EXTRA_TOOL_SLOT + (TOOL_SLOTS - BASE_TOOL_SLOTS);
    /** Where power/tool lived before layout 2. */
    public static final int LEGACY_POWER_SLOT = 45;
    public static final int LEGACY_TOOL_SLOT = 46;
    public static final int LAYOUT_VERSION = 3;

    /**
     * The code works on a <b>logical</b> layout (storage {@code 0..215} in one block, then the fixed slots, see the constants above) but the
     * saved one never changed: storage {@code 0..107}, the fixed slots {@code 108..119} and the storage added in 0.16 at {@code 120..227}. So an
     * older backpack reads exactly as before, and growing the storage never moves a saved item. These two convert between them.
     */
    public static int savedIndex(int logical) {
        if (logical < SAVED_BASE_STORAGE) return logical;
        if (logical < STORAGE_MAX) return logical + (SAVED_EXTRA_START - SAVED_BASE_STORAGE);
        return logical - (STORAGE_MAX - SAVED_BASE_STORAGE);
    }

    public static int logicalIndex(int saved) {
        if (saved < SAVED_BASE_STORAGE) return saved;
        if (saved < SAVED_EXTRA_START) return saved + (STORAGE_MAX - SAVED_BASE_STORAGE);
        return saved - (SAVED_EXTRA_START - SAVED_BASE_STORAGE);
    }

    private BackpackLayout() {}

    /** Index in the saved layout of tool slot {@code n} (0..4). */
    public static int toolSlot(int n) {
        return n < BASE_TOOL_SLOTS ? TOOL_SLOT + n : EXTRA_TOOL_SLOT + n - BASE_TOOL_SLOTS;
    }

    /** Whether the saved-layout index is one of the five tool slots. */
    public static boolean isToolSlot(int slot) {
        return (slot >= TOOL_SLOT && slot < TOOL_SLOT + BASE_TOOL_SLOTS) || (slot >= EXTRA_TOOL_SLOT && slot < TOTAL);
    }

    /** Nearest multiple of 27 inside 27..216 (ties go up). */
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
