package dev.lumenmc.backpacks.skin;

import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * Skins are a synced data pack registry ({@code lumenbackpacks:skin}), so a server data pack adds skins and every client gets the list.
 * The textures themselves come from a resource pack (or this mod for the built-in ones).
 */
public final class Skins {
    public static final ResourceKey<Registry<Skin>> KEY = ResourceKey.createRegistryKey(LumenBackpacks.id("skin"));

    private Skins() {}

    public static void init() {
        DynamicRegistries.registerSynced(KEY, Skin.CODEC);
    }

    public static Map<Identifier, Skin> all(RegistryAccess access) {
        Map<Identifier, Skin> out = new LinkedHashMap<>();
        access.lookup(KEY).ifPresent(reg -> reg.listElements().forEach(h -> out.put(h.key().identifier(), h.value())));
        return out;
    }

    public static SkinList list(RegistryAccess access) {
        return new SkinList(all(access));
    }

    public static Identifier defaultSkin() {
        Identifier id = Identifier.tryParse(Config.INSTANCE.defaultSkin);
        return id != null ? id : LumenBackpacks.id("forest");
    }

    /** The skin a backpack really shows: its own if it still exists, else the configured default, else the first. */
    public static Identifier effective(RegistryAccess access, Identifier stored) {
        return list(access).resolve(stored, defaultSkin());
    }
}
