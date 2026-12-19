package io.github.petrickfaria.skyisland;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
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
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

@GameTestHolder("skyisland_biome")
@PrefixGameTestTemplate(false)
public final class BiomeGameTests {
    private static final String AREA = "test_area";
    private static final int DAY = 6000;
    private static final int NIGHT = 18000;
    private static final Logger LOGGER = LogUtils.getLogger();

    private BiomeGameTests() {}

    @GameTest(template = AREA)
    public static void biomeColorsAndDimensions(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        var biomes = world.registryAccess().registryOrThrow(Registry.BIOME_REGISTRY);
        var sky = biomes.getHolderOrThrow(SkyIslandSpawning.BIOME);
        var plains = biomes.getHolderOrThrow(Biomes.PLAINS);
        check(test, world.dimensionTypeId().equals(IslandEvents.FLOATING), "test did not create a Sky Island world");
        var biomeSource = world.getChunkSource().getGenerator().getBiomeSource();
        check(test, biomeSource.possibleBiomes().size() == 1 && biomeSource.possibleBiomes().contains(sky)
                && world.getBiome(test.absolutePos(BlockPos.ZERO)).equals(sky), "Overworld biome source is not exclusively Sky Island");
        check(test, sky.value().getWaterColor() == 0x4D984F && sky.value().getWaterFogColor() == 0x3A4F34,
                "Sky Island water or fog tint is incorrect");
        check(test, plains.value().getWaterColor() == 0x3F76E4 && plains.value().getWaterFogColor() == 0x050533,
                "Plains colors changed");
        var skyMood = sky.value().getAmbientMood().orElseThrow();
        var plainsMood = plains.value().getAmbientMood().orElseThrow();
        check(test, sky.value().getPrecipitation() == plains.value().getPrecipitation()
                && sky.value().getBaseTemperature() == plains.value().getBaseTemperature()
                && sky.value().getSkyColor() == plains.value().getSkyColor()
                && sky.value().getFogColor() == plains.value().getFogColor()
                && skyMood.getSoundEvent().getLocation().equals(plainsMood.getSoundEvent().getLocation())
                && skyMood.getTickDelay() == plainsMood.getTickDelay()
                && skyMood.getBlockSearchExtent() == plainsMood.getBlockSearchExtent()
                && skyMood.getSoundPositionOffset() == plainsMood.getSoundPositionOffset(),
                "Plains climate or ambience changed");
        check(test, sky.is(BiomeTags.WITHOUT_PATROL_SPAWNS) && sky.is(BiomeTags.WITHOUT_ZOMBIE_SIEGES),
                "a special hostile spawner can run in the biome");
        for (var dimension : List.of(Level.NETHER, Level.END)) {
            var other = world.getServer().getLevel(dimension);
            check(test, other != null && other.dimensionTypeId().location().equals(dimension.location())
                    && other.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
                        .noneMatch(holder -> holder.is(SkyIslandSpawning.BIOME)),
                    dimension.location() + " has an altered dimension type or biome source");
        }
        test.succeed();
    }

