package io.github.petrickfaria.skyisland;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import static io.github.petrickfaria.skyisland.SpawnDiagnostics.Rejection;
import static io.github.petrickfaria.skyisland.SpawnDiagnostics.reject;

final class SkyIslandAmbientSpawns {
    static final int INTERVAL = 100;
    static final int NIGHT_DISTANCE = 12;
    static final int SEARCH_RADIUS = 32;
    static final int SLIME_LIMIT = 4;
    static final int NIGHT_LIMIT = 8;
    private static final int POPULATION_RADIUS = 64;
    private static final int COLUMNS_PER_PULSE = 64;
    private static final int GROUP_RADIUS = 4;
    private static final double NIGHT_PROBABILITY = 0.70;
    private static final WeightedList<EntityType<?>> NIGHT_MONSTERS = WeightedList.<EntityType<?>>builder()
            .add(EntityType.ZOMBIE, 95).add(EntityType.SKELETON, 100)
            .add(EntityType.SPIDER, 100).add(EntityType.CREEPER, 100).build();

    private SkyIslandAmbientSpawns() {}

    static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel world) {
            int phase = (int) (world.getGameTime() % INTERVAL);
            if (SkyIslandAquaticSpawns.isPulse(phase)) spawnPulse(world, phase == 0);
        }
    }

    static void spawnPulse(ServerLevel world) {
        spawnPulse(world, true);
    }

    private static void spawnPulse(ServerLevel world, boolean terrestrial) {
        boolean diagnose = Settings.AMBIENT_SPAWN_DIAGNOSTICS.get();
        if (!SkyIslandSpawning.isSkyWorld(world)) {
            if (diagnose && terrestrial) SpawnDiagnostics.pulse(world, "not_sky_island", 0);
            return;
        }
        String blocked = world.getDifficulty() == Difficulty.PEACEFUL ? "peaceful"
                : !world.isSpawningMonsters() ? "server_monsters_disabled"
                : !world.getGameRules().get(GameRules.SPAWN_MOBS) ? "mob_spawning_rule_disabled" : null;
        if (blocked != null) {
            if (diagnose) SpawnDiagnostics.pulse(world, blocked, 0);
            return;
        }
        List<ServerPlayer> players = world.players().stream().filter(player -> player.isAlive() && !player.isSpectator()).toList();
        if (diagnose) SpawnDiagnostics.pulse(world, "active", players.size());
        if (terrestrial) spawnTerrestrial(world, players, diagnose);
        SkyIslandAquaticSpawns.spawnPulse(world, players, diagnose);
    }

    private static void spawnTerrestrial(ServerLevel world, List<ServerPlayer> players, boolean diagnose) {
        if (players.isEmpty()) return;
        var families = SpawnFamilies.get(world);
        boolean day = SkyIslandSpawning.isSlimeDay(world);
        int minimum = day ? Math.max(1, Settings.SLIME_MIN_DISTANCE.get()) : NIGHT_DISTANCE;
        int maximum = Math.min(128, Math.max(SEARCH_RADIUS, minimum + 16));
        double probability = day ? Math.min(1.0, 2.0 * Settings.SLIME_BASE_SPAWN_PROBABILITY.get()) : NIGHT_PROBABILITY;
        int limit = day ? SLIME_LIMIT : NIGHT_LIMIT;
        for (ServerPlayer player : players) {
            var diagnostics = diagnose ? new SpawnDiagnostics() : null;
            spawnNear(world, player, players, families, day, minimum, maximum, probability, limit, diagnostics);
            if (diagnostics != null) diagnostics.log(world, player, probability);
        }
    }

    private static void spawnNear(ServerLevel world, ServerPlayer player, List<ServerPlayer> players, SpawnFamilies families, boolean day,
                                  int minimum, int maximum, double probability, int limit, SpawnDiagnostics diagnostics) {
        double roll = world.getRandom().nextDouble();
        Predicate<Mob> counts = day ? families::isSlime : mob -> mob.getType().getCategory() == MobCategory.MONSTER
                && families.family(mob.getType()) == null;
        int population = roll < probability || diagnostics != null ? population(world, player.blockPosition(), counts) : 0;
        if (diagnostics != null) {
            diagnostics.roll = roll;
            diagnostics.population = population;
        }
        if (roll >= probability) {
            reject(diagnostics, Rejection.PROBABILITY);
            return;
        }
        if (population >= limit) {
            reject(diagnostics, Rejection.POPULATION);
            return;
        }
        EntityType<?> type = day ? families.choose(SpawnFamilies.Family.SLIME, world.getRandom())
                : NIGHT_MONSTERS.getRandom(world.getRandom()).orElseThrow();
        if (type == null) return;
        var search = new SpawnSearch(world, player, players, type, day, minimum * minimum, maximum * maximum, diagnostics);
        BlockPos site = search.find(player.blockPosition(), maximum, COLUMNS_PER_PULSE);
        if (site == null && day && type != EntityType.SLIME && families.allowsVanilla(SpawnFamilies.Family.SLIME)) {
            type = EntityType.SLIME;
            search = new SpawnSearch(world, player, players, type, true, minimum * minimum, maximum * maximum, diagnostics);
            site = search.find(player.blockPosition(), maximum, COLUMNS_PER_PULSE);
        }
        if (diagnostics != null) diagnostics.species = EntityType.getKey(type).toString();
        if (site == null || !spawn(world, type, site, counts, limit, diagnostics) || !day) return;

        int largest = Math.min(Settings.SLIME_MAX_GROUP_SIZE.get(), families.maxSlimeGroup(type));
        int smallest = Math.min(largest, Settings.SLIME_MIN_GROUP_SIZE.get());
        if (smallest + world.getRandom().nextInt(largest - smallest + 1) == 2
                && population(world, player.blockPosition(), counts) < limit) {
            BlockPos companion = search.find(site, GROUP_RADIUS, 16);
            if (companion != null) spawn(world, type, companion, counts, limit, diagnostics);
        }
    }

    private static int population(ServerLevel world, BlockPos origin, Predicate<Mob> counts) {
        return world.getEntitiesOfClass(Mob.class, new AABB(origin).inflate(POPULATION_RADIUS),
                mob -> mob.isAlive() && counts.test(mob)).size();
    }

    private static boolean spawn(ServerLevel world, EntityType<?> type, BlockPos pos, Predicate<Mob> counts, int limit,
                                 SpawnDiagnostics diagnostics) {
        int available = limit - population(world, pos, counts);
        return insertNaturalMob(world, type, pos, available, counts, diagnostics);
    }

    static boolean insertNaturalMob(ServerLevel world, EntityType<?> type, BlockPos pos, int available,
                                    Predicate<Mob> countsTowardLimit, SpawnDiagnostics diagnostics) {
        if (available <= 0) return reject(diagnostics, Rejection.POPULATION);
        if (diagnostics != null) diagnostics.creationAttempts++;
        if (!(type.create(world, EntitySpawnReason.NATURAL) instanceof Mob mob)) return reject(diagnostics, Rejection.CREATION);
        var reason = EntitySpawnReason.NATURAL;
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        mob.snapTo(x, pos.getY(), z, world.getRandom().nextFloat() * 360, 0);
        if (!EventHooks.checkSpawnPosition(mob, world, reason)) {
            return reject(diagnostics, Rejection.FORGE_CHECK_SPAWN);
        }
        if (!mob.checkSpawnObstruction(world)) return reject(diagnostics, Rejection.OBSTRUCTION);
        EventHooks.finalizeMobSpawn(mob, world, world.getCurrentDifficultyAt(pos), reason, null);
        // Finalization can enlarge a slime or add a jockey. Count passengers before adding the group.
        if (type != EntityType.SLIME && type != EntityType.DROWNED && !SkyIslandSpawning.isNightMonster(type)
                && !SkyIslandSpawning.collisionChunksLoaded(world, mob.getBoundingBox())) {
            return reject(diagnostics, Rejection.CHUNK);
        }
        if (!world.noCollision(mob, mob.getBoundingBox())) return reject(diagnostics, Rejection.FINAL_COLLISION);
        if (mob.getSelfAndPassengers().filter(entity -> entity instanceof Mob passenger && countsTowardLimit.test(passenger))
                .count() > available) return reject(diagnostics, Rejection.POPULATION);
        if (diagnostics != null) diagnostics.joinAttempts++;
        // The passenger API can report success even if a NeoForge listener canceled the root
        // entity's join. Count only a root that was actually inserted.
        boolean added = mob.getPassengers().isEmpty() ? world.addFreshEntity(mob)
                : world.tryAddFreshEntityWithPassengers(mob);
        if (!added || world.getEntity(mob.getUUID()) != mob) return reject(diagnostics, Rejection.JOIN_REJECTED);
        if (diagnostics != null) diagnostics.births++;
        return true;
    }

    private record SpawnSearch(ServerLevel world, ServerPlayer origin, List<ServerPlayer> players, EntityType<?> type,
                               boolean day, int minimumSquared, int maximumSquared, SpawnDiagnostics diagnostics) {
        BlockPos find(BlockPos center, int radius, int columns) {
            RandomSource random = world.getRandom();
            var chunks = world.getChunkSource();
            for (int i = 0; i < columns; i++) {
                if (diagnostics != null) diagnostics.columns++;
                int x = center.getX() + random.nextInt(2 * radius + 1) - radius;
                int z = center.getZ() + random.nextInt(2 * radius + 1) - radius;
                if (x == origin.getBlockX() && z == origin.getBlockZ()) {
                    reject(diagnostics, Rejection.DISTANCE);
                    continue;
                }
                double dx = x + 0.5 - origin.getX();
                double dz = z + 0.5 - origin.getZ();
                double verticalRangeSquared = maximumSquared - dx * dx - dz * dz;
                if (verticalRangeSquared < 0) {
                    reject(diagnostics, Rejection.DISTANCE);
                    continue;
                }
                var chunk = chunks.getChunkNow(x >> 4, z >> 4);
                if (chunk == null) {
                    reject(diagnostics, Rejection.CHUNK);
                    continue;
                }
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) + 1;
                var surface = new BlockPos(x, top, z);
                boolean indoorsFirst = !day && random.nextBoolean();
                if (!indoorsFirst && valid(surface)) return surface;
                if (!day) {
                    BlockPos indoor = findIndoor(chunk, x, z, top, Math.sqrt(verticalRangeSquared));
                    if (indoor != null) return indoor;
                }
                if (indoorsFirst && valid(surface)) return surface;
            }
            return null;
        }

        private BlockPos findIndoor(LevelChunk chunk, int x, int z, int surface, double verticalRange) {
            int lower = Math.max(world.getMinY() + 1, (int) Math.ceil(origin.getY() - verticalRange));
            int upper = Math.min(surface - 1, (int) Math.floor(origin.getY() + verticalRange));
            if (upper < lower) return null;
            int height = upper - lower + 1;
            int start = world.getRandom().nextInt(height);
            var pos = new BlockPos.MutableBlockPos();
            for (int offset = 0; offset < height; offset++) {
                pos.set(x, lower + (start + offset) % height, z);
                if (chunk.getBlockState(pos).isSolid()) continue;
                pos.move(0, -1, 0);
                boolean hasFloor = chunk.getBlockState(pos).isSolid();
                if (hasFloor && valid(pos.move(0, 1, 0))) return pos.immutable();
            }
            return null;
        }

        private boolean valid(BlockPos pos) {
            if (diagnostics != null) diagnostics.positions++;
            if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) {
                return reject(diagnostics, Rejection.BOUNDS);
            }
            double x = pos.getX() + 0.5;
            double z = pos.getZ() + 0.5;
            if (origin.distanceToSqr(x, pos.getY(), z) > maximumSquared
                    || players.stream().anyMatch(player -> player.distanceToSqr(x, pos.getY(), z) < minimumSquared
                            || (player.getBlockX() == pos.getX() && player.getBlockZ() == pos.getZ()))) {
                return reject(diagnostics, Rejection.DISTANCE);
            }

            var chunks = world.getChunkSource();
            // The biome lookup and an enlarged slime's collision box can sample neighboring chunks.
            for (int cx = (pos.getX() - 2) >> 4; cx <= (pos.getX() + 2) >> 4; cx++) {
                for (int cz = (pos.getZ() - 2) >> 4; cz <= (pos.getZ() + 2) >> 4; cz++) {
                    if (chunks.getChunkNow(cx, cz) == null) return reject(diagnostics, Rejection.CHUNK);
                }
            }
            if (!world.isPositionEntityTicking(pos)) return reject(diagnostics, Rejection.CHUNK);
            if (!SkyIslandSpawning.isSkyBiome(world, pos)) return reject(diagnostics, Rejection.BIOME);
            if (!SpawnPlacements.isSpawnPositionOk(type, world, pos)) {
                return rejectPlacement(pos, Rejection.VANILLA_PLACEMENT);
            }
            if (day && type != EntityType.SLIME) {
                var rejection = SkyIslandSpawning.slimeHabitatRejection(world, pos);
                if (rejection != null) return reject(diagnostics, rejection);
                if (!SpawnFamilies.checkVariantPlacement(SpawnFamilies.Family.SLIME, type, world, pos)) {
                    return reject(diagnostics, Rejection.SPAWN_PLACEMENT);
                }
            } else if (!SpawnPlacements.checkSpawnRules(type, world, EntitySpawnReason.NATURAL, pos, world.getRandom())) {
                return rejectPlacement(pos, Rejection.SPAWN_PLACEMENT);
            }
            var box = type.getSpawnAABB(x, pos.getY(), z);
            if (day && type != EntityType.SLIME && !SkyIslandSpawning.collisionChunksLoaded(world, box)) {
                return reject(diagnostics, Rejection.CHUNK);
            }
            return world.noCollision(box) || reject(diagnostics, Rejection.COLLISION);
        }

        private boolean rejectPlacement(BlockPos pos, Rejection fallback) {
            if (diagnostics == null) return false;
            if (day) {
                Rejection habitat = SkyIslandSpawning.slimeHabitatRejection(world, pos);
                if (habitat != null) return reject(diagnostics, habitat);
            } else if (world.getBrightness(LightLayer.BLOCK, pos) > world.dimensionType().monsterSpawnBlockLightLimit()) {
                return reject(diagnostics, Rejection.LIGHT);
            }
            return reject(diagnostics, fallback);
        }
    }
}
