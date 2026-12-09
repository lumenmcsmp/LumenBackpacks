package dev.lumenmc.backpacks;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

/**
 * The items of the mod. NONE of them is registered: they are vanilla items carrying data components, so a client without the mod joins
 * normally and just sees a renamed chest / shard. The mod's resource pack gives them their own look for the players who have it
 * (through {@code minecraft:custom_model_data}). Fire proofing of the dropped backpack is {@code mixin.ItemStackMixin}.
 *
 * <p>An item is "ours" when its {@code minecraft:custom_data} holds {@code {lumenbackpacks:"<kind>"}}: kind {@code backpack}, or
 * {@code power_<name>} for a power item. The recipes in the data pack build the very same stacks (a unit test compares them).
 */
public final class ModItems {
    /** custom_data key holding the kind. */
    public static final String KEY = "lumenbackpacks";
    public static final String BACKPACK_KIND = "backpack";
    /** custom_data key marking the vanilla filler items of the backpack window (never leave the window). */
    public static final String UI_KEY = "lumenbackpacks_ui";
    public static final String DEFAULT_MODEL = "lumenbackpacks:default";

    public static final Item BACKPACK_BASE = Items.CHEST;

    public static final String CORE = "core";
    public static final String MAGNET = "magnet";
    public static final String AUTOFEED = "autofeed";
    public static final String ENDERCHEST = "enderchest";
    public static final String TOTEM = "totem";
    public static final String AUTOSWITCH = "autoswitch";

    /** Power name to its vanilla base item. Chosen to have no use of their own (and no trim/repair use). */
    public static final Map<String, Item> POWER_BASES = new LinkedHashMap<>();
    /** English names for clients without the mod. Must match en_us.json. */
    public static final Map<String, String> POWER_NAMES = new LinkedHashMap<>();
    static {
        POWER_BASES.put(MAGNET, Items.HEART_OF_THE_SEA);
        POWER_BASES.put(AUTOFEED, Items.NAUTILUS_SHELL);
        POWER_BASES.put(ENDERCHEST, Items.SHULKER_SHELL);
        POWER_BASES.put(TOTEM, Items.DISC_FRAGMENT_5);
        POWER_BASES.put(AUTOSWITCH, Items.POPPED_CHORUS_FRUIT);
        POWER_BASES.put(CORE, Items.PRISMARINE_CRYSTALS);
        POWER_NAMES.put(MAGNET, "Magnet Power");
        POWER_NAMES.put(AUTOFEED, "Autofeed Power");
        POWER_NAMES.put(ENDERCHEST, "Ender Chest Power");
        POWER_NAMES.put(TOTEM, "Totem Power");
        POWER_NAMES.put(AUTOSWITCH, "AutoSwitch Power");
        POWER_NAMES.put(CORE, "Power Core");
    }
    public static final Map<String, String> POWER_TIPS = new LinkedHashMap<>();
    static {
        POWER_TIPS.put(MAGNET, "Pulls nearby dropped items to you");
        POWER_TIPS.put(AUTOFEED, "Eats food from the backpack when you get hungry");
        POWER_TIPS.put(ENDERCHEST, "Opens your ender chest from the backpack");
        POWER_TIPS.put(TOTEM, "Offers the totems in the backpack to LumenTotemRefill");
        POWER_TIPS.put(AUTOSWITCH, "Picks the best tool for you (coming soon)");
        POWER_TIPS.put(CORE, "Does nothing: a template for developers");
    }
    public static final String POWER_HINT = "Put it in its upgrade slot of a worn backpack";
    public static final String BACKPACK_NAME = "Backpack";

    private ModItems() {}

    public static CompoundTag tag(String kind) {
        CompoundTag t = new CompoundTag();
        t.putString(KEY, kind);
        return t;
    }

    public static Component grayLine(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY));
    }

    private static CustomModelData model(String id) {
        return new CustomModelData(List.of(), List.of(), List.of(id), List.of());
    }

    /** A new, empty backpack (default skin). */
    public static ItemStack backpack() {
        ItemStack s = new ItemStack(BACKPACK_BASE);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag(BACKPACK_KIND)));
        s.set(DataComponents.ITEM_NAME, Component.translatableWithFallback("item.lumenbackpacks.backpack", BACKPACK_NAME));
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        s.set(DataComponents.RARITY, Rarity.UNCOMMON);
        s.set(DataComponents.CUSTOM_MODEL_DATA, model(DEFAULT_MODEL));
        s.remove(DataComponents.COOKING_FUEL); // a chest is furnace fuel; a backpack must never be burnt by a hopper
        s.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.EMPTY);
        BackpackData.refreshLore(s);
        return s;
    }

    /** A power item: {@code kind} is one of {@link #CORE}, {@link #MAGNET}, {@link #AUTOFEED}, {@link #ENDERCHEST}, {@link #TOTEM}, {@link #AUTOSWITCH}. */
    public static ItemStack power(String kind) {
        Item base = POWER_BASES.get(kind);
        if (base == null) throw new IllegalArgumentException("unknown power item " + kind);
        ItemStack s = new ItemStack(base);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag("power_" + kind)));
        s.set(DataComponents.ITEM_NAME, Component.translatableWithFallback("item.lumenbackpacks.power_" + kind, POWER_NAMES.get(kind)));
        s.set(DataComponents.LORE, new ItemLore(List.of(
                grayLine("lumenbackpacks.power." + kind + ".tip", POWER_TIPS.get(kind)),
                Component.translatableWithFallback("lumenbackpacks.power.hint", POWER_HINT)
                        .withStyle(s2 -> s2.withItalic(false).withColor(ChatFormatting.DARK_AQUA)))));
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        s.set(DataComponents.RARITY, Rarity.RARE);
        s.set(DataComponents.CUSTOM_MODEL_DATA, model("lumenbackpacks:power_" + kind));
        return s;
    }

    // ---- identification ----

    private static boolean has(ItemStack stack, String kind) {
        if (stack.isEmpty()) return false;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.matchedBy(tag(kind));
    }

    public static boolean isBackpack(ItemStack stack) {
        return stack.is(BACKPACK_BASE) && has(stack, BACKPACK_KIND);
    }

    /** Whether the stack is the power item {@code kind}. */
    public static boolean isPower(ItemStack stack, String kind) {
        Item base = POWER_BASES.get(kind);
        return base != null && stack.is(base) && has(stack, "power_" + kind);
    }

    /** Any item of this mod (backpack, power item, window filler): protected from vanilla recipes and placement. */
    public static boolean isOurs(ItemStack stack) {
        if (stack.isEmpty()) return false;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return false;
        CompoundTag t = d.copyTag();
        return t.contains(KEY) || t.contains(UI_KEY);
    }

    public static boolean isUiFiller(ItemStack stack) {
        if (stack.isEmpty()) return false;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().contains(UI_KEY);
    }
}
