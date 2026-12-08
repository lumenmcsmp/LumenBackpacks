package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class ConfigTest {
    @Test
    void fixRepairsHandEdits() {
        Config c = new Config();
        assertEquals(54, c.storageSlots, "default");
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
