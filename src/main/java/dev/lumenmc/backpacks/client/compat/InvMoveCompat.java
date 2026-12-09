package dev.lumenmc.backpacks.client.compat;

import me.pieking1215.invmove.InvMove;
import me.pieking1215.invmove.fabric.InvMoveInitializer;

/** The {@code invmove} entrypoint: InvMove calls it, so nothing here loads unless InvMove is installed. */
public final class InvMoveCompat implements InvMoveInitializer {
    @Override
    public void init() {
        InvMove.registerModule(new InvMoveModule());
    }
}
