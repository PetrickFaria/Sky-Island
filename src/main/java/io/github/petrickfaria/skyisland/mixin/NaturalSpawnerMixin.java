package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SkyIslandSpawning;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {
    @Shadow
    private static BlockPos getRandomPosWithin(Level level, LevelChunk chunk) {
        throw new AssertionError();
    }

    @Shadow
    private static boolean isRightDistanceToPlayerAndSpawnPoint(ServerLevel level, ChunkAccess chunk,
                                                                BlockPos.MutableBlockPos pos, double distanceSquared) {
        throw new AssertionError();
    }

    @Redirect(method = "spawnCategoryForChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/NaturalSpawner;getRandomPosWithin(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/chunk/LevelChunk;)Lnet/minecraft/core/BlockPos;"))
    private static BlockPos skyisland$sampleSurface(Level level, LevelChunk chunk, MobCategory category,
                                                   ServerLevel world, LevelChunk source,
                                                   NaturalSpawner.SpawnPredicate eligible,
                                                   NaturalSpawner.AfterSpawnCallback spawned) {
        BlockPos pos = getRandomPosWithin(level, chunk);
        if (category != MobCategory.MONSTER) return pos;
        // Only the exposed surface in a column can meet the slime habitat rules.
        BlockPos surface = pos.atY(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) + 1);
        if (!SkyIslandSpawning.isSkyBiome(world, surface)) return pos;
        // spawnCategoryForChunk already skips positions below minBuildHeight + 1.
        return SkyIslandSpawning.canSampleSlimeSurface(world, surface) ? surface : surface.atY(world.getMinBuildHeight());
    }

    @Redirect(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/NaturalSpawner;isRightDistanceToPlayerAndSpawnPoint(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos$MutableBlockPos;D)Z"))
    private static boolean skyisland$checkDistance(ServerLevel world, ChunkAccess chunk, BlockPos.MutableBlockPos pos,
                                                   double distanceSquared, MobCategory category, ServerLevel level,
                                                   ChunkAccess source, BlockPos origin, NaturalSpawner.SpawnPredicate eligible,
                                                   NaturalSpawner.AfterSpawnCallback spawned) {
        // The Sky Island monster list contains only slimes. Retain the spawnable-chunk
        // check, but let them use the starting island surrounding the shared spawn.
        if (category == MobCategory.MONSTER
                && (chunk.getPos().equals(new ChunkPos(pos)) || world.isNaturalSpawningAllowed(pos))
                && SkyIslandSpawning.isSkyBiome(world, pos)) {
            return SkyIslandSpawning.isFarEnoughFromPlayer(distanceSquared);
        }
        return isRightDistanceToPlayerAndSpawnPoint(world, chunk, pos, distanceSquared);
    }
}
