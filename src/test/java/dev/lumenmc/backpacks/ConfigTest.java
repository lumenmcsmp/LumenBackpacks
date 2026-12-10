package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class ConfigTest {
    @Test
    void fixRepairsHandEdits() {
        Config c = new Config();
        assertEquals(162, c.storageSlots, "default");
        c.storageSlots = 99;
        c.tooltipLines = -3;
        c.defaultSkin = " ";
        c.powers = null;
        c.fix();
        assertEquals(108, c.storageSlots);
        assertEquals(0, c.tooltipLines);
        assertEquals("lumenbackpacks:forest", c.defaultSkin);
        assertNotNull(c.powers);
        c.storageSlots = -1;
        c.fix();
        assertEquals(27, c.storageSlots);
        c.storageSlots = 60;
        c.fix();
        assertEquals(54, c.storageSlots, "60 is closer to 54 than to 81");
        c.storageSlots = 81;
        c.fix();
        assertEquals(81, c.storageSlots, "valid values are kept");
    }

    @Test
    void strawBedDefaultsAndRepair() {
        Config c = new Config();
        assertTrue(c.strawBed.enabled);
        assertEquals(10, c.strawBed.cooldownSeconds);
        assertFalse(c.strawBed.requireHayBale);
        c.strawBed = null;
        c.fix();
        assertNotNull(c.strawBed);
        c.strawBed.cooldownSeconds = -5;
        c.fix();
        assertEquals(0, c.strawBed.cooldownSeconds);
        Config fromOldFile = new com.google.gson.Gson().fromJson("{\"storageSlots\":54}", Config.class);
        assertNotNull(fromOldFile.strawBed, "a config file from 0.8.0 has no strawBed section: the defaults apply");
        assertTrue(fromOldFile.strawBed.enabled);
    }

    @Test
    void oldAutofeedThresholdMovesOnceAndOtherValuesStay() {
        for (int[] c : new int[][]{{14, 19}, {10, 10}, {18, 18}}) {
            Config cfg = new Config();
            JsonObject feed = new JsonObject();
            feed.addProperty("hungerThreshold", c[0]);
            feed.addProperty("message", true);
            cfg.powers.put("lumenbackpacks:autofeed", feed);
            cfg.fix();
            assertEquals(c[1], feed.get("hungerThreshold").getAsInt());
            assertTrue(feed.get("message").getAsBoolean(), "other values are untouched");
            feed.addProperty("hungerThreshold", 14);
            cfg.fix();
            assertEquals(14, feed.get("hungerThreshold").getAsInt(), "chosen again after the upgrade: kept");
        }
    }

    @Test
    void powerConfigKeepsUserValuesAndAddsMissingDefaults() {
        Config c = new Config();
        JsonObject user = new JsonObject();
        user.addProperty("radius", 12);
        c.powers.put("mod:p", user);
        JsonObject defaults = new JsonObject();
        defaults.addProperty("radius", 5);
        defaults.addProperty("enabled", true);
        JsonObject merged = c.powerConfig("mod:p", defaults);
        assertEquals(12, merged.get("radius").getAsInt(), "the user's value wins");
        assertTrue(merged.get("enabled").getAsBoolean(), "a new default is added");
        assertSame(merged, c.powers.get("mod:p"), "and it lands in the config so it gets written to the file");
        assertEquals(5, c.powerConfig("mod:other", defaults).get("radius").getAsInt());
    }
}
