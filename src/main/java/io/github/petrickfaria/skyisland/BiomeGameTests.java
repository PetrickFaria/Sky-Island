package io.github.petrickfaria.skyisland;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.DropChances;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.slf4j.Logger;

public final class BiomeGameTests {
    private static final int DAY = 6000;
    private static final int NIGHT = 18000;
    private static final Logger LOGGER = LogUtils.getLogger();

    private BiomeGameTests() {}

    public static void biomeColorsAndDimensions(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        var biomes = world.registryAccess().lookupOrThrow(Registries.BIOME);
        var sky = biomes.getOrThrow(SkyIslandSpawning.BIOME);
        var plains = biomes.getOrThrow(Biomes.PLAINS);
        check(test, world.dimensionTypeRegistration().is(IslandEvents.FLOATING), "test did not create a Sky Island world");
        var biomeSource = world.getChunkSource().getGenerator().getBiomeSource();
        check(test, biomeSource.possibleBiomes().size() == 1 && biomeSource.possibleBiomes().contains(sky)
                && world.getBiome(test.absolutePos(BlockPos.ZERO)).equals(sky), "Overworld biome source is not exclusively Sky Island");
        var slime = EntityType.SLIME.create(world, EntitySpawnReason.COMMAND);
        var magmaCube = EntityType.MAGMA_CUBE.create(world, EntitySpawnReason.COMMAND);
        Vec3 compatibilityPosition = Vec3.atBottomCenterOf(test.absolutePos(BlockPos.ZERO));
        slime.setPos(compatibilityPosition);
        magmaCube.setPos(compatibilityPosition);
        check(test, SkyIslandSpawning.isSkyIslandSlime(world, slime)
                        && !SkyIslandSpawning.isSkyIslandSlime(world, magmaCube),
                "Superflat compatibility did not match only Sky Island slimes");
        check(test, sky.value().getSpecialEffects().waterColor() == 0xFF4D984F
                && plains.value().getSpecialEffects().waterColor() == 0xFF3F76E4, "water tint is incorrect");
        var waterFog = world.environmentAttributes().getValue(EnvironmentAttributes.WATER_FOG_COLOR, test.absolutePos(BlockPos.ZERO));
        check(test, (waterFog & 0xFFFFFF) == 0x3A4F34, "underwater fog tint is incorrect");
        check(test, sky.value().hasPrecipitation() == plains.value().hasPrecipitation()
                && sky.value().getBaseTemperature() == plains.value().getBaseTemperature(), "Plains climate changed");
        check(test, !world.environmentAttributes().getValue(EnvironmentAttributes.CAN_PILLAGER_PATROL_SPAWN,
                test.absolutePos(BlockPos.ZERO)), "a patrol can spawn in the Sky Island biome");
        for (var dimension : List.of(Level.NETHER, Level.END)) {
            var other = world.getServer().getLevel(dimension);
            check(test, other != null && other.dimensionTypeRegistration().getRegisteredName().equals(dimension.identifier().toString())
                    && other.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
                        .noneMatch(holder -> holder.is(SkyIslandSpawning.BIOME)),
                    dimension.identifier() + " has an altered dimension type or biome source");
            check(test, !SkyIslandSpawning.isSkyIslandSlime(other, slime),
                    "Superflat compatibility applied in " + dimension.identifier());
        }
        test.succeed();
    }

