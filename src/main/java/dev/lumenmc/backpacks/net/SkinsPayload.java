package dev.lumenmc.backpacks.net;

import dev.lumenmc.backpacks.skin.Skin;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C, only to clients that declared the channel: the server's skin list (data pack files, not a registry). */
public record SkinsPayload(Map<Identifier, Skin> skins) implements CustomPacketPayload {
    public static final Type<SkinsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "skins_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinsPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.skins.size());
        p.skins.forEach((id, s) -> {
            buf.writeUtf(id.toString());
            buf.writeUtf(s.texture().map(Identifier::toString).orElse(""));
            buf.writeUtf(clip(s.name().orElse(""), 256), 256); // a data pack name longer than the limit must not break every join
            buf.writeInt(s.color());
            buf.writeInt(s.order());
        });
    }, buf -> {
        int n = Math.min(buf.readVarInt(), 4096);
        Map<Identifier, Skin> out = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            Identifier id = Identifier.tryParse(buf.readUtf());
            Optional<Identifier> tex = Optional.ofNullable(Identifier.tryParse(buf.readUtf())).filter(x -> !x.getPath().isEmpty());
            String name = buf.readUtf(256);
            int color = buf.readInt();
            int order = buf.readInt();
            if (id != null) out.put(id, new Skin(tex, name.isEmpty() ? Optional.empty() : Optional.of(name), color, order));
        }
        return new SkinsPayload(out);
    });

    static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    @Override
    public Type<SkinsPayload> type() {
        return TYPE;
    }
}
