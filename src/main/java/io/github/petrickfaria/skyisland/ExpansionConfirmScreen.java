package io.github.petrickfaria.skyisland;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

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
        addRenderableWidget(Button.builder(text("confirm"), button -> finish(true))
                .bounds(left, height - 29, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> finish(false))
                .bounds(width - left - buttonWidth, height - 29, buttonWidth, 20).build());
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
        ClientPacketDistributor.sendToServer(new ExpansionPackets.Decision(preview.menuId(), preview.revision(), confirmed));
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.enableScissor(left, listTop, left + panelWidth, height - 39);
        list.render(graphics, mouseX, mouseY, partialTick);
        graphics.disableScissor();
        graphics.drawCenteredString(font, title, width / 2, 12, 0xffffffff);
        explanation.visitLines(net.minecraft.client.gui.TextAlignment.CENTER, width / 2, 27, 10, graphics.textRenderer());
        graphics.drawString(font, text("current", preview.level(), dimensions(preview.currentDiameter())), left + 6, currentY, 0xffffffff);
        graphics.drawString(font, text("next", preview.target(), dimensions(preview.targetDiameter())), left + 6, currentY + 11, 0xffffffff);
        graphics.drawString(font, text("occupied", preview.occupied()), left + 6, currentY + 22, 0xffffffff);
        graphics.drawString(font, text("obstacles"), left + 6, currentY + 34, 0xffffffa0);
        Component hovered = list.hoveredLabel(mouseX, mouseY);
        if (hovered != null) graphics.setTooltipForNextFrame(hovered, mouseX, mouseY);
    }

    private static String dimensions(int size) {
        return size + " × " + size + " × " + IslandShape.HEIGHT;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("skyisland.expansion." + key, arguments);
    }

    private final class ObstacleList extends ObjectSelectionList<ObstacleEntry> {
        ObstacleList(Minecraft client, int top, int bottom) {
            super(client, panelWidth, Math.max(0, bottom - top), top, 14);
            setX(left);
            for (var row : preview.rows()) addEntry(new ObstacleEntry(row));
        }

        @Override
        public int getRowWidth() {
            return panelWidth - 24;
        }

        @Override
        protected int scrollBarX() {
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
            color = row.entity() ? 0xffffdfae : 0xffffffff;
        }

        @Override
        public Component getNarration() {
            return label;
        }

        @Override
        public void renderContent(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            String fitted = font.plainSubstrByWidth(label.getString(), getContentWidth() - 5);
            graphics.drawString(font, fitted, getContentX() + 2, getContentY() + 2, color, false);
        }
    }
}
