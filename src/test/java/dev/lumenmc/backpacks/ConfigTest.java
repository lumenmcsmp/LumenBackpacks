package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class ConfigTest {
    @Test
    void fixRepairsHandEdits() {
        Config c = new Config();
        c.rows = 99;
        c.tooltipLines = -3;
        c.defaultSkin = " ";
        c.powers = null;
        c.fix();
        assertEquals(BackpackLayout.MAX_ROWS, c.rows);
        assertEquals(0, c.tooltipLines);
        assertEquals("lumenbackpacks:forest", c.defaultSkin);
        assertNotNull(c.powers);
        c.rows = -1;
        c.fix();
        assertEquals(BackpackLayout.MIN_ROWS, c.rows);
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
