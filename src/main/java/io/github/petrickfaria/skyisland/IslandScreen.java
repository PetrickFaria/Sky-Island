package io.github.petrickfaria.skyisland;

import java.io.IOException;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import static io.github.petrickfaria.skyisland.IslandMenu.Field;

@Mod.EventBusSubscriber(modid = SkyIsland.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class IslandScreen extends AbstractContainerScreen<IslandMenu> {
    private static final ResourceLocation[] MATERIAL_SPRITES = {
        ResourceLocation.withDefaultNamespace("block/dirt"),
        ResourceLocation.withDefaultNamespace("block/stone_bricks")
    };
    private static ShaderInstance grayShader;
    private Button xp, expand, link, dirt, bricks;

    IslandScreen(IslandMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 248;
        imageHeight = 239;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(SkyIsland.CORE_MENU.get(), IslandScreen::new));
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        var shader = new ShaderInstance(event.getResourceManager(),
                ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "material_gray"), DefaultVertexFormat.POSITION_TEX);
        event.registerShader(shader, registered -> grayShader = registered);
    }

    @Override
    protected void init() {
        super.init();
        xp = addRenderableWidget(button("xp", 8, 107, 74, () -> click(IslandMenu.COLLECT_XP)));
        expand = addRenderableWidget(button("expand", 86, 107, 76, () -> click(IslandMenu.EXPAND)));
        link = addRenderableWidget(button("detach", 166, 107, 74, this::link));
        dirt = addRenderableWidget(button("withdraw_dirt", 8, 128, 96, () -> click(IslandMenu.WITHDRAW_DIRT)));
        bricks = addRenderableWidget(button("withdraw_bricks", 108, 128, 132, () -> click(IslandMenu.WITHDRAW_BRICKS)));
        updateButtons();
    }

    private Button button(String label, int x, int y, int width, Runnable action) {
        return new Button(leftPos + x, topPos + y, width, 19, tr("button." + label), ignored -> action.run());
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void link() {
        if ((menu.get(Field.FLAGS) & IslandMenu.LINKED) == 0) {
            click(IslandMenu.RELINK);
            return;
        }
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) click(IslandMenu.DETACH);
            minecraft.setScreen(this);
        }, tr("confirm.title"), tr("confirm.body")));
    }

    private void updateButtons() {
        int level = menu.get(Field.LEVEL);
        int flags = menu.get(Field.FLAGS);
        boolean linked = (flags & IslandMenu.LINKED) != 0;
        boolean busy = (flags & IslandMenu.BUSY) != 0;
        boolean canUpgrade = !busy && (level == 0 || linked) && level < IslandShape.MAX_LEVEL;
        int remainingXp = IslandMenu.xpRemaining(level, menu.get(Field.XP));
        xp.active = canUpgrade && remainingXp > 0 && playerXp() >= remainingXp;
        expand.active = (flags & IslandMenu.CAN_EXPAND) != 0;
        expand.setMessage(tr(level == 0 ? "button.activate" : "button.expand"));
        link.visible = level != 0;
        link.active = level != 0 && !busy;
        link.setMessage(tr(linked ? "button.detach" : "button.relink"));
        dirt.active = menu.get(Field.DIRT) > 0;
        bricks.active = menu.get(Field.BRICKS) > 0;
    }

    @Override
    protected void renderBg(PoseStack pose, float tick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        fill(pose, x, y, x + imageWidth, y + imageHeight, 0xff202020);
        fill(pose, x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xff555555);
        fill(pose, x + 2, y + 2, x + imageWidth - 3, y + imageHeight - 3, 0xffc6c6c6);
        fill(pose, x + 2, y + 2, x + imageWidth - 3, y + 4, 0xffffffff);
        fill(pose, x + 2, y + 2, x + 4, y + imageHeight - 3, 0xffffffff);
        for (var slot : menu.slots) {
            int sx = x + slot.x;
            int sy = y + slot.y;
            fill(pose, sx - 1, sy - 1, sx + 17, sy + 17, 0xffffffff);
            fill(pose, sx - 1, sy - 1, sx + 16, sy + 16, 0xff373737);
            fill(pose, sx, sy, sx + 16, sy + 16, 0xff8b8b8b);
        }
        int level = menu.get(Field.LEVEL);
        if (level < IslandShape.MAX_LEVEL) {
            int cost = IslandShape.xp(level + 1);
            int paid = cost - IslandMenu.xpRemaining(level, menu.get(Field.XP));
            fill(pose, x + 148, y + 43, x + 240, y + 48, 0xff555555);
            fill(pose, x + 148, y + 43, x + 148 + 92 * paid / cost, y + 48, 0xff268b46);
        }
        for (int index = 0; index < 2; index++) renderMaterial(pose, index);
        int total = menu.get(Field.TOTAL);
        if (total > 0) {
            fill(pose, x + 8, y + 97, x + 240, y + 103, 0xff555555);
            int bar = (int) (232L * menu.get(Field.CURSOR) / total);
            fill(pose, x + 8, y + 97, x + 8 + bar, y + 103, 0xff268b86);
        }
    }

    @Override
    protected void renderLabels(PoseStack pose, int mouseX, int mouseY) {
        int level = menu.get(Field.LEVEL);
        int next = level < IslandShape.MAX_LEVEL ? level + 1 : 0;
        label(pose, title, 7);
        label(pose, tr("label.level", level, IslandShape.MAX_LEVEL), 19);
        label(pose, tr("label.dimensions", dimensions(level), dimensions(next)), 31);
        label(pose, tr("label.xp", menu.get(Field.XP), next == 0 ? 0 : IslandShape.xp(next)), 43);
        for (int index = 0; index < 2; index++) {
            int y = menu.slots.get(index).y + 5;
            label(pose, IslandCoreEntity.item(index).getDescription(), y);
            if (materialReady(index)) {
                Component ready = tr("material.ready");
                font.draw(pose, ready, 217 - font.width(ready), y, 0x176021);
            }
        }
        IslandData.Status status = IslandData.Status.values()[menu.get(Field.STATUS)];
        label(pose, Component.translatable(status.translation()), 85);
        font.draw(pose, playerInventoryTitle, 44, 150, 0x404040);
    }

    private Component dimensions(int level) {
        int size = IslandShape.diameter(level);
        return level == 0 ? Component.literal("—") : Component.literal(size + " × " + size + " × " + IslandShape.HEIGHT);
    }

    private void label(PoseStack pose, Component text, int y) { font.draw(pose, text, 8, y, 0x404040); }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float tick) {
        updateButtons();
        renderBackground(pose);
        super.render(pose, mouseX, mouseY, tick);
        renderTooltip(pose, mouseX, mouseY);
        if (isHovering(8, 107, 74, 19, mouseX, mouseY)) {
            int remaining = IslandMenu.xpRemaining(menu.get(Field.LEVEL), menu.get(Field.XP));
            if (remaining > 0) {
                renderTooltip(pose, tr(playerXp() < remaining ? "tooltip.xp_short" : "tooltip.xp", remaining), mouseX, mouseY);
            }
        } else if (isHovering(221, 49, 16, 16, mouseX, mouseY)) {
            materialTooltip(pose, 0, mouseX, mouseY);
        } else if (isHovering(221, 68, 16, 16, mouseX, mouseY)) {
            materialTooltip(pose, 1, mouseX, mouseY);
        } else if (menu.get(Field.TOTAL) > 0 && isHovering(8, 97, 232, 6, mouseX, mouseY)) {
            renderTooltip(pose, tr("tooltip.progress", menu.get(Field.CURSOR), menu.get(Field.TOTAL),
                    menu.get(Field.STEP)), mouseX, mouseY);
        }
    }

    private int playerXp() {
        return minecraft != null && minecraft.player != null ? minecraft.player.experienceLevel : 0;
    }

    private boolean materialReady(int index) {
        return menu.get(Field.LEVEL) < IslandShape.MAX_LEVEL && menu.supply(index).remaining() == 0;
    }

    private void renderMaterial(PoseStack pose, int index) {
        var slot = menu.slots.get(index);
        int x = leftPos + slot.x;
        int y = topPos + slot.y;
        var sprite = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MATERIAL_SPRITES[index]);
        RenderSystem.setShader(materialReady(index) ? GameRenderer::getPositionTexShader : () -> grayShader);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        var matrix = pose.last().pose();
        var buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(matrix, x, y + 16, 0).uv(sprite.getU0(), sprite.getV1()).endVertex();
        buffer.vertex(matrix, x + 16, y + 16, 0).uv(sprite.getU1(), sprite.getV1()).endVertex();
        buffer.vertex(matrix, x + 16, y, 0).uv(sprite.getU1(), sprite.getV0()).endVertex();
        buffer.vertex(matrix, x, y, 0).uv(sprite.getU0(), sprite.getV0()).endVertex();
        BufferUploader.drawWithShader(buffer.end());

        int remaining = menu.supply(index).remaining();
        if (remaining <= 0) return;
        String count = Integer.toString(remaining);
        int width = font.width(count);
        float scale = Math.min(1f, 15f / (width + 1));
        pose.pushPose();
        pose.translate(x + 15 - width * scale, y + 15 - 8 * scale, 100);
        pose.scale(scale, scale, 1);
        font.drawShadow(pose, count, 0, 0, 0xffffff);
        pose.popPose();
    }

    private void materialTooltip(PoseStack pose, int index, int x, int y) {
        var supply = menu.supply(index);
        Component state = menu.get(Field.LEVEL) >= IslandShape.MAX_LEVEL
                ? Component.translatable(IslandData.Status.MAX.translation())
                : materialReady(index) ? tr("material.ready") : tr("material.remaining", supply.remaining());
        renderComponentTooltip(pose, List.of(IslandCoreEntity.item(index).getDescription(),
                tr("material.required", supply.required()), tr("material.stored", supply.stored()), state), x, y);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("skyisland." + key, args);
    }
}
