package io.github.petrickfaria.skyisland;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SkyIsland.ID)
public final class SkyIslandSpawning {
    static final ResourceKey<Biome> BIOME = ResourceKey.create(Registry.BIOME_REGISTRY,
            ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "sky_island"));
    private static final TagKey<Block> SLIME_GROUND = TagKey.create(Registry.BLOCK_REGISTRY,
            ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "slime_spawnable_on"));
    // FlatLevelSource reports -63 for sea level, regardless of the preset's water layers.
    private static final int OCEAN_SURFACE = 38;

    private SkyIslandSpawning() {}

    static void registerPlacements(SpawnPlacementRegisterEvent event) {
        event.register(EntityType.SLIME, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos), Operation.OR);
        event.register(EntityType.SLIME, (type, world, reason, pos, random) ->
                !customNaturalSpawn(world, reason, pos) || slimeHabitat(world.getLevel(), pos), Operation.AND);
        event.register(EntityType.SQUID, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos) && surfaceWater(world, pos), Operation.OR);
        event.register(EntityType.SALMON, (type, world, reason, pos, random) ->
                customNaturalSpawn(world, reason, pos) && surfaceWater(world, pos), Operation.OR);
    }

    public static boolean isSkyBiome(ServerLevel world, BlockPos pos) {
        return isSkyWorld(world) && world.getBiome(pos).is(BIOME);
    }

    static boolean isSkyWorld(ServerLevel world) {
        return Level.OVERWORLD.equals(world.dimension()) && IslandEvents.FLOATING.equals(world.dimensionTypeId());
    }

    private static boolean customNaturalSpawn(ServerLevelAccessor world, MobSpawnType reason, BlockPos pos) {
        return reason == MobSpawnType.NATURAL && isSkyBiome(world.getLevel(), pos);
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
        return world.getDifficulty() != Difficulty.PEACEFUL && isSlimeDay(world)
                && !world.isOutsideBuildHeight(pos) && world.isEmptyBlock(pos) && world.getBlockState(pos.below()).is(SLIME_GROUND)
                && world.getBrightness(LightLayer.BLOCK, pos) == 0 && world.canSeeSky(pos)
                && world.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) == pos.getY()
                && world.noCollision(EntityType.SLIME.getAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    static boolean isNightMonster(EntityType<?> type) {
        return type == EntityType.ZOMBIE || type == EntityType.SKELETON
                || type == EntityType.SPIDER || type == EntityType.CREEPER;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void filterMonsterList(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() != MobCategory.MONSTER || !(event.getLevel() instanceof ServerLevel world)
                || !isSkyBiome(world, event.getPos())) return;
        for (SpawnerData entry : List.copyOf(event.getSpawnerDataList())) {
            event.removeSpawnerData(entry);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void checkSpawn(LivingSpawnEvent.CheckSpawn event) {
        MobSpawnType reason = event.getSpawnReason();
        if (event.isSpawner() || (reason != MobSpawnType.NATURAL && reason != MobSpawnType.PATROL
                && reason != MobSpawnType.CHUNK_GENERATION)) return;
        var mob = event.getEntity();
        if (mob.getType().getCategory() != MobCategory.MONSTER && !(mob instanceof Enemy)) return;
        BlockPos pos = new BlockPos(event.getX(), event.getY(), event.getZ());
        if (!(event.getLevel() instanceof ServerLevelAccessor access) || !isSkyBiome(access.getLevel(), pos)) return;
        ServerLevel world = access.getLevel();
        boolean allowed = reason == MobSpawnType.NATURAL && world.getDifficulty() != Difficulty.PEACEFUL
                && (isSlimeDay(world) ? mob.getType() == EntityType.SLIME && slimeHabitat(world, pos)
                                     : isNightMonster(mob.getType()));
        if (!allowed) {
            event.setResult(Event.Result.DENY);
        }
    }
}
