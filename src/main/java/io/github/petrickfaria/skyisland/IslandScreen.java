package io.github.petrickfaria.skyisland;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourcesEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.lwjgl.glfw.GLFW;

import static io.github.petrickfaria.skyisland.IslandMenu.Field;

@EventBusSubscriber(modid = SkyIsland.ID, value = Dist.CLIENT)
public final class IslandScreen extends AbstractContainerScreen<IslandMenu> {
    private static final int XP_BAR_WIDTH = 92;
    private static final int XP_BAR_HEIGHT = 5;
    private static final Identifier XP_BACKGROUND = Identifier.withDefaultNamespace("hud/experience_bar_background");
    private static final Identifier XP_PROGRESS = Identifier.withDefaultNamespace("hud/experience_bar_progress");

    private Button xp, expand, link, dirt, bricks;

    IslandScreen(IslandMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 248;
        imageHeight = 239;
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(SkyIsland.CORE_MENU.get(), IslandScreen::new);
    }

    @SubscribeEvent
    public static void registerSprites(RegisterSpriteSourcesEvent event) {
        event.register(GrayMaterialModels.SOURCE, GrayMaterialModels.CODEC);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(ExpansionPackets.Preview.TYPE, (preview, context) -> ExpansionConfirmScreen.show(preview));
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
        return Button.builder(tr("button." + label), ignored -> action.run())
                .bounds(leftPos + x, topPos + y, width, 19).build();
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (creative() && menu.get(Field.LEVEL) > 0 && hoveringExpand(event.x(), event.y())) {
            boolean right = event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
            boolean shiftLeft = event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
            if (right || shiftLeft) {
                if ((menu.get(Field.FLAGS) & IslandMenu.CAN_REQUEST_RAPID) != 0) {
                    expand.playDownSound(minecraft.getSoundManager());
                    click(right ? IslandMenu.EXPAND_FIVE : IslandMenu.EXPAND_MAX);
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean hoveringExpand(double x, double y) {
        return isHovering(expand.getX() - leftPos, expand.getY() - topPos,
                expand.getWidth(), expand.getHeight(), x, y);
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
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xff202020);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xff555555);
        graphics.fill(x + 2, y + 2, x + imageWidth - 3, y + imageHeight - 3, 0xffc6c6c6);
        graphics.fill(x + 2, y + 2, x + imageWidth - 3, y + 4, 0xffffffff);
        graphics.fill(x + 2, y + 2, x + 4, y + imageHeight - 3, 0xffffffff);
        for (var slot : menu.slots) {
            int sx = x + slot.x;
            int sy = y + slot.y;
            graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xffffffff);
            graphics.fill(sx - 1, sy - 1, sx + 16, sy + 16, 0xff373737);
            graphics.fill(sx, sy, sx + 16, sy + 16, 0xff8b8b8b);
        }
        renderXpBar(graphics, x + 148, y + 42);
        int total = menu.get(Field.TOTAL);
        if (total > 0) {
            graphics.fill(x + 8, y + 101, x + 240, y + 103, 0xff555555);
            int bar = 232 * menu.get(Field.PROGRESS) / 1000;
            graphics.fill(x + 8, y + 101, x + 8 + bar, y + 103, 0xff268b86);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int level = menu.get(Field.LEVEL);
        int next = level < IslandShape.MAX_LEVEL ? level + 1 : 0;
        label(graphics, title, 7);
        label(graphics, tr(level > IslandShape.MAX_LEVEL ? "label.legacy_level" : "label.level", level, IslandShape.MAX_LEVEL), 19);
        label(graphics, tr("label.dimensions", dimensions(menu.get(Field.DIAMETER)), dimensions(menu.get(Field.NEXT_DIAMETER))), 31);
        if (creative() && next != 0) {
            Component notice = tr("label.creative");
            float scale = Math.min(1f, 134f / font.width(notice));
            graphics.pose().pushMatrix();
            graphics.pose().translate(8, 43);
            graphics.pose().scale(scale, scale);
            graphics.drawString(font, notice, 0, 0, 0xff404040, false);
            graphics.pose().popMatrix();
        } else {
            label(graphics, tr("label.xp", menu.get(Field.XP), next == 0 ? 0 : IslandShape.XP_COST), 43);
        }
        for (int index = 0; index < 2; index++) {
            var slot = menu.slots.get(index);
            int y = slot.y + 5;
            Component material = new ItemStack(IslandCoreEntity.item(index)).getHoverName();
            graphics.drawString(font, material, 240 - font.width(material), y, 0xff404040, false);
            if (level < IslandShape.MAX_LEVEL) {
                boolean ready = materialReady(index);
                graphics.drawString(font, tr(creative() ? "material.optional" : ready ? "material.ready" : "material.waiting"),
                        slot.x + 22, y, creative() ? 0xff404040 : ready ? 0xff176021 : 0xff9e2020, false);
            }
        }
        IslandData.Status status = IslandData.Status.values()[menu.get(Field.STATUS)];
        label(graphics, Component.translatable(status.translation()), 92);
        graphics.drawString(font, playerInventoryTitle, 44, 150, 0xff404040, false);
    }

    private Component dimensions(int size) {
        return size == 0 ? Component.literal("—") : Component.literal(size + " × " + size + " × " + IslandShape.HEIGHT);
    }

    private boolean creative() {
        return (menu.get(Field.FLAGS) & IslandMenu.CREATIVE) != 0;
    }

    private void label(GuiGraphics graphics, Component text, int y) {
        graphics.drawString(font, text, 8, y, 0xff404040, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateButtons();
        super.render(graphics, mouseX, mouseY, partialTick);
        for (int index = 0; index < 2; index++) renderMaterial(graphics, index);
        if (isHovering(8, 107, 74, 19, mouseX, mouseY)) {
            int remaining = IslandMenu.xpRemaining(menu.get(Field.LEVEL), menu.get(Field.XP));
            if (creative()) {
                graphics.setTooltipForNextFrame(tr("tooltip.xp_stored", menu.get(Field.XP)), mouseX, mouseY);
            } else if (remaining > 0) {
                graphics.setTooltipForNextFrame(tr(playerXp() < remaining ? "tooltip.xp_short" : "tooltip.xp", remaining), mouseX, mouseY);
            }
        } else if (creative() && menu.get(Field.LEVEL) > 0 && hoveringExpand(mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, List.of(tr("tooltip.expand_one"), tr("tooltip.expand_five"),
                    tr("tooltip.expand_max")), mouseX, mouseY);
        } else if (hoveringMaterial(0, mouseX, mouseY)) {
            materialTooltip(graphics, 0, mouseX, mouseY);
        } else if (hoveringMaterial(1, mouseX, mouseY)) {
            materialTooltip(graphics, 1, mouseX, mouseY);
        } else if (menu.get(Field.TOTAL) > 0 && isHovering(8, 101, 232, 4, mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(tr("tooltip.progress", menu.get(Field.CURSOR), menu.get(Field.TOTAL),
                    menu.get(Field.STEP)), mouseX, mouseY);
        }
    }

    private boolean hoveringMaterial(int index, int mouseX, int mouseY) {
        var slot = menu.slots.get(index);
        return isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY);
    }

    private void renderXpBar(GuiGraphics graphics, int x, int y) {
        int level = menu.get(Field.LEVEL);
        if (level >= IslandShape.MAX_LEVEL) return;
        int cost = IslandShape.XP_COST;
        int paid = cost - IslandMenu.xpRemaining(level, menu.get(Field.XP));
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, XP_BACKGROUND, x, y, XP_BAR_WIDTH, XP_BAR_HEIGHT);
        int fillWidth = XP_BAR_WIDTH * paid / cost;
        if (fillWidth > 0) {
            graphics.enableScissor(x, y, x + fillWidth, y + XP_BAR_HEIGHT);
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, XP_PROGRESS, x, y, XP_BAR_WIDTH, XP_BAR_HEIGHT);
            graphics.disableScissor();
        }
    }

    private int playerXp() {
        return minecraft != null && minecraft.player != null ? minecraft.player.experienceLevel : 0;
    }

    private boolean materialReady(int index) {
        return menu.get(Field.LEVEL) < IslandShape.MAX_LEVEL && menu.supply(index).remaining() == 0;
    }

    private void renderMaterial(GuiGraphics graphics, int index) {
        var slot = menu.slots.get(index);
        int x = leftPos + slot.x;
        int y = topPos + slot.y;
        ItemStack stack = new ItemStack(IslandCoreEntity.item(index));
        if (!creative() && !materialReady(index)) GrayMaterialModels.apply(stack, index);
        graphics.renderItem(stack, x, y);

        int remaining = menu.supply(index).remaining();
        if (creative() || remaining <= 0) return;
        String count = Integer.toString(remaining);
        int width = font.width(count);
        float scale = Math.min(1f, 15f / (width + 1));
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 15 - width * scale, y + 15 - 8 * scale);
        graphics.pose().scale(scale, scale);
        graphics.drawString(font, count, 0, 0, 0xffffffff, true);
        graphics.pose().popMatrix();
    }

    private void materialTooltip(GuiGraphics graphics, int index, int x, int y) {
        var supply = menu.supply(index);
        if (creative() && menu.get(Field.LEVEL) < IslandShape.MAX_LEVEL) {
            graphics.setComponentTooltipForNextFrame(font, List.of(new ItemStack(IslandCoreEntity.item(index)).getHoverName(),
                    tr("material.stored", supply.stored()), tr("material.optional")), x, y);
            return;
        }
        Component state = menu.get(Field.LEVEL) >= IslandShape.MAX_LEVEL
                ? Component.translatable(IslandData.Status.MAX.translation())
                : materialReady(index) ? tr("material.ready") : tr("material.remaining", supply.remaining());
        graphics.setComponentTooltipForNextFrame(font, List.of(new ItemStack(IslandCoreEntity.item(index)).getHoverName(),
                tr("material.required", supply.required()), tr("material.stored", supply.stored()), state), x, y);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("skyisland." + key, args);
    }
}
