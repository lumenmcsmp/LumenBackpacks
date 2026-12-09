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
    void everySwitchHasTranslationsAndNoGemFilesAreLeft() throws Exception {
        dev.lumenmc.backpacks.McBootstrapAccess.init();
        for (var u : dev.lumenmc.backpacks.api.Upgrade.values()) {
            for (String lang : new String[]{"en_us", "es_ar"}) {
                String text = Files.readString(Path.of("src/main/resources/assets/lumenbackpacks/lang/" + lang + ".json"));
                assertTrue(text.contains("\"" + u.nameKey() + "\""), lang + " name of " + u);
                assertTrue(text.contains("\"" + u.tipKey() + "\""), lang + " tip of " + u);
                assertFalse(text.contains("\"item.lumenbackpacks.power_" + u.kind() + "\""), lang + ": the gem name is gone");
            }
            for (String f : new String[]{"data/lumenbackpacks/recipe/power_" + u.kind() + ".json", "data/lumenbackpacks/advancement/recipes/power_" + u.kind() + ".json",
                    "assets/lumenbackpacks/models/item/power_" + u.kind() + ".json", "assets/lumenbackpacks/textures/item/power_" + u.kind() + ".png"}) {
                assertFalse(Files.exists(Path.of("src/main/resources/" + f)), f + " must be gone");
            }
        }
        for (var a : dev.lumenmc.backpacks.ability.Ability.values()) {
            for (String lang : new String[]{"en_us", "es_ar"}) {
                String text = Files.readString(Path.of("src/main/resources/assets/lumenbackpacks/lang/" + lang + ".json"));
                assertTrue(text.contains("\"" + a.nameKey() + "\"") && text.contains("\"" + a.tipKey() + "\""), lang + " " + a.id());
            }
        }
    }
}
