package io.github.petrickfaria.skyisland;

import java.io.IOException;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard.ShaderStateShard;
import net.minecraft.client.renderer.RenderStateShard.TextureStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemTransforms.TransformType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import static io.github.petrickfaria.skyisland.IslandMenu.Field;

@Mod.EventBusSubscriber(modid = SkyIsland.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class IslandScreen extends AbstractContainerScreen<IslandMenu> {
    private static final int XP_BAR_WIDTH = 92;
    private static final int HUD_XP_WIDTH = 182;
    private static final int XP_BAR_HEIGHT = 5;
    private static ShaderInstance grayShader;
    private static final RenderType GRAY_ITEMS = RenderType.create(
            "skyisland_gray_items", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> grayShader))
                    .setTextureState(new TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                    .createCompositeState(false));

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
                ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "material_gray"), DefaultVertexFormat.NEW_ENTITY);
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
        xp.active = canUpgrade && !creative() && remainingXp > 0 && playerXp() >= remainingXp;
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
        renderXpBar(pose, x + 148, y + 42);
        for (int index = 0; index < 2; index++) renderMaterial(pose, index);
        int total = menu.get(Field.TOTAL);
        if (total > 0) {
            fill(pose, x + 8, y + 101, x + 240, y + 103, 0xff555555);
            int bar = (int) (232L * menu.get(Field.CURSOR) / total);
            fill(pose, x + 8, y + 101, x + 8 + bar, y + 103, 0xff268b86);
        }
    }

    @Override
    protected void renderLabels(PoseStack pose, int mouseX, int mouseY) {
        int level = menu.get(Field.LEVEL);
        int next = level < IslandShape.MAX_LEVEL ? level + 1 : 0;
        label(pose, title, 7);
        label(pose, tr(level > IslandShape.MAX_LEVEL ? "label.legacy_level" : "label.level", level, IslandShape.MAX_LEVEL), 19);
        label(pose, tr("label.dimensions", dimensions(menu.get(Field.DIAMETER)), dimensions(menu.get(Field.NEXT_DIAMETER))), 31);
        if (creative() && next != 0) {
            Component notice = tr("label.creative");
            float scale = Math.min(1f, 134f / font.width(notice));
            pose.pushPose();
            pose.translate(8, 43, 0);
            pose.scale(scale, scale, 1);
            font.draw(pose, notice, 0, 0, 0x404040);
            pose.popPose();
        } else {
            label(pose, tr("label.xp", menu.get(Field.XP), next == 0 ? 0 : IslandShape.XP_COST), 43);
        }
        for (int index = 0; index < 2; index++) {
            var slot = menu.slots.get(index);
            int y = slot.y + 5;
            Component material = IslandCoreEntity.item(index).getDescription();
            font.draw(pose, material, 240 - font.width(material), y, 0x404040);
            if (level < IslandShape.MAX_LEVEL) {
                boolean ready = materialReady(index);
                font.draw(pose, tr(creative() ? "material.optional" : ready ? "material.ready" : "material.waiting"),
                        slot.x + 22, y, creative() ? 0x404040 : ready ? 0x176021 : 0x9e2020);
            }
        }
        IslandData.Status status = IslandData.Status.values()[menu.get(Field.STATUS)];
        label(pose, Component.translatable(status.translation()), 92);
        font.draw(pose, playerInventoryTitle, 44, 150, 0x404040);
    }

    private Component dimensions(int size) {
        return size == 0 ? Component.literal("—") : Component.literal(size + " × " + size + " × " + IslandShape.HEIGHT);
    }

    private boolean creative() {
        return (menu.get(Field.FLAGS) & IslandMenu.CREATIVE) != 0;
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
            if (creative()) {
                renderTooltip(pose, tr("tooltip.xp_stored", menu.get(Field.XP)), mouseX, mouseY);
            } else if (remaining > 0) {
                renderTooltip(pose, tr(playerXp() < remaining ? "tooltip.xp_short" : "tooltip.xp", remaining), mouseX, mouseY);
            }
        } else if (hoveringMaterial(0, mouseX, mouseY)) {
            materialTooltip(pose, 0, mouseX, mouseY);
        } else if (hoveringMaterial(1, mouseX, mouseY)) {
            materialTooltip(pose, 1, mouseX, mouseY);
        } else if (menu.get(Field.TOTAL) > 0 && isHovering(8, 101, 232, 4, mouseX, mouseY)) {
            renderTooltip(pose, tr("tooltip.progress", menu.get(Field.CURSOR), menu.get(Field.TOTAL),
                    menu.get(Field.STEP)), mouseX, mouseY);
        }
    }

    private boolean hoveringMaterial(int index, int mouseX, int mouseY) {
        var slot = menu.slots.get(index);
        return isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY);
    }

    private void renderXpBar(PoseStack pose, int x, int y) {
        int level = menu.get(Field.LEVEL);
        if (level >= IslandShape.MAX_LEVEL) return;
        int cost = IslandShape.XP_COST;
        int paid = cost - IslandMenu.xpRemaining(level, menu.get(Field.XP));
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, GUI_ICONS_LOCATION);
        blit(pose, x, y, XP_BAR_WIDTH, XP_BAR_HEIGHT, 0, 64, HUD_XP_WIDTH, XP_BAR_HEIGHT, 256, 256);
        int fillWidth = XP_BAR_WIDTH * paid / cost;
        if (fillWidth > 0) {
            blit(pose, x, y, fillWidth, XP_BAR_HEIGHT, 0, 69,
                    HUD_XP_WIDTH * paid / cost, XP_BAR_HEIGHT, 256, 256);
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
        ItemStack stack = new ItemStack(IslandCoreEntity.item(index));
        if (creative() || materialReady(index)) itemRenderer.renderGuiItem(stack, x, y);
        else renderGrayItem(stack, x, y);

        int remaining = menu.supply(index).remaining();
        if (creative() || remaining <= 0) return;
        String count = Integer.toString(remaining);
        int width = font.width(count);
        float scale = Math.min(1f, 15f / (width + 1));
        pose.pushPose();
        pose.translate(x + 15 - width * scale, y + 15 - 8 * scale, 200);
        pose.scale(scale, scale, 1);
        font.drawShadow(pose, count, 0, 0, 0xffffff);
        pose.popPose();
    }

    private void renderGrayItem(ItemStack stack, int x, int y) {
        var model = itemRenderer.getModel(stack, null, null, 0);
        var matrices = RenderSystem.getModelViewStack();
        matrices.pushPose();
        matrices.translate(x + 8, y + 8, 100);
        matrices.scale(16, -16, 16);
        RenderSystem.applyModelViewMatrix();

        var buffers = minecraft.renderBuffers().bufferSource();
        if (!model.usesBlockLight()) Lighting.setupForFlatItems();
        itemRenderer.render(stack, TransformType.GUI, false, new PoseStack(), ignored -> buffers.getBuffer(GRAY_ITEMS),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
        buffers.endBatch(GRAY_ITEMS);
        RenderSystem.enableDepthTest();
        if (!model.usesBlockLight()) Lighting.setupFor3DItems();

        matrices.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private void materialTooltip(PoseStack pose, int index, int x, int y) {
        var supply = menu.supply(index);
        if (creative() && menu.get(Field.LEVEL) < IslandShape.MAX_LEVEL) {
            renderComponentTooltip(pose, List.of(IslandCoreEntity.item(index).getDescription(),
                    tr("material.stored", supply.stored()), tr("material.optional")), x, y);
            return;
        }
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
