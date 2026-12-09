package dev.lumenmc.backpacks.ability;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.power.Opts;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/**
 * The abilities. Each one is a per-player switch on the backpack (off by default): while it is on and the backpack is WORN, the ability
 * works. The server can turn one off for everybody ({@code abilities.<id>.enabled} in the config). Until 0.13 an ability came from a
 * vanilla item left in the ability slot; the slot is retired and whatever sat in it is kept (see {@code BackpackData#read}).
 */
public enum Ability {
    FOX("minecraft:sweet_berries", "Speed II"),
    SPIDER("minecraft:spider_eye", "Climb walls (needs the mod on your game)"),
    BLAZE("minecraft:blaze_rod", "No fall damage; small fireballs do nothing"),
    BAT("minecraft:golden_carrot", "Night Vision"),
    SQUID("minecraft:glow_ink_sac", "Breathe under water, see in it"),
    MAGMA_CUBE("minecraft:magma_cream", "Fire Resistance"),
    QUARTZ("minecraft:quartz_block", "Haste I"),
    ENDERMAN("minecraft:ender_eye", "+1 block of reach"),
    LAPIS("minecraft:lapis_block", "15% chance of double XP from orbs"),
    DRAGON("minecraft:dragon_breath", "Regeneration I and Strength I"),
    WARDEN("minecraft:sculk_catalyst", "+2 hearts; what you hit is slowed");

    private final String icon;
    private final String englishTip;

    Ability(String icon, String englishTip) {
        this.icon = icon;
        this.englishTip = englishTip;
    }

    /** Key of this ability's switch in the backpack's saved power state (not a registered id, just a name). */
    public Identifier stateId() {
        return LumenBackpacks.id("ability_" + id());
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String nameKey() {
        return "lumenbackpacks.ability." + id();
    }

    public String tipKey() {
        return nameKey() + ".tip";
    }

    /** English fallback for clients without the mod. Must match en_us.json. */
    public String englishName() {
        String s = id().replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public String englishTip() {
        return englishTip;
    }

    private JsonObject defaults() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled", true);
        switch (this) {
            case ENDERMAN -> o.addProperty("extraReach", 1.0);
            case LAPIS -> o.addProperty("chance", 0.15);
            case WARDEN -> {
                o.addProperty("extraHealth", 4);
                o.addProperty("slownessSeconds", 2);
            }
            default -> {}
        }
        return o;
    }

    /** This ability's options as configured (defaults filled in). */
    public JsonObject config() {
        return Config.INSTANCE.abilityConfig(id(), defaults());
    }

    public boolean enabled() {
        return Opts.bool(config(), "enabled", true);
    }

    /** The vanilla item that stands for this ability in the window (the item that used to give it). */
    public Item icon() {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(icon));
    }

    /** Writes every ability's options into the config, so the file lists them. */
    public static void registerConfig() {
        for (Ability a : values()) a.config();
    }
}
