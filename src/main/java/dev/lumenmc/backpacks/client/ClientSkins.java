package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.skin.Skin;
import dev.lumenmc.backpacks.skin.SkinList;
import dev.lumenmc.backpacks.skin.Skins;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** Skins as the client knows them: the list the server sent (an optional channel; nothing arrives from servers without the mod). */
public final class ClientSkins {
    private static final Identifier MISSING = Identifier.fromNamespaceAndPath("lumenbackpacks", "textures/entity/backpack/forest.png");
    private static volatile Map<Identifier, Skin> received = Map.of();

    private ClientSkins() {}

    static void set(Map<Identifier, Skin> skins) {
        received = Map.copyOf(skins);
    }

    static void clear() {
        received = Map.of();
    }

    public static Map<Identifier, Skin> all() {
        return received;
    }

    public static SkinList list() {
        return new SkinList(all());
    }

    /** The texture to draw for a stored skin id (falls back to the default skin, then to the forest one). */
    public static Identifier textureFor(Identifier stored) {
        Map<Identifier, Skin> all = all();
        Identifier id = new SkinList(all).resolve(stored, Skins.defaultSkin());
        Skin s = id == null ? null : all.get(id);
        return s == null ? MISSING : s.textureFor(id);
    }
}
