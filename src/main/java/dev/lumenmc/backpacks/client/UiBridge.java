package dev.lumenmc.backpacks.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

/**
 * The only door to LumenUI (an optional dependency). Every call checks the mod is loaded first, so a client without it never touches a
 * LumenUI class: the screen button falls back to a plain button, and "Look" cycles the skins instead of opening the picker.
 */
public final class UiBridge {
    private UiBridge() {}

    public static boolean hasLumenUi() {
        return FabricLoader.getInstance().isModLoaded("lumenui");
    }

    /** Adds a button to a screen at a default position (draggable and hideable through LumenUI when present). */
    public static void addScreenButton(Screen screen, String id, String nameKey, AbstractWidget button, Supplier<int[]> defaultPos) {
        if (hasLumenUi()) {
            UiCalls.addButton(screen, id, nameKey, button, defaultPos);
        } else {
            net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen).add(button);
            int[] p = defaultPos.get();
            button.setX(p[0]);
            button.setY(p[1]);
            net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.beforeExtract(screen).register((s, g, mx, my, dt) -> {
                int[] q = defaultPos.get();
                button.setX(q[0]);
                button.setY(q[1]);
            });
        }
    }

    /** The "Look" button: the skin picker with LumenUI, else the next skin. */
    public static void openLook(Screen from, BackpackLook look) {
        if (hasLumenUi()) {
            UiCalls.openSkinScreen(from, look);
        } else {
            Identifier next = ClientSkins.list().cycle(look.skin(), 1);
            if (next != null) look.apply(next, look.customName());
        }
    }

    public static Component title() {
        return Component.translatable("lumenbackpacks.skins.title");
    }
}
