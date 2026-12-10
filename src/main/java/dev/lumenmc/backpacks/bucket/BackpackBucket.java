package dev.lumenmc.backpacks.bucket;

import dev.lumenmc.backpacks.ModItems;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

/**
 * The backpack bucket: a vanilla bucket carrying {@code {lumenbackpacks:"bucket"}}, so a client without the mod joins normally. It holds
 * nothing itself: it places and picks up sources through the tanks of the backpack the player wears (or carries). Its mode (water or
 * lava) is {@code lumenbackpacks_bucket_mode} in custom_data. The recipe in the data pack builds the very same stack.
 */
public final class BackpackBucket {
    public static final String KIND = "bucket";
    public static final String MODE_KEY = "lumenbackpacks_bucket_mode";
    public static final String NAME = "Backpack Bucket";
    public static final String MODEL = "lumenbackpacks:bucket";

    private BackpackBucket() {}

    public static ItemStack create() {
        ItemStack s = new ItemStack(Items.BUCKET);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(ModItems.tag(KIND)));
        s.set(DataComponents.ITEM_NAME, Component.translatableWithFallback("item.lumenbackpacks.bucket", NAME));
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        s.set(DataComponents.RARITY, Rarity.UNCOMMON);
        s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(MODEL), List.of()));
        refreshLore(s, null);
        return s;
    }

    public static boolean isBucket(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.BUCKET)) return false;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d != null && d.matchedBy(ModItems.tag(KIND));
    }

    public static Tanks.Fluid mode(ItemStack bucket) {
        CustomData d = bucket.get(DataComponents.CUSTOM_DATA);
        String m = d == null ? "" : d.copyTag().getStringOr(MODE_KEY, "");
        return "lava".equals(m) ? Tanks.Fluid.LAVA : Tanks.Fluid.WATER;
    }

    public static void setMode(ItemStack bucket, Tanks.Fluid f) {
        CustomData d = bucket.get(DataComponents.CUSTOM_DATA);
        CompoundTag t = d == null ? new CompoundTag() : d.copyTag();
        t.putString(MODE_KEY, f.name().toLowerCase(java.util.Locale.ROOT));
        bucket.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    /** English fallbacks for clients without the mod. Must match en_us.json. */
    public static final String LINE_MODE = "Mode: %1$s";
    public static final String LINE_HELP = "Right click: place or pick up a source";
    public static final String LINE_SWITCH = "Shift + right click: switch water / lava";
    public static final String LINE_TANK = "Backpack tank: %1$s/%2$s";

    /** Rebuilds the tooltip. {@code backpack} (the one it draws from) adds the tank amount; null leaves that line out. */
    public static void refreshLore(ItemStack bucket, ItemStack backpack) {
        Tanks.Fluid mode = mode(bucket);
        java.util.ArrayList<Component> lines = new java.util.ArrayList<>();
        lines.add(ModItems.grayLine("lumenbackpacks.bucket.mode", LINE_MODE,
                Component.translatableWithFallback(mode.nameKey(), mode.englishName())));
        if (backpack != null && !backpack.isEmpty()) {
            lines.add(ModItems.grayLine("lumenbackpacks.bucket.tank", LINE_TANK, Tanks.get(backpack, mode), Tanks.capacity(mode)));
        }
        lines.add(ModItems.grayLine("lumenbackpacks.bucket.help", LINE_HELP));
        lines.add(ModItems.grayLine("lumenbackpacks.bucket.switch", LINE_SWITCH));
        bucket.set(DataComponents.LORE, new ItemLore(lines));
    }
}
