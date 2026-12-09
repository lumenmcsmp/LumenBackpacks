package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.api.ItemContainerView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Autofeed: when the player is hungry enough, eats one food item from the backpack (and the shulker boxes inside it) with the vanilla
 * eating code ({@code ItemStack.finishUsingItem}: nutrition, saturation, effects, stats, use remainders like bowls), so there is no
 * second implementation of eating to keep in sync. One item leaves the container per meal and vanilla consumes it; nothing is duplicated.
 */
public final class AutofeedPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("autofeed");
    static final String LAST_MEAL = "lastMeal";

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.AUTOFEED);
    }

    @Override
    public int tickInterval() {
        return 20;
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("hungerThreshold", 19); // eats when food level <= this (19 = whenever not full)
        o.addProperty("cooldownSeconds", 3);
        o.addProperty("order", "saturation"); // saturation | cheapest | slot
        o.add("prefer", Opts.array()); // item ids eaten first, in this order
        o.add("blacklist", Opts.array("minecraft:pufferfish", "minecraft:spider_eye", "minecraft:poisonous_potato", "minecraft:rotten_flesh",
                "minecraft:chorus_fruit"));
        o.add("reserve", Opts.array()); // item ids never eaten down to the last one
        o.addProperty("allowGoldenApples", false);
        o.addProperty("useShulkers", true);
        o.addProperty("message", false);
        return o;
    }

    @Override
    public void tick(PowerContext ctx) {
        if (!ctx.enabled()) return;
        feed(ctx);
    }

    /** One autofeed pass. Returns true when the player ate. */
    static boolean feed(PowerContext ctx) {
        ServerPlayer p = ctx.player();
        JsonObject cfg = ctx.config();
        if (!p.isAlive() || p.isSpectator() || p.getAbilities().invulnerable) return false;
        if (p.getFoodData().getFoodLevel() > Opts.integer(cfg, "hungerThreshold", 19, 0, 19)) return false;
        ServerLevel level = p.level();
        long now = level.getGameTime();
        long last = ctx.state().getLong(LAST_MEAL, Long.MIN_VALUE / 2);
        long cooldown = Opts.integer(cfg, "cooldownSeconds", 3, 0, 3600) * 20L;
        if (now < last) last = Long.MIN_VALUE / 2; // world time went backwards (new world, command): do not stay stuck
        if (now - last < cooldown) return false;

        FoodRules.Settings rules = new FoodRules.Settings(FoodRules.Order.parse(Opts.string(cfg, "order", "saturation")),
                FoodRules.ids(Opts.strings(cfg, "blacklist")), FoodRules.ids(Opts.strings(cfg, "reserve")),
                FoodRules.idList(Opts.strings(cfg, "prefer")), Opts.bool(cfg, "allowGoldenApples", false));
        List<ItemContainerView> views = Powers.storageViews(p, ctx.backpack(), Opts.bool(cfg, "useShulkers", true));
        List<FoodRules.Candidate> found = new ArrayList<>();
        for (int v = 0; v < views.size(); v++) {
            ItemContainerView view = views.get(v);
            for (int i = 0; i < view.size(); i++) {
                ItemStack s = view.get(i);
                if (FoodRules.edible(s, rules)) found.add(new FoodRules.Candidate(s, v, i));
            }
        }
        FoodRules.Candidate pick = FoodRules.choose(found, rules, 20 - p.getFoodData().getFoodLevel());
        if (pick == null) return false;
        ItemStack sample = pick.stack().copyWithCount(1);
        List<ItemStack> taken = views.get(pick.viewIndex()).extract(s -> ItemStack.isSameItemSameComponents(s, sample), 1);
        if (taken.isEmpty()) return false;
        ctx.state().setLong(LAST_MEAL, now);
        ItemStack meal = taken.get(0);
        Component name = meal.getHoverName();
        ItemStack left = meal.finishUsingItem(level, p); // vanilla: effects, nutrition, stats, use remainder (bowl...)
        if (!left.isEmpty()) p.handleExtraItemsCreatedOnUse(left);
        if (Opts.bool(cfg, "message", false)) BackpackAccess.msg(p, "lumenbackpacks.msg.autofeed", name.getString());
        return true;
    }
}
