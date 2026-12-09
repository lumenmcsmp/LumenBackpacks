package dev.lumenmc.backpacks.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Whether the server says our own player climbs walls (spider ability). */
public final class ClientClimb {
    static volatile boolean active;

    private ClientClimb() {}

    public static boolean climbs(LivingEntity e) {
        return active && e instanceof LocalPlayer p && p.horizontalCollision && !p.isSpectator() && !p.getAbilities().flying
                && !p.isFallFlying() && !p.isInWater();
    }
}
