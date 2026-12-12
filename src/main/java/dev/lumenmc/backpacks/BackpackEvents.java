package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.PowerTicker;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.Commands;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.gamerules.GameRules;

/** Death and respawn: a worn backpack behaves like the inventory (drops unless keepInventory) and never vanishes. */
public final class BackpackEvents {
    private BackpackEvents() {}

    public static void init() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p) onDeath(p);
        });
        // New player object after death or the End portal: carry the worn backpack over (nothing is left to carry after a real drop).
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            ItemStack worn = WornBackpack.get(oldPlayer);
            if (!worn.isEmpty()) WornBackpack.set(newPlayer, worn);
            dev.lumenmc.backpacks.power.AutoSwitch.replaced(oldPlayer, newPlayer);
        });
        // right click in the air with a backpack in hand: wear or open it (blocks are handled by BlockItemMixin)
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (player.isSpectator() || !BackpackData.isBackpack(player.getItemInHand(hand))) return InteractionResult.PASS;
            if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
            BackpackAccess.useInHand(sp, hand);
            return InteractionResult.SUCCESS_SERVER;
        });
        // /lumen backpack: the way to open the worn backpack without the mod (no key, no inventory button)
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> dispatcher.register(Commands.literal("lumen").then(Commands.literal("backpack")
                .requires(Commands.hasPermission(Commands.LEVEL_ALL))
                .executes(ctx -> BackpackAccess.openPreferred(ctx.getSource().getPlayerOrException()) ? 1 : 0)
                .then(Commands.literal("open").executes(ctx -> BackpackAccess.openPreferred(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("wear").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    int slot = BackpackAccess.firstCarried(p);
                    if (slot < 0) BackpackAccess.msg(p, "lumenbackpacks.msg.none");
                    return slot >= 0 && BackpackAccess.equip(p, slot) ? 1 : 0;
                }))
                .then(Commands.literal("hide").executes(ctx -> BackpackAccess.toggleHidden(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("takeoff").executes(ctx -> BackpackAccess.unequip(ctx.getSource().getPlayerOrException()) ? 1 : 0)))));
        guardDispenser();
        dev.lumenmc.backpacks.bucket.BucketUse.init();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> BackpackSize.use(server.registryAccess()));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> Config.save()); // powers added their default options by now
    }

    /**
     * A dispenser holding a chest equips it on a tamed chestless donkey/mule/llama in front of it and consumes it: a backpack would be
     * eaten with its contents. For a backpack the dispenser just drops it like any item; any other chest keeps the vanilla behavior.
     */
    static void guardDispenser() {
        DispenseItemBehavior vanilla = DispenserBlock.DISPENSER_REGISTRY.get(Items.CHEST);
        DispenserBlock.registerBehavior(Items.CHEST, (source, stack) ->
                BackpackData.isBackpack(stack) || vanilla == null ? new DefaultDispenseItemBehavior().dispense(source, stack) : vanilla.dispense(source, stack));
    }

    /** Drops the worn backpack, contents and all, as an ordinary (fire proof) item unless the keepInventory rule is on. */
    static void onDeath(ServerPlayer p) {
        PowerTicker.stop(p);
        dev.lumenmc.backpacks.ability.Abilities.stop(p);
        ItemStack worn = WornBackpack.get(p);
        if (worn.isEmpty()) return;
        if (p.level().getGameRules().get(GameRules.KEEP_INVENTORY)) return;
        WornBackpack.take(p);
        ItemEntity drop = p.createItemStackToDrop(worn, true, false);
        if (drop == null || !p.level().addFreshEntity(drop)) {
            LumenBackpacks.LOGGER.warn("Could not drop {}'s backpack, keeping it worn", p.getGameProfile().name());
            WornBackpack.set(p, worn); // could not drop: keep it rather than lose it
        }
    }
}
