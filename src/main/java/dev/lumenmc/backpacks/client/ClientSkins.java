package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.skin.Skin;
import dev.lumenmc.backpacks.skin.SkinList;
import dev.lumenmc.backpacks.skin.Skins;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;

/** Skins as the client knows them (the server's synced registry). */
public final class ClientSkins {
    private static final Identifier MISSING = Identifier.fromNamespaceAndPath("lumenbackpacks", "textures/entity/backpack/forest.png");

    private ClientSkins() {}

    private static RegistryAccess access() {
        var conn = Minecraft.getInstance().getConnection();
        return conn == null ? null : conn.registryAccess();
    }

    public static Map<Identifier, Skin> all() {
        RegistryAccess a = access();
        return a == null ? Map.of() : Skins.all(a);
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
