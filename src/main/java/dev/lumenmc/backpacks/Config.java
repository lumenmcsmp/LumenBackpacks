package dev.lumenmc.backpacks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** config/lumenbackpacks.json. Read when the server starts. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static Config INSTANCE = new Config();
    /** True when the file on disk could not be parsed: it is the user's, so it is never overwritten (fix it and restart). */
    private static boolean brokenFile;

    /**
     * Storage slots per backpack: 27 x 1..8, i.e. 27, 54, 81, 108, 135, 162, 189 or 216 (default 162). Other values are rounded to the nearest valid one. A backpack never
     * shrinks below what its items need, so lowering this never loses anything; raising it grows existing backpacks.
     */
    public int storageSlots = BackpackLayout.DEFAULT_STORAGE;
    /** When a migration claim is delivered and the player wears no backpack, wear the first one delivered. */
    public boolean claimEquip = true;
    /** Show the powers page (the switches of the powers and the abilities; the key keeps its old name). */
    public boolean powerSlot = true;
    /** Show the three tool slots (one tool or damageable item each). */
    public boolean toolSlot = true;
    /**
     * Right click with the backpack in hand wears it when the back slot is free (else it opens); Shift + right click does the other thing.
     * When off, right click opens and Shift + right click wears.
     */
    public boolean rightClickEquips = true;
    /** Skin given to a backpack that never picked one (an id of the lumenbackpacks:skin registry). */
    public String defaultSkin = "lumenbackpacks:forest";
    /** Item lines the tooltip lists before "and N more". */
    public int tooltipLines = 5;
    /** One section per power id: the power's own options. Powers add their defaults here the first time they register. */
    public Map<String, JsonObject> powers = new LinkedHashMap<>();

    /** One section per ability: {@code enabled} (the server's switch) and its numbers. An old {@code item} entry is ignored. */
    public Map<String, JsonObject> abilities = new LinkedHashMap<>();

    /** The straw bed button of the upgrades page. */
    public StrawBed strawBed = new StrawBed();

    public static final class StrawBed {
        /** Show the button and allow the bed. */
        public boolean enabled = true;
        /** Seconds between two uses per player. */
        public int cooldownSeconds = 10;
        /** When true, a use takes 1 hay bale from the open backpack or the inventory (only when the player really goes to sleep). */
        public boolean requireHayBale = false;
    }

    /** Portable workstations of the powers page: each one opens the vanilla window (works for clients without the mod). */
    public Workstations workstations = new Workstations();

    public static final class Workstations {
        public boolean craftingTable = true;
        public boolean stonecutter = true;
        public boolean furnace = true;
    }

    /** Clients with the mod may get the wide window (all rows at once, no scrolling) when they ask for it. */
    public boolean wideWindow = true;

    /**
     * All five tool slots in the control row of the window (chest window and wide window). {@code false} = the 0.12 row: three tool slots
     * (the other two only on the upgrades page of the chest window), scroll up/down and the ender chest in the row.
     */
    public boolean fiveToolRow = true;

    /** "Save in backpack": what does not fit your inventory goes into the worn backpack. */
    public Overflow overflow = new Overflow();

    public static final class Overflow {
        /** Global switch. When false nobody's pickups go to the backpack, whatever their own switch says. */
        public boolean enabled = true;
    }

    /** "Void": a player's listed pickups are discarded (no trash can, nothing is kept). */
    public VoidItems voidItems = new VoidItems();

    public static final class VoidItems {
        /** Global switch. When false nothing is ever discarded, whatever the players' switches say. */
        public boolean enabled = true;
        /** Tell the player (action bar) what was discarded. */
        public boolean notify = false;
    }

    /** The backpack bucket and the water and lava tanks of the backpack. */
    public Bucket bucket = new Bucket();

    public static final class Bucket {
        /** Global switch. When false the bucket does nothing (the tanks keep their water and lava). */
        public boolean enabled = true;
        /** Sources each tank holds (1 use = 1 source placed or picked up). */
        public int capacity = 64;
        /** Water tanks per backpack, 1 or 2 (default 2): with 2 the water tank holds twice {@link #capacity} (two tanks of water, like Traveler's Backpack). Lava stays one tank. */
        public int waterTanks = 2;
        /** Creative players place sources without using up the tank. */
        public boolean creativeFree = true;
    }

    /** Which one-time upgrades of old defaults have already run (do not edit). */
    public int configVersion;

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("lumenbackpacks.json");
    }

    /** Loads (and rewrites, so new options show up) the config file; falls back to defaults when it is unreadable. */
    public static void load() {
        Config c = null;
        brokenFile = false;
        try {
            if (Files.exists(path())) c = GSON.fromJson(Files.readString(path()), Config.class);
        } catch (Exception e) {
            brokenFile = true;
            LumenBackpacks.LOGGER.error("Bad config {}: using defaults for now and NOT overwriting the file; fix it and restart", path(), e);
        }
        if (c == null) c = new Config();
        c.fix();
        INSTANCE = c;
        save();
    }

    public static void save() {
        if (brokenFile) return;
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(INSTANCE));
        } catch (Exception e) {
            LumenBackpacks.LOGGER.error("Could not save {}", path(), e);
        }
    }

    /** Repairs values a hand edit can break. */
    public void fix() {
        if (!BackpackLayout.isValidSize(storageSlots)) {
            int fixed = BackpackLayout.roundConfig(storageSlots);
            LumenBackpacks.LOGGER.warn("config storageSlots={} is not a multiple of 27 between 27 and 216: using {}", storageSlots, fixed);
            storageSlots = fixed;
        }
        if (tooltipLines < 0) tooltipLines = 0;
        if (defaultSkin == null || defaultSkin.isBlank()) defaultSkin = "lumenbackpacks:forest";
        if (powers == null) powers = new LinkedHashMap<>();
        powers.values().removeIf(v -> v == null);
        if (abilities == null) abilities = new LinkedHashMap<>();
        abilities.values().removeIf(v -> v == null);
        if (strawBed == null) strawBed = new StrawBed();
        if (workstations == null) workstations = new Workstations();
        if (bucket == null) bucket = new Bucket();
        if (bucket.capacity < 1) bucket.capacity = 1;
        if (bucket.capacity > 100000) bucket.capacity = 100000;
        if (bucket.waterTanks < 1) bucket.waterTanks = 1;
        if (bucket.waterTanks > 2) bucket.waterTanks = 2;
        if (overflow == null) overflow = new Overflow();
        if (voidItems == null) voidItems = new VoidItems();
        if (strawBed.cooldownSeconds < 0) strawBed.cooldownSeconds = 0;
        if (configVersion < 1) {
            // 0.8.0: autofeed eats whenever the player can. Only the old default (14) moves; a chosen value stays.
            JsonObject feed = powers.get("lumenbackpacks:autofeed");
            if (feed != null && feed.get("hungerThreshold") instanceof com.google.gson.JsonPrimitive t && t.isNumber() && t.getAsDouble() == 14) {
                feed.addProperty("hungerThreshold", 19);
            }
            configVersion = 1;
        }
    }

    /**
     * The options of one power: its defaults overlaid with what the config says. Missing keys are added to the config (saved on the
     * next {@link #save()}), so the file lists every option of every registered power.
     */
    public JsonObject powerConfig(String id, JsonObject defaults) {
        return section(powers, id, defaults);
    }

    /** Same, for the abilities. */
    public JsonObject abilityConfig(String id, JsonObject defaults) {
        return section(abilities, id, defaults);
    }

    private static JsonObject section(Map<String, JsonObject> map, String id, JsonObject defaults) {
        JsonObject mine = map.computeIfAbsent(id, k -> new JsonObject());
        defaults.entrySet().forEach(e -> {
            if (!mine.has(e.getKey())) mine.add(e.getKey(), e.getValue().deepCopy());
        });
        return mine;
    }
}
