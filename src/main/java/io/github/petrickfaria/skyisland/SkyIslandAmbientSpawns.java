package io.github.petrickfaria.skyisland;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static io.github.petrickfaria.skyisland.SpawnDiagnostics.Rejection;
import static io.github.petrickfaria.skyisland.SpawnDiagnostics.reject;

@Mod.EventBusSubscriber(modid = SkyIsland.ID)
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
    private static final WeightedRandomList<SpawnerData> NIGHT_MONSTERS = WeightedRandomList.create(
            new SpawnerData(EntityType.ZOMBIE, 95, 1, 1), new SpawnerData(EntityType.SKELETON, 100, 1, 1),
            new SpawnerData(EntityType.SPIDER, 100, 1, 1), new SpawnerData(EntityType.CREEPER, 100, 1, 1));

    private SkyIslandAmbientSpawns() {}

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel world
                && world.getGameTime() % INTERVAL == 0) {
            spawnPulse(world);
        }
    }

    static void spawnPulse(ServerLevel world) {
        boolean diagnose = Settings.AMBIENT_SPAWN_DIAGNOSTICS.get();
        if (!SkyIslandSpawning.isSkyWorld(world)) {
            if (diagnose) SpawnDiagnostics.pulse(world, "not_sky_island", 0);
            return;
        }
        String blocked = world.getDifficulty() == Difficulty.PEACEFUL ? "peaceful"
                : !world.getServer().isSpawningMonsters() ? "server_monsters_disabled"
                : !world.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) ? "mob_spawning_rule_disabled" : null;
        if (blocked != null) {
            if (diagnose) SpawnDiagnostics.pulse(world, blocked, 0);
            return;
        }
        List<ServerPlayer> players = world.players().stream().filter(player -> player.isAlive() && !player.isSpectator()).toList();
        if (diagnose) SpawnDiagnostics.pulse(world, "active", players.size());
        boolean day = SkyIslandSpawning.isSlimeDay(world);
        int minimum = day ? Math.max(1, Settings.SLIME_MIN_DISTANCE.get()) : NIGHT_DISTANCE;
        int maximum = Math.min(128, Math.max(SEARCH_RADIUS, minimum + 16));
        double probability = day ? Math.min(1.0, 2.0 * Settings.SLIME_BASE_SPAWN_PROBABILITY.get()) : NIGHT_PROBABILITY;
        int limit = day ? SLIME_LIMIT : NIGHT_LIMIT;
        for (ServerPlayer player : players) {
            var diagnostics = diagnose ? new SpawnDiagnostics() : null;
            spawnNear(world, player, players, day, minimum, maximum, probability, limit, diagnostics);
            if (diagnostics != null) diagnostics.log(world, player, probability);
        }
        SkyIslandAquaticSpawns.spawnPulse(world, players, diagnose);
    }

    private static void spawnNear(ServerLevel world, ServerPlayer player, List<ServerPlayer> players, boolean day,
                                  int minimum, int maximum, double probability, int limit, SpawnDiagnostics diagnostics) {
        double roll = world.getRandom().nextDouble();
        int population = roll < probability || diagnostics != null ? population(world, player.blockPosition(), day) : 0;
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
        EntityType<?> type = day ? EntityType.SLIME : NIGHT_MONSTERS.getRandom(world.getRandom()).orElseThrow().type;
        if (diagnostics != null) diagnostics.species = EntityType.getKey(type).toString();
        var search = new SpawnSearch(world, player, players, type, day, minimum * minimum, maximum * maximum, diagnostics);
        BlockPos site = search.find(player.blockPosition(), maximum, COLUMNS_PER_PULSE);
        if (site == null || !spawn(world, type, site, day, limit, diagnostics) || !day) return;

        int largest = Settings.SLIME_MAX_GROUP_SIZE.get();
        int smallest = Math.min(largest, Settings.SLIME_MIN_GROUP_SIZE.get());
        if (smallest + world.getRandom().nextInt(largest - smallest + 1) == 2
                && population(world, player.blockPosition(), true) < limit) {
            BlockPos companion = search.find(site, GROUP_RADIUS, 16);
            if (companion != null) spawn(world, type, companion, true, limit, diagnostics);
        }
    }

    private static int population(ServerLevel world, BlockPos origin, boolean day) {
        return world.getEntitiesOfClass(Mob.class, new AABB(origin).inflate(POPULATION_RADIUS),
                mob -> mob.isAlive() && countsTowardLimit(mob, day)).size();
    }

    private static boolean countsTowardLimit(Mob mob, boolean day) {
        return day ? mob.getType() == EntityType.SLIME
                : mob.getType() != EntityType.SLIME && mob.getType() != EntityType.DROWNED
                        && mob.getType().getCategory() == MobCategory.MONSTER;
    }

    private static boolean spawn(ServerLevel world, EntityType<?> type, BlockPos pos, boolean day, int limit,
                                 SpawnDiagnostics diagnostics) {
        int available = limit - population(world, pos, day);
        return insertNaturalMob(world, type, pos, available, mob -> countsTowardLimit(mob, day), diagnostics);
    }

    static boolean insertNaturalMob(ServerLevel world, EntityType<?> type, BlockPos pos, int available,
                                    Predicate<Mob> countsTowardLimit, SpawnDiagnostics diagnostics) {
        if (available <= 0) return reject(diagnostics, Rejection.POPULATION);
        if (diagnostics != null) diagnostics.creationAttempts++;
        if (!(type.create(world) instanceof Mob mob)) return reject(diagnostics, Rejection.CREATION);
        var reason = MobSpawnType.NATURAL;
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        mob.moveTo(x, pos.getY(), z, world.getRandom().nextFloat() * 360, 0);
        int permission = ForgeHooks.canEntitySpawn(mob, world, x, pos.getY(), z, null, reason);
        if (permission < 0) return reject(diagnostics, Rejection.FORGE_CHECK_SPAWN);
        if (permission == 0 && !mob.checkSpawnRules(world, reason)) return reject(diagnostics, Rejection.MOB_RULE);
        if (!mob.checkSpawnObstruction(world)) return reject(diagnostics, Rejection.OBSTRUCTION);
        if (!ForgeEventFactory.doSpecialSpawn(mob, world, (float) x, pos.getY(), (float) z, null, reason)) {
            mob.finalizeSpawn(world, world.getCurrentDifficultyAt(pos), reason, null, null);
        } else if (diagnostics != null) {
            diagnostics.forgeFinalizations++;
        }
        // Finalization can enlarge a slime or add a jockey. Count passengers before adding the group.
        if (!world.noCollision(mob, mob.getBoundingBox())) return reject(diagnostics, Rejection.FINAL_COLLISION);
        if (mob.getSelfAndPassengers().filter(entity -> entity instanceof Mob passenger && countsTowardLimit.test(passenger))
                .count() > available) return reject(diagnostics, Rejection.POPULATION);
        if (diagnostics != null) diagnostics.joinAttempts++;
        // The passenger API can report success even if Forge canceled the root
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
            int lower = Math.max(world.getMinBuildHeight() + 1, (int) Math.ceil(origin.getY() - verticalRange));
            int upper = Math.min(surface - 1, (int) Math.floor(origin.getY() + verticalRange));
            if (upper < lower) return null;
            int height = upper - lower + 1;
            int start = world.getRandom().nextInt(height);
            var pos = new BlockPos.MutableBlockPos();
            for (int offset = 0; offset < height; offset++) {
                pos.set(x, lower + (start + offset) % height, z);
                if (chunk.getBlockState(pos).getMaterial().isSolid()) continue;
                pos.move(0, -1, 0);
                boolean hasFloor = chunk.getBlockState(pos).getMaterial().isSolid();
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
            if (!NaturalSpawner.isSpawnPositionOk(SpawnPlacements.getPlacementType(type), world, pos, type)) {
                return rejectPlacement(pos, Rejection.VANILLA_PLACEMENT);
            }
            if (!SpawnPlacements.checkSpawnRules(type, world, MobSpawnType.NATURAL, pos, world.getRandom())) {
                return rejectPlacement(pos, Rejection.SPAWN_PLACEMENT);
            }
            return world.noCollision(type.getAABB(x, pos.getY(), z)) || reject(diagnostics, Rejection.COLLISION);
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
