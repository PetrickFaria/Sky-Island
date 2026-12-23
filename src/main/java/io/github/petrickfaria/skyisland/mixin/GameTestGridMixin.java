package io.github.petrickfaria.skyisland.mixin;

import net.minecraft.gametest.framework.StructureGridSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(StructureGridSpawner.class)
abstract class GameTestGridMixin {
    // 1.21.11 has no per-test padding. Keep the expansion and spawn fixtures apart.
    @ModifyConstant(method = "spawnStructure", constant = {@Constant(intValue = 5), @Constant(intValue = 6)})
    private int skyisland$fixtureSpacing(int vanillaSpacing) {
        return vanillaSpacing + 32;
    }
}
