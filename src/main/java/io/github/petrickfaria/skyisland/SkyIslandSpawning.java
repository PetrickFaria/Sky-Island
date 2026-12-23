package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class SkyIslandSpawning {
    static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME,
            Identifier.fromNamespaceAndPath(SkyIsland.ID, "sky_island"));
    private static final TagKey<Block> SLIME_GROUND = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath(SkyIsland.ID, "slime_spawnable_on"));
    // FlatLevelSource reports -63 for sea level, regardless of the preset's water layers.
    private static final int OCEAN_SURFACE = 38;

    private SkyIslandSpawning() {}

    static void registerPlacements(RegisterSpawnPlacementsEvent event) {
        event.register(EntityType.SLIME, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos), Operation.OR);
        event.register(EntityType.SLIME, (type, world, reason, pos, random) ->
                !customNaturalSpawn(world, reason, pos) || slimeHabitat(world.getLevel(), pos), Operation.AND);
        // The preset is neither an ocean nor a river to Vanilla's drowned predicate.
        event.register(EntityType.DROWNED, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos), Operation.OR);
        event.register(EntityType.DROWNED, (type, world, reason, pos, random) ->
                !customNaturalSpawn(world, reason, pos) || SkyIslandAquaticSpawns.darkWater(world.getLevel(), pos),
                Operation.AND);
        event.register(EntityType.SQUID, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos) && surfaceWater(world, pos), Operation.OR);
        event.register(EntityType.SALMON, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos) && surfaceWater(world, pos), Operation.OR);
    }

    public static boolean isSkyBiome(ServerLevel world, BlockPos pos) {
        return isSkyWorld(world) && world.getBiome(pos).is(BIOME);
    }

    static boolean isSkyWorld(ServerLevel world) {
        return Level.OVERWORLD.equals(world.dimension()) && world.dimensionTypeRegistration().is(IslandEvents.FLOATING);
    }

    public static boolean isSkyIslandSlime(ServerLevel world, Entity entity) {
        if (entity.getType() != EntityType.SLIME || !isSkyWorld(world)) return false;
        // This compatibility event can precede chunk availability. The fixed generator still has a biome.
        var chunks = world.getChunkSource();
        var biomes = chunks.getGenerator().getBiomeSource().possibleBiomes();
        if (biomes.size() == 1) return biomes.iterator().next().is(BIOME);
        BlockPos pos = entity.blockPosition();
        for (int x = (pos.getX() - 2) >> 4; x <= (pos.getX() + 2) >> 4; x++) {
            for (int z = (pos.getZ() - 2) >> 4; z <= (pos.getZ() + 2) >> 4; z++) {
                if (chunks.getChunkNow(x, z) == null) return false;
            }
        }
        return isSkyBiome(world, pos);
    }

    private static boolean customNaturalSpawn(ServerLevelAccessor world, EntitySpawnReason reason, BlockPos pos) {
        return reason == EntitySpawnReason.NATURAL && isSkyBiome(world.getLevel(), pos);
    }

    private static boolean surfaceWater(ServerLevelAccessor world, BlockPos pos) {
        return pos.getY() >= OCEAN_SURFACE - 13 && pos.getY() < OCEAN_SURFACE
                && world.getFluidState(pos.below()).is(FluidTags.WATER)
                && world.getBlockState(pos).is(Blocks.WATER) && world.getBlockState(pos.above()).is(Blocks.WATER);
    }

    static boolean isSlimeDay(ServerLevel world) {
        return Math.floorMod(world.getDayTime(), 24000L) < 12000;
    }

    private static boolean slimeHabitat(ServerLevel world, BlockPos pos) {
        return slimeHabitatRejection(world, pos) == null;
    }

    static SpawnDiagnostics.Rejection slimeHabitatRejection(ServerLevel world, BlockPos pos) {
        if (world.getDifficulty() == Difficulty.PEACEFUL || !isSlimeDay(world)) return SpawnDiagnostics.Rejection.PHASE;
        if (world.isOutsideBuildHeight(pos)) return SpawnDiagnostics.Rejection.BOUNDS;
        if (!world.isEmptyBlock(pos) || !world.getBlockState(pos.below()).is(SLIME_GROUND)) {
            return SpawnDiagnostics.Rejection.SURFACE;
        }
        if (world.getBrightness(LightLayer.BLOCK, pos) != 0) return SpawnDiagnostics.Rejection.LIGHT;
        if (!world.canSeeSky(pos) || world.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) != pos.getY()) {
            return SpawnDiagnostics.Rejection.SKY;
        }
        return world.noCollision(EntityType.SLIME.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ()))
                ? null : SpawnDiagnostics.Rejection.COLLISION;
    }

    static boolean isNightMonster(EntityType<?> type) {
        return type == EntityType.ZOMBIE || type == EntityType.SKELETON
                || type == EntityType.SPIDER || type == EntityType.CREEPER;
    }

    static void filterMonsterList(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() == MobCategory.MONSTER && event.getLevel() instanceof ServerLevel world
                && isSkyBiome(world, event.getPos())) event.setCanceled(true);
    }

    static void checkSpawn(MobSpawnEvent.PositionCheck event) {
        EntitySpawnReason reason = event.getSpawnType();
        if (event.getSpawner() != null || (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.PATROL
                && reason != EntitySpawnReason.CHUNK_GENERATION)) return;
        var mob = event.getEntity();
        if (mob.getType().getCategory() != MobCategory.MONSTER && !(mob instanceof Enemy)) return;
        BlockPos pos = mob.blockPosition();
        ServerLevel world = event.getLevel().getLevel();
        if (!isSkyBiome(world, pos)) return;
        boolean allowed = reason == EntitySpawnReason.NATURAL && world.getDifficulty() != Difficulty.PEACEFUL
                && naturalHabitat(world, pos, mob.getType());
        if (!allowed) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    private static boolean naturalHabitat(ServerLevel world, BlockPos pos, EntityType<?> type) {
        if (type == EntityType.DROWNED) return SkyIslandAquaticSpawns.darkWater(world, pos);
        return isSlimeDay(world) ? type == EntityType.SLIME && slimeHabitat(world, pos) : isNightMonster(type);
    }
}
