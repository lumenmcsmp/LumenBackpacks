package dev.lumenmc.backpacks.power;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class PowerOptsTest {
    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void badHandEditsFallBackToDefaultsAndClamp() {
        JsonObject o = json("{\"a\":\"nope\",\"b\":[1],\"c\":1000,\"d\":-5,\"e\":\"true\",\"f\":null}");
        assertEquals(6.0, Opts.num(o, "a", 6.0, 1, 32));
        assertEquals(6.0, Opts.num(o, "b", 6.0, 1, 32));
        assertEquals(32, Opts.integer(o, "c", 6, 1, 32), "clamped to the maximum");
        assertEquals(1, Opts.integer(o, "d", 6, 1, 32), "clamped to the minimum");
        assertTrue(Opts.bool(o, "e", false), "the string true counts");
        assertTrue(Opts.bool(o, "missing", true));
        assertFalse(Opts.bool(o, "a", false), "garbage keeps the default");
        assertEquals("x", Opts.string(o, "missing", "x"));
    }

    @Test
    void stringListsIgnoreNonStrings() {
        JsonObject o = json("{\"l\":[\"minecraft:apple\",\" minecraft:bread \",{\"x\":1}],\"n\":5}");
        assertEquals(List.of("minecraft:apple", "minecraft:bread"), Opts.strings(o, "l"));
        assertTrue(Opts.strings(o, "n").isEmpty());
        assertTrue(Opts.strings(o, "missing").isEmpty());
    }

    @Test
    void everyPowerGetsAnEnabledSwitchFirstAndDefaults() {
        for (BackpackPower p : new BackpackPower[]{new MagnetPower(), new AutofeedPower(), new EnderChestPower(), new TotemPower(), new AutoSwitchPower()}) {
            JsonObject d = PowerRegistry.defaultsOf(p);
            assertTrue(d.get("enabled").getAsBoolean(), p.id() + " is enabled by default");
            assertEquals("enabled", d.keySet().iterator().next(), "enabled is the first option");
            assertTrue(d.keySet().containsAll(p.defaultConfig().keySet()));
        }
        JsonObject m = PowerRegistry.defaultsOf(new MagnetPower());
        assertEquals(6.0, m.get("radius").getAsDouble(), "magnet radius defaults to 6 blocks");
        assertEquals(19, PowerRegistry.defaultsOf(new AutofeedPower()).get("hungerThreshold").getAsInt(), "autofeed eats whenever not full");
        assertFalse(PowerRegistry.defaultsOf(new AutofeedPower()).get("message").getAsBoolean(), "autofeed is quiet by default");
    }

    @Test
    void powerItemsHaveRecipeAdvancementModelTextureAndTranslations() throws Exception {
        dev.lumenmc.backpacks.McBootstrapAccess.init();
        for (String n : new String[]{"power_magnet", "power_autofeed", "power_enderchest", "power_totem", "power_autoswitch"}) {
            for (String f : new String[]{"data/lumenbackpacks/recipe/" + n + ".json", "data/lumenbackpacks/advancement/recipes/" + n + ".json",
                    "assets/minecraft/items/" + dev.lumenmc.backpacks.ModItems.POWER_BASES.get(n.substring(6)).builtInRegistryHolder().key().identifier().getPath() + ".json", "assets/lumenbackpacks/models/item/" + n + ".json",
                    "assets/lumenbackpacks/textures/item/" + n + ".png"}) {
                assertTrue(Files.exists(Path.of("src/main/resources/" + f)), f);
            }
            for (String lang : new String[]{"en_us", "es_ar"}) {
                String text = Files.readString(Path.of("src/main/resources/assets/lumenbackpacks/lang/" + lang + ".json"));
                assertTrue(text.contains("\"item.lumenbackpacks." + n + "\""), lang + " name of " + n);
                assertTrue(text.contains("\"lumenbackpacks.power." + n.substring(6) + ".tip\""), lang + " tooltip of " + n);
            }
        }
    }
}
