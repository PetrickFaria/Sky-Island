package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SkyIsland;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Shadow public abstract net.minecraft.world.level.Level getLevel();

    // Vanilla stone bricks do not carry ownership. Observe an actual change even
    // when a piston, command or mod performed it without a Forge player event.
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void skyisland$recordRimChange(BlockPos pos, BlockState next, boolean moving,
                                           CallbackInfoReturnable<BlockState> result) {
        BlockState previous = result.getReturnValue();
        if (previous == null || !(getLevel() instanceof ServerLevel level)) return;
        boolean wasRimMaterial = previous.is(Blocks.STONE_BRICKS) && !next.is(Blocks.STONE_BRICKS);
        boolean becameOccupied = previous.isAir() && !next.isAir();
        if (wasRimMaterial || becameOccupied) SkyIsland.recordBlockChange(level, pos, wasRimMaterial, becameOccupied);
    }
}
