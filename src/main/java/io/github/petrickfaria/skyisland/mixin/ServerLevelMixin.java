package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SkyIslandSpawning;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    private static final DifficultyInstance NO_HORSE_TRAP = new DifficultyInstance(Difficulty.PEACEFUL, 0, 0, 0);

    // tickThunder uses local difficulty only for the natural skeleton horse trap roll.
    @Redirect(method = "tickThunder", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getCurrentDifficultyAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/DifficultyInstance;"))
    private DifficultyInstance skyisland$horseTrapDifficulty(ServerLevel world, BlockPos pos) {
        return SkyIslandSpawning.isSkyBiome(world, pos) ? NO_HORSE_TRAP : world.getCurrentDifficultyAt(pos);
    }
}
