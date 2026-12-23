package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

final class IslandEvents {
    static final ResourceKey<DimensionType> FLOATING = ResourceKey.create(Registries.DIMENSION_TYPE,
            Identifier.fromNamespaceAndPath(SkyIsland.ID, "floating"));
    static final BlockPos STARTER_CORE = new BlockPos(0, 99, 0);
    static final BlockPos STARTER_SPAWN = new BlockPos(1, 100, 0);

    private IslandEvents() {}

    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().overworld() != null) {
            IslandConstruction.tick(event.getServer());
        }
    }

    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel world && world.getServer().overworld() != null) {
            IslandData.get(world.getServer()).entityLeft(world, event.getEntity());
        }
    }

    public static void onBreak(BlockEvent.BreakEvent event) {
        if (locked(event.getState())) event.setCanceled(true);
    }

    public static void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        event.getAffectedBlocks().removeIf(pos -> locked(level.getBlockState(pos)));
    }

    private static boolean locked(BlockState state) {
        return state.is(SkyIsland.CORE.get()) && state.getValue(IslandCoreBlock.LOCKED);
    }

    public static void createSpawn(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel world) || !Level.OVERWORLD.equals(world.dimension())
                || !world.dimensionTypeRegistration().is(FLOATING)) return;
        IslandData data = IslandData.get(world.getServer());
        if (!data.hasStarter()) {
            IslandConstruction.generateStarter(world, data, STARTER_CORE);
            world.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(
                    world.dimension(), STARTER_SPAWN, 0, 0));
            world.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, world.getServer());
        }
        event.setCanceled(true);
    }
}
