package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SpawnFamilies;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slime.class)
abstract class SlimeSpawnMixin {
    @Inject(method = "checkSlimeSpawnRules", at = @At("HEAD"), cancellable = true)
    private static void skyisland$allowInheritedLandPlacement(EntityType<Slime> type, LevelAccessor world,
            EntitySpawnReason reason, BlockPos pos, RandomSource random, CallbackInfoReturnable<Boolean> callback) {
        if (SpawnFamilies.allowsInheritedPlacement(SpawnFamilies.Family.SLIME, world, reason, pos)) {
            callback.setReturnValue(true);
        }
    }
}
