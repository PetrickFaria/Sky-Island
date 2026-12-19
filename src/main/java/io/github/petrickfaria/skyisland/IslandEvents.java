package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SkyIsland.ID)
final class IslandEvents {
    static final ResourceKey<DimensionType> FLOATING = ResourceKey.create(Registry.DIMENSION_TYPE_REGISTRY,
            ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "floating"));
    static final BlockPos STARTER_CORE = new BlockPos(0, 99, 0);
    static final BlockPos STARTER_SPAWN = new BlockPos(1, 100, 0);

    private IslandEvents() {}

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer().overworld() != null) {
            IslandConstruction.tick(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel world && world.getServer().overworld() != null) {
            IslandData.get(world.getServer()).entityLeft(world, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (locked(event.getState())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        event.getAffectedBlocks().removeIf(pos -> locked(level.getBlockState(pos)));
    }

    private static boolean locked(BlockState state) {
        return state.is(SkyIsland.CORE.get()) && state.getValue(IslandCoreBlock.LOCKED);
    }

    @SubscribeEvent
    public static void createSpawn(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel world) || !Level.OVERWORLD.equals(world.dimension())
                || !FLOATING.equals(world.dimensionTypeId())) return;
        IslandData data = IslandData.get(world.getServer());
        if (!data.hasStarter()) {
            IslandConstruction.generateStarter(world, data, STARTER_CORE);
            world.setDefaultSpawnPos(STARTER_SPAWN, 0);
            world.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, world.getServer());
        }
        event.setCanceled(true);
    }
}
