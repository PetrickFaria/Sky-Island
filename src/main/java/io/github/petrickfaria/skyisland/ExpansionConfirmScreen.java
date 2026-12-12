package io.github.petrickfaria.skyisland;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ExpansionConfirmScreen extends Screen {
    private final IslandScreen parent;
    private final ExpansionPackets.Preview preview;
    private MultiLineLabel explanation;
    private ObstacleList list;
    private int panelWidth, left, currentY, listTop;

    private ExpansionConfirmScreen(IslandScreen parent, ExpansionPackets.Preview preview) {
        super(text("title"));
        this.parent = parent;
        this.preview = preview;
    }

    static void show(ExpansionPackets.Preview preview) {
        Minecraft client = Minecraft.getInstance();
        IslandScreen parent = client.screen instanceof ExpansionConfirmScreen previous ? previous.parent
                : client.screen instanceof IslandScreen island ? island : null;
        if (parent != null && client.player != null && client.player.containerMenu == parent.getMenu()
                && parent.getMenu().containerId == preview.menuId()) {
            client.setScreen(new ExpansionConfirmScreen(parent, preview));
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(360, width - 20);
        left = (width - panelWidth) / 2;
        explanation = MultiLineLabel.create(font, text("body"), panelWidth - 12);
        currentY = 34 + explanation.getLineCount() * 10;
        listTop = currentY + 44;
        list = new ObstacleList(minecraft, listTop, height - 39);
        addWidget(list);
        int buttonWidth = (panelWidth - 8) / 2;
        addRenderableWidget(new Button(left, height - 29, buttonWidth, 20, text("confirm"), button -> finish(true)));
        addRenderableWidget(new Button(width - left - buttonWidth, height - 29, buttonWidth, 20,
                Component.translatable("gui.cancel"), button -> finish(false)));
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        finish(false);
    }

    private void finish(boolean confirmed) {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        ExpansionPackets.respond(preview, confirmed);
        minecraft.setScreen(parent);
    }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        renderBackground(pose);
        var window = minecraft.getWindow();
        double scale = window.getGuiScale();
        RenderSystem.enableScissor((int) (left * scale), window.getHeight() - (int) ((height - 39) * scale),
                (int) (panelWidth * scale), Math.max(0, (int) ((height - 39 - listTop) * scale)));
        try {
            list.render(pose, mouseX, mouseY, partialTick);
        } finally {
            RenderSystem.disableScissor();
        }
        drawCenteredString(pose, font, title, width / 2, 12, 0xffffff);
        explanation.renderCentered(pose, width / 2, 27, 10, 0xe0e0e0);
        drawString(pose, font, text("current", preview.level(), dimensions(preview.level())), left + 6, currentY, 0xffffff);
        drawString(pose, font, text("next", preview.target(), dimensions(preview.target())), left + 6, currentY + 11, 0xffffff);
        drawString(pose, font, text("occupied", preview.occupied()), left + 6, currentY + 22, 0xffffff);
        drawString(pose, font, text("obstacles"), left + 6, currentY + 34, 0xffffa0);
        super.render(pose, mouseX, mouseY, partialTick);
        Component hovered = list.hoveredLabel(mouseX, mouseY);
        if (hovered != null) renderTooltip(pose, hovered, mouseX, mouseY);
    }

    private static String dimensions(int level) {
        int size = IslandShape.diameter(level);
        return size + " × " + size + " × " + IslandShape.HEIGHT;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("skyisland.expansion." + key, arguments);
    }

    private final class ObstacleList extends ObjectSelectionList<ObstacleEntry> {
        ObstacleList(Minecraft client, int top, int bottom) {
            super(client, panelWidth, ExpansionConfirmScreen.this.height, top, bottom, 14);
            setLeftPos(left);
            setRenderSelection(false);
            setRenderTopAndBottom(false);
            for (var row : preview.rows()) addEntry(new ObstacleEntry(row));
        }

        @Override
        public int getRowWidth() {
            return panelWidth - 24;
        }

        @Override
        protected int getScrollbarPosition() {
            return left + panelWidth - 8;
        }

        Component hoveredLabel(int x, int y) {
            if (x < left || x >= left + panelWidth || y < listTop || y >= height - 39) return null;
            var entry = getEntryAtPosition(x, y);
            return entry != null && font.width(entry.label) > getRowWidth() - 5 ? entry.label : null;
        }
    }

    private final class ObstacleEntry extends ObjectSelectionList.Entry<ObstacleEntry> {
        private final Component label;
        private final int color;

        ObstacleEntry(ExpansionObstacles.Row row) {
            label = text(row.entity() ? "entity" : "block", row.count(), Component.translatable(row.description()));
            color = row.entity() ? 0xffdfae : 0xffffff;
        }

        @Override
        public Component getNarration() {
            return label;
        }

        @Override
        public void render(PoseStack pose, int index, int top, int left, int rowWidth, int rowHeight,
                           int mouseX, int mouseY, boolean hovered, float partialTick) {
            String fitted = font.plainSubstrByWidth(label.getString(), rowWidth - 5);
            font.draw(pose, fitted, left + 2, top + 2, color);
        }
    }
}
