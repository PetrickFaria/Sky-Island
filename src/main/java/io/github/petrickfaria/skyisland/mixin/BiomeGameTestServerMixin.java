package io.github.petrickfaria.skyisland.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = GameTestServer.class, remap = false)
abstract class BiomeGameTestServerMixin {
    // Forge 1.19.2 hardcodes Y=-60 for its test structures, below the Sky Island world.
    @ModifyArg(method = "startTests", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gametest/framework/GameTestRunner;runTestBatches(Ljava/util/Collection;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Rotation;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/gametest/framework/GameTestTicker;I)Ljava/util/Collection;"))
    private BlockPos skyisland$placeBiomeFixturesAboveOcean(BlockPos origin) {
        return origin.offset(1600, 160, 1600);
    }
}
