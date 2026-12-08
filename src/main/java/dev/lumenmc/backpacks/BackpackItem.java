package dev.lumenmc.backpacks;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** The backpack. Right click opens it; sneak + right click wears it (config). Worn, it opens with the key or the inventory button. */
public class BackpackItem extends Item {
    public BackpackItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        int slot = hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : player.getInventory().getSelectedSlot();
        if (player.isShiftKeyDown() && Config.INSTANCE.sneakUseEquips) BackpackAccess.equip(sp, slot);
        else BackpackAccess.openFromInventory(sp, slot);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Backpacks never go inside shulker boxes, bundles or other backpacks. */
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
        BackpackTooltip.lines(stack, Config.INSTANCE.tooltipLines).forEach(builder);
    }
}
