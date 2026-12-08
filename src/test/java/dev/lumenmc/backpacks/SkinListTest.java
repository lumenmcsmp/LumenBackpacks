package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.skin.Skin;
import dev.lumenmc.backpacks.skin.SkinList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class SkinListTest {
    private static Skin skin(int order) {
        return new Skin(Optional.empty(), Optional.empty(), 0xFF808080, order);
    }

    private static Identifier id(String s) {
        return Identifier.parse(s);
    }

    private SkinList sample() {
        Map<Identifier, Skin> m = new LinkedHashMap<>();
        m.put(id("lumenbackpacks:zeta"), skin(1));
        m.put(id("lumenbackpacks:alpha"), skin(1));
        m.put(id("other:first"), skin(0));
        m.put(id("lumenbackpacks:last"), skin(50));
        return new SkinList(m);
    }

    @Test
    void sortedByOrderThenId() {
        assertEquals(java.util.List.of(id("other:first"), id("lumenbackpacks:alpha"), id("lumenbackpacks:zeta"), id("lumenbackpacks:last")), sample().ids());
    }

    @Test
    void resolveFallsBackToDefaultThenFirst() {
        SkinList l = sample();
        assertEquals(id("lumenbackpacks:zeta"), l.resolve(id("lumenbackpacks:zeta"), id("lumenbackpacks:alpha")));
        assertEquals(id("lumenbackpacks:alpha"), l.resolve(id("gone:skin"), id("lumenbackpacks:alpha")));
        assertEquals(id("other:first"), l.resolve(null, id("gone:too")));
        assertNull(new SkinList(Map.of()).resolve(null, null));
    }

    @Test
    void cycleWrapsBothWays() {
        SkinList l = sample();
        assertEquals(id("lumenbackpacks:alpha"), l.cycle(id("other:first"), 1));
        assertEquals(id("other:first"), l.cycle(id("lumenbackpacks:last"), 1));
        assertEquals(id("lumenbackpacks:last"), l.cycle(id("other:first"), -1));
        assertEquals(id("other:first"), l.cycle(id("unknown:x"), 1));
    }

    @Test
    void defaultTextureAndLangKeyFollowTheId() {
        Skin s = skin(0);
        assertEquals(id("lumenbackpacks:textures/entity/backpack/ocean.png"), s.textureFor(id("lumenbackpacks:ocean")));
        assertEquals("lumenbackpacks.skin.mymod.fancy", s.langKey(id("mymod:fancy")));
        Skin custom = new Skin(Optional.of(id("x:textures/a.png")), Optional.of("Fancy"), 0, 0);
        assertEquals(id("x:textures/a.png"), custom.textureFor(id("lumenbackpacks:ocean")));
    }

    @Test
    void skinCodecReadsAMinimalFile() {
        var json = com.google.gson.JsonParser.parseString("{\"color\": -16711936, \"order\": 3}");
        Skin s = Skin.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(3, s.order());
        assertEquals(-16711936, s.color());
        assertTrue(s.texture().isEmpty() && s.name().isEmpty());
    }
}
