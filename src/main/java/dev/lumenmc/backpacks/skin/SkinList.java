package dev.lumenmc.backpacks.skin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** The ordered list of skins the picker shows, and the choice rules around it. Pure, so it is unit tested. */
public final class SkinList {
    private final List<Identifier> ids;

    public SkinList(Map<Identifier, Skin> skins) {
        List<Map.Entry<Identifier, Skin>> sorted = new ArrayList<>(skins.entrySet());
        sorted.sort(Comparator.<Map.Entry<Identifier, Skin>>comparingInt(e -> e.getValue().order()).thenComparing(e -> e.getKey().toString()));
        ids = sorted.stream().map(Map.Entry::getKey).toList();
    }

    public List<Identifier> ids() {
        return ids;
    }

    public boolean contains(Identifier id) {
        return id != null && ids.contains(id);
    }

    /** The skin to use: {@code wanted} if it exists, else {@code fallback} if it exists, else the first one, else null. */
    public Identifier resolve(Identifier wanted, Identifier fallback) {
        if (contains(wanted)) return wanted;
        if (contains(fallback)) return fallback;
        return ids.isEmpty() ? null : ids.getFirst();
    }

    /** The skin {@code step} places after {@code current}, wrapping around. */
    public Identifier cycle(Identifier current, int step) {
        if (ids.isEmpty()) return null;
        int i = ids.indexOf(current);
        if (i < 0) return ids.getFirst();
        return ids.get(Math.floorMod(i + step, ids.size()));
    }
}
