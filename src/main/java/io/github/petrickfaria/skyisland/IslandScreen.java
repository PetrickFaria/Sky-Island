package io.github.petrickfaria.skyisland;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import static io.github.petrickfaria.skyisland.IslandMenu.Field;

@Mod.EventBusSubscriber(modid = SkyIsland.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class IslandScreen extends AbstractContainerScreen<IslandMenu> {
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

    @Override
    protected void init() {
        super.init();
        xp = addRenderableWidget(button("xp", 8, 107, 74,
                () -> click(hasShiftDown() ? IslandMenu.XP_SHIFT : IslandMenu.XP_ONE)));
        expand = addRenderableWidget(button("expand", 86, 107, 76, () -> click(IslandMenu.EXPAND)));
        link = addRenderableWidget(button("detach", 166, 107, 74, this::link));
        dirt = addRenderableWidget(button("withdraw_dirt", 8, 128, 114, () -> click(IslandMenu.WITHDRAW_DIRT)));
        bricks = addRenderableWidget(button("withdraw_bricks", 126, 128, 114, () -> click(IslandMenu.WITHDRAW_BRICKS)));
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
        if ((menu.get(Field.FLAGS) & 1) == 0) {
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
        boolean linked = (flags & 1) != 0;
        boolean busy = (flags & 2) != 0;
        boolean canUpgrade = !busy && (level == 0 || linked) && level < IslandShape.MAX_LEVEL;
        xp.active = canUpgrade && menu.get(Field.XP) < IslandShape.xp(level + 1);
        expand.active = canUpgrade;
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
        for (int index = 0; index < 2; index++) {
            var slot = menu.slots.get(index);
            itemRenderer.renderGuiItem(new ItemStack(IslandCoreEntity.item(index)), x + slot.x, y + slot.y);
        }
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
        label(pose, tr("label.dirt", menu.get(Field.DIRT), menu.get(Field.NEED_DIRT)), 54);
        label(pose, tr("label.bricks", menu.get(Field.BRICKS), menu.get(Field.NEED_BRICKS)), 73);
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
            renderTooltip(pose, tr("tooltip.xp"), mouseX, mouseY);
        } else if (isHovering(221, 49, 16, 16, mouseX, mouseY)) {
            renderTooltip(pose, tr("tooltip.dirt"), mouseX, mouseY);
        } else if (isHovering(221, 68, 16, 16, mouseX, mouseY)) {
            renderTooltip(pose, tr("tooltip.bricks"), mouseX, mouseY);
        } else if (menu.get(Field.TOTAL) > 0 && isHovering(8, 97, 232, 6, mouseX, mouseY)) {
            renderTooltip(pose, tr("tooltip.progress", menu.get(Field.CURSOR), menu.get(Field.TOTAL),
                    menu.get(Field.STEP)), mouseX, mouseY);
        }
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("skyisland." + key, args);
    }
}
