package dev.lumenmc.backpacks.mixin;

import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether the player is still breaking a block (AutoSwitch keeps the tool until then). */
@Mixin(ServerPlayerGameMode.class)
public interface ServerPlayerGameModeAccessor {
    @Accessor("isDestroyingBlock")
    boolean lumenbackpacks$destroying();

    @Accessor("hasDelayedDestroy")
    boolean lumenbackpacks$delayedDestroy();
}
