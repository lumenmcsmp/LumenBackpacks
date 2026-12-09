package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.LumenBackpacks;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The five powers. Each one is a per-player switch on the backpack (off by default); all of them can be on at the same time. Until 0.13
 * a power also needed its gem in a slot of its own: the gems and the slots ({@link #slot()}) are retired, the order below is kept
 * because the retired slot numbers still follow it. Never reorder.
 */
public enum Upgrade {
    MAGNET("magnet", Items.LODESTONE, "Magnet"),
    AUTOFEED("autofeed", Items.COOKED_BEEF, "Autofeed"),
    TOTEM("totem", Items.TOTEM_OF_UNDYING, "Totem"),
    ENDERCHEST("enderchest", Items.ENDER_CHEST, "Ender Chest"),
    AUTOSWITCH("autoswitch", Items.DIAMOND_PICKAXE, "AutoSwitch");

    private final String kind;
    private final Item icon;
    private final String englishName;

    Upgrade(String kind, Item icon, String englishName) {
        this.kind = kind;
        this.icon = icon;
        this.englishName = englishName;
    }

    /** Short name: the power id's path, the config section and the lang key suffix. */
    public String kind() {
        return kind;
    }

    /** The power id (also its config section and the key of its switch in the backpack's saved state). */
    public Identifier id() {
        return LumenBackpacks.id(kind);
    }

    /** Index in {@code BackpackData.read(backpack)} of this power's RETIRED gem slot: nothing is stored there any more. */
    public int slot() {
        return BackpackLayout.UPGRADE_SLOT + ordinal();
    }

    /** The vanilla item that stands for the power in the window. */
    public Item icon() {
        return icon;
    }

    public String nameKey() {
        return "lumenbackpacks.power." + kind;
    }

    public String tipKey() {
        return nameKey() + ".tip";
    }

    /** English fallback for clients without the mod. Must match en_us.json. */
    public String englishName() {
        return englishName;
    }

    /** The power whose retired slot is this layout index, or null. */
    public static @Nullable Upgrade atSlot(int slot) {
        int i = slot - BackpackLayout.UPGRADE_SLOT;
        return i >= 0 && i < values().length ? values()[i] : null;
    }
}
