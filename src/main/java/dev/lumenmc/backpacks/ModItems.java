package dev.lumenmc.backpacks;

import java.util.List;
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
 * <p>An item is "ours" when its {@code minecraft:custom_data} holds {@code {lumenbackpacks:"<kind>"}}: kind {@code backpack}. (Kinds
 * {@code power_<name>} were the power gems of 0.13 and older: gone, see {@link Gems}, which deletes any that turns up.) The recipe in the
 * data pack builds the very same stack (a unit test compares them).
 */
public final class ModItems {
    /** custom_data key holding the kind. */
    public static final String KEY = "lumenbackpacks";
    public static final String BACKPACK_KIND = "backpack";
    /** custom_data key marking the vanilla filler items of the backpack window (never leave the window). */
    public static final String UI_KEY = "lumenbackpacks_ui";
    public static final String DEFAULT_MODEL = "lumenbackpacks:default";

    public static final Item BACKPACK_BASE = Items.CHEST;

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

    // ---- identification ----

    private static boolean has(ItemStack stack, String kind) {
        if (stack.isEmpty()) return false;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.matchedBy(tag(kind));
    }

    public static boolean isBackpack(ItemStack stack) {
        return stack.is(BACKPACK_BASE) && has(stack, BACKPACK_KIND);
    }

    /** Any item of this mod (backpack, window filler, an old gem not yet deleted): protected from vanilla recipes and placement. */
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
