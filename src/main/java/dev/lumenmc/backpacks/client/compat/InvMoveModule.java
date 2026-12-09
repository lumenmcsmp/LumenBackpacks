package dev.lumenmc.backpacks.client.compat;

import dev.lumenmc.backpacks.client.LumenBackpacksClient;
import me.pieking1215.invmove.InvMoveConfig;
import me.pieking1215.invmove.module.CVComponent;
import me.pieking1215.invmove.module.ModuleImpl;
import me.pieking1215.invmove.module.config.ConfigBool;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

/**
 * LumenBackpacks' entry in InvMove (Movement tab, "LumenBackpacks"): one switch, {@code walk} (on by default), that lets you walk with
 * the backpack window open. It answers FORCE_ENABLE so it also beats another module that only SUGGESTS no movement (LumenUI does that for
 * every container with its buttons unless its own {@code containers} switch is on). A focused text box always stops movement. Only the
 * backpack window is touched; any other chest keeps what InvMove and the other modules say.
 */
public final class InvMoveModule extends ModuleImpl {
    private final ConfigBool walk = m_config.bool("lumenbackpacks.invmove.walk", "walk", true)
            .textFn(InvMoveConfig.MOVEMENT_YES_NO_TEXT);

    @Override
    public String getId() {
        return "lumenbackpacks";
    }

    @Override
    public CVComponent getTitle() {
        return CVComponent.literal("LumenBackpacks");
    }

    @Override
    public Movement shouldAllowMovement(Screen screen) {
        if (!LumenBackpacksClient.isBackpackScreen(screen)) return Movement.PASS;
        if (screen.getFocused() instanceof EditBox) return Movement.FORCE_DISABLE;
        return walk.get() ? Movement.FORCE_ENABLE : Movement.PASS;
    }
}
