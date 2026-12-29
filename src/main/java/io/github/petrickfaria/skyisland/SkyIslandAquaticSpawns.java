package io.github.petrickfaria.skyisland;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import static io.github.petrickfaria.skyisland.SpawnDiagnostics.Rejection;
import static io.github.petrickfaria.skyisland.SpawnDiagnostics.reject;

final class SkyIslandAquaticSpawns {
    static final int POPULATION_MULTIPLIER = 10;
    static final int BASE_LOCAL_LIMIT_MAX = 24;
    static final int GLOBAL_LIMIT = 144;
    private static final int PULSES_PER_INTERVAL = 30;
    private static final int LOCAL_RADIUS = 64;
    private static final int COLUMNS_PER_PULSE = 24;
    private static final int SAMPLES_PER_COLUMN = 8;
    private static final int MAX_EFFECTIVE_LIGHT = 7;
    private static final int MAX_NATURAL_SPAWN_Y = 50;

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
        var families = SpawnFamilies.get(world);
        int global = -1;
        for (ServerPlayer player : players) {
            var diagnostics = diagnose ? new SpawnDiagnostics() : null;
            double roll = world.getRandom().nextDouble();
            if (diagnostics != null) {
                diagnostics.roll = roll;
            }
            if (roll >= probability) {
                reject(diagnostics, Rejection.PROBABILITY);
            } else {
                int local = population(world, player.blockPosition(), maximum, families);
                if (diagnostics != null) diagnostics.population = local;
                if (local >= limit || global >= GLOBAL_LIMIT) {
                    reject(diagnostics, Rejection.POPULATION);
                } else {
                    if (global < 0) global = globalPopulation(world, families);
                    if (global >= GLOBAL_LIMIT) {
                        reject(diagnostics, Rejection.POPULATION);
                    } else if (spawnNear(world, player, players, families, minimum, maximum, limit, diagnostics)) {
                        global++;
                    }
                }
            }
            if (diagnostics != null) diagnostics.log(world, player, probability);
        }
    }

    private static boolean spawnNear(ServerLevel world, ServerPlayer player, List<ServerPlayer> players, SpawnFamilies families,
                                     int minimum, int maximum, int limit, SpawnDiagnostics diagnostics) {
        var type = families.choose(SpawnFamilies.Family.DROWNED, world.getRandom());
        if (type == null) return false;
        BlockPos site = find(world, player, players, type, minimum, maximum, diagnostics);
        if (site == null && type != EntityType.DROWNED && families.allowsVanilla(SpawnFamilies.Family.DROWNED)) {
            type = EntityType.DROWNED;
            site = find(world, player, players, type, minimum, maximum, diagnostics);
        }
        if (diagnostics != null) diagnostics.species = EntityType.getKey(type).toString();
        if (site == null) return false;
        if (population(world, site, LOCAL_RADIUS, families) >= limit) return reject(diagnostics, Rejection.POPULATION);
        return SkyIslandAmbientSpawns.insertNaturalMob(world, type, site, 1, families::isDrowned, diagnostics);
    }

    private static int population(ServerLevel world, BlockPos pos, int radius, SpawnFamilies families) {
        var bounds = new AABB(pos).inflate(radius);
        return families.hasDrownedVariants()
                ? world.getEntitiesOfClass(Mob.class, bounds, mob -> mob.isAlive() && families.isDrowned(mob)).size()
                : world.getEntities(EntityType.DROWNED, bounds, Entity::isAlive).size();
    }

    private static int globalPopulation(ServerLevel world, SpawnFamilies families) {
        return families.hasDrownedVariants()
                ? world.getEntities(EntityTypeTest.forClass(Mob.class), mob -> mob.isAlive() && families.isDrowned(mob)).size()
                : world.getEntities(EntityType.DROWNED, Entity::isAlive).size();
    }

    private static BlockPos find(ServerLevel world, ServerPlayer player, List<ServerPlayer> players, EntityType<?> type, int minimum,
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
                } else if (valid(world, pos, players, type, minimumSquared, diagnostics)) {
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

    private static boolean valid(ServerLevel world, BlockPos pos, List<ServerPlayer> players, EntityType<?> type, int minimumSquared,
                                 SpawnDiagnostics diagnostics) {
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        if (pos.getY() > MAX_NATURAL_SPAWN_Y || !world.getWorldBorder().isWithinBounds(pos)) {
            return reject(diagnostics, Rejection.BOUNDS);
        }
        for (ServerPlayer player : players) {
            if (player.distanceToSqr(x, pos.getY(), z) < minimumSquared) return reject(diagnostics, Rejection.DISTANCE);
        }
        if (!SkyIslandSpawning.isSkyBiome(world, pos)) return reject(diagnostics, Rejection.BIOME);
        var box = type.getSpawnAABB(x, pos.getY(), z);
        if (type != EntityType.DROWNED && !SkyIslandSpawning.collisionChunksLoaded(world, box)) {
            return reject(diagnostics, Rejection.CHUNK);
        }
        if (!world.noCollision(box)) return reject(diagnostics, Rejection.COLLISION);
        if (type == EntityType.DROWNED) {
            return SpawnPlacements.checkSpawnRules(type, world, EntitySpawnReason.NATURAL, pos, world.getRandom())
                    || reject(diagnostics, Rejection.SPAWN_PLACEMENT);
        }
        return (SpawnPlacements.isSpawnPositionOk(type, world, pos)
                && SpawnFamilies.checkVariantPlacement(SpawnFamilies.Family.DROWNED, type, world, pos))
                || reject(diagnostics, Rejection.SPAWN_PLACEMENT);
    }

    static boolean isNaturalHabitat(ServerLevel world, BlockPos pos) {
        return pos.getY() <= MAX_NATURAL_SPAWN_Y && darkWater(world, pos);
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
