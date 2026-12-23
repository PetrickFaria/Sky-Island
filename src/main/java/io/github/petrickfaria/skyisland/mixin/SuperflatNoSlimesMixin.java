package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SkyIslandSpawning;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.natamus.superflatworldnoslimes_common_neoforge.events.SlimeEvent", remap = false)
abstract class SuperflatNoSlimesMixin {
    // Let only this listener pass Sky Island slimes. NeoForge still runs all other join listeners.
    @Inject(method = "onWorldJoin", at = @At("HEAD"), cancellable = true, require = 0)
    private static void skyisland$allowSkyIslandSlime(Level level, Entity entity,
                                                     CallbackInfoReturnable<Boolean> result) {
        if (level instanceof ServerLevel world && SkyIslandSpawning.isSkyIslandSlime(world, entity)) {
            result.setReturnValue(true);
        }
    }
}
