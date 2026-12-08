package dev.lumenmc.backpacks.client;

import dev.lumenmc.ui.overlay.ScreenButtons;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Direct LumenUI calls. Only reached through {@link UiBridge} after checking the mod is loaded. */
final class UiCalls {
    private UiCalls() {}

    static void addButton(Screen screen, String id, String nameKey, AbstractWidget button, Supplier<int[]> defaultPos) {
        ScreenButtons.add(screen, id, Component.translatable(nameKey), button, defaultPos);
    }

    static void openSkinScreen(Screen parent, BackpackLook look) {
        Minecraft.getInstance().setScreenAndShow(new SkinScreen(parent, look));
    }
}
