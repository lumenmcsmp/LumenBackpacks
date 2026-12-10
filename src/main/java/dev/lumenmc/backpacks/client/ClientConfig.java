package dev.lumenmc.backpacks.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.lumenmc.backpacks.LumenBackpacks;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** config/lumenbackpacks-client.json: per-player settings. */
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ClientConfig instance = new ClientConfig();

    /** Show the small backpack button next to the inventory window. */
    public boolean showInventoryButton = true;
    /** Draw worn backpacks (yours and other players') on the back. */
    public boolean showWornBackpacks = true;

    /** Use the wide backpack window (every row at once) on servers that offer it; off = the scrolling chest window. */
    public boolean wideWindow = true;
    /** Columns of the wide window (6..18, default 18: 162 slots = 18 x 9). More are used when the rows or the screen height do not hold the whole backpack. */
    public int wideColumns = 18;
    /** Rows of the wide window (default 9; 18 x 9 = 162 exactly). */
    public int wideRows = 9;

    public static ClientConfig get() {
        return instance;
    }

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("lumenbackpacks-client.json");
        try {
            if (Files.exists(path)) {
                ClientConfig c = GSON.fromJson(Files.readString(path), ClientConfig.class);
                if (c != null) instance = c;
            }
            Files.writeString(path, GSON.toJson(instance));
        } catch (Exception e) {
            LumenBackpacks.LOGGER.error("Could not read or write {}", path, e);
        }
    }
}
