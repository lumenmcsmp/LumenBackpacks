package dev.lumenmc.backpacks.ability;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.mixin.MobEffectInstanceAccessor;
import dev.lumenmc.backpacks.net.ClimbPayload;
import dev.lumenmc.backpacks.power.Opts;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jspecify.annotations.Nullable;

/**
 * Runs the ability of the worn backpack, server side. Nothing it gives is permanent: attribute modifiers are transient (never saved)
 * and effects are short ({@link #DURATION} ticks) and renewed while the ability lasts.
 *
 * <p>Our effects are recognised by being ambient AND without particles (potions are not ambient, beacons and conduits show particles),
 * so ending an ability never removes an effect that came from somewhere else.
 */
public final class Abilities {
    /** Length of the effects given; renewed below {@link #REFRESH}, always far above the 200 ticks where night vision blinks. */
    public static final int DURATION = 400;
    private static final int REFRESH = 300;
    /** Added on renewal. A multiple of 50, so Regeneration I keeps its rhythm (it heals when the duration is a multiple of 50). */
    private static final int RENEW = 100;
    private static final int CHECK = 10;
    /** Night vision of the squid stays this long after leaving the water, so bobbing on the surface does not blink. */
    private static final int WET_GRACE = 40;

    private static final Identifier SPEED = LumenBackpacks.id("ability_speed");
    private static final Identifier BLOCK_REACH = LumenBackpacks.id("ability_block_reach");
    private static final Identifier ENTITY_REACH = LumenBackpacks.id("ability_entity_reach");
    private static final Identifier HEALTH = LumenBackpacks.id("ability_health");

    private static final Map<UUID, Set<Holder<MobEffect>>> GRANTED = new HashMap<>();
    private static final Map<UUID, Integer> LAST_WET = new HashMap<>();
    private static final Set<UUID> CLIMBING = new HashSet<>();
    private record Slot(ItemContainerContents contents, ItemStack item) {}
    private static final Map<Player, Slot> CACHE = new WeakHashMap<>();

    private Abilities() {}

