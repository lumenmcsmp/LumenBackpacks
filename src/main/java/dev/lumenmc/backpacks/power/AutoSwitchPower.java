package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** AutoSwitch: the upgrade and its options. The behaviour is in {@link AutoSwitch}, driven by mining and attacking, not by the tick. */
public final class AutoSwitchPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("autoswitch");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.AUTOSWITCH);
    }

    @Override
    public int tickInterval() {
        return 200;
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("blocks", true);
        o.addProperty("weapons", true);
        o.addProperty("returnToPrevious", true); // select the hotbar slot you had again (a backpack tool always goes back)
        o.addProperty("returnDelayTicks", 30); // idle time before going back
        o.addProperty("minDurability", 5); // never switch to a tool with this much durability left or less
        o.addProperty("preferSilkTouchAndFortune", true);
        o.addProperty("pauseWhenSneaking", false);
        return o;
    }

    @Override
    public void onDeactivate(PowerContext ctx) {
        AutoSwitch.finish(ctx.player());
    }
}
