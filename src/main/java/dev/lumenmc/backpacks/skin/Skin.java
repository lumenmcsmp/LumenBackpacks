package dev.lumenmc.backpacks.skin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.resources.Identifier;

/**
 * A backpack look. A data pack entry in {@code data/<ns>/lumenbackpacks/skin/<name>.json}; the file name is the skin id.
 *
 * @param texture the worn model's texture; default {@code <ns>:textures/entity/backpack/<name>.png}
 * @param name    display name (plain text); default is the lang key {@code lumenbackpacks.skin.<ns>.<name>}
 * @param color   ARGB swatch color used by the picker when no texture is available
 * @param order   sort position in the picker (lower first, ties by id)
 */
public record Skin(Optional<Identifier> texture, Optional<String> name, int color, int order) {
    public static final Codec<Skin> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.optionalFieldOf("texture").forGetter(Skin::texture),
            Codec.STRING.optionalFieldOf("name").forGetter(Skin::name),
            Codec.INT.optionalFieldOf("color", 0xFF808080).forGetter(Skin::color),
            Codec.INT.optionalFieldOf("order", 100).forGetter(Skin::order)
    ).apply(i, Skin::new));

    public Identifier textureFor(Identifier id) {
        return texture.orElseGet(() -> Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/entity/backpack/" + id.getPath() + ".png"));
    }

    public String langKey(Identifier id) {
        return "lumenbackpacks.skin." + id.getNamespace() + "." + id.getPath();
    }
}
