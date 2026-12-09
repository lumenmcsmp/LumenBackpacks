package dev.lumenmc.backpacks.power;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect;

/** Which food autofeed may eat and in what order. Pure rules (no player), so unit tests cover them. */
public final class FoodRules {
    public enum Order {
        /** Highest saturation first. */
        SATURATION,
        /** Least nutrition first: spends the cheap food, keeps the good one for later. */
        CHEAPEST,
        /** Backpack order (slot by slot, the backpack before its shulker boxes). */
        SLOT;

        public static Order parse(String s) {
            if (s != null) for (Order o : values()) if (o.name().equalsIgnoreCase(s.strip())) return o;
            return SATURATION;
        }
    }

    /** What the player configured. {@code blacklist}, {@code reserve} and {@code prefer} hold item ids. */
    public record Settings(Order order, Set<Identifier> blacklist, Set<Identifier> reserve, List<Identifier> prefer, boolean allowGolden) {}

    private FoodRules() {}

    public static Set<Identifier> ids(List<String> raw) {
        Set<Identifier> out = new HashSet<>();
        for (String s : raw) {
            Identifier id = Identifier.tryParse(s);
            if (id != null) out.add(id);
        }
        return out;
    }

    public static List<Identifier> idList(List<String> raw) {
        List<Identifier> out = new ArrayList<>();
        for (String s : raw) {
            Identifier id = Identifier.tryParse(s);
            if (id != null && !out.contains(id)) out.add(id);
        }
        return out;
    }

    static Identifier idOf(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem());
    }

    /** True for anything with a bad side effect: harmful status effects (pufferfish, spider eye, rotten flesh...) or a random teleport (chorus fruit). */
    public static boolean hasBadEffects(ItemStack s) {
        SuspiciousStewEffects stew = s.get(DataComponents.SUSPICIOUS_STEW_EFFECTS); // a stew's effects are not consume effects
        if (stew != null) for (SuspiciousStewEffects.Entry e : stew.effects()) if (e.effect().value().getCategory() == MobEffectCategory.HARMFUL) return true;
        Consumable c = s.get(DataComponents.CONSUMABLE);
        if (c == null) return false;
        for (ConsumeEffect e : c.onConsumeEffects()) {
            if (e instanceof TeleportRandomlyConsumeEffect) return true;
            if (e instanceof ApplyStatusEffectsConsumeEffect a) {
                for (MobEffectInstance m : a.effects()) if (m.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) return true;
            }
        }
        return false;
    }

    public static boolean isGolden(ItemStack s) {
        return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    /** May autofeed eat this stack at all? */
    public static boolean edible(ItemStack s, Settings cfg) {
        if (s.isEmpty() || s.get(DataComponents.FOOD) == null || s.get(DataComponents.CONSUMABLE) == null) return false;
        if (cfg.blacklist().contains(idOf(s))) return false;
        if (isGolden(s) && !cfg.allowGolden()) return false;
        return !hasBadEffects(s);
    }

    /** A place food was found: the stack (live) and where, in iteration order. */
    public record Candidate(ItemStack stack, int viewIndex, int slot) {}

    /**
     * The best candidate to eat now, or null. Candidates must already be {@link #edible}. A reserved item is skipped when eating it would
     * use up the last one the player has (counted over every candidate).
     *
     * <p>Nothing is wasted when possible: the best food (prefer list, then order) among those whose nutrition fits in {@code room} (the
     * missing hunger points); when none fits, the smallest one.
     */
    public static Candidate choose(List<Candidate> all, Settings cfg, int room) {
        Map<Item, Integer> totals = new HashMap<>();
        for (Candidate c : all) totals.merge(c.stack().getItem(), c.stack().getCount(), Integer::sum);
        List<Candidate> ok = new ArrayList<>();
        for (Candidate c : all) {
            if (cfg.reserve().contains(idOf(c.stack())) && totals.getOrDefault(c.stack().getItem(), 0) <= 1) continue;
            ok.add(c);
        }
        Comparator<Candidate> byPrefer = Comparator.comparingInt(c -> {
            int i = cfg.prefer().indexOf(idOf(c.stack()));
            return i < 0 ? Integer.MAX_VALUE : i;
        });
        Comparator<Candidate> byOrder = switch (cfg.order()) {
            case SATURATION -> Comparator.comparingDouble((Candidate c) -> -food(c).saturation());
            case CHEAPEST -> Comparator.comparingInt((Candidate c) -> food(c).nutrition());
            case SLOT -> (a, b) -> 0;
        };
        Comparator<Candidate> best = byPrefer.thenComparing(byOrder);
        Comparator<Candidate> byFit = Comparator.comparingInt(c -> food(c).nutrition() <= room ? 0 : food(c).nutrition());
        ok.sort(byFit.thenComparing(best)); // stable: ties keep backpack order
        return ok.isEmpty() ? null : ok.get(0);
    }

    private static FoodProperties food(Candidate c) {
        return c.stack().get(DataComponents.FOOD);
    }
}