    @GameTest(template = AREA)
    public static void naturalHostilesAndPassiveMobs(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(22, 8, 22));
        var list = world.getBiome(pos).value().getMobSettings();
        var naturalMonsters = list.getMobs(MobCategory.MONSTER).unwrap();
        check(test, naturalMonsters.size() == 1 && naturalMonsters.get(0).type == EntityType.SLIME
                && naturalMonsters.get(0).minCount == 1 && naturalMonsters.get(0).maxCount == 2, "incorrect natural monster group");
        for (var type : List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER, EntityType.SPIDER,
                EntityType.ENDERMAN, EntityType.WITCH, EntityType.DROWNED, EntityType.PHANTOM, EntityType.PILLAGER)) {
            check(test, spawnDecision(type, world, pos, MobSpawnType.NATURAL) == -1, type + " can spawn naturally");
        }
        check(test, spawnDecision(EntityType.PILLAGER, world, pos, MobSpawnType.PATROL) == -1,
                "patrols bypass the natural filter");
        var plains = world.registryAccess().registryOrThrow(Registry.BIOME_REGISTRY)
                .getHolderOrThrow(Biomes.PLAINS).value().getMobSettings();
        for (var entry : plains.getMobs(MobCategory.CREATURE).unwrap()) {
            check(test, list.getMobs(MobCategory.CREATURE).unwrap().stream().anyMatch(candidate ->
                            candidate.type == entry.type && candidate.getWeight().equals(entry.getWeight())
                                    && candidate.minCount == entry.minCount && candidate.maxCount == entry.maxCount),
                    "Plains animal missing or rate changed: " + entry.type);
        }
        check(test, spawnDecision(EntityType.COW, world, pos, MobSpawnType.NATURAL) == 0, "passive mobs are filtered");
        BlockPos water = new BlockPos(pos.getX(), 34, pos.getZ());
        check(test, list.getMobs(MobCategory.WATER_CREATURE).unwrap().stream().anyMatch(entry -> entry.type == EntityType.SQUID)
                        && placement(EntityType.SQUID, world, water), "squid cannot spawn in the ocean");
        check(test, list.getMobs(MobCategory.WATER_AMBIENT).unwrap().stream().anyMatch(entry -> entry.type == EntityType.SALMON)
                        && placement(EntityType.SALMON, world, water), "salmon cannot spawn in the ocean");
        check(test, !placement(EntityType.SQUID, world, water.atY(39)), "squid can spawn outside water");
        test.succeed();
    }

    @GameTest(template = AREA, timeoutTicks = 160)
    public static void openDaytimeHabitat(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos start = test.absolutePos(new BlockPos(10, 8, 20)).atY(100);
        var dirt = start.east(5);
        var farmland = start.east(10);
        var wood = start.east(15);
        var roof = start.east(20);
        var lit = start.east(30);
        var obstructed = start.east(40);
        world.setBlockAndUpdate(start.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(dirt.below(), Blocks.DIRT.defaultBlockState());
        world.setBlockAndUpdate(farmland.below(), Blocks.FARMLAND.defaultBlockState());
        world.setBlockAndUpdate(farmland, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        world.setBlockAndUpdate(wood.below(), Blocks.OAK_PLANKS.defaultBlockState());
        world.setBlockAndUpdate(roof.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        // A glass roof transmits skylight and still obstructs open-sky spawns.
        world.setBlockAndUpdate(roof.above(3), Blocks.GLASS.defaultBlockState());
        world.setBlockAndUpdate(lit.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(lit.east(), Blocks.GLOWSTONE.defaultBlockState());
        world.setBlockAndUpdate(obstructed.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(obstructed.east(), Blocks.STONE.defaultBlockState());
        test.succeedWhen(() -> {
            check(test, world.getBrightness(LightLayer.BLOCK, lit) > 0, "light engine has not updated");
            check(test, world.getBrightness(LightLayer.SKY, start) == 15, "daytime fixture lacks full skylight");
            long originalTime = world.getDayTime();
            try {
                world.setDayTime(DAY);
                check(test, placement(EntityType.SLIME, world, start), "full sun or high altitude blocks grass slime spawns");
                check(test, placement(EntityType.SLIME, world, dirt), "dirt slime spawns are blocked");
                check(test, placement(EntityType.COW, world, start), "animals cannot spawn on bright grass");
                for (BlockPos forbidden : List.of(farmland, wood, roof, lit, obstructed)) {
                    check(test, !placement(EntityType.SLIME, world, forbidden), "invalid habitat accepted at " + forbidden);
                }
                int accepted = 0;
                world.getRandom().setSeed(796520L);
                for (int i = 0; i < 2048; i++) {
                    if (spawnDecision(EntityType.SLIME, world, start, MobSpawnType.NATURAL) == 0) accepted++;
                }
                check(test, accepted >= 450 && accepted <= 575, "expected roughly 25% of eligible attempts, got " + accepted);
                world.setDayTime(11999);
                check(test, placement(EntityType.SLIME, world, start), "slime rejected on last daytime tick");
                world.setDayTime(12000);
                check(test, !placement(EntityType.SLIME, world, start), "slime accepted at sunset");
                world.setDayTime(NIGHT);
                check(test, !placement(EntityType.SLIME, world, start)
                        && spawnDecision(EntityType.SLIME, world, start, MobSpawnType.NATURAL) == -1,
                        "slime can spawn at night");
                world.setDayTime(24000);
                check(test, placement(EntityType.SLIME, world, start), "slime still rejected at sunrise");
            } finally {
                world.setDayTime(originalTime);
            }
        });
    }

    @GameTest(template = AREA, timeoutTicks = 300)
    public static void skyIslandSlimePopulation(GameTestHelper test) {
        compareNaturalPopulation(test, true);
    }

    @GameTest(template = AREA, batch = "starter_spawns", timeoutTicks = 1000)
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
                for (var chunk : chunks) check(test, world.areEntitiesLoaded(chunk.toLong()), "island chunks loading");
            }
        }).thenExecute(() -> {
            var player = fakePlayer(world);
            var savedSpawn = world.getSharedSpawnPos();
            float savedAngle = world.getSharedSpawnAngle();
            long savedTime = world.getDayTime();
            world.players().add(player);
            try {
                world.setDayTime(DAY);
                for (int i = 0; i < levels.length; i++) {
                    BlockPos center = centers.get(i);
                    var feet = Vec3.atBottomCenterOf(center.above());
                    player.setPos(feet.x, feet.y, feet.z);
                    world.setDefaultSpawnPos(center.east().above(), 0);
                    world.getRandom().setSeed(89421L + levels[i]);
                    List<Mob> spawned = new ArrayList<>();
                    try {
                        var chunks = platforms.get(i);
                        for (int round = 0; round < 128 && spawned.isEmpty(); round++) {
                            for (ChunkPos chunk : chunks) {
                                var access = world.getChunk(chunk.x, chunk.z);
                                NaturalSpawner.spawnCategoryForChunk(MobCategory.MONSTER, world, access,
                                        (type, pos, source) -> type == EntityType.SLIME && feet.closerThan(Vec3.atBottomCenterOf(pos), 24),
                                        (mob, source) -> spawned.add(mob));
                            }
                        }
                        check(test, !spawned.isEmpty(), "no natural slimes at level " + levels[i]);
                        for (Mob slime : spawned) {
                            check(test, slime.getSpawnType() == MobSpawnType.NATURAL && slime.getBlockY() == 100
                                            && slime.distanceToSqr(player) >= 64
                                            && world.getSharedSpawnPos().closerToCenterThan(slime.position(), 24),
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
                world.setDefaultSpawnPos(savedSpawn, savedAngle);
                world.setDayTime(savedTime);
                for (Set<ChunkPos> chunks : platforms) {
                    for (ChunkPos chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
                }
            }
        }).thenSucceed();
    }

    @GameTest(template = AREA, timeoutTicks = 150)
    public static void authorizedSpawnersAndSummons(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(8, 12, 12));
        var player = fakePlayer(world);
        player.setPos(base.getX(), base.getY() + 3.0, base.getZ());
        long originalTime = world.getDayTime();
        world.players().add(player);
        try {
            world.setDayTime(NIGHT);
            runSpawner(test, base, EntityType.ZOMBIE);
            runSpawner(test, base.east(6), EntityType.SKELETON);
            runSpawner(test, base.east(12), EntityType.SLIME);
            world.setDayTime(DAY);
            runSpawner(test, base.east(18), EntityType.SLIME);

            world.setDayTime(NIGHT);
            BlockPos eggTarget = base.east(26);
            world.setBlockAndUpdate(eggTarget, Blocks.STONE_BRICKS.defaultBlockState());
            ItemStack egg = new ItemStack(Items.SLIME_SPAWN_EGG);
            var hit = new BlockHitResult(Vec3.atCenterOf(eggTarget), Direction.UP, eggTarget, false);
            egg.getItem().useOn(new UseOnContext(world, player, InteractionHand.MAIN_HAND, egg, hit));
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
            int summoned = commands.performPrefixedCommand(source, "summon minecraft:slime %d %d %d"
                    .formatted(target.getX(), target.getY(), target.getZ()));
            check(test, summoned == 1 && !world.getEntitiesOfClass(Slime.class, new AABB(target)).isEmpty(),
                    "summon failed at night");
        } finally {
            world.players().remove(player);
            world.setDayTime(originalTime);
        }
        test.succeed();
    }

    private static <T extends Mob> boolean placement(EntityType<T> type, ServerLevel world, BlockPos pos) {
        return SpawnPlacements.checkSpawnRules(type, world, MobSpawnType.NATURAL, pos, RandomSource.create(9));
    }

    private static int spawnDecision(EntityType<? extends Mob> type, ServerLevel world, BlockPos pos, MobSpawnType reason) {
        return ForgeHooks.canEntitySpawn(type.create(world), world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                null, reason);
    }

    private static FakePlayer fakePlayer(ServerLevel world) {
        return FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "SkySpawnTest"));
    }

    private static void runSpawner(GameTestHelper test, BlockPos pos, EntityType<? extends Mob> type) {
        ServerLevel world = test.getLevel();
        BlockPos target = pos.above(2);
        world.setBlockAndUpdate(pos, Blocks.SPAWNER.defaultBlockState());
        world.setBlockAndUpdate(target.below(), Blocks.STONE_BRICKS.defaultBlockState());
        world.setBlockAndUpdate(target.above(4), Blocks.STONE_BRICKS.defaultBlockState());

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
        spawner.load(world, pos, configuration);
        check(test, world.hasNearbyAlivePlayer(pos.getX(), pos.getY(), pos.getZ(), 64),
                "no non-spectator player in spawner range");
        spawner.serverTick(world, pos);
        check(test, !world.getEntities(type, new AABB(target), Entity::isAlive).isEmpty(),
                type + " spawner failed at time " + world.getDayTime()
                        + ", difficulty " + world.getDifficulty() + ", pos " + target
                        + ", configuration " + spawner.save(new CompoundTag()));
        world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }

    static void compareNaturalPopulation(GameTestHelper test, boolean skyIsland) {
        ServerLevel world = test.getLevel();
        ChunkPos chunk = comparisonChunk(world);
        ChunkPos highChunk = new ChunkPos(chunk.x + 1, chunk.z);
        while (isSlimeChunk(world, highChunk)) highChunk = new ChunkPos(highChunk.x + 1, highChunk.z);
        BlockPos pos = chunk.getMiddleBlockPosition(39);
        BlockPos high = highChunk.getMiddleBlockPosition(100);
        world.setChunkForced(chunk.x, chunk.z, true);
        grassPlatform(world, chunk, pos.getY() - 1);
        if (skyIsland) {
            world.setChunkForced(highChunk.x, highChunk.z, true);
            grassPlatform(world, highChunk, high.getY() - 1);
        }
        test.startSequence().thenWaitUntil(() -> {
            check(test, world.isPositionEntityTicking(pos), "comparison chunk is still loading");
            check(test, !skyIsland || world.isPositionEntityTicking(high), "high-altitude chunk is still loading");
        }).thenExecute(() -> compareLoadedPopulations(test, skyIsland, pos, high)).thenSucceed();
    }

    private static void compareLoadedPopulations(GameTestHelper test, boolean skyIsland, BlockPos pos, BlockPos high) {
        ServerLevel world = test.getLevel();
        var player = fakePlayer(world);
        // FakePlayer has no network connection to process ServerPlayer.moveTo's teleport.
        player.setPos(pos.getX() + 34, pos.getY(), pos.getZ());
        world.players().add(player);
        long originalTime = world.getDayTime();
        var oldDifficulty = world.getDifficulty();
        List<Mob> spawned = new ArrayList<>();
        try {
            world.getServer().setDifficulty(Difficulty.NORMAL, true);
            world.setDayTime(DAY);
            world.getRandom().setSeed(49287L);
            countSlimes(world, pos, spawned, 1200);
            int population = spawned.size();
            LOGGER.info("{} slime population after 1200 identical spawn rounds: {}",
                    skyIsland ? "Sky Island" : "Vanilla Superflat", population);
            check(test, skyIsland ? population == 2 : population >= 4, "unexpected daytime population: " + population);
            if (skyIsland) {
                world.setDayTime(NIGHT);
                countSlimes(world, pos, spawned, 64);
                check(test, spawned.size() == population && spawned.stream().allMatch(Entity::isAlive),
                        "night changed the existing daytime slimes");
                spawned.forEach(Entity::discard);
                spawned.clear();
                countSlimes(world, pos, spawned, 256);
                check(test, spawned.isEmpty(), "the engine spawned slimes naturally after nightfall");

                world.setDayTime(DAY);
                player.setPos(high.getX() + 0.5, high.getY(), high.getZ() + 0.5);
                for (int attempt = 0; attempt < 128; attempt++) {
                    var chunk = world.getChunkAt(high);
                    NaturalSpawner.spawnCategoryForPosition(MobCategory.MONSTER, world, chunk, high,
                            (type, candidate, source) -> type == EntityType.SLIME
                                    && player.position().closerThan(Vec3.atBottomCenterOf(candidate), 8),
                            (mob, source) -> spawned.add(mob));
                }
                check(test, spawned.isEmpty(), "slimes spawned less than 8 blocks from the player");
                player.setPos(high.getX() + 16, high.getY(), high.getZ());
                countSlimes(world, high, spawned, 256);
                check(test, spawned.size() == 2, "expected daytime spawns at Y=100 outside a slime chunk");
            }
        } finally {
            spawned.forEach(Entity::discard);
            world.setDayTime(originalTime);
            world.getServer().setDifficulty(oldDifficulty, true);
            world.players().remove(player);
        }
    }

    private static ChunkPos comparisonChunk(ServerLevel world) {
        for (int x = 160; x < 192; x++) {
            var chunk = new ChunkPos(x, 160);
            if (isSlimeChunk(world, chunk)) return chunk;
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
