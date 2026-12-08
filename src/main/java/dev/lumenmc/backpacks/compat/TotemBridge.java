package dev.lumenmc.backpacks.compat;

import dev.lumenmc.backpacks.power.TotemPower;
import dev.lumenmc.totemrefill.LumenTotemRefill;
import dev.lumenmc.totemrefill.TotemSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The only class that touches LumenTotemRefill. {@link #register} must be called only after {@code isModLoaded("lumentotemrefill")}. */
public final class TotemBridge {
    private TotemBridge() {}

    public static void register() {
        LumenTotemRefill.register(new TotemSource() {
            @Override
            public ItemStack takeOne(ServerPlayer player) {
                return TotemPower.take(player);
            }

            @Override
            public int count(ServerPlayer player) {
                return TotemPower.count(player);
            }
        });
    }
}
