package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.api.Backpacks;
import dev.lumenmc.backpacks.mixin.ItemEntityAccessor;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Magnet: pulls loose items on the ground towards the player and picks them up the vanilla way ({@link ItemEntity#playerTouch}), so the
 * pickup delay, the "reserved for" owner, stack merging and the stat/advancement hooks are all vanilla's. Nothing is created or removed
 * by the power itself; it only moves entities and calls the normal pickup.
 */
public final class MagnetPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("magnet");
    /** Items closer than this (blocks) are picked up at once instead of pulled. */
    static final double TOUCH = 1.5;

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.MAGNET);
    }

    @Override
    public int tickInterval() {
        return 10;
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("radius", 6.0);
        o.addProperty("maxItems", 24);
        o.addProperty("pullSpeed", 0.5);
        o.addProperty("ignoreOwnDrops", true);
        o.addProperty("pauseWhenSneaking", false);
        return o;
    }

    @Override
    public void tick(PowerContext ctx) {
        if (!ctx.enabled()) return;
        ServerPlayer p = ctx.player();
        if (!p.isAlive() || p.isSpectator()) return;
        JsonObject cfg = ctx.config();
        if (Opts.bool(cfg, "pauseWhenSneaking", false) && p.isShiftKeyDown()) return;
        double radius = Opts.num(cfg, "radius", 6.0, 1.0, 32.0);
        int max = Opts.integer(cfg, "maxItems", 24, 1, 256);
        double speed = Opts.num(cfg, "pullSpeed", 0.5, 0.05, 2.0);
        boolean ignoreOwn = Opts.bool(cfg, "ignoreOwnDrops", true);
        run(p, radius, max, speed, ignoreOwn);
    }

    /** One magnet pass. Public so the headless test can drive it. Returns how many item entities it handled. */
    public static int run(ServerPlayer p, double radius, int maxItems, double speed, boolean ignoreOwnDrops) {
        Vec3 pos = p.position().add(0, p.getBbHeight() / 2, 0);
        AABB box = new AABB(pos, pos).inflate(radius);
        UUID me = p.getUUID();
        double r2 = radius * radius;
        List<ItemEntity> items = p.level().getEntitiesOfClass(ItemEntity.class, box, e -> {
            if (!e.isAlive() || e.hasPickUpDelay() || e.getItem().isEmpty()) return false; // delay also covers "never pick up"
            UUID target = ((ItemEntityAccessor) e).lumenbackpacks$target();
            if (target != null && !target.equals(me)) return false; // reserved for someone else
            if (ignoreOwnDrops && e.getOwner() == p) return false; // what you threw yourself stays where it is
            return e.distanceToSqr(pos) <= r2;
        });
        items.sort(Comparator.comparingDouble(e -> e.distanceToSqr(pos)));
        int handled = 0;
        for (ItemEntity e : items) {
            if (handled >= maxItems) break;
            if (!(fits(p.getInventory(), e.getItem()) || dev.lumenmc.backpacks.Pickups.room(p, e.getItem()) || dev.lumenmc.backpacks.Pickups.wouldVoid(p, e.getItem())) || !Backpacks.mayAcquire(p, e.getItem())) continue; // a second backpack stays put
            handled++;
            double dist = Math.sqrt(e.distanceToSqr(pos));
            if (dist <= TOUCH) {
                e.playerTouch(p);
            } else {
                Vec3 dir = pos.subtract(e.position());
                double horizontal = Math.min(speed, dist / 8.0);
                Vec3 flat = new Vec3(dir.x, 0, dir.z);
                Vec3 step = flat.lengthSqr() < 1.0E-6 ? Vec3.ZERO : flat.normalize().scale(horizontal);
                e.setDeltaMovement(step.x, Math.max(0.2, Math.min(0.45, dir.y / 8.0 + 0.2)), step.z);
                e.needsSync = true;
            }
        }
        return handled;
    }

    /** Whether at least part of the stack would fit in the player's main inventory (hotbar and 27 slots). */
    static boolean fits(Inventory inv, ItemStack stack) {
        int free = inv.getFreeSlot();
        return (free >= 0 && free < Inventory.INVENTORY_SIZE) || inv.getSlotWithRemainingSpace(stack) >= 0;
    }
}
