package io.github.petrickfaria.skyisland;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import static io.github.petrickfaria.skyisland.SpawnDiagnostics.Rejection;
import static io.github.petrickfaria.skyisland.SpawnDiagnostics.reject;

final class SkyIslandAquaticSpawns {
    static final int POPULATION_MULTIPLIER = 5;
    static final int BASE_LOCAL_LIMIT_MAX = 24;
    static final int GLOBAL_LIMIT = 72;
    private static final int PULSES_PER_INTERVAL = 15;
    private static final int LOCAL_RADIUS = 64;
    private static final int COLUMNS_PER_PULSE = 24;
    private static final int SAMPLES_PER_COLUMN = 8;
    private static final int MAX_EFFECTIVE_LIGHT = 7;

    private SkyIslandAquaticSpawns() {}

    static boolean isPulse(int phase) {
        // Spread the rounds over the whole interval, starting at phase zero.
        return (phase * PULSES_PER_INTERVAL + PULSES_PER_INTERVAL - 1)
                % SkyIslandAmbientSpawns.INTERVAL < PULSES_PER_INTERVAL;
    }

    static int localLimit() {
        return Math.min(GLOBAL_LIMIT, Settings.DROWNED_LOCAL_LIMIT.get() * POPULATION_MULTIPLIER);
    }

    static void spawnPulse(ServerLevel world, List<ServerPlayer> players, boolean diagnose) {
        if (players.isEmpty()) return;
        int minimum = Settings.DROWNED_MIN_DISTANCE.get();
        int maximum = Settings.DROWNED_MAX_DISTANCE.get();
        double probability = Settings.DROWNED_SPAWN_PROBABILITY.get();
        if (minimum >= maximum || probability == 0.0) return;

        int limit = localLimit();
        int global = -1;
        for (ServerPlayer player : players) {
            var diagnostics = diagnose ? new SpawnDiagnostics() : null;
            double roll = world.getRandom().nextDouble();
            if (diagnostics != null) {
                diagnostics.species = "minecraft:drowned";
                diagnostics.roll = roll;
            }
            if (roll >= probability) {
                reject(diagnostics, Rejection.PROBABILITY);
            } else {
                int local = population(world, player.blockPosition(), maximum);
                if (diagnostics != null) diagnostics.population = local;
                if (local >= limit || global >= GLOBAL_LIMIT) {
                    reject(diagnostics, Rejection.POPULATION);
                } else {
                    BlockPos site = find(world, player, players, minimum, maximum, diagnostics);
                    if (site != null) {
                        if (global < 0) global = world.getEntities(EntityType.DROWNED, Entity::isAlive).size();
                        if (global >= GLOBAL_LIMIT || population(world, site, LOCAL_RADIUS) >= limit) {
                            reject(diagnostics, Rejection.POPULATION);
                        } else if (SkyIslandAmbientSpawns.insertNaturalMob(world, EntityType.DROWNED, site, 1,
                                mob -> mob.getType() == EntityType.DROWNED, diagnostics)) {
                            global++;
                        }
                    }
                }
            }
            if (diagnostics != null) diagnostics.log(world, player, probability);
        }
    }

    private static int population(ServerLevel world, BlockPos pos, int radius) {
        return world.getEntities(EntityType.DROWNED, new AABB(pos).inflate(radius), Entity::isAlive).size();
    }

    private static BlockPos find(ServerLevel world, ServerPlayer player, List<ServerPlayer> players, int minimum,
                                 int maximum, SpawnDiagnostics diagnostics) {
        var random = world.getRandom();
        var chunks = world.getChunkSource();
        var pos = new BlockPos.MutableBlockPos();
        int minimumSquared = minimum * minimum;
        int maximumSquared = maximum * maximum;
        for (int column = 0; column < COLUMNS_PER_PULSE; column++) {
            if (diagnostics != null) diagnostics.columns++;
            // Keep some close samples for deep water below the player. Other samples cover the full reach.
            int radius = column % 3 == 0 ? Math.max(1, maximum / 4) : maximum;
            int x = player.getBlockX() + random.nextInt(2 * radius + 1) - radius;
            int z = player.getBlockZ() + random.nextInt(2 * radius + 1) - radius;
            double dx = x + 0.5 - player.getX();
            double dz = z + 0.5 - player.getZ();
            double verticalSquared = maximumSquared - dx * dx - dz * dz;
            if (verticalSquared <= 0) continue;
            var chunk = chunks.getChunkNow(x >> 4, z >> 4);
            if (chunk == null || !world.isPositionEntityTicking(pos.set(x, player.getBlockY(), z))
                    || !biomeChunksAvailable(world, x, z)) {
                reject(diagnostics, Rejection.CHUNK);
                continue;
            }
            // Columns are sampled at different heights, including water far below the player.
            double vertical = Math.sqrt(verticalSquared);
            int floor = Math.max(world.getMinY(), (int) Math.ceil(player.getY() - vertical));
            int ceiling = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1,
                    (int) Math.floor(player.getY() + vertical));
            if (ceiling < floor) continue;
            for (int sample = 0; sample < SAMPLES_PER_COLUMN; sample++) {
                int y = floor + random.nextInt(ceiling - floor + 1);
                pos.set(x, y, z);
                if (diagnostics != null) diagnostics.positions++;
                if (!submerged(world, pos)) {
                    reject(diagnostics, Rejection.SURFACE);
                } else if (!dark(world, pos)) {
                    reject(diagnostics, Rejection.LIGHT);
                } else if (valid(world, pos, players, minimumSquared, diagnostics)) {
                    return pos.immutable();
                }
            }
        }
        return null;
    }

    private static boolean biomeChunksAvailable(ServerLevel world, int x, int z) {
        for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++) {
            for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) {
                if (world.getChunkSource().getChunkNow(cx, cz) == null) return false;
            }
        }
        return true;
    }

    private static boolean valid(ServerLevel world, BlockPos pos, List<ServerPlayer> players, int minimumSquared,
                                 SpawnDiagnostics diagnostics) {
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        if (!world.getWorldBorder().isWithinBounds(pos)) return reject(diagnostics, Rejection.BOUNDS);
        for (ServerPlayer player : players) {
            if (player.distanceToSqr(x, pos.getY(), z) < minimumSquared) return reject(diagnostics, Rejection.DISTANCE);
        }
        if (!SkyIslandSpawning.isSkyBiome(world, pos)) return reject(diagnostics, Rejection.BIOME);
        if (!world.noCollision(EntityType.DROWNED.getSpawnAABB(x, pos.getY(), z))) return reject(diagnostics, Rejection.COLLISION);
        return SpawnPlacements.checkSpawnRules(EntityType.DROWNED, world, EntitySpawnReason.NATURAL, pos, world.getRandom())
                || reject(diagnostics, Rejection.SPAWN_PLACEMENT);
    }

    static boolean darkWater(ServerLevel world, BlockPos pos) {
        return !world.isOutsideBuildHeight(pos) && !world.isOutsideBuildHeight(pos.above())
                && submerged(world, pos) && dark(world, pos);
    }

    private static boolean submerged(ServerLevel world, BlockPos pos) {
        return world.getFluidState(pos).is(FluidTags.WATER) && world.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    private static boolean dark(ServerLevel world, BlockPos pos) {
        var head = pos.above();
        return world.getBrightness(LightLayer.BLOCK, pos) == 0 && world.getBrightness(LightLayer.BLOCK, head) == 0
                && world.getMaxLocalRawBrightness(pos) <= MAX_EFFECTIVE_LIGHT
                && world.getMaxLocalRawBrightness(head) <= MAX_EFFECTIVE_LIGHT;
    }
}
