package dev.lumenmc.backpacks.power;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Reads power options from the config JSON without ever throwing: a hand edit with the wrong type just falls back to the default. */
public final class Opts {
    private Opts() {}

    public static boolean bool(JsonObject o, String key, boolean def) {
        JsonElement e = o == null ? null : o.get(key);
        if (e == null || !e.isJsonPrimitive()) return def;
        var p = e.getAsJsonPrimitive();
        if (p.isBoolean()) return p.getAsBoolean();
        String s = p.getAsString().strip();
        return s.equalsIgnoreCase("true") ? true : s.equalsIgnoreCase("false") ? false : def;
    }

    public static double num(JsonObject o, String key, double def, double min, double max) {
        JsonElement e = o == null ? null : o.get(key);
        double v = def;
        if (e != null && e.isJsonPrimitive()) {
            try {
                v = e.getAsDouble();
            } catch (RuntimeException ex) {
                v = def;
            }
        }
        if (Double.isNaN(v)) v = def;
        return Math.max(min, Math.min(max, v));
    }

    public static int integer(JsonObject o, String key, int def, int min, int max) {
        return (int) Math.round(num(o, key, def, min, max));
    }

    public static String string(JsonObject o, String key, String def) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : def;
    }

    public static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        JsonElement e = o == null ? null : o.get(key);
        if (e != null && e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) if (x.isJsonPrimitive()) out.add(x.getAsString().strip());
        }
        return out;
    }

    public static JsonArray array(String... values) {
        JsonArray a = new JsonArray();
        for (String v : values) a.add(v);
        return a;
    }
}
