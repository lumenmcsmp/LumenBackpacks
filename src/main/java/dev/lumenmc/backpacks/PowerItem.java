package dev.lumenmc.backpacks;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** An item that switches on a backpack power when placed in the power slot of a worn backpack. The tooltip says what it does. */
public class PowerItem extends Item {
    private final String key;

    /** @param key power name used in the lang key {@code lumenbackpacks.power.<key>.tip} */
    public PowerItem(Properties properties, String key) {
        super(properties);
        this.key = key;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
        builder.accept(Component.translatable("lumenbackpacks.power." + key + ".tip").withStyle(ChatFormatting.GRAY));
        builder.accept(Component.translatable("lumenbackpacks.power.hint").withStyle(ChatFormatting.DARK_AQUA));
    }
}
