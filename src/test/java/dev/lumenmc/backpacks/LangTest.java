package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LangTest {
    @Test
    void spanishVariantsGetSpanishAndEverythingElseEnglish() {
        assertEquals("es_ar", Lang.fileFor("es_ar"));
        assertEquals("es_ar", Lang.fileFor("ES_MX"));
        assertEquals("en_us", Lang.fileFor("en_gb"));
        assertEquals("en_us", Lang.fileFor(null));
    }

    @Test
    void bothLangFilesHaveTheSameKeysAndPlaceholders() {
        var en = Lang.load("en_us");
        var es = Lang.load("es_ar");
        assertFalse(en.isEmpty());
        assertEquals(en.keySet(), es.keySet());
        for (String k : en.keySet()) {
            for (String ph : new String[]{"%1$s", "%2$s", "%s"}) {
                assertEquals(en.get(k).contains(ph), es.get(k).contains(ph), "placeholder " + ph + " in " + k);
            }
        }
    }

    @Test
    void everyServerMessageIsTranslated() {
        for (String k : new String[]{"none", "already_worn", "worn", "taken_off", "no_space", "autofeed", "power_on", "power_off", "ender_unavailable"}) {
            String key = "lumenbackpacks.msg." + k;
            assertNotEquals(key, Lang.tr("en_us", key));
            assertNotEquals(key, Lang.tr("es_ar", key));
            assertNotEquals(Lang.tr("en_us", key), Lang.tr("es_ar", key), key + " should differ between languages");
        }
    }

    @Test
    void everyBuiltInSkinHasAnEnglishAndSpanishName() throws Exception {
        Path dir = Path.of("src/main/resources/data/lumenbackpacks/lumenbackpacks/skin");
        try (Stream<Path> files = Files.list(dir)) {
            var names = files.map(p -> p.getFileName().toString().replace(".json", "")).toList();
            assertTrue(names.size() >= 6, "at least six built-in skins");
            for (String n : names) {
                String key = "lumenbackpacks.skin.lumenbackpacks." + n;
                assertTrue(Lang.load("en_us").containsKey(key), "en_us " + key);
                assertTrue(Lang.load("es_ar").containsKey(key), "es_ar " + key);
                assertTrue(Files.exists(Path.of("src/main/resources/assets/lumenbackpacks/textures/entity/backpack/" + n + ".png")), "texture " + n);
                assertTrue(Files.exists(Path.of("src/main/resources/assets/lumenbackpacks/textures/item/backpack/" + n + ".png")), "icon " + n);
            }
        }
    }

    @Test
    void wrapCutsAtSpacesAndKeepsLongWords() {
        var lines = UiItems.wrap("one two three four five six seven eight nine ten", 12);
        assertTrue(lines.stream().allMatch(l -> l.length() <= 12), lines.toString());
        assertEquals("one two three four five six seven eight nine ten", String.join(" ", lines));
        assertEquals(java.util.List.of("supercalifragilistic"), UiItems.wrap("supercalifragilistic", 5));
    }

    @Test
    void everyTooltipKeyWrapsToShortLines() {
        for (String file : new String[]{"en_us", "es_ar"}) {
            for (var e : Lang.load(file).entrySet()) {
                if (!e.getKey().startsWith("lumenbackpacks.ui.")) continue;
                for (String l : UiItems.wrap(e.getValue(), UiItems.WRAP)) assertTrue(l.length() <= UiItems.WRAP + 14, file + " " + e.getKey() + ": " + l);
            }
        }
    }
}
