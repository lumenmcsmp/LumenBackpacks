package dev.lumenmc.backpacks.ability;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.power.Opts;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The abilities of the ability slot. A plain vanilla item left in the slot gives its ability to whoever WEARS the backpack; taking it
 * back ends it. Which item gives what is configurable ({@code abilities.<id>.item} in the config).
 */
public enum Ability {
    FOX("minecraft:sweet_berries", "+10% speed and Jump Boost I"),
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

    private final String defaultItem;
    private final String englishTip;

    Ability(String defaultItem, String englishTip) {
        this.defaultItem = defaultItem;
        this.englishTip = englishTip;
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
        o.addProperty("item", defaultItem);
        switch (this) {
            case FOX -> o.addProperty("speedBonus", 0.1);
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

    /** The item that gives this ability; a bad id in the config falls back to the default one. */
    public Item item() {
        Identifier id = Identifier.tryParse(Opts.string(config(), "item", defaultItem));
        Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
        return item == Items.AIR ? BuiltInRegistries.ITEM.getValue(Identifier.parse(defaultItem)) : item;
    }

    /** Writes every ability's options into the config, so the file lists them. */
    public static void registerConfig() {
        for (Ability a : values()) a.config();
    }

    /** The ability an item gives, or null. The mod's own items never give one. */
    public static @Nullable Ability of(ItemStack stack) {
        if (stack.isEmpty() || ModItems.isOurs(stack)) return null;
        for (Ability a : values()) if (stack.is(a.item()) && a.enabled()) return a;
        return null;
    }
}
