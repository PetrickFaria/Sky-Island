package io.github.petrickfaria.skyisland;

import java.io.IOException;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;

public final class GrayMaterialModels implements SpriteSource {
    public static final Identifier SOURCE = Identifier.fromNamespaceAndPath(SkyIsland.ID, "gray_materials");
    public static final MapCodec<GrayMaterialModels> CODEC = MapCodec.unit(new GrayMaterialModels());

    private static final Identifier DIRT = model("dirt");
    private static final Identifier BRICKS = model("stone_bricks");

    private GrayMaterialModels() {}

    static void apply(ItemStack stack, int slot) {
        stack.set(DataComponents.ITEM_MODEL, slot == 0 ? DIRT : BRICKS);
    }

    private static Identifier model(String material) {
        return Identifier.fromNamespaceAndPath(SkyIsland.ID, "gray_" + material);
    }

    @Override
    public MapCodec<GrayMaterialModels> codec() {
        return CODEC;
    }

    @Override
    public void run(ResourceManager resources, Output output) {
        add(resources, output, DIRT, "dirt");
        add(resources, output, BRICKS, "stone_bricks");
    }

    private static void add(ResourceManager resources, Output output, Identifier model, String material) {
        Identifier texture = Identifier.withDefaultNamespace("textures/block/" + material + ".png");
        Identifier sprite = model.withPrefix("block/");
        resources.getResource(texture).ifPresent(resource -> output.add(sprite, loader -> grayscale(sprite, resource)));
    }

    private static SpriteContents grayscale(Identifier sprite, Resource resource) {
        try (var stream = resource.open()) {
            NativeImage image = NativeImage.read(stream);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getPixel(x, y);
                    int gray = Math.round(0.299f * ((pixel >>> 16) & 255)
                            + 0.587f * ((pixel >>> 8) & 255) + 0.114f * (pixel & 255));
                    image.setPixel(x, y, (pixel & 0xff000000) | (gray * 0x010101));
                }
            }
            return new SpriteContents(sprite, new FrameSize(image.getWidth(), image.getHeight()), image);
        } catch (IOException e) {
            LogUtils.getLogger().error("Could not load {}", sprite, e);
            return null;
        }
    }
}
