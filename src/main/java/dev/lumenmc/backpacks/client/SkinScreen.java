package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.skin.Skin;
import dev.lumenmc.ui.screen.LumenScreen;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** The skin picker (LumenUI): a name box and a page of skins with previews. Choosing a skin applies it at once. */
final class SkinScreen extends LumenScreen {
    private final BackpackLook backpack;
    private final Map<Identifier, Skin> skins = ClientSkins.all();
    private final List<Identifier> ids = ClientSkins.list().ids();
    private EditBox nameBox;
    private int page;

    SkinScreen(net.minecraft.client.gui.screens.Screen parent, BackpackLook backpack) {
        super(UiBridge.title(), parent);
        this.backpack = backpack;
    }

    @Override
    protected void init() {
        var area = contentArea();
        String keep = nameBox != null ? nameBox.getValue() : backpack.customName();
        int boxW = Math.min(200, area.w());
        nameBox = new EditBox(this.font, this.width / 2 - boxW / 2, area.y(), boxW, 20, Component.translatable("lumenbackpacks.skins.name"));
        nameBox.setMaxLength(BackpackAccess.NAME_MAX);
        nameBox.setHint(Component.translatable("lumenbackpacks.skins.name_hint"));
        nameBox.setValue(keep);
        addRenderableWidget(nameBox);

        int top = area.y() + 28;
        int availW = area.w();
        int cols = Math.max(1, Math.min(6, (availW + 4) / (SkinCell.W + 4)));
        int rows = Math.max(1, (area.y() + area.h() - top - 24) / (SkinCell.H + 4));
        int perPage = cols * rows;
        int pages = Math.max(1, (ids.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        int gridW = cols * (SkinCell.W + 4) - 4;
        int left = this.width / 2 - gridW / 2;
        for (int i = 0; i < perPage; i++) {
            int idx = page * perPage + i;
            if (idx >= ids.size()) break;
            Identifier id = ids.get(idx);
            int cx = left + (i % cols) * (SkinCell.W + 4);
            int cy = top + (i / cols) * (SkinCell.H + 4);
            addRenderableWidget(new SkinCell(cx, cy, id, skins.get(id), () -> id.equals(backpack.skin()), () -> backpack.apply(id, nameBox.getValue())));
        }
        if (pages > 1) {
            int by = top + rows * (SkinCell.H + 4);
            addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1, pages)).bounds(this.width / 2 - 50, by, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal((page + 1) + "/" + pages), b -> {}).bounds(this.width / 2 - 28, by, 56, 20).build()).active = false;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1, pages)).bounds(this.width / 2 + 30, by, 20, 20).build());
        }
        addDoneButton();
    }

    private void turn(int step, int pages) {
        page = Math.floorMod(page + step, pages);
        rebuildWidgets();
    }

    @Override
    protected void onLeave() {
        if (!nameBox.getValue().equals(backpack.customName())) backpack.apply(backpack.skin(), nameBox.getValue());
    }
}
