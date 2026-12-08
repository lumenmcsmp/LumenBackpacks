package dev.lumenmc.backpacks;

/** Lets tests in other packages boot the vanilla registries. */
public final class McBootstrapAccess {
    private McBootstrapAccess() {}

    public static void init() {
        McBootstrap.init();
    }
}