    public static void naturalHostilesAndPassiveMobs(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(22, 8, 22));
        MobSpawnSettings list = world.getBiome(pos).value().getMobSettings();
        check(test, list.getMobs(MobCategory.MONSTER).isEmpty(),
                "Sky Island monsters use the environmental scheduler");
        long time = world.getDayTime();
        var nightTypes = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER, EntityType.SPIDER);
        try {
            setTime(world, DAY);
            for (var type : nightTypes) {
                check(test, spawnDecision(type, world, pos, EntitySpawnReason.NATURAL) == -1, type + " allowed by day");
            }
            setTime(world, NIGHT);
            for (var type : nightTypes) {
                check(test, spawnDecision(type, world, pos, EntitySpawnReason.NATURAL) == 0, type + " blocked at night");
            }
            for (var type : List.of(EntityType.ENDERMAN, EntityType.WITCH, EntityType.DROWNED, EntityType.PHANTOM,
                    EntityType.PILLAGER, EntityType.CAVE_SPIDER, EntityType.ZOMBIE_VILLAGER, EntityType.STRAY,
                    EntityType.WITHER_SKELETON, EntityType.HUSK, EntityType.SLIME)) {
                check(test, spawnDecision(type, world, pos, EntitySpawnReason.NATURAL) == -1, type + " allowed at night");
            }
            check(test, spawnDecision(EntityType.PILLAGER, world, pos, EntitySpawnReason.PATROL) == -1,
                    "patrols bypass the natural filter");
        } finally {
            setTime(world, time);
        }
        var plains = world.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var plainsSpawns = plains.value().getMobSettings();
        check(test, list.getMobs(MobCategory.CREATURE).equals(plainsSpawns.getMobs(MobCategory.CREATURE)),
                "Plains animals or their rates changed");
        check(test, spawnDecision(EntityType.COW, world, pos, EntitySpawnReason.NATURAL) == 0, "passive mobs are filtered");
        BlockPos water = new BlockPos(pos.getX(), 34, pos.getZ());
        check(test, list.getMobs(MobCategory.WATER_CREATURE).unwrap().stream().anyMatch(entry -> entry.value().type() == EntityType.SQUID)
                        && placement(EntityType.SQUID, world, water), "squid cannot spawn in the ocean");
        check(test, list.getMobs(MobCategory.WATER_AMBIENT).unwrap().stream().anyMatch(entry -> entry.value().type() == EntityType.SALMON)
                        && placement(EntityType.SALMON, world, water), "salmon cannot spawn in the ocean");
        check(test, !placement(EntityType.SQUID, world, water.atY(39)), "squid can spawn outside water");
        test.succeed();
    }

    public static void openDaytimeHabitat(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos start = test.absolutePos(new BlockPos(10, 8, 20)).atY(140);
        var lit = start.east(24);
        var room = start.south(48);
        var forced = new LinkedHashSet<ChunkPos>();
        for (int x = (room.getX() - 26) >> 4; x <= (lit.getX() + 10) >> 4; x++) {
            for (int z = (start.getZ() - 10) >> 4; z <= (room.getZ() + 26) >> 4; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        Runnable restoreChunks = () -> forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
        test.runAfterDelay(2550, restoreChunks);
        test.startSequence().thenWaitUntil(() -> requireActiveChunks(test, forced)).thenExecute(() -> {
            for (var center : List.of(start, lit)) {
                for (var floor : BlockPos.betweenClosed(center.offset(-5, -1, -5), center.offset(5, -1, 5))) {
                    world.setBlockAndUpdate(floor, Blocks.GRASS_BLOCK.defaultBlockState());
                }
            }
            for (var floor : BlockPos.betweenClosed(room.offset(-25, -1, -25), room.offset(24, -1, 24))) {
                world.setBlock(floor, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                world.setBlock(floor.above(9), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (var wall : BlockPos.betweenClosed(room.offset(-26, 0, -26), room.offset(25, 8, 25))) {
                if (wall.getX() == room.getX() - 26 || wall.getX() == room.getX() + 25
                        || wall.getZ() == room.getZ() - 26 || wall.getZ() == room.getZ() + 25) {
                    world.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            world.setBlockAndUpdate(lit.east(7), Blocks.GLOWSTONE.defaultBlockState());
        }).thenWaitUntil(() -> {
            checkFixtureReady(test, world.getBrightness(LightLayer.BLOCK, lit) > 0, "fixture lamp is not lit");
            checkFixtureReady(test, world.getBrightness(LightLayer.SKY, start) == 15, "daytime fixture lacks full skylight");
        }).thenExecute(() -> {
            long originalTime = world.getDayTime();
            try {
                setTime(world, DAY);
                check(test, placement(EntityType.SLIME, world, start), "full sun or high altitude blocks grass slime spawns: "
                        + SkyIslandSpawning.slimeHabitatRejection(world, start));
                check(test, placement(EntityType.COW, world, start), "animals cannot spawn on bright grass");
                world.setBlockAndUpdate(start.below(), Blocks.DIRT.defaultBlockState());
                check(test, placement(EntityType.SLIME, world, start), "dirt slime spawns are blocked");
                check(test, SkyIslandSpawning.slimeHabitatRejection(world, lit) == SpawnDiagnostics.Rejection.LIGHT,
                        "artificial light outside the clearance no longer blocks spawns");

                var deficientEdge = start.offset(-5, -1, -5);
                for (int offset = 0; offset <= 10; offset++) {
                    world.setBlockAndUpdate(deficientEdge.south(offset), Blocks.AIR.defaultBlockState());
                    world.setBlockAndUpdate(deficientEdge.east(offset), Blocks.AIR.defaultBlockState());
                }
                check(test, !placement(EntityType.SLIME, world, start), "a 10 by 10 floor passed");
                for (int offset = 0; offset <= 10; offset++) {
                    world.setBlockAndUpdate(deficientEdge.south(offset), Blocks.DIRT.defaultBlockState());
                    world.setBlockAndUpdate(deficientEdge.east(offset), Blocks.DIRT.defaultBlockState());
                }
                var corner = start.offset(5, 0, 5);
                for (var obstruction : List.of(Blocks.TORCH, Blocks.RED_BED, Blocks.WHITE_CARPET, Blocks.OAK_FENCE,
                        Blocks.CRAFTING_TABLE, Blocks.RAIL, Blocks.WATER, Blocks.TALL_GRASS)) {
                    world.setBlock(corner, obstruction.defaultBlockState(), Block.UPDATE_CLIENTS);
                    check(test, world.getBlockState(corner).is(obstruction)
                                    && !placement(EntityType.SLIME, world, start)
                                    && spawnDecision(EntityType.SLIME, world, start, EntitySpawnReason.NATURAL) == -1,
                            "a distant obstruction passed a natural spawn check: " + obstruction);
                    world.setBlock(corner, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                world.setBlockAndUpdate(corner.below(), Blocks.FARMLAND.defaultBlockState());
                world.setBlockAndUpdate(corner, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
                check(test, !placement(EntityType.SLIME, world, start), "a crop at the clearance corner passed");
                world.setBlockAndUpdate(corner, Blocks.AIR.defaultBlockState());
                world.setBlockAndUpdate(corner.below(), Blocks.DIRT.defaultBlockState());
                world.setBlockAndUpdate(corner.above(2), Blocks.GLASS.defaultBlockState());
                check(test, !placement(EntityType.SLIME, world, start), "a block in the third air layer passed");
                world.setBlockAndUpdate(corner.above(2), Blocks.AIR.defaultBlockState());
                world.setBlockAndUpdate(start.above(3), Blocks.GLASS.defaultBlockState());
                check(test, !placement(EntityType.SLIME, world, start), "a glass roof passed the open sky check");
                world.setBlockAndUpdate(start.above(3), Blocks.AIR.defaultBlockState());
                for (var roof : List.of(Blocks.STONE, Blocks.GLASS)) {
                    var roofEdge = corner.above(8);
                    world.setBlockAndUpdate(roofEdge, roof.defaultBlockState());
                    check(test, world.canSeeSky(start) && SkyIslandSpawning.slimeHabitatRejection(world, start)
                                    == SpawnDiagnostics.Rejection.SKY
                                    && spawnDecision(EntityType.SLIME, world, start, EntitySpawnReason.NATURAL) == -1,
                            "a distant high roof passed despite covering the clearance: " + roof);
                    world.setBlockAndUpdate(roofEdge, Blocks.AIR.defaultBlockState());
                }
                check(test, !placement(EntityType.SLIME, world, room)
                                && spawnDecision(EntityType.SLIME, world, room, EntitySpawnReason.NATURAL) == -1,
                        "natural spawn passed in a closed 50 by 50 room");
                var stand = EntityType.ARMOR_STAND.create(world, EntitySpawnReason.COMMAND);
                stand.setPos(Vec3.atBottomCenterOf(corner));
                check(test, world.addFreshEntity(stand) && !placement(EntityType.SLIME, world, start),
                        "an armor stand at the corner passed");
                stand.discard();
                check(test, placement(EntityType.SLIME, world, start)
                                && spawnDecision(EntityType.SLIME, world, start, EntitySpawnReason.NATURAL) == 0,
                        "the restored 11 by 11 clearing did not accept a natural slime");
                setTime(world, 11999);
                check(test, placement(EntityType.SLIME, world, start), "slime rejected on last daytime tick");
                setTime(world, 12000);
                check(test, !placement(EntityType.SLIME, world, start), "slime accepted at sunset");
                setTime(world, NIGHT);
                check(test, !placement(EntityType.SLIME, world, start)
                        && spawnDecision(EntityType.SLIME, world, start, EntitySpawnReason.NATURAL) == -1,
                        "slime can spawn at night");
                setTime(world, 24000);
                check(test, placement(EntityType.SLIME, world, start), "slime still rejected at sunrise");
            } finally {
                setTime(world, originalTime);
            }
            restoreChunks.run();
        }).thenSucceed();
    }

    public static void naturalSlimesNearEachIslandCore(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos starter = IslandEvents.STARTER_CORE;
        int[] levels = {1, 2, 3, 4, 10};
        List<BlockPos> centers = List.of(starter, new BlockPos(1456, 99, 1488), new BlockPos(1552, 99, 1488),
                new BlockPos(1648, 99, 1488), new BlockPos(1744, 99, 1488));
        List<Set<ChunkPos>> platforms = new ArrayList<>();
        for (int i = 0; i < levels.length; i++) {
            BlockPos center = centers.get(i);
            var footprint = IslandShape.footprint(levels[i]);
            Set<ChunkPos> chunks = new LinkedHashSet<>();
            for (int x = footprint.min(); x <= footprint.max(); x++) {
                for (int z = footprint.min(); z <= footprint.max(); z++) {
                    if (!footprint.fits(x, z)) continue;
                    // This test samples near the core. Keep enough floor for the
                    // spawn walk without loading the distant edge of larger islands.
                    int distanceSquared = x * x + z * z;
                    if (distanceSquared >= 30 * 30) continue;
                    BlockPos floor = center.offset(x, 0, z);
                    ChunkPos chunk = new ChunkPos(floor);
                    if (x >= -16 && x < 16 && z >= -16 && z < 16 && chunks.add(chunk)) {
                        world.setChunkForced(chunk.x, chunk.z, true);
                    }
                    if (i != 0) {
                        var block = footprint.rim(x, z) ? Blocks.STONE_BRICKS : Blocks.DIRT;
                        world.setBlock(floor, block.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
            platforms.add(chunks);
        }
        check(test, world.getBlockState(starter).is(SkyIsland.CORE.get())
                && IslandData.get(world.getServer()).find(world, starter).level == 1, "automatic level-one island is missing");
        for (var direction : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            check(test, world.getBlockState(starter.relative(direction, 15)).is(Blocks.DIRT)
                            && world.getBlockState(starter.relative(direction, 16)).is(Blocks.STONE_BRICKS)
                            && world.getBlockState(starter.relative(direction, 16)
                                .relative(direction.getClockWise(), 4)).is(Blocks.STONE_BRICKS)
                            && world.isEmptyBlock(starter.relative(direction, 17))
                            && world.getBlockState(starter.relative(direction, 16).below(10)).is(Blocks.STONE_BRICKS),
                    "initial radius or height differs at " + direction);
        }
        test.startSequence().thenWaitUntil(() -> {
            for (Set<ChunkPos> chunks : platforms) {
                for (var chunk : chunks) checkFixtureReady(test, world.areEntitiesLoaded(chunk.toLong()), "island chunks loading");
            }
        }).thenExecute(() -> {
            var player = fakePlayer(test);
            var savedSpawn = world.getRespawnData().pos();
            float savedAngle = world.getRespawnData().yaw();
            long savedTime = world.getDayTime();
            world.players().add(player);
            try {
                setTime(world, DAY);
                for (int i = 0; i < levels.length; i++) {
                    BlockPos center = centers.get(i);
                    var feet = Vec3.atBottomCenterOf(center.above());
                    player.setPos(feet.x, feet.y, feet.z);
                    setSpawn(world, center.east().above(), 0);
                    world.getRandom().setSeed(89421L + levels[i]);
                    List<Mob> spawned = new ArrayList<>();
                    try {
                        for (int round = 0; round < 128; round++) {
                            int before = spawned.size();
                            SkyIslandAmbientSpawns.spawnPulse(world);
                            spawned.clear();
                            spawned.addAll(world.getEntitiesOfClass(Mob.class,
                                    new AABB(center).inflate(SkyIslandAmbientSpawns.SEARCH_RADIUS),
                                    mob -> mob.getType() == EntityType.SLIME && mob.getSpawnType() == EntitySpawnReason.NATURAL));
                            check(test, spawned.size() - before <= 2, "more than two slimes spawned in a pulse");
                        }
                        check(test, spawned.size() == SkyIslandAmbientSpawns.SLIME_LIMIT,
                                "unexpected simultaneous slime population at level " + levels[i]);
                        for (Mob slime : spawned) {
                            double distance = slime.distanceToSqr(player);
                            check(test, slime.getSpawnType() == EntitySpawnReason.NATURAL && slime.getBlockY() == 100
                                            && distance >= 64 && distance <= SkyIslandAmbientSpawns.SEARCH_RADIUS
                                                * SkyIslandAmbientSpawns.SEARCH_RADIUS,
                                    "slime spawned at an incorrect position or distance at level " + levels[i]);
                        }
                        LOGGER.info("Sky Island level {} ({} × {}), natural slimes near the core: {}",
                                levels[i], IslandShape.diameter(levels[i]), IslandShape.diameter(levels[i]), spawned.size());
                    } finally {
                        spawned.forEach(Entity::discard);
                    }
                }
            } finally {
                world.players().remove(player);
                setSpawn(world, savedSpawn, savedAngle);
                setTime(world, savedTime);
                for (Set<ChunkPos> chunks : platforms) {
                    for (ChunkPos chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
                }
            }
        }).thenSucceed();
    }

    private record Birth(Mob mob, Vec3 position, boolean day) {}

    public static void drownedSpawnFromServerTicksBelowBothIslands(GameTestHelper test) {
        var world = test.getLevel();
        var starter = IslandEvents.STARTER_CORE;
        var larger = new BlockPos(960, starter.getY(), 960);
        var footprint = IslandShape.footprint(5);
        var forced = forceStarterChunks(world);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                var chunk = new ChunkPos((larger.getX() >> 4) + x, (larger.getZ() >> 4) + z);
                if (world.setChunkForced(chunk.x, chunk.z, true)) forced.add(chunk);
            }
        }
        var player = fakePlayer(test);
        var daylight = GameRules.ADVANCE_TIME;
        boolean wasRunning = world.getGameRules().get(daylight);
        long time = world.getDayTime();
        Difficulty difficulty = world.getDifficulty();
        var births = new ArrayList<Birth>();
        Runnable clearNearbyMonsters = () -> {
            for (var center : List.of(starter, larger)) {
                AABB volume = new AABB(center).inflate(40, 96, 40);
                naturalMonsters(world, volume).forEach(Entity::discard);
            }
        };
        Consumer<EntityJoinLevelEvent> observer = event -> {
            if (event.getLevel() == world && event.getEntity() instanceof Mob mob && mob.getType() == EntityType.DROWNED
                    && mob.getSpawnType() == EntitySpawnReason.NATURAL) {
                births.add(new Birth(mob, mob.position(), SkyIslandSpawning.isSlimeDay(world)));
            }
        };
        boolean[] restored = {false};
        Runnable restore = () -> {
            if (restored[0]) return;
            restored[0] = true;
            NeoForge.EVENT_BUS.unregister(observer);
            world.players().remove(player);
            clearNearbyMonsters.run();
            world.getGameRules().set(daylight, wasRunning, world.getServer());
            setTime(world, time);
            world.getServer().setDifficulty(difficulty, true);
            for (var chunk : forced) world.setChunkForced(chunk.x, chunk.z, false);
        };
        test.runAfterDelay(6900, restore);
        var sequence = test.startSequence().thenWaitUntil(() -> {
            for (var chunk : forced) checkFixtureReady(test, world.areEntitiesLoaded(chunk.toLong()), "aquatic chunks loading");
        }).thenExecute(() -> {
            for (int x = footprint.min(); x <= footprint.max(); x++) {
                for (int z = footprint.min(); z <= footprint.max(); z++) {
                    if (footprint.fits(x, z)) world.setBlockAndUpdate(larger.offset(x, 0, z), Blocks.DIRT.defaultBlockState());
                }
            }
            var island = IslandData.get(world.getServer()).ensure(world, larger);
            world.setBlockAndUpdate(larger, SkyIsland.CORE.get().defaultBlockState());
            island.level = 5;
            island.linked = true;
            world.getGameRules().set(daylight, false, world.getServer());
            world.getServer().setDifficulty(Difficulty.HARD, true);
            world.players().add(player);
            NeoForge.EVENT_BUS.addListener(observer);
        });
        for (int stage = 0; stage < 3; stage++) {
            BlockPos center = stage == 2 ? larger : starter;
            int level = stage == 2 ? 5 : 1;
            int phase = stage == 1 ? NIGHT : DAY;
            var disk = IslandShape.footprint(level);
            sequence.thenExecute(() -> {
                Vec3 feet = Vec3.atBottomCenterOf(center.above());
                clearNearbyMonsters.run();
                player.setPos(feet);
                setTime(world, phase);
                births.clear();
            }).thenWaitUntil(() -> check(test, births.stream().anyMatch(birth -> {
                var pos = BlockPos.containing(birth.position());
                if (!disk.fits(pos.getX() - center.getX(), pos.getZ() - center.getZ())
                        && world.getEntity(birth.mob().getUUID()) == birth.mob()) {
                    // Sample the region under this island even if other dark water is available.
                    birth.mob().discard();
                    return false;
                }
                return world.getEntity(birth.mob().getUUID()) == birth.mob() && birth.day() == (phase == DAY)
                        && pos.getY() < center.getY() - 32 && SkyIslandAquaticSpawns.darkWater(world, pos)
                        && birth.position().distanceTo(player.position()) <= 96
                        && birth.position().distanceTo(player.position()) >= 12;
            }), "no natural drowned underneath level " + level + " at time " + phase))
                    .thenExecute(() -> LOGGER.info("Server ticks produced natural drowned below level {} at time {} (player Y={})",
                            level, phase, player.getY()));
        }
        sequence.thenExecute(() -> {
            restore.run();
            var testingIsland = IslandData.get(world.getServer()).find(world, larger);
            testingIsland.level = 0;
        }).thenSucceed();
    }

    public static void drownedRespectDarknessAndIndependentLimits(GameTestHelper test) {
        var world = test.getLevel();
        var core = IslandEvents.STARTER_CORE;
        var forced = forceStarterChunks(world);
        var player = fakePlayer(test);
        player.setPos(0.5, 100, 0.5);
        var lit = core.atY(27).east(5);
        var dark = core.atY(27).west(10);
        var lamp = lit.east();
        var remote = new BlockPos(384, 29, 384);
        var remoteChunk = new ChunkPos(remote);
        if (world.setChunkForced(remoteChunk.x, remoteChunk.z, true)) forced.add(remoteChunk);
        var water = new AABB(core).inflate(Settings.DROWNED_MAX_DISTANCE.get());
        var land = new AABB(core).inflate(40);
        var rule = GameRules.SPAWN_MOBS;
        boolean wasSpawning = world.getGameRules().get(rule);
        long originalTime = world.getDayTime();
        Difficulty originalDifficulty = world.getDifficulty();
        world.setBlockAndUpdate(lamp, Blocks.SEA_LANTERN.defaultBlockState());
        test.startSequence().thenWaitUntil(() -> {
            requireActiveChunks(test, forced);
            checkFixtureReady(test, world.isPositionEntityTicking(core) && world.isPositionEntityTicking(remote)
                    && world.getBrightness(LightLayer.SKY, core.east(14).above()) == 15
                    && world.getBrightness(LightLayer.BLOCK, lit) > 0, "ocean fixture is still loading: core "
                    + chunkStatus(world, core) + "; remote " + chunkStatus(world, remote));
        }).thenExecute(() -> {
            try {
                world.getServer().setDifficulty(Difficulty.HARD, true);
                for (int phase : List.of(0, DAY, 12000, NIGHT)) {
                    setTime(world, phase);
                    world.updateSkyBrightness();
                    check(test, placement(EntityType.DROWNED, world, dark)
                                    && spawnDecision(EntityType.DROWNED, world, dark, EntitySpawnReason.NATURAL) == 0
                                    && !placement(EntityType.DROWNED, world, lit)
                                    && spawnDecision(EntityType.DROWNED, world, lit, EntitySpawnReason.NATURAL) == -1,
                            "drowned ignored aquatic light rules at time " + phase);
                }
            } finally {
                world.getServer().setDifficulty(originalDifficulty, true);
                setTime(world, NIGHT);
            }
        // Run the population check after the 1.21.11 environment updates its cached light.
        }).thenWaitUntil(() -> checkFixtureReady(test, world.getSkyDarken() >= 8 && !SkyIslandSpawning.isSlimeDay(world),
                "the nighttime skylight has not propagated"))
                .thenExecute(() -> {
            var caps = new ArrayList<Mob>();
            world.players().add(player);
            try {
                world.getEntities(EntityType.DROWNED, Entity::isAlive).forEach(Entity::discard);
                world.getEntitiesOfClass(Mob.class, land, mob -> SkyIslandSpawning.isNightMonster(mob.getType()))
                        .forEach(Entity::discard);
                world.getServer().setDifficulty(Difficulty.HARD, true);
                world.getGameRules().set(rule, true, world.getServer());
                // The remote entities are fixtures to fill the cap, not evidence of natural spawning.
                for (int i = 0; i < SkyIslandAquaticSpawns.GLOBAL_LIMIT; i++) {
                    var mob = EntityType.DROWNED.create(world, EntitySpawnReason.COMMAND);
                    mob.setPos(remote.getX() + 0.5 + i % 16, remote.getY(), remote.getZ() + 0.5 + i / 16);
                    check(test, world.addFreshEntity(mob), "could not create a global-cap fixture");
                    caps.add(mob);
                }
                check(test, world.getEntities(EntityType.DROWNED, Entity::isAlive).size() == SkyIslandAquaticSpawns.GLOBAL_LIMIT,
                        "the remote fixtures did not fill the global cap");
                check(test, world.getSkyDarken() >= 8 && !SkyIslandSpawning.isSlimeDay(world),
                        "the terrestrial habitat is not dark at night");
                world.getRandom().setSeed(270119L);
                for (int pass = 0; pass < 192; pass++) SkyIslandAmbientSpawns.spawnPulse(world);
                var nightPopulation = world.getEntitiesOfClass(Mob.class, land,
                        mob -> mob.isAlive() && SkyIslandSpawning.isNightMonster(mob.getType()));
                check(test, world.getEntities(EntityType.DROWNED, water, Entity::isAlive).isEmpty(),
                        "a drowned spawned while the global cap was full");
                check(test, nightPopulation.size() == SkyIslandAmbientSpawns.NIGHT_LIMIT,
                        "expected " + SkyIslandAmbientSpawns.NIGHT_LIMIT + " land monsters with the aquatic cap full, got "
                                + nightPopulation.size());
                caps.forEach(Entity::discard);
                for (int pass = 0; pass < 384; pass++) SkyIslandAmbientSpawns.spawnPulse(world);
                var population = world.getEntities(EntityType.DROWNED, water, Entity::isAlive);
                check(test, population.size() == SkyIslandAquaticSpawns.localLimit()
                                && population.size() > Settings.DROWNED_LOCAL_LIMIT.get()
                                && population.stream().allMatch(mob -> mob.getSpawnType() == EntitySpawnReason.NATURAL),
                        "terrestrial population blocked drowned or the local drowned cap was exceeded");
                LOGGER.info("Aquatic caps verified: {} local, {} global, {} land monsters",
                        population.size(), SkyIslandAquaticSpawns.GLOBAL_LIMIT, nightPopulation.size());
                population.forEach(Entity::discard);
                world.getServer().setDifficulty(Difficulty.PEACEFUL, true);
                for (int pass = 0; pass < 100; pass++) SkyIslandAmbientSpawns.spawnPulse(world);
                check(test, world.getEntities(EntityType.DROWNED, water, Entity::isAlive).isEmpty(), "drowned in Peaceful");
                world.getServer().setDifficulty(Difficulty.NORMAL, true);
                world.getGameRules().set(rule, false, world.getServer());
                for (int pass = 0; pass < 100; pass++) SkyIslandAmbientSpawns.spawnPulse(world);
                check(test, world.getEntities(EntityType.DROWNED, water, Entity::isAlive).isEmpty(), "drowned with spawning disabled");
            } finally {
                caps.forEach(Entity::discard);
                world.getEntities(EntityType.DROWNED, water, Entity::isAlive).forEach(Entity::discard);
                world.getEntitiesOfClass(Mob.class, land, mob -> SkyIslandSpawning.isNightMonster(mob.getType()))
                        .forEach(Entity::discard);
                world.players().remove(player);
                world.getGameRules().set(rule, wasSpawning, world.getServer());
                world.getServer().setDifficulty(originalDifficulty, true);
                setTime(world, originalTime);
                world.setBlockAndUpdate(lamp, Blocks.WATER.defaultBlockState());
                forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
            }
        }).thenSucceed();
    }

    public static void drownedSpawnInOpenOceanFarFromIslands(GameTestHelper test) {
        var world = test.getLevel();
        var origin = new BlockPos(-768, 72, -768);
        var offshore = new ChunkPos(origin.east(64));
        var forced = new HashSet<ChunkPos>();
        for (int x = offshore.x - 1; x <= offshore.x + 1; x++) {
            for (int z = offshore.z - 1; z <= offshore.z + 1; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        var player = fakePlayer(test);
        player.setPos(Vec3.atBottomCenterOf(origin));
        var daylight = GameRules.ADVANCE_TIME;
        boolean wasRunning = world.getGameRules().get(daylight);
        long savedTime = world.getDayTime();
        var difficulty = world.getDifficulty();
        var births = new ArrayList<Birth>();
        Consumer<EntityJoinLevelEvent> observer = event -> {
            if (event.getLevel() == world && event.getEntity() instanceof Mob mob && mob.getType() == EntityType.DROWNED
                    && mob.getSpawnType() == EntitySpawnReason.NATURAL) {
                births.add(new Birth(mob, mob.position(), SkyIslandSpawning.isSlimeDay(world)));
            }
        };
        Runnable clearBirths = () -> {
            births.forEach(birth -> birth.mob().discard());
            births.clear();
        };
        boolean[] restored = {false};
        Runnable restore = () -> {
            if (restored[0]) return;
            restored[0] = true;
            NeoForge.EVENT_BUS.unregister(observer);
            world.players().remove(player);
            clearBirths.run();
            world.getGameRules().set(daylight, wasRunning, world.getServer());
            setTime(world, savedTime);
            world.getServer().setDifficulty(difficulty, true);
            forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
        };
        test.runAfterDelay(3500, restore);

        var shallow = offshore.getMiddleBlockPosition(37);
        var sequence = test.startSequence().thenWaitUntil(() -> {
            requireActiveChunks(test, forced);
            checkFixtureReady(test, world.canSeeSky(shallow.above(2))
                    && world.getBrightness(LightLayer.SKY, shallow) > 7, "open ocean lighting is still loading");
        }).thenExecute(() -> {
            world.getGameRules().set(daylight, false, world.getServer());
            world.getServer().setDifficulty(Difficulty.HARD, true);
            world.players().add(player);
            NeoForge.EVENT_BUS.addListener(observer);
        });
        for (int phase : List.of(DAY, NIGHT)) {
            boolean day = phase == DAY;
            sequence.thenExecute(() -> {
                clearBirths.run();
                setTime(world, phase);
            }).thenWaitUntil(() -> checkFixtureReady(test, day ? world.getSkyDarken() == 0 : world.getSkyDarken() >= 8,
                    "the offshore sky light has not updated")).thenWaitUntil(() -> {
                for (Birth birth : births) {
                    if (birth.day() != day || world.getEntity(birth.mob().getUUID()) != birth.mob()) continue;
                    var pos = BlockPos.containing(birth.position());
                    if (day ? pos.getY() > 26 : pos.getY() < 32) continue;
                    if (pos.getX() - origin.getX() <= 32 || !world.canSeeSky(pos.atY(39))) continue;
                    check(test, pos.distSqr(IslandEvents.STARTER_CORE) > 256 * 256
                            && birth.position().distanceTo(player.position()) >= Settings.DROWNED_MIN_DISTANCE.get()
                            && birth.position().distanceTo(player.position()) <= Settings.DROWNED_MAX_DISTANCE.get()
                            && SkyIslandAquaticSpawns.darkWater(world, pos), "offshore birth violated its constraints");
                    LOGGER.info("Server ticks produced a natural offshore drowned at {} at time {}", pos, phase);
                    return;
                }
                clearBirths.run();
                check(test, false, "no natural offshore drowned at the expected depth at time " + phase);
            });
        }
        sequence.thenExecute(restore).thenSucceed();
    }

    public static void levelOneSpawnsFromServerTicksAcrossDuskAndDawn(GameTestHelper test) {
        levelOneSpawnsFromServerTicks(test, GameType.SURVIVAL);
    }

    public static void drownedSpawnFrequency(GameTestHelper test) {
        var world = test.getLevel();
        int interval = SkyIslandAmbientSpawns.INTERVAL;
        var phases = java.util.stream.IntStream.range(0, interval).filter(SkyIslandAquaticSpawns::isPulse).boxed().toList();
        check(test, phases.size() == 30 && phases.containsAll(java.util.stream.IntStream.range(0, interval)
                .filter(BiomeGameTests::previousDrownedPulse).boxed().toList()), "the aquatic cadence is not doubled");
        for (int i = 0; i < phases.size(); i++) {
            int nextPhase = i + 1 < phases.size() ? phases.get(i + 1) : interval;
            int delay = nextPhase - phases.get(i);
            check(test, delay == 3 || delay == 4, "aquatic pulses are not evenly spaced");
        }
        var origin = new BlockPos(-448, 20, -448);
        var chunk = new ChunkPos(origin);
        var forced = new HashSet<ChunkPos>();
        for (int x = chunk.x - 2; x <= chunk.x + 2; x++) {
            for (int z = chunk.z - 2; z <= chunk.z + 2; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        var player = fakePlayer(test);
        player.setPos(Vec3.atBottomCenterOf(origin));
        test.startSequence().thenWaitUntil(() -> {
            requireActiveChunks(test, forced);
            checkFixtureReady(test, world.getBrightness(LightLayer.SKY, origin.atY(40)) == 15, "benchmark ocean is loading");
        }).thenExecute(() -> {
            long oldTime = world.getDayTime();
            var difficulty = world.getDifficulty();
            try {
                setTime(world, NIGHT);
                world.updateSkyBrightness();
                world.getServer().setDifficulty(Difficulty.HARD, true);
                int oldBirths = countAquaticBirths(world, player, false);
                int newBirths = countAquaticBirths(world, player, true);
                check(test, oldBirths > 500 && newBirths >= 1.8 * oldBirths && newBirths <= 2.2 * oldBirths,
                        "natural drowned count did not scale with pulses: " + oldBirths + " → " + newBirths);
                LOGGER.info("Open-ocean births over 400 windows with the previous and current cadence: {} -> {}", oldBirths, newBirths);
            } finally {
                world.getServer().setDifficulty(difficulty, true);
                setTime(world, oldTime);
                forced.forEach(pos -> world.setChunkForced(pos.x, pos.z, false));
            }
        }).thenSucceed();
    }

    private static int countAquaticBirths(ServerLevel world, ServerPlayer player, boolean currentCadence) {
        int births = 0;
        var players = List.of(player);
        var volume = new AABB(player.blockPosition()).inflate(Settings.DROWNED_MAX_DISTANCE.get());
        world.getRandom().setSeed(20127L);
        for (int window = 0; window < 400; window++) {
            for (int phase = 0; phase < SkyIslandAmbientSpawns.INTERVAL; phase++) {
                boolean pulse = currentCadence ? SkyIslandAquaticSpawns.isPulse(phase) : previousDrownedPulse(phase);
                if (pulse) SkyIslandAquaticSpawns.spawnPulse(world, players, false);
            }
            var spawned = world.getEntities(EntityType.DROWNED, volume, mob -> mob.getSpawnType() == EntitySpawnReason.NATURAL);
            births += spawned.size();
            spawned.forEach(Entity::discard);
        }
        return births;
    }

    private static boolean previousDrownedPulse(int phase) {
        return (phase * 15 + 14) % SkyIslandAmbientSpawns.INTERVAL < 15;
    }

    public static void drownedTridentEquipment(GameTestHelper test) {
        var world = test.getLevel();
        var nether = world.getServer().getLevel(Level.NETHER);
        var pos = test.absolutePos(new BlockPos(0, 0, 0)).atY(20);
        int naturalSamples = 12_000;
        int tridents = countSpawnedTridents(test, world, pos, EntitySpawnReason.NATURAL, naturalSamples);
        int spawnerTridents = countSpawnedTridents(test, world, pos, EntitySpawnReason.SPAWNER, 2400);
        int otherBiomeTridents = countSpawnedTridents(test, nether, BlockPos.ZERO.atY(64), EntitySpawnReason.NATURAL, 2400);
        check(test, tridents >= 84 && tridents <= 156, "tridents outside 0.7–1.3%: " + tridents + "/" + naturalSamples);
        check(test, spawnerTridents >= 100 && spawnerTridents <= 200 && otherBiomeTridents >= 100 && otherBiomeTridents <= 200,
                "vanilla equipment changed for spawners or another biome: " + spawnerTridents + ", " + otherBiomeTridents);
        LOGGER.info("Finalized drowned with tridents: Sky Island natural {}/{}, Sky Island spawner {}/2400, other biome natural {}/2400",
                tridents, naturalSamples, spawnerTridents, otherBiomeTridents);
        test.succeed();
    }

    private static int countSpawnedTridents(GameTestHelper test, ServerLevel world, BlockPos pos, EntitySpawnReason reason,
                                           int samples) {
        int tridents = 0;
        world.getRandom().setSeed(81590L);
        var difficulty = world.getCurrentDifficultyAt(pos);
        for (int i = 0; i < samples; i++) {
            var mob = EntityType.DROWNED.create(world, reason);
            mob.snapTo(pos, 0, 0);
            EventHooks.finalizeMobSpawn(mob, world, difficulty, reason, null);
            if (mob.getMainHandItem().is(Items.TRIDENT)) {
                tridents++;
                check(test, mob.getDropChances().byEquipment(EquipmentSlot.MAINHAND)
                                == DropChances.DEFAULT.byEquipment(EquipmentSlot.MAINHAND), "the trident drop chance changed");
            }
        }
        return tridents;
    }

    public static void drownedNaturalSpawnHeight(GameTestHelper test) {
        var world = test.getLevel();
        var center = new BlockPos(2560, 49, 2560);
        var chunk = new ChunkPos(center);
        var forced = new HashSet<ChunkPos>();
        for (int x = chunk.x - 2; x <= chunk.x + 2; x++) {
            for (int z = chunk.z - 2; z <= chunk.z + 2; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        var lower = center.offset(-18, -1, -18);
        var upper = center.offset(18, 6, 18);
        var tank = new AABB(Vec3.atLowerCornerOf(lower), Vec3.atLowerCornerOf(upper.offset(1, 1, 1)));
        var reefDrowned = fixtureType("reef_drowned");
        var player = fakePlayer(test);
        // The bottom of the player's search sphere sits above the normal ocean.
        player.setPos(center.getX() + 0.5, center.getY() + Settings.DROWNED_MAX_DISTANCE.get() - 0.5,
                center.getZ() + 0.5);
        test.startSequence().thenWaitUntil(() -> requireActiveChunks(test, forced)).thenExecute(() -> {
            for (var pos : BlockPos.betweenClosed(lower, upper)) {
                boolean wall = pos.getY() == lower.getY() || pos.getY() == upper.getY()
                        || pos.getX() == lower.getX() || pos.getX() == upper.getX()
                        || pos.getZ() == lower.getZ() || pos.getZ() == upper.getZ();
                world.setBlock(pos, (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }).thenWaitUntil(() -> checkFixtureReady(test, SkyIslandAquaticSpawns.darkWater(world, center.atY(51)),
                "waiting for the high tank to be dark at Y=51")).thenExecute(() -> {
            long oldTime = world.getDayTime();
            var oldDifficulty = world.getDifficulty();
            var families = SpawnFamilies.get(world);
            try {
                world.getServer().setDifficulty(Difficulty.HARD, true);
                for (int phase : List.of(DAY, NIGHT)) {
                    setTime(world, phase);
                    world.updateSkyBrightness();
                    for (int y : List.of(49, 50, 51)) {
                        var pos = center.atY(y);
                        boolean allowed = y <= 50;
                        check(test, SkyIslandAquaticSpawns.darkWater(world, pos)
                                        && placement(EntityType.DROWNED, world, pos) == allowed,
                                "wrong vanilla placement result in dark water at Y=" + y);
                        for (var type : List.of(EntityType.DROWNED, reefDrowned)) {
                            var mob = (Mob) type.create(world, EntitySpawnReason.NATURAL);
                            mob.snapTo(pos, 0, 0);
                            check(test, EventHooks.checkSpawnPosition(mob, world, EntitySpawnReason.NATURAL) == allowed,
                                    "wrong natural position check for " + type + " at Y=" + y);
                            check(test, EventHooks.checkSpawnPosition(mob, world, EntitySpawnReason.SPAWNER),
                                    "the height limit affected a spawner at Y=" + y);
                        }
                    }
                }
                var otherWorld = world.getServer().getLevel(Level.NETHER);
                check(test, spawnDecision(EntityType.DROWNED, otherWorld, BlockPos.ZERO.atY(51), EntitySpawnReason.NATURAL) == 0,
                        "the Sky Island height check affected a different biome");

                world.getRandom().setSeed(493251L);
                var vanillaHeights = new HashSet<Integer>();
                var variantHeights = new HashSet<Integer>();
                for (int round = 0; round < 2500; round++) {
                    SkyIslandAquaticSpawns.spawnPulse(world, List.of(player), false);
                    for (var mob : world.getEntitiesOfClass(Mob.class, tank, families::isDrowned)) {
                        int y = mob.getBlockY();
                        check(test, mob.getSpawnType() == EntitySpawnReason.NATURAL && y >= 49 && y <= 50,
                                "aquatic scheduler spawned " + mob.getType() + " at Y=" + y);
                        (mob.getType() == EntityType.DROWNED ? vanillaHeights : variantHeights).add(y);
                        mob.discard();
                    }
                    if (round >= 512 && vanillaHeights.size() == 2 && variantHeights.size() == 2) break;
                }
                check(test, vanillaHeights.equals(Set.of(49, 50)) && variantHeights.equals(Set.of(49, 50)),
                        "missing natural births at the boundary: vanilla " + vanillaHeights + ", variant " + variantHeights);
                LOGGER.info("Aquatic height limit verified with vanilla births at Y={} and variant births at Y={}",
                        vanillaHeights, variantHeights);
            } finally {
                world.getEntitiesOfClass(Mob.class, tank, families::isDrowned).forEach(Entity::discard);
                for (var pos : BlockPos.betweenClosed(lower, upper)) {
                    world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                world.getServer().setDifficulty(oldDifficulty, true);
                setTime(world, oldTime);
                forced.forEach(pos -> world.setChunkForced(pos.x, pos.z, false));
            }
        }).thenSucceed();
    }

    public static void moddedNaturalSpawnFamilies(GameTestHelper test) {
        var world = test.getLevel();
        var starter = IslandEvents.STARTER_CORE;
        var offshore = new BlockPos(-448, 20, -448);
        var oceanChunk = new ChunkPos(offshore);
        var forced = forceStarterChunks(world);
        for (int x = oceanChunk.x - 2; x <= oceanChunk.x + 2; x++) {
            for (int z = oceanChunk.z - 2; z <= oceanChunk.z + 2; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        var mossSlime = fixtureType("moss_slime");
        var taggedSlime = fixtureType("tagged_slime");
        var reefDrowned = fixtureType("reef_drowned");
        var player = fakePlayer(test);
        test.startSequence().thenWaitUntil(() -> requireActiveChunks(test, forced)).thenExecute(() -> {
            var families = SpawnFamilies.get(world);
            check(test, families.family(mossSlime) == SpawnFamilies.Family.SLIME
                            && families.family(reefDrowned) == SpawnFamilies.Family.DROWNED
                            && families.family(taggedSlime) == SpawnFamilies.Family.SLIME
                            && families.family(EntityType.MAGMA_CUBE) == null,
                    "inheritance or entity tags did not identify the spawn families");
            long oldTime = world.getDayTime();
            var oldDifficulty = world.getDifficulty();
            var land = new AABB(starter).inflate(64);
            var sea = new AABB(offshore).inflate(Settings.DROWNED_MAX_DISTANCE.get());
            world.players().add(player);
            try {
                world.getServer().setDifficulty(Difficulty.HARD, true);
                setTime(world, DAY);
                world.getRandom().setSeed(4097);
                player.setPos(Vec3.atBottomCenterOf(starter.above()));
                var slimes = new HashSet<EntityType<?>>();
                for (int round = 0; round < 600 && slimes.size() < 3; round++) {
                    SkyIslandAmbientSpawns.spawnPulse(world);
                    var births = world.getEntitiesOfClass(Mob.class, land, families::isSlime);
                    check(test, births.size() <= SkyIslandAmbientSpawns.SLIME_LIMIT, "the land variants did not share the cap");
                    for (var mob : births) {
                        check(test, mob.getSpawnType() == EntitySpawnReason.NATURAL
                                        && (mob.getType() != mossSlime || (mob.getBlockX() & 1) == 0),
                                "the slime variant bypassed its own placement predicate");
                        slimes.add(mob.getType());
                        mob.discard();
                    }
                }
                check(test, slimes.equals(Set.of(EntityType.SLIME, mossSlime, taggedSlime)),
                        "missing natural slime species on level one: " + slimes);
                setTime(world, NIGHT);
                for (int round = 0; round < 32; round++) SkyIslandAmbientSpawns.spawnPulse(world);
                check(test, world.getEntitiesOfClass(Mob.class, land, families::isSlime).isEmpty(), "a slime variant spawned at night");

                player.setPos(Vec3.atBottomCenterOf(offshore));
                for (int phase : List.of(DAY, NIGHT)) {
                    setTime(world, phase);
                    world.updateSkyBrightness();
                    var recorded = new HashSet<EntityType<?>>();
                    for (int round = 0; round < 1200 && recorded.size() < 2; round++) {
                        SkyIslandAquaticSpawns.spawnPulse(world, List.of(player), false);
                        for (var mob : world.getEntitiesOfClass(Mob.class, sea, families::isDrowned)) {
                            check(test, mob.getSpawnType() == EntitySpawnReason.NATURAL
                                            && SkyIslandAquaticSpawns.darkWater(world, mob.blockPosition())
                                            && (mob.getType() != reefDrowned || mob.getBlockY() <= 23),
                                    "the aquatic variant bypassed its own depth or the shared habitat");
                            recorded.add(mob.getType());
                            mob.discard();
                        }
                    }
                    check(test, recorded.equals(Set.of(reefDrowned, EntityType.DROWNED)),
                            "missing natural drowned species in open ocean at time " + phase);
                }
                // Fill the local cap with the modded type. Vanilla must respect the shared count.
                for (int i = 0; i < SkyIslandAquaticSpawns.localLimit(); i++) {
                    var mob = reefDrowned.create(world, EntitySpawnReason.COMMAND);
                    mob.snapTo(offshore.offset(14 + i % 5, 0, i / 5), 0, 0);
                    check(test, world.addFreshEntity(mob), "failed to create a cap fixture");
                }
                for (int round = 0; round < 240; round++) SkyIslandAquaticSpawns.spawnPulse(world, List.of(player), false);
                var capped = world.getEntitiesOfClass(Mob.class, sea, families::isDrowned);
                check(test, capped.size() == SkyIslandAquaticSpawns.localLimit()
                                && capped.stream().allMatch(mob -> mob.getType() == reefDrowned),
                        "the aquatic variant cap did not constrain vanilla drowned");
                LOGGER.info("External slime types {} and reef drowned spawned; variant-only aquatic cap {}", slimes, capped.size());
            } finally {
                world.players().remove(player);
                world.getEntitiesOfClass(Mob.class, land, mob -> families.isSlime(mob) || SkyIslandSpawning.isNightMonster(mob.getType()))
                        .forEach(Entity::discard);
                world.getEntitiesOfClass(Mob.class, sea, families::isDrowned).forEach(Entity::discard);
                setTime(world, oldTime);
                world.getServer().setDifficulty(oldDifficulty, true);
                forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
            }
        }).thenSucceed();
    }

    public static void moddedDrownedEquipment(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(BlockPos.ZERO).atY(20);
        var type = fixtureType("reef_drowned");
        int samples = 6000;
        int tridents = 0;
        world.getRandom().setSeed(291847L);
        var difficulty = world.getCurrentDifficultyAt(pos);
        for (int i = 0; i < samples; i++) {
            var mob = (Mob) type.create(world, EntitySpawnReason.NATURAL);
            mob.snapTo(pos, 0, 0);
            EventHooks.finalizeMobSpawn(mob, world, difficulty, EntitySpawnReason.NATURAL, null);
            check(test, mob.getMainHandItem().is(Items.TRIDENT), "the fixture did not supply a trident in its own finalization");
            var joining = new EntityJoinLevelEvent(mob, world);
            NeoForge.EVENT_BUS.post(joining);
            boolean hasTrident = mob.getMainHandItem().is(Items.TRIDENT);
            if (hasTrident) tridents++;
            NeoForge.EVENT_BUS.post(joining);
            check(test, hasTrident == mob.getMainHandItem().is(Items.TRIDENT)
                            && mob.getOffhandItem().is(Items.PRISMARINE_SHARD)
                            && mob.getDropChances().byEquipment(EquipmentSlot.MAINHAND) == 0.4f,
                    "variant equipment was rerolled or its exclusive gear or drop odds changed");
        }
        check(test, tridents >= 39 && tridents <= 81, "variant tridents outside 0.65–1.35%: " + tridents + "/" + samples);
        var spawner = (Mob) type.create(world, EntitySpawnReason.SPAWNER);
        spawner.snapTo(pos, 0, 0);
        EventHooks.finalizeMobSpawn(spawner, world, difficulty, EntitySpawnReason.SPAWNER, null);
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(spawner, world));
        check(test, spawner.getMainHandItem().is(Items.TRIDENT), "a spawner variant had its equipment changed");
        LOGGER.info("External drowned variant retained {} tridents over {} natural spawns", tridents, samples);
        test.succeed();
    }

    private static EntityType<?> fixtureType(String name) {
        return BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.fromNamespaceAndPath("skyisland_gametest", name));
    }

    public static void levelOneCreativeSpawnsFromServerTicks(GameTestHelper test) {
        levelOneSpawnsFromServerTicks(test, GameType.CREATIVE);
    }

    private static void levelOneSpawnsFromServerTicks(GameTestHelper test, GameType mode) {
        ServerLevel world = test.getLevel();
        BlockPos core = IslandEvents.STARTER_CORE;
        var forced = forceStarterChunks(world);
        var player = fakePlayer(test, mode);
        Vec3 feet = Vec3.atBottomCenterOf(core.above());
        player.setPos(feet.x, feet.y, feet.z);
        var births = new ArrayList<Birth>();
        var nearby = new AABB(core).inflate(27);
        Consumer<EntityJoinLevelEvent> observer = event -> {
            if (event.getLevel() == world && event.getEntity() instanceof Mob mob && nearby.contains(mob.position())
                    && mob.getSpawnType() == EntitySpawnReason.NATURAL && mob.getType().getCategory() == MobCategory.MONSTER) {
                births.add(new Birth(mob, mob.position(), SkyIslandSpawning.isSlimeDay(world)));
            }
        };
        long time = world.getDayTime();
        Difficulty difficulty = world.getDifficulty();
        BlockPos spawn = world.getRespawnData().pos();
        float spawnAngle = world.getRespawnData().yaw();
        var daylight = GameRules.ADVANCE_TIME;
        boolean wasRunning = world.getGameRules().get(daylight);
        boolean[] restored = {false};
        Runnable restore = () -> {
            if (restored[0]) return;
            restored[0] = true;
            NeoForge.EVENT_BUS.unregister(observer);
            world.players().remove(player);
            births.forEach(birth -> birth.mob().discard());
            world.getGameRules().set(daylight, wasRunning, world.getServer());
            setTime(world, time);
            setSpawn(world, spawn, spawnAngle);
            world.getServer().setDifficulty(difficulty, true);
            forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
        };
        test.runAfterDelay(2500, restore);
        test.startSequence().thenWaitUntil(() -> checkFixtureReady(test, world.isPositionEntityTicking(core), "starter is still loading: "
                        + chunkStatus(world, core)))
                .thenExecute(() -> {
                    world.getServer().setDifficulty(Difficulty.EASY, true);
                    world.getGameRules().set(daylight, false, world.getServer());
                    setTime(world, DAY);
                    setSpawn(world, IslandEvents.STARTER_SPAWN, 0);
                    world.players().add(player);
                    NeoForge.EVENT_BUS.addListener(observer);
                }).thenWaitUntil(() -> check(test, !births.isEmpty(), "server ticks produced no daytime spawn"))
                .thenExecute(() -> {
                    check(test, births.stream().allMatch(birth -> birth.day() && birth.mob().getType() == EntityType.SLIME),
                            "daytime spawned a different monster");
                    setTime(world, 12000);
                    check(test, births.get(0).mob().isAlive(), "dusk removed a slime");
                    setTime(world, NIGHT);
                }).thenWaitUntil(() -> check(test, births.stream().anyMatch(birth -> !birth.day()),
                        "server ticks produced no nighttime spawn"))
                .thenExecute(() -> {
                    for (Birth birth : births) {
                        int minimum = birth.day() ? 8 : SkyIslandAmbientSpawns.NIGHT_DISTANCE;
                        check(test, birth.position().distanceToSqr(feet) >= minimum * minimum
                                && birth.position().y == 100 && world.getRespawnData().pos().closerToCenterThan(birth.position(), 24),
                                "wrong starter spawn distance or altitude: " + birth.position());
                        check(test, birth.day() ? birth.mob().getType() == EntityType.SLIME
                                : SkyIslandSpawning.isNightMonster(birth.mob().getType()), "phase allowed the wrong species");
                    }
                    setTime(world, 24000);
                    check(test, births.stream().anyMatch(birth -> !birth.day() && birth.mob().isAlive()),
                            "dawn removed existing monsters");
                    LOGGER.info("Server ticks on level one produced {} (NATURAL, near the shared spawn)",
                            births.stream().map(birth -> EntityType.getKey(birth.mob().getType())).toList());
                    restore.run();
                }).thenSucceed();
    }

    public static void darkArtificialFloorCanSpawnNightMonstersUntilLit(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        // Separate the room from the test grid so its structures cannot fill the local cap.
        BlockPos playerPos = new BlockPos(2600, 110, 2600);
        BlockPos room = playerPos.east(19);
        var player = fakePlayer(test);
        player.setPos(playerPos.getX() + 0.5, playerPos.getY(), playerPos.getZ() + 0.5);
        var forced = new LinkedHashSet<ChunkPos>();
        for (int cx = (playerPos.getX() - 16) >> 4; cx <= ((room.getX() + 16) >> 4); cx++) {
            for (int cz = (room.getZ() - 16) >> 4; cz <= ((room.getZ() + 16) >> 4); cz++) {
                if (world.setChunkForced(cx, cz, true)) forced.add(new ChunkPos(cx, cz));
            }
        }
        var bounds = AABB.encapsulatingFullBlocks(room.offset(-4, 0, -5), room.offset(4, 3, 5));
        long originalTime = world.getDayTime();
        Runnable cleanup = () -> {
            naturalMonsters(world, new AABB(room).inflate(32)).forEach(Entity::discard);
            world.players().remove(player);
            setTime(world, originalTime);
            forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
        };
        test.runAfterDelay(2550, cleanup);
        test.startSequence().thenWaitUntil(() -> requireActiveChunks(test, forced)).thenExecute(() -> {
            var wood = Blocks.OAK_PLANKS.defaultBlockState();
            for (int x = -5; x <= 5; x++) {
                for (int z = -6; z <= 6; z++) {
                    BlockPos floor = room.offset(x, -1, z);
                    world.setBlockAndUpdate(floor, wood);
                    world.setBlockAndUpdate(floor.above(5), wood);
                    world.setBlockAndUpdate(floor.above(6), Blocks.MOSS_CARPET.defaultBlockState());
                    if (Math.abs(x) == 5 || Math.abs(z) == 6) {
                        for (int y = 1; y <= 4; y++) world.setBlockAndUpdate(floor.above(y), wood);
                    }
                }
            }
        }).thenWaitUntil(() -> {
            checkFixtureReady(test, world.isPositionEntityTicking(room) && world.getBrightness(LightLayer.SKY, room) == 0,
                    "the dark room is still loading: " + chunkStatus(world, room));
        }).thenExecute(() -> {
            world.players().add(player);
            setTime(world, NIGHT);
            world.updateSkyBrightness();
            check(test, SpawnPlacements.isSpawnPositionOk(EntityType.ZOMBIE, world, room)
                    && placement(EntityType.ZOMBIE, world, room), "Vanilla rejects the dark room fixture");
            world.getRandom().setSeed(60317L);
            for (int i = 0; i < 96 && naturalMonsters(world, bounds).isEmpty(); i++) {
                SkyIslandAmbientSpawns.spawnPulse(world);
            }
            check(test, !naturalMonsters(world, bounds).isEmpty(), "nothing spawned under a roof on oak planks");
            naturalMonsters(world, bounds).forEach(Entity::discard);
            for (int x = -4; x <= 4; x++) {
                for (int z = -5; z <= 5; z++) world.setBlockAndUpdate(room.offset(x, -1, z), Blocks.GLOWSTONE.defaultBlockState());
            }
        }).thenWaitUntil(() -> checkFixtureReady(test, world.getBrightness(LightLayer.BLOCK, room) >= 14, "room light not ready"))
                .thenExecute(() -> {
                    try {
                        for (int i = 0; i < 96; i++) SkyIslandAmbientSpawns.spawnPulse(world);
                        check(test, naturalMonsters(world, bounds).isEmpty(), "night monsters spawned in the lit room");
                    } finally {
                        cleanup.run();
                    }
                }).thenSucceed();
    }

    public static void levelOneNightSpeciesAndPopulationLimits(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos core = IslandEvents.STARTER_CORE;
        var forced = forceStarterChunks(world);
        var player = fakePlayer(test);
        player.setPos(0.5, 100, 0.5);
        var bounds = new AABB(core).inflate(40);
        long time = world.getDayTime();
        var difficulty = world.getDifficulty();
        var rule = GameRules.SPAWN_MOBS;
        boolean mobSpawning = world.getGameRules().get(rule);
        test.runAfterDelay(2150, () -> forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false)));
        test.startSequence().thenWaitUntil(() -> checkFixtureReady(test, world.isPositionEntityTicking(core), "starter is still loading"))
                .thenExecute(() -> {
                    var species = new HashSet<EntityType<?>>();
                    world.players().add(player);
                    try {
                        world.getServer().setDifficulty(Difficulty.HARD, true);
                        setTime(world, NIGHT);
                        world.updateSkyBrightness();
                        world.getRandom().setSeed(270119L);
                        for (int round = 0; round < 192 && species.size() < 4; round++) {
                            SkyIslandAmbientSpawns.spawnPulse(world);
                            for (Mob mob : naturalMonsters(world, bounds)) {
                                check(test, SkyIslandSpawning.isNightMonster(mob.getType()), "unlisted night monster");
                                species.add(mob.getType());
                                mob.discard();
                            }
                        }
                        check(test, species.size() == 4, "night species observed: " + species);
                        for (int round = 0; round < 100; round++) SkyIslandAmbientSpawns.spawnPulse(world);
                        var nightPopulation = world.getEntitiesOfClass(Mob.class, bounds,
                                mob -> mob.isAlive() && SkyIslandSpawning.isNightMonster(mob.getType()));
                        check(test, nightPopulation.size() == SkyIslandAmbientSpawns.NIGHT_LIMIT,
                                "unexpected simultaneous night population");
                        nightPopulation.forEach(Entity::discard);
                        for (int timeOfDay : List.of(DAY, NIGHT)) {
                            setTime(world, timeOfDay);
                            world.getServer().setDifficulty(Difficulty.PEACEFUL, true);
                            for (int round = 0; round < 40; round++) SkyIslandAmbientSpawns.spawnPulse(world);
                            check(test, naturalMonsters(world, bounds).isEmpty(), "environmental spawn in Peaceful");
                            world.getServer().setDifficulty(Difficulty.NORMAL, true);
                            world.getGameRules().set(rule, false, world.getServer());
                            for (int round = 0; round < 40; round++) SkyIslandAmbientSpawns.spawnPulse(world);
                            check(test, naturalMonsters(world, bounds).isEmpty(), "environmental spawn with doMobSpawning off");
                            world.getGameRules().set(rule, true, world.getServer());
                        }
                        LOGGER.info("Level-one nighttime environmental births: {}", species.stream().map(EntityType::getKey).toList());
                    } finally {
                        naturalMonsters(world, bounds).forEach(Entity::discard);
                        world.players().remove(player);
                        setTime(world, time);
                        world.getServer().setDifficulty(difficulty, true);
                        world.getGameRules().set(rule, mobSpawning, world.getServer());
                        forced.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
                    }
                }).thenSucceed();
    }

    private static List<Mob> naturalMonsters(ServerLevel world, AABB bounds) {
        return world.getEntitiesOfClass(Mob.class, bounds,
                mob -> mob.getType().getCategory() == MobCategory.MONSTER && mob.getSpawnType() == EntitySpawnReason.NATURAL);
    }

    private static Set<ChunkPos> forceStarterChunks(ServerLevel world) {
        var center = new ChunkPos(IslandEvents.STARTER_CORE);
        var forced = new LinkedHashSet<ChunkPos>();
        for (int x = center.x - 1; x <= center.x + 1; x++) {
            for (int z = center.z - 1; z <= center.z + 1; z++) {
                if (world.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
            }
        }
        return forced;
    }

    public static void authorizedSpawnersAndSummons(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(8, 12, 12));
        var player = fakePlayer(test);
        player.setPos(base.getX(), base.getY() + 3.0, base.getZ());
        long originalTime = world.getDayTime();
        world.players().add(player);
        try {
            setTime(world, DAY);
            runSpawner(test, base, EntityType.ZOMBIE);
            runSpawner(test, base.east(6), EntityType.SKELETON);
            setTime(world, NIGHT);
            runSpawner(test, base.east(12), EntityType.SLIME);
            runSpawner(test, base.east(18), EntityType.ENDERMAN);
            runSpawner(test, base.east(40), EntityType.DROWNED);

            setTime(world, NIGHT);
            BlockPos eggTarget = base.east(26);
            world.setBlockAndUpdate(eggTarget, Blocks.STONE_BRICKS.defaultBlockState());
            ItemStack egg = new ItemStack(Items.SLIME_SPAWN_EGG);
            var hit = new BlockHitResult(Vec3.atCenterOf(eggTarget), Direction.UP, eggTarget, false);
            player.setItemInHand(InteractionHand.MAIN_HAND, egg);
            egg.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            var slimes = world.getEntitiesOfClass(Slime.class, new AABB(eggTarget.above()).inflate(1));
            check(test, slimes.size() == 1 && egg.isEmpty(), "spawn egg did not create a slime at night");
            Slime slime = slimes.get(0);
            slime.setSize(4, true);
            slime.setHealth(0);
            slime.remove(Entity.RemovalReason.KILLED);
            check(test, world.getEntitiesOfClass(Slime.class, new AABB(eggTarget.above()).inflate(3), Slime::isAlive)
                    .stream().filter(child -> child.getSize() == 2).count() >= 2, "slime did not divide normally");

            BlockPos target = base.east(34);
            var commands = world.getServer().getCommands();
            var source = world.getServer().createCommandSourceStack().withLevel(world).withSuppressedOutput();
            commands.performPrefixedCommand(source, "summon minecraft:slime %d %d %d"
                    .formatted(target.getX(), target.getY(), target.getZ()));
            check(test, !world.getEntitiesOfClass(Slime.class, new AABB(target)).isEmpty(),
                    "summon failed at night");
        } finally {
            world.players().remove(player);
            setTime(world, originalTime);
        }
        test.succeed();
    }

    private static <T extends Mob> boolean placement(EntityType<T> type, ServerLevel world, BlockPos pos) {
        return SpawnPlacements.checkSpawnRules(type, world, EntitySpawnReason.NATURAL, pos, RandomSource.create(9));
    }

    private static int spawnDecision(EntityType<? extends Mob> type, ServerLevel world, BlockPos pos, EntitySpawnReason reason) {
        Mob mob = type.create(world, reason);
        mob.snapTo(pos, 0, 0);
        var result = NeoForge.EVENT_BUS.post(new MobSpawnEvent.PositionCheck(mob, world, reason, null)).getResult();
        return switch (result) {
            case FAIL -> -1;
            case DEFAULT -> 0;
            case SUCCEED -> 1;
        };
    }

    private static ServerPlayer fakePlayer(GameTestHelper test) {
        return fakePlayer(test, GameType.SURVIVAL);
    }

    private static ServerPlayer fakePlayer(GameTestHelper test, GameType mode) {
        var world = test.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "skyisland-test");
        var player = new ServerPlayer(world.getServer(), world,
                profile, ClientInformation.createDefault()) {
            @Override
            public GameType gameMode() {
                return mode;
            }

            @Override
            public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
                // The test player observes births and does not participate in combat.
                return true;
            }
        };
        mode.updatePlayerAbilities(player.getAbilities());
        new ServerGamePacketListenerImpl(world.getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {
                // Level events can send packets to the observer even without a remote client.
            }
        };
        return player;
    }

    private static String chunkStatus(ServerLevel world, BlockPos position) {
        ChunkPos chunk = new ChunkPos(position);
        return "forced=" + world.getForceLoadedChunks().contains(chunk.toLong())
                + ", ready=" + world.areEntitiesActuallyLoadedAndTicking(chunk)
                + ", loaded=" + world.areEntitiesLoaded(chunk.toLong());
    }

    private static void requireActiveChunks(GameTestHelper test, Set<ChunkPos> chunks) {
        var world = test.getLevel();
        for (var chunk : chunks) {
            checkFixtureReady(test, world.areEntitiesActuallyLoadedAndTicking(chunk), "fixture chunk is still loading: " + chunk);
        }
    }

    private static void checkFixtureReady(GameTestHelper test, boolean ready, String message) {
        // The standalone GameTest runner sprints. Give asynchronous chunk IO and lighting time before its tick deadline.
        if (!ready) LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
        check(test, ready, message);
    }

    private static void setTime(ServerLevel world, long ticks) {
        world.setDayTime(ticks);
    }

    private static void setSpawn(ServerLevel world, BlockPos pos, float yaw) {
        world.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(world.dimension(), pos, yaw, 0));
    }

    private static void runSpawner(GameTestHelper test, BlockPos pos, EntityType<? extends Mob> type) {
        ServerLevel world = test.getLevel();
        BlockPos target = pos.above(2);
        world.setBlockAndUpdate(pos, Blocks.SPAWNER.defaultBlockState());
        world.setBlockAndUpdate(target.below(), Blocks.STONE_BRICKS.defaultBlockState());
        world.setBlockAndUpdate(target.above(4), Blocks.STONE_BRICKS.defaultBlockState());
        if (type == EntityType.DROWNED) {
            world.setBlockAndUpdate(target.below(), Blocks.WATER.defaultBlockState());
            world.setBlockAndUpdate(target, Blocks.WATER.defaultBlockState());
            world.setBlockAndUpdate(target.above(), Blocks.WATER.defaultBlockState());
        }

        CompoundTag range = new CompoundTag();
        range.putInt("min_inclusive", 0);
        range.putInt("max_inclusive", 15);
        CompoundTag rules = new CompoundTag();
        rules.put("block_light_limit", range);
        rules.put("sky_light_limit", range.copy());
        CompoundTag entity = new CompoundTag();
        entity.putString("id", EntityType.getKey(type).toString());
        ListTag coordinate = new ListTag();
        coordinate.add(DoubleTag.valueOf(target.getX() + 0.5));
        coordinate.add(DoubleTag.valueOf(target.getY()));
        coordinate.add(DoubleTag.valueOf(target.getZ() + 0.5));
        entity.put("Pos", coordinate);
        CompoundTag spawnData = new CompoundTag();
        spawnData.put("entity", entity);
        spawnData.put("custom_spawn_rules", rules);
        CompoundTag configuration = new CompoundTag();
        configuration.putShort("Delay", (short) 0);
        configuration.putShort("MinSpawnDelay", (short) 200);
        configuration.putShort("MaxSpawnDelay", (short) 800);
        configuration.putShort("SpawnCount", (short) 1);
        configuration.putShort("MaxNearbyEntities", (short) 6);
        configuration.putShort("RequiredPlayerRange", (short) 64);
        configuration.put("SpawnData", spawnData);
        var spawner = ((SpawnerBlockEntity) world.getBlockEntity(pos)).getSpawner();
        spawner.load(world, pos, net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, world.registryAccess(), configuration));
        check(test, world.hasNearbyAlivePlayer(pos.getX(), pos.getY(), pos.getZ(), 64),
                "no non-spectator player in spawner range");
        spawner.serverTick(world, pos);
        check(test, !world.getEntities(type, new AABB(target), Entity::isAlive).isEmpty(),
                type + " spawner failed at time " + world.getDayTime()
                        + ", difficulty " + world.getDifficulty() + ", pos " + target
                        + ", configuration " + configuration);
        world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }

    static void compareVanillaSlimePopulation(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        check(test, !SkyIslandSpawning.isSkyIslandSlime(world, EntityType.SLIME.create(world, EntitySpawnReason.COMMAND)),
                "Superflat compatibility applied in the Vanilla world");
        ChunkPos chunk = comparisonChunk(world, new ChunkPos(test.absolutePos(BlockPos.ZERO)));
        BlockPos pos = chunk.getMiddleBlockPosition(39);
        world.setChunkForced(chunk.x, chunk.z, true);
        grassPlatform(world, chunk, pos.getY() - 1);
        test.startSequence().thenWaitUntil(() -> {
            checkFixtureReady(test, world.areEntitiesActuallyLoadedAndTicking(chunk), "comparison chunk is still loading: "
                    + chunkStatus(world, pos));
        }).thenExecute(() -> {
            var player = fakePlayer(test);
            player.setPos(pos.getX() + 34, pos.getY(), pos.getZ());
            world.players().add(player);
            long originalTime = world.getDayTime();
            var oldDifficulty = world.getDifficulty();
            List<Mob> spawned = new ArrayList<>();
            try {
                world.getServer().setDifficulty(Difficulty.NORMAL, true);
                setTime(world, DAY);
                world.getRandom().setSeed(49287L);
                countSlimes(world, pos, spawned, 1200);
                LOGGER.info("Vanilla Superflat slime population after 1200 spawn rounds: {}", spawned.size());
                check(test, spawned.size() >= 4, "unexpected daytime population: " + spawned.size());
            } finally {
                spawned.forEach(Entity::discard);
                setTime(world, originalTime);
                world.getServer().setDifficulty(oldDifficulty, true);
                world.players().remove(player);
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenSucceed();
    }

    private static ChunkPos comparisonChunk(ServerLevel world, ChunkPos fixture) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                var chunk = new ChunkPos(fixture.x + x, fixture.z + z);
                if (isSlimeChunk(world, chunk)) return chunk;
            }
        }
        throw new IllegalStateException("No vanilla slime chunk found for comparison");
    }

    private static boolean isSlimeChunk(ServerLevel world, ChunkPos chunk) {
        return WorldgenRandom.seedSlimeChunk(chunk.x, chunk.z, world.getSeed(), 987234911L).nextInt(10) == 0;
    }

    private static void grassPlatform(ServerLevel world, ChunkPos chunk, int y) {
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                world.setBlock(new BlockPos(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void countSlimes(ServerLevel world, BlockPos pos, List<Mob> spawned, int rounds) {
        var chunk = world.getChunkAt(pos);
        for (int attempt = 0; attempt < rounds; attempt++) {
            NaturalSpawner.spawnCategoryForPosition(MobCategory.MONSTER, world, chunk, pos,
                    (type, candidate, access) -> type == EntityType.SLIME && new ChunkPos(candidate).equals(chunk.getPos())
                            && spawned.size() < MobCategory.MONSTER.getMaxInstancesPerChunk(),
                    (mob, access) -> spawned.add(mob));
        }
    }

    private static void check(GameTestHelper test, boolean condition, String message) {
        if (!condition) test.fail(message);
    }
}
