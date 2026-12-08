package dev.lumenmc.backpacks.skin;

import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import java.util.Map;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Skins are plain data pack files ({@code data/<ns>/lumenbackpacks/skin/<name>.json}) loaded by a reload listener. They are NOT a
 * registry: a registry (even a data pack one) would be synced to every client and could keep clients without the mod out. Clients that
 * have the mod get the list through an optional payload ({@code net.SkinsPayload}); the others never need it.
 */
public final class Skins {
    private static volatile Map<Identifier, Skin> loaded = Map.of();

    private Skins() {}

    public static void init() {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(LumenBackpacks.id("skins"), new SimpleJsonResourceReloadListener<Skin>(
                Skin.CODEC, FileToIdConverter.json("lumenbackpacks/skin")) {
            @Override
            protected void apply(Map<Identifier, Skin> prepared, ResourceManager manager, ProfilerFiller profiler) {
                loaded = Map.copyOf(prepared);
            }
        });
    }

    /** Replaces the list (tests, and the client when the server's list arrives). */
    public static void set(Map<Identifier, Skin> skins) {
        loaded = Map.copyOf(skins);
    }

    public static Map<Identifier, Skin> all() {
        return loaded;
    }

    public static SkinList list() {
        return new SkinList(all());
    }

    public static Identifier defaultSkin() {
        Identifier id = Identifier.tryParse(Config.INSTANCE.defaultSkin);
        return id != null ? id : LumenBackpacks.id("forest");
    }

    /** The skin a backpack really shows: its own if it still exists, else the configured default, else the first. */
    public static Identifier effective(Identifier stored) {
        return list().resolve(stored, defaultSkin());
    }
}
