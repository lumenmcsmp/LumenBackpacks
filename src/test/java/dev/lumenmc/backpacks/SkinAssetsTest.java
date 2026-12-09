package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every skin of the data pack is complete: textures, item model, chest override and names in both languages. */
class SkinAssetsTest {
    private static final Path RES = Path.of("src/main/resources");

    @Test
    void everySkinHasItsArtModelAndNames() throws Exception {
        List<String> skins;
        try (var files = Files.list(RES.resolve("data/lumenbackpacks/lumenbackpacks/skin"))) {
            skins = files.map(f -> f.getFileName().toString().replace(".json", "")).sorted().toList();
        }
        assertEquals(17, skins.size(), skins.toString());
        assertTrue(skins.containsAll(List.of("dragon", "enderman", "fox", "netherite", "creeper", "bee", "wolf", "warden", "bat")));
        String chest = Files.readString(RES.resolve("assets/minecraft/items/chest.json"));
        Path assets = RES.resolve("assets/lumenbackpacks");
        for (String skin : skins) {
            for (String f : List.of("textures/entity/backpack/" + skin + ".png", "textures/item/backpack/" + skin + ".png",
                    "models/item/backpack/" + skin + ".json")) assertTrue(Files.exists(assets.resolve(f)), f);
            assertTrue(chest.contains("\"lumenbackpacks:" + skin + "\""), skin + " in chest.json");
            for (String lang : List.of("en_us", "es_ar")) {
                assertTrue(Files.readString(assets.resolve("lang/" + lang + ".json")).contains("\"lumenbackpacks.skin.lumenbackpacks." + skin + "\""),
                        lang + " " + skin);
            }
        }
    }
}