    public static void init() {
        Ability.registerConfig();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int now = server.getTickCount();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                try {
                    if (now % CHECK == 0) update(p, now);
                    if (CLIMBING.contains(p.getUUID())) holdWall(p, true);
                } catch (RuntimeException e) {
                    LumenBackpacks.LOGGER.error("Backpack ability failed for {}", p.getGameProfile().name(), e);
                }
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> CLIMBING.remove(handler.getPlayer().getUUID()));
        // before the player is saved: nothing of an ability goes to disk on a normal leave or stop
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> server.getPlayerList().getPlayers().forEach(Abilities::stop));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p) || !blocks(p, source));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (!blocked && taken > 0) onHit(entity, source);
        });
    }

    /** The ability running for this player right now: alive, not a spectator, wearing a backpack with an ability item. */
    public static @Nullable Ability active(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return null;
        ItemStack bag = WornBackpack.get(p);
        if (bag.isEmpty() || !BackpackData.isBackpack(bag)) return null;
        ItemContainerContents contents = bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        Slot slot = CACHE.get(p);
        // the component is immutable and replaced on every change: same instance, same slot (no copying 118 stacks each time)
        if (slot == null || slot.contents != contents) {
            slot = new Slot(contents, BackpackData.read(bag).get(BackpackLayout.ABILITY_SLOT));
            CACHE.put(p, slot);
        }
        return Ability.of(slot.item);
    }

    /** Brings effects, attributes and the climb flag in line with the active ability. Public so the headless test can drive it. */
    public static void update(ServerPlayer p, int now) {
        Ability a = active(p);
        Map<Holder<MobEffect>, Integer> wanted = new LinkedHashMap<>();
        if (a != null) {
            switch (a) {
                case FOX -> {
                    wanted.put(MobEffects.SPEED, amplifier(MobEffects.SPEED));
                    wanted.put(MobEffects.JUMP_BOOST, amplifier(MobEffects.JUMP_BOOST));
                }
                case BAT -> wanted.put(MobEffects.NIGHT_VISION, amplifier(MobEffects.NIGHT_VISION));
                case SQUID -> {
                    wanted.put(MobEffects.WATER_BREATHING, amplifier(MobEffects.WATER_BREATHING));
                    if (p.isInWater()) LAST_WET.put(p.getUUID(), now);
                    Integer wet = LAST_WET.get(p.getUUID());
                    if (wet != null && now - wet <= WET_GRACE) wanted.put(MobEffects.NIGHT_VISION, amplifier(MobEffects.NIGHT_VISION));
                }
                case MAGMA_CUBE -> wanted.put(MobEffects.FIRE_RESISTANCE, amplifier(MobEffects.FIRE_RESISTANCE));
                case QUARTZ -> wanted.put(MobEffects.HASTE, amplifier(MobEffects.HASTE));
                case DRAGON -> {
                    wanted.put(MobEffects.REGENERATION, amplifier(MobEffects.REGENERATION));
                    wanted.put(MobEffects.STRENGTH, amplifier(MobEffects.STRENGTH));
                }
                default -> {}
            }
        }
        Set<Holder<MobEffect>> granted = GRANTED.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
        for (var it = granted.iterator(); it.hasNext(); ) {
            Holder<MobEffect> effect = it.next();
            if (wanted.containsKey(effect)) continue;
            removeOurs(p, effect);
            it.remove();
        }
        for (Holder<MobEffect> effect : wanted.keySet()) {
            give(p, effect);
            granted.add(effect);
        }
        if (granted.isEmpty()) GRANTED.remove(p.getUUID());
        attributes(p, a);
        climbFlag(p, a == Ability.SPIDER);
    }

    /** Ends everything the ability gave (leaving, dying, server stopping). */
    public static void stop(ServerPlayer p) {
        Set<Holder<MobEffect>> granted = GRANTED.remove(p.getUUID());
        if (granted != null) granted.forEach(e -> removeOurs(p, e));
        LAST_WET.remove(p.getUUID());
        attributes(p, null);
        climbFlag(p, false);
    }

    // ---- effects ----

    /** The level we give each effect at (0 = I): Speed II for the fox, level I for the rest. */
    private static int amplifier(Holder<MobEffect> effect) {
        return effect.equals(MobEffects.SPEED) ? 1 : 0;
    }

    private static boolean isOurs(Holder<MobEffect> effect, MobEffectInstance e) {
        return e.isAmbient() && !e.isVisible() && !e.isInfiniteDuration() && e.getDuration() <= DURATION && e.getAmplifier() == amplifier(effect);
    }

    private static MobEffectInstance instance(Holder<MobEffect> effect, int duration) {
        return new MobEffectInstance(effect, duration, amplifier(effect), true, false, true);
    }

    private static void give(ServerPlayer p, Holder<MobEffect> effect) {
        MobEffectInstance now = p.getEffect(effect);
        // one tick short of a multiple of 50: putting the item in again and again never heals at once
        if (now == null) p.addEffect(instance(effect, DURATION - 1));
        else if (isOurs(effect, now)) {
            if (now.getDuration() < REFRESH) p.addEffect(instance(effect, now.getDuration() + RENEW));
        } else if (now.getAmplifier() < amplifier(effect) || now.getAmplifier() == amplifier(effect) && now.endsWithin(220)) {
            // a weaker one (vanilla keeps it hidden underneath, see removeOurs) or a potion about to run out: take over
            p.addEffect(instance(effect, DURATION - 1));
        } // anything else (potion, beacon, command) is at least as good: leave it alone
    }

    private static void removeOurs(ServerPlayer p, Holder<MobEffect> effect) {
        MobEffectInstance now = p.getEffect(effect);
        if (now == null || !isOurs(effect, now)) return;
        MobEffectInstance under = ((MobEffectInstanceAccessor) now).lumenbackpacks$hidden();
        p.removeEffect(effect); // takes the weaker effect waiting underneath with it, so put that back
        if (under != null) p.addEffect(under);
    }

    // ---- attributes ----

    private static void attributes(ServerPlayer p, @Nullable Ability a) {
        double reach = a == Ability.ENDERMAN ? Opts.num(a.config(), "extraReach", 1, 0, 8) : 0;
        double health = a == Ability.WARDEN ? Opts.num(a.config(), "extraHealth", 4, 0, 20) : 0;
        modifier(p, Attributes.MOVEMENT_SPEED, SPEED, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL); // the +10% of 0.7.x
        modifier(p, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH, reach, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ENTITY_INTERACTION_RANGE, ENTITY_REACH, reach, AttributeModifier.Operation.ADD_VALUE);
        // extra max health never heals; when it goes away vanilla only trims health above the old maximum
        modifier(p, Attributes.MAX_HEALTH, HEALTH, health, AttributeModifier.Operation.ADD_VALUE);
    }

    private static void modifier(ServerPlayer p, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier now = inst.getModifier(id);
        if (amount == 0) {
            if (now != null) inst.removeModifier(id);
        } else if (now == null || now.amount() != amount) {
            inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
        }
    }

    // ---- spider ----

    /** Tells the client mod to start or stop climbing. A client without the mod gets nothing and cannot climb. */
    private static void climbFlag(ServerPlayer p, boolean on) {
        if (on == CLIMBING.contains(p.getUUID())) return;
        if (on) {
            if (!ServerPlayNetworking.canSend(p, ClimbPayload.TYPE)) return;
            CLIMBING.add(p.getUUID());
        } else {
            CLIMBING.remove(p.getUUID());
            if (!ServerPlayNetworking.canSend(p, ClimbPayload.TYPE)) return;
        }
        ServerPlayNetworking.send(p, new ClimbPayload(on));
    }

    /** Sliding down a wall is not falling. Only for clients that really climb (they have the mod). Public for the test. */
    public static void holdWall(ServerPlayer p, boolean clientClimbs) {
        if (clientClimbs && p.horizontalCollision && active(p) == Ability.SPIDER) p.resetFallDistance();
    }

    // ---- damage and XP ----

    private static boolean blocks(ServerPlayer p, DamageSource source) {
        if (active(p) != Ability.BLAZE) return false;
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.STALAGMITE)) return true;
        if (source.getDirectEntity() instanceof SmallFireball ball) {
            ball.discard();
            return true; // vanilla also puts the previous fire ticks back
        }
        return false;
    }

    private static void onHit(LivingEntity victim, DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer p) || source.getDirectEntity() != p || victim == p || source.is(DamageTypes.THORNS)) return;
        if (active(p) != Ability.WARDEN) return;
        int ticks = (int) (20 * Opts.num(Ability.WARDEN.config(), "slownessSeconds", 2, 0, 30));
        if (ticks > 0) victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 1), p);
    }

    /**
     * XP a player is about to receive from an orb (what is left AFTER Mending, so repairs are never boosted). Commands and anything
     * that does not go through an orb is not touched.
     *
     * @param roll a number in [0, 1)
     */
    public static int orbXp(Player player, int amount, double roll) {
        if (!(player instanceof ServerPlayer p) || amount <= 0 || active(p) != Ability.LAPIS) return amount;
        return roll < Opts.num(Ability.LAPIS.config(), "chance", 0.15, 0, 1) ? amount * 2 : amount;
    }

    /** What this player currently holds from us (tests). */
    static List<Holder<MobEffect>> granted(ServerPlayer p) {
        return List.copyOf(GRANTED.getOrDefault(p.getUUID(), Set.of()));
    }
}
