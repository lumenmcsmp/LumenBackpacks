package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.net.AppearanceRequest;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.resources.Identifier;

/** What the open backpack looks like now: the server's opening data plus any change made from the look picker. */
public final class BackpackLook {
    private Identifier skin;
    private String name;

    public BackpackLook(Identifier skin, String name) {
        this.skin = skin;
        this.name = name;
    }

    public Identifier skin() {
        return skin;
    }

    public String customName() {
        return name;
    }

    /** Remembers and sends a new look. */
    public void apply(Identifier newSkin, String newName) {
        this.skin = newSkin;
        this.name = newName;
        ClientPlayNetworking.send(new AppearanceRequest(newSkin, newName));
    }
}
