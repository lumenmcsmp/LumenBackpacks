package dev.lumenmc.backpacks.bucket;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.WornBackpack;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the backpack bucket does. Right click on a water or lava source picks it up into the matching tank of the backpack (one source =
 * one use, a full tank refuses); right click anywhere else places one source of the bucket's mode, using one up (an empty tank does
 * nothing); Shift + right click switches the mode. The vanilla things an empty bucket would do (milk a cow or goat, fill from a cauldron, be
 * eaten by a dispenser) are switched off for it, since they would turn it into a plain bucket.
 */
public final class BucketUse {
    private BucketUse() {}

    public static void init() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (player.isSpectator() || !BackpackBucket.isBucket(stack)) return InteractionResult.PASS;
            if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
            use(sp, level, hand, stack);
            return InteractionResult.SUCCESS_SERVER;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                BackpackBucket.isBucket(player.getItemInHand(hand)) && (entity instanceof AbstractCow || entity instanceof Goat)
                        ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                BackpackBucket.isBucket(player.getItemInHand(hand)) && level.getBlockState(hit.getBlockPos()).getBlock() instanceof AbstractCauldronBlock
                        ? InteractionResult.FAIL : InteractionResult.PASS);
        DispenseItemBehavior vanilla = DispenserBlock.DISPENSER_REGISTRY.get(Items.BUCKET);
        DispenserBlock.registerBehavior(Items.BUCKET, (source, stack) ->
                BackpackBucket.isBucket(stack) || vanilla == null ? new DefaultDispenseItemBehavior().dispense(source, stack) : vanilla.dispense(source, stack));
    }

    /** The backpack the bucket draws from: the worn one, else the first carried. EMPTY when there is none. */
    public static ItemStack backpackOf(ServerPlayer p) {
        ItemStack worn = WornBackpack.get(p);
        if (!worn.isEmpty()) return worn;
        int slot = BackpackAccess.firstCarried(p);
        return slot >= 0 ? p.getInventory().getItem(slot) : ItemStack.EMPTY;
    }

    /** Does one right click with the bucket (also used by the server test). */
    public static void use(ServerPlayer p, Level level, InteractionHand hand, ItemStack bucket) {
        if (!Config.INSTANCE.bucket.enabled) return;
        if (p.isSecondaryUseActive()) {
            Tanks.Fluid next = BackpackBucket.mode(bucket).other();
            BackpackBucket.setMode(bucket, next);
            ItemStack bag = backpackOf(p);
            BackpackBucket.refreshLore(bucket, bag);
            BackpackAccess.msg(p, "lumenbackpacks.bucket.msg.mode", name(p, next), bag.isEmpty() ? 0 : Tanks.get(bag, next), Tanks.capacity(next));
            return;
        }
        ItemStack bag = backpackOf(p);
        if (bag.isEmpty()) {
            BackpackAccess.msg(p, "lumenbackpacks.bucket.msg.nobackpack");
            return;
        }
        BlockHitResult hit = raycast(level, p);
        if (hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        Tanks.Fluid source = fluid.isSource() ? kindOf(fluid) : null;
        if (source != null && state.getBlock() instanceof BucketPickup) {
            pickUp(p, level, bucket, bag, pos, state, source, hit.getDirection());
        } else {
            place(p, level, bucket, bag, hit);
        }
    }

    private static Tanks.Fluid kindOf(FluidState f) {
        if (f.is(FluidTags.WATER)) return Tanks.Fluid.WATER;
        if (f.is(FluidTags.LAVA)) return Tanks.Fluid.LAVA;
        return null;
    }

    private static BlockHitResult raycast(Level level, Player p) {
        Vec3 from = p.getEyePosition();
        Vec3 to = from.add(p.getViewVector(1.0F).scale(p.blockInteractionRange()));
        return level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
    }

    private static void pickUp(ServerPlayer p, Level level, ItemStack bucket, ItemStack bag, BlockPos pos, BlockState state,
                               Tanks.Fluid kind, Direction face) {
        if (!level.mayInteract(p, pos) || !p.mayUseItemAt(pos, face, bucket)) return;
        if (Tanks.get(bag, kind) >= Tanks.capacity(kind)) {
            BackpackAccess.msg(p, "lumenbackpacks.bucket.msg.full", name(p, kind));
            return;
        }
        BucketPickup pickup = (BucketPickup) state.getBlock();
        ItemStack got = pickup.pickupBlock(p, level, pos, state);
        if (got.isEmpty()) return;
        Tanks.fill(bag, kind);
        BackpackBucket.setMode(bucket, kind);
        pickup.getPickupSound().ifPresent(snd -> p.playSound(snd, 1.0F, 1.0F));
        level.gameEvent(p, GameEvent.FLUID_PICKUP, pos);
        changed(p, bucket, bag, kind);
    }

    private static void place(ServerPlayer p, Level level, ItemStack bucket, ItemStack bag, BlockHitResult hit) {
        Tanks.Fluid kind = BackpackBucket.mode(bucket);
        boolean free = p.isCreative() && Config.INSTANCE.bucket.creativeFree;
        if (!free && Tanks.get(bag, kind) <= 0) {
            BackpackAccess.msg(p, "lumenbackpacks.bucket.msg.empty", name(p, kind));
            return;
        }
        BlockPos clicked = hit.getBlockPos();
        Direction face = hit.getDirection();
        BlockPos next = clicked.relative(face);
        if (!level.mayInteract(p, clicked) || !p.mayUseItemAt(next, face, bucket)) return;
        BlockState at = level.getBlockState(clicked);
        BlockPos target = at.getBlock() instanceof LiquidBlockContainer c
                && c.canPlaceLiquid(p, level, clicked, at, kind == Tanks.Fluid.WATER ? net.minecraft.world.level.material.Fluids.WATER : net.minecraft.world.level.material.Fluids.LAVA)
                ? clicked : next;
        BucketItem vanilla = (BucketItem) (kind == Tanks.Fluid.WATER ? Items.WATER_BUCKET : Items.LAVA_BUCKET);
        if (!vanilla.emptyContents(p, level, target, hit)) return;
        level.gameEvent(p, GameEvent.FLUID_PLACE, target);
        if (!free) Tanks.use(bag, kind);
        changed(p, bucket, bag, kind);
    }

    private static void changed(ServerPlayer p, ItemStack bucket, ItemStack bag, Tanks.Fluid kind) {
        BackpackData.refreshLore(bag);
        BackpackBucket.refreshLore(bucket, bag);
        BackpackAccess.msg(p, "lumenbackpacks.bucket.msg.tank", name(p, kind), Tanks.get(bag, kind), Tanks.capacity(kind));
    }

    private static String name(ServerPlayer p, Tanks.Fluid f) {
        return dev.lumenmc.backpacks.Lang.tr(p.clientInformation().language(), f.nameKey());
    }
}
