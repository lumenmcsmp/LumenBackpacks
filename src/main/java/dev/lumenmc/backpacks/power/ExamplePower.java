package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** The reference power: no effect at all. It only counts active seconds in its persistent state, to show how a power keeps data. */
public final class ExamplePower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("example");
    public static final String SECONDS = "seconds";

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.CORE);
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("countSeconds", true);
        return o;
    }

    @Override
    public void tick(PowerContext ctx) {
        if (ctx.config().get("countSeconds").getAsBoolean()) ctx.state().setInt(SECONDS, ctx.state().getInt(SECONDS, 0) + 1);
    }
}
