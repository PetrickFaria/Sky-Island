package io.github.petrickfaria.skyisland;

import com.mojang.authlib.GameProfile;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace(SkyIsland.ID)
@GameTestDontPrefix
public final class IslandGameTests {
    private static final String AREA = "test_area";

    private IslandGameTests() {}

    @GameTest(structure = AREA, maxTicks = 2200, environment = "superflat_slime_population", padding = 16, skyAccess = true)
    public static void superflatSlimePopulation(GameTestHelper test) {
        BiomeGameTests.compareVanillaSlimePopulation(test);
    }

    @GameTest(structure = AREA, maxTicks = 160, environment = "storage_and_vanilla_levels", padding = 16, skyAccess = true)
    public static void storageAndVanillaLevels(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(29, 18, 29));
        var island = core(world, pos);
        var entity = (IslandCoreEntity) world.getBlockEntity(pos);
        Player player = player(test, pos);
        var menu = new IslandMenu(1, player.getInventory(), pos, entity);
        menu.setCarried(new ItemStack(Items.DIRT, 64));
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        check(test, menu.getCarried().isEmpty() && island.dirt == 64, "manual deposit failed");
        menu.setCarried(new ItemStack(Items.COARSE_DIRT, 4));
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        check(test, menu.getCarried().getCount() == 4 && island.dirt == 64, "invalid dirt was consumed");
        player.getInventory().setItem(9, new ItemStack(Items.STONE_BRICKS, 64));
        menu.quickMoveStack(player, 2);
        check(test, player.getInventory().getItem(9).getCount() == 39 && island.bricks == 25,
                "shift transfer failed to preserve the excess bricks");
        var automation = entity.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
        ItemStack stone = new ItemStack(Items.STONE, 5);
        check(test, automation.insertItem(1, stone, false) == stone, "automation accepted an invalid item");
        automation.insertItem(1, new ItemStack(Items.STONE_BRICKS, 30), true);
        check(test, island.bricks == 25, "simulation mutated stored resources");
        world.setBlockAndUpdate(pos.above(), Blocks.HOPPER.defaultBlockState());
        var hopper = (HopperBlockEntity) world.getBlockEntity(pos.above());
        hopper.setItem(0, new ItemStack(Items.DIRT, 2));

        player.experienceLevel = 15;
        player.experienceProgress = 0.43f;
        int xpPerLevel = player.getXpNeededForNextLevel();
        check(test, xpPerLevel == 37, "Vanilla level curve changed");
        menu.clickMenuButton(player, -1);
        check(test, island.xp == 0 && player.experienceLevel == 15, "invalid action moved XP");
        check(test, menu.clickMenuButton(player, IslandMenu.COLLECT_XP), "initial cost was not collected");
        check(test, island.xp == 5 && player.experienceLevel == 10 && player.experienceProgress == 0.43f,
                "full deposit was incorrect or changed fractional XP");
        test.succeedWhen(() -> {
            check(test, island.dirt == 66, "hopper did not transfer both items");
            check(test, hopper.isEmpty(), "hopper retained transferred items");
            menu.clickMenuButton(player, IslandMenu.WITHDRAW_DIRT);
            check(test, island.dirt == 2 && player.getInventory().getItem(0).getCount() == 64, "withdrawal lost items");
            player.getInventory().clearContent();
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            menu.clickMenuButton(player, IslandMenu.WITHDRAW_DIRT);
            check(test, island.dirt == 2, "withdrawal consumed items with inventory full");
            var restored = IslandData.load(IslandData.get(world.getServer()).save(new net.minecraft.nbt.CompoundTag()));
            check(test, restored.find(world, pos).xp == 5 && restored.find(world, pos).bricks == 25, "storage did not survive NBT round-trip");
        });
    }

    @GameTest(structure = AREA, maxTicks = 1200, environment = "progressive_construction_and_edits", padding = 16, skyAccess = true)
    public static void progressiveConstructionAndEdits(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        IslandData data = IslandData.get(world.getServer());
        var island = core(world, pos);
        IslandConstruction.prepare(world, data, island);
        check(test, island.status == IslandData.Status.XP, "activation without XP allowed");
        fund(island);
        start(test, world, data, island);
        BlockPos rim = pos.east(16);
        BlockPos modified = pos.west(16);
        BlockPos hole = pos.offset(1, -3, 0);
        BlockPos formerFiller = pos.offset(4, 0, 15);
        BlockPos playerFiller = pos.offset(-4, 0, 15);
        Set<Integer> widths = new HashSet<>();
        Set<Integer> secondWidths = new HashSet<>();
        test.startSequence()
                .thenWaitUntil(() -> check(test, island.level == 1, "initial build incomplete"))
                .thenExecute(() -> {
                    check(test, world.getBlockState(pos.below(10)).is(Blocks.STONE_BRICKS), "base material incorrect");
                    check(test, world.getBlockState(pos.below(9)).is(Blocks.DIRT), "interior material incorrect");
                    checkEdges(test, world, pos, 15);
                    checkDiagonal(test, world, pos, 4, 15);
                    check(test, island.xp == 0 && island.dirt == 0 && island.bricks == 0, "initial cost incorrect");
                    var before = IslandConstruction.costs(island);
                    int originalRim = island.rim.cardinality();
                    world.removeBlock(modified, false);
                    world.setBlockAndUpdate(modified, Blocks.STONE_BRICKS.defaultBlockState());
                    check(test, island.rim.cardinality() == originalRim - 1,
                            "replacement identical to old rim retained ownership");
                    check(test, before.equals(IslandConstruction.costs(island)), "rim ownership changed the price");
                    island.layout = IslandShape.Layout.HALF_BLOCK;
                    world.setBlockAndUpdate(formerFiller, Blocks.STONE_BRICKS.defaultBlockState());
                    island.rim.set(new IslandShape.Cell(4, 0, 15, IslandShape.Material.OLD_RIM, 33).rimIndex());
                    world.setBlockAndUpdate(playerFiller, Blocks.STONE_BRICKS.defaultBlockState());
                    world.removeBlock(hole, false);
                    world.setBlockAndUpdate(pos.above(), Blocks.CHEST.defaultBlockState());
                    fund(island);
                    start(test, world, data, island);
                })
                .thenWaitUntil(() -> observe(test, world, island, 2, rim, widths))
                .thenExecute(() -> {
                    check(test, widths.equals(Set.of(35, 37, 39, 41, 43)), "wrong intermediate widths: " + widths);
                    checkEdges(test, world, pos, 20);
                    checkDiagonal(test, world, pos, 10, 18);
                    check(test, world.getBlockState(rim).is(Blocks.DIRT), "old original rim was not replaced");
                    check(test, world.getBlockState(formerFiller).is(Blocks.DIRT)
                            && world.getBlockState(playerFiller).is(Blocks.STONE_BRICKS),
                            "migration did not distinguish the old generated filler from a player's brick");
                    check(test, world.getBlockState(modified).is(Blocks.STONE_BRICKS), "player's replacement was destroyed");
                    check(test, world.getBlockState(hole).isAir(), "old excavation was filled");
                    check(test, world.getBlockState(pos.above()).is(Blocks.CHEST), "player's chest was overwritten");
                    check(test, island.dirt == 0 && island.bricks == 0 && island.xp == 0, "old rim replacement added credits");
                    fund(island);
                    start(test, world, data, island);
                })
                .thenWaitUntil(() -> observe(test, world, island, 3, pos.west(21), secondWidths))
                .thenExecute(() -> {
                    check(test, secondWidths.equals(Set.of(45, 47, 49, 51, 53)), "wrong level-three widths: " + secondWidths);
                    checkEdges(test, world, pos, 25);
                    checkDiagonal(test, world, pos, 13, 22);
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 1000, environment = "concurrent_reservations_and_occupied_space", padding = 16, skyAccess = true)
    public static void concurrentReservationsAndOccupiedSpace(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        IslandData data = IslandData.get(world.getServer());
        BlockPos first = test.absolutePos(new BlockPos(16, 18, 30));
        BlockPos second = first.east(38).above(4);
        var a = core(world, first);
        var b = core(world, second);
        fund(a);
        fund(b);
        BlockPos obstruction = first.below(5);
        world.setBlockAndUpdate(obstruction, Blocks.CHEST.defaultBlockState());
        start(test, world, data, a);
        start(test, world, data, b);
        test.startSequence()
                .thenWaitUntil(() -> check(test, a.status == IslandData.Status.OCCUPIED, "obstruction was not detected"))
                .thenExecute(() -> {
                    check(test, a.xp == 5 && a.job == null && a.dirt == IslandConstruction.costs(a).dirt(),
                            "blocked activation consumed resources");
                    check(test, world.getBlockState(obstruction).is(Blocks.CHEST), "obstruction was destroyed");
                    world.removeBlock(obstruction, false);
                    start(test, world, data, a);
                })
                .thenWaitUntil(() -> check(test, a.level == 1 && b.level == 1, "independent jobs did not finish: " + a.status + " / " + b.status))
                .thenExecute(() -> {
                    fund(a);
                    fund(b);
                    start(test, world, data, a);
                    start(test, world, data, b);
                })
                .thenWaitUntil(() -> check(test, a.level + b.level == 3, "conflicting jobs made wrong progress"))
                .thenExecute(() -> {
                    var loser = a.level == 1 ? a : b;
                    check(test, loser.job == null && loser.status == IslandData.Status.TERRITORY
                            && loser.xp == 5 && loser.bricks == IslandConstruction.costs(loser).bricks(),
                            "conflicting job consumed resources or obtained reservation");
                    var restored = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag()));
                    var persisted = restored.find(world, loser.address.core());
                    check(test, restored.conflicts(persisted, 2), "territory did not survive serialization");
                    ServerLevel nether = world.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
                    if (nether != null) {
                        var other = restored.ensure(nether, first);
                        check(test, !restored.conflicts(other, 2), "territory crossed dimensions");
                    }
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 350, environment = "protection_and_single_use_vault", padding = 16, skyAccess = true)
    public static void protectionAndSingleUseVault(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        IslandData data = IslandData.get(world.getServer());
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        BlockPos plain = pos.east(3).above();
        core(world, plain);
        world.destroyBlock(plain, false);
        check(test, world.isEmptyBlock(plain) && data.find(world, plain) == null, "new Core cannot be removed");
        var island = core(world, pos);
        fund(island);
        start(test, world, data, island);
        Player player = player(test, pos);
        test.startSequence()
                .thenWaitUntil(() -> check(test, island.level == 1, "island was not activated"))
                .thenExecute(() -> {
                    var protection = new BlockEvent.BreakEvent(world, pos, world.getBlockState(pos), player, net.minecraftforge.common.util.Result.DEFAULT);
                    check(test, BlockEvent.BreakEvent.BUS.post(protection), "Forge break event was not canceled");
                    check(test, world.getBlockState(pos).getPistonPushReaction() == PushReaction.IMMOVEABLE, "piston could move the Core");
                    world.explode(null, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 2, net.minecraft.world.level.Level.ExplosionInteraction.BLOCK);
                    check(test, world.getBlockState(pos).is(SkyIsland.CORE.get()), "explosion destroyed linked Core");
                    var menu = new IslandMenu(1, player.getInventory(), pos, (IslandCoreEntity) world.getBlockEntity(pos));
                    island.dirt = 250;
                    island.xp = 3;
                    check(test, menu.clickMenuButton(player, IslandMenu.DETACH), "unlink was rejected");
                    check(test, world.destroyBlock(pos, true), "unlinked Core was not breakable");
                    var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2),
                            drop -> drop.getItem().is(SkyIsland.CORE_ITEM.get()));
                    check(test, drops.size() == 1 && drops.get(0).getItem().getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                            net.minecraft.world.item.component.CustomData.EMPTY).copyTag()
                            .read(IslandData.TOKEN, net.minecraft.core.UUIDUtil.CODEC).isPresent(),
                            "incorrect number or type of stored resource drops");
                    ItemStack stored = drops.get(0).getItem().copy();
                    core(world, pos);
                    ((IslandCoreBlock) SkyIsland.CORE.get()).setPlacedBy(world, pos, world.getBlockState(pos), player, stored);
                    check(test, island.dirt == 250 && island.xp == 3, "vault claim lost resources");
                    var replacement = new IslandMenu(2, player.getInventory(), pos, (IslandCoreEntity) world.getBlockEntity(pos));
                    check(test, replacement.clickMenuButton(player, IslandMenu.RELINK) && island.level == 1,
                            "relink did not recover level");
                    check(test, !replacement.clickMenuButton(player, IslandMenu.RELINK), "duplicate relink allowed");
                    BlockPos copy = pos.above(2);
                    var second = core(world, copy);
                    ((IslandCoreBlock) SkyIsland.CORE.get()).setPlacedBy(world, copy, world.getBlockState(copy), player, stored);
                    check(test, second.dirt == 0 && second.xp == 0 && second.level == 0, "copied token duplicated resources or level");
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 550, environment = "pause_persist_and_resume", padding = 16, skyAccess = true)
    public static void pausePersistAndResume(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        IslandData data = IslandData.get(world.getServer());
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, pos);
        fund(island);
        start(test, world, data, island);
        var plan = IslandShape.plan(1);
        var late = plan.get(plan.size() - 15);
        BlockPos stop = pos.offset(late.x(), late.y(), late.z());
        test.startSequence()
                .thenWaitUntil(() -> check(test, island.job != null && island.job.authorized, "never authorized"))
                .thenExecute(() -> world.setBlockAndUpdate(stop, Blocks.CHEST.defaultBlockState()))
                .thenWaitUntil(() -> check(test, island.status == IslandData.Status.PAUSED_BLOCK, "did not pause at new obstruction"))
                .thenExecute(() -> {
                    check(test, island.level == 0 && island.job.cursor > 0 && island.xp == 0,
                            "paused job advanced level or lost progress");
                    var saved = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag()));
                    var persisted = saved.find(world, pos);
                    check(test, persisted.job.cursor == island.job.cursor && persisted.job.bricks == island.job.bricks
                            && persisted.job.dirt == island.job.dirt && persisted.job.xp == 5 && persisted.territory().diameter() == 33,
                            "resumption state was not serialized");
                    world.getDataStorage().set(IslandData.TYPE, saved);
                    world.removeBlock(stop, false);
                })
                .thenWaitUntil(() -> {
                    var resumed = IslandData.get(world.getServer()).find(world, pos);
                    check(test, resumed.level == 1 && resumed.dirt == 0 && resumed.bricks == 0 && resumed.xp == 0,
                            "saved job did not finish with exactly one charge");
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 250, environment = "late_obstruction_before_authorization_does_not_charge", padding = 16, skyAccess = true)
    public static void lateObstructionBeforeAuthorizationDoesNotCharge(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        var data = IslandData.get(world.getServer());
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, pos);
        fund(island);
        var cost = IslandConstruction.costs(island);
        IslandConstruction.prepare(world, data, island);
        var first = IslandShape.plan(1).get(0);
        BlockPos obstruction = pos.offset(first.x(), first.y(), first.z());
        test.startSequence()
                .thenWaitUntil(() -> check(test, island.job != null && !island.job.authorized && island.job.cursor > 0,
                        "did not observe a partial preflight check"))
                .thenExecute(() -> world.setBlockAndUpdate(obstruction, Blocks.CHEST.defaultBlockState()))
                .thenExecute(() -> check(test, island.job == null && island.status == IslandData.Status.OCCUPIED
                        && island.dirt == cost.dirt() && island.bricks == cost.bricks() && island.xp == 5,
                        "block added after its preflight check consumed resources"))
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 280, environment = "expansion_preparation_has_minimum_and_rechecks_late_obstacles", padding = 16, skyAccess = true)
    public static void expansionPreparationHasMinimumAndRechecksLateObstacles(GameTestHelper test) {
        var world = test.getLevel();
        var data = IslandData.get(world.getServer());
        BlockPos center = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, center);
        island.level = 1;
        island.linked = true;
        fund(island);
        var player = player(test, center);
        var menu = new IslandMenu(1, player.getInventory(), center, (IslandCoreEntity) world.getBlockEntity(center));
        var job = island.job;
        int cells = job.plan.cells().size();
        BlockPos chest = center.east(21).below(2);

        test.startSequence()
                .thenWaitUntil(() -> check(test, job.cursor == cells, "preparation did not scan the expansion"))
                .thenExecute(() -> {
                    menu.broadcastChanges();
                    check(test, world.getServer().getTickCount() - job.checkStartedAt < ExpansionPreparation.MIN_TICKS
                            && (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) == 0
                            && menu.get(IslandMenu.Field.PROGRESS) < 1000
                            && !menu.clickMenuButton(player, IslandMenu.EXPAND),
                            "an early check exposed expansion before the 100-tick minimum");
                    world.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                })
                .thenWaitUntil(() -> awaitExpansionButton(test, menu))
                .thenExecute(() -> {
                    check(test, world.getServer().getTickCount() - job.checkStartedAt
                                    <= ExpansionPreparation.MIN_TICKS + 1
                            && menu.clickMenuButton(player, IslandMenu.EXPAND)
                            && menu.expansionPreview(island).rows().contains(
                                    new ExpansionObstacles.Row(Blocks.CHEST.getDescriptionId(), false, 1))
                            && !job.authorized && island.xp == IslandShape.XP_COST,
                            "on-time preparation missed a chest added after scanning");
                    IslandConstruction.cancelCheck(world, data, island);
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 9000, environment = "saved_level33_expands_through37", padding = 16, skyAccess = true)
    public static void savedLevel33ExpandsThrough37(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        IslandData original = IslandData.get(world.getServer());
        BlockPos pos = new BlockPos(1600, 100, 1600);
        var saved = core(world, pos);
        saved.level = 33;
        saved.linked = true;
        saved.dirt = 1750;
        saved.bricks = 850;
        saved.xp = 5;
        IslandCoreBlock.setLocked(world, pos, true);
        BlockPos oldRim = pos.east(176);
        world.setBlockAndUpdate(oldRim, Blocks.STONE_BRICKS.defaultBlockState());
        // This bit was written by 1.0.13 for the eastern cardinal edge.
        saved.rim.set(351 * 351 + 353 + 176);
        BlockPos existingChest = pos.east(175);
        world.setBlockAndUpdate(existingChest, Blocks.CHEST.defaultBlockState());

        var data = IslandData.load(original.save(new net.minecraft.nbt.CompoundTag()));
        world.getDataStorage().set(IslandData.TYPE, data);
        var island = data.find(world, pos);
        check(test, island.level == 33 && island.linked && island.dirt == 1750
                && island.bricks == 850 && island.xp == 5, "level-33 save lost its balance or link");
        var actor = player(test, pos);

        var neededChunks = new HashSet<net.minecraft.world.level.ChunkPos>();
        for (int target = 34; target <= 37; target++) {
            for (var cell : IslandShape.plan(target)) {
                neededChunks.add(net.minecraft.world.level.ChunkPos.containing(pos.offset(cell.x(), 0, cell.z())));
            }
        }
        var newlyForced = neededChunks.stream().filter(chunk -> world.setChunkForced(chunk.x(), chunk.z(), true)).toList();
        Runnable restoreChunks = () -> newlyForced.forEach(chunk -> world.setChunkForced(chunk.x(), chunk.z(), false));
        test.runAfterDelay(8900, restoreChunks);
        var sequence = test.startSequence().thenWaitUntil(() -> check(test,
                neededChunks.stream().allMatch(chunk -> world.areEntitiesLoaded(chunk.pack())
                        && world.getChunkSource().getChunkNow(chunk.x(), chunk.z()) != null), "outer chunks loading"));
        for (int level = 34; level <= 37; level++) {
            int target = level;
            boolean creative = target == 36;
            int dirt = 100 + 50 * (target - 1);
            int bricks = 25 * target;
            int dirtRadius = 15 + 5 * (target - 1);
            long[] timing = new long[3];
            Map<Integer, Long> stageTicks = new LinkedHashMap<>();
            sequence.thenExecute(() -> {
                actor.getAbilities().instabuild = creative;
                if (target == 37) {
                    var neighbor = data.ensure(world, pos.east(209));
                    neighbor.level = 1;
                    check(test, !data.conflicts(island, 36) && data.conflicts(island, 37),
                            "the new outer ring did not participate in the territory check");
                    IslandConstruction.prepare(world, data, island, true);
                    check(test, island.job == null && island.status == IslandData.Status.TERRITORY,
                            "overlapping level-37 expansion was not blocked");
                    neighbor.level = 0;
                }
                if (target > 34) {
                    island.xp = 5;
                    island.dirt = dirt;
                    island.bricks = bricks;
                }
                check(test, IslandConstruction.costs(island).equals(new IslandCosts(dirt, bricks)),
                        "wrong cost quote at level " + target);
                timing[0] = world.getGameTime();
                IslandConstruction.prepare(world, data, island, creative);
            }).thenWaitUntil(() -> check(test, island.job != null && island.job.ready, "preparation at level " + target))
                    .thenExecute(() -> {
                        timing[1] = world.getGameTime();
                        check(test, timing[1] - timing[0] >= ExpansionPreparation.MIN_TICKS
                                        && IslandConstruction.request(world, data, island, null, actor),
                                "could not authorize expansion to " + target);
                        check(test, island.dirt == (creative ? dirt : 0) && island.bricks == (creative ? bricks : 0)
                                        && island.xp == (creative ? 5 : 0), "wrong debit at level " + target);
                    }).thenWaitUntil(() -> {
                        if (island.job != null && island.job.cursor > 0) {
                            var job = island.job;
                            int width = job.plan.cells().get(job.cursor - 1).diameter();
                            stageTicks.putIfAbsent(width, world.getGameTime());
                        }
                        check(test, island.level == target, "building level " + target);
                    }).thenExecute(() -> {
                        timing[2] = world.getGameTime();
                        check(test, island.footprint().diameter() == 2 * (dirtRadius + 1) + 1
                                        && world.isEmptyBlock(pos.below()) && world.getBlockState(existingChest).is(Blocks.CHEST)
                                        && world.getBlockState(oldRim).is(Blocks.DIRT),
                                "new dimensions or existing blocks changed incorrectly");
                        checkEdges(test, world, pos, dirtRadius);
                        check(test, stageTicks.size() == 5, "missing construction stages");
                        long previous = timing[1];
                        for (long stage : stageTicks.values()) {
                            check(test, stage - previous >= IslandConstruction.STAGE_TICKS,
                                    "construction stages ran closer than 50 ticks");
                            previous = stage;
                        }
                        var restored = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag())).find(world, pos);
                        check(test, restored.level == target && restored.rim.equals(island.rim)
                                        && restored.rim.get(new IslandShape.Cell(dirtRadius + 1, 0, 0,
                                                IslandShape.Material.NEW_RIM, 0).rimIndex()),
                                "the new edge ownership did not survive a save round trip");
                        com.mojang.logging.LogUtils.getLogger().info(
                                "Level {} expansion: preparation={} ticks, construction={} ticks, creative={}",
                                target, timing[1] - timing[0], timing[2] - timing[1], creative);
                    });
        }
        sequence.thenExecute(() -> {
            island.xp = 5;
            island.dirt = 1900;
            island.bricks = 925;
            IslandConstruction.prepare(world, data, island, true);
            check(test, island.status == IslandData.Status.MAX && island.job == null
                            && !IslandConstruction.request(world, data, island, null, actor)
                            && island.xp == 5 && island.dirt == 1900 && island.bricks == 925,
                    "level-38 expansion was allowed or charged");
            restoreChunks.run();
        }).thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 120, environment = "atomic_experience_and_legacy_balance", padding = 16, skyAccess = true)
    public static void atomicExperienceAndLegacyBalance(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, pos);
        island.level = 2;
        island.linked = true;
        var entity = (IslandCoreEntity) world.getBlockEntity(pos);
        Player first = player(test, pos);
        Player second = player(test, pos);
        var firstMenu = new IslandMenu(1, first.getInventory(), pos, entity);
        var secondMenu = new IslandMenu(2, second.getInventory(), pos, entity);
        int[] levels = {1, 4, 5, 6, 20, 30};
        for (int level : levels) {
            island.xp = 0;
            first.experienceLevel = level;
            first.experienceProgress = 0.43f;
            for (int click = 0; click < 8; click++) {
                firstMenu.clickMenuButton(first, IslandMenu.COLLECT_XP);
            }
            int collected = level >= 5 ? 5 : 0;
            check(test, first.experienceLevel == level - collected && island.xp == collected
                    && first.experienceProgress == 0.43f, "wrong result for level " + level);
        }
        island.xp = 0;
        first.experienceLevel = 20;
        second.experienceLevel = 20;
        check(test, firstMenu.clickMenuButton(first, IslandMenu.COLLECT_XP)
                && !secondMenu.clickMenuButton(second, IslandMenu.COLLECT_XP)
                && first.experienceLevel == 15 && second.experienceLevel == 20 && island.xp == 5,
                "two players could overfill the same Core");
        island.xp = 3;
        first.experienceLevel = 1;
        check(test, !firstMenu.clickMenuButton(first, IslandMenu.COLLECT_XP) && island.xp == 3,
                "partial legacy balance was filled without enough XP");
        first.experienceLevel = 5;
        check(test, firstMenu.clickMenuButton(first, IslandMenu.COLLECT_XP)
                && first.experienceLevel == 3 && island.xp == 5, "legacy balance was not credited");
        island.xp = 0;
        island.job = new IslandData.Job(island, 3, IslandShape.CURRENT_LAYOUT);
        island.job.authorized = true;
        check(test, !secondMenu.clickMenuButton(second, IslandMenu.COLLECT_XP)
                && second.experienceLevel == 20, "a busy Core collected XP");
        island.job = null;
        island.level = IslandShape.MAX_LEVEL;
        check(test, !secondMenu.clickMenuButton(second, IslandMenu.COLLECT_XP)
                && second.experienceLevel == 20 && island.xp == 0, "a maximum-level Core collected XP");
        island.level = 0;
        island.linked = false;
        test.succeed();
    }

    @GameTest(structure = AREA, maxTicks = 160, environment = "dynamic_material_capacity_and_remainders", padding = 16, skyAccess = true)
    public static void dynamicMaterialCapacityAndRemainders(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, pos);
        island.level = 6;
        island.linked = true;
        var entity = (IslandCoreEntity) world.getBlockEntity(pos);
        Player player = player(test, pos);
        Player other = player(test, pos);
        var menu = new IslandMenu(1, player.getInventory(), pos, entity);
        var otherMenu = new IslandMenu(2, other.getInventory(), pos, entity);
        var automation = entity.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
        int required = IslandConstruction.costs(island).dirt();
        check(test, automation.getSlotLimit(0) == required && menu.supply(0).remaining() == required,
                "empty slot does not use the activation cost");
        menu.setCarried(new ItemStack(Items.DIRT, 64));
        menu.clicked(0, 1, ContainerInput.PICKUP, player);
        menu.broadcastChanges();
        check(test, menu.getCarried().getCount() == 63 && menu.supply(0).remaining() == required - 1,
                "right click did not transfer exactly one item");
        for (int stack = 0; stack < 5; stack++) {
            check(test, automation.insertItem(0, new ItemStack(Items.DIRT, 64), false).isEmpty(),
                    "a normal stack was rejected below the quest limit");
        }
        menu.broadcastChanges();
        check(test, island.dirt == 321 && menu.supply(0).remaining() == required - 321,
                "count stopped at a Vanilla or byte limit");

        island.dirt = required - 20;
        menu.setCarried(new ItemStack(Items.DIRT, 10));
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        var remainder = automation.insertItem(0, new ItemStack(Items.DIRT, 64), false);
        other.getInventory().setItem(9, new ItemStack(Items.DIRT, 64));
        check(test, otherMenu.quickMoveStack(other, 2).isEmpty() && other.getInventory().getItem(9).getCount() == 64,
                "second player could overfill a slot");
        otherMenu.broadcastChanges();
        check(test, remainder.getCount() == 54 && island.dirt == required && otherMenu.supply(0).remaining() == 0
                && otherMenu.supply(1).remaining() > 0, "overflow or dependent slot readiness");
        menu.clickMenuButton(player, IslandMenu.WITHDRAW_DIRT);
        check(test, menu.supply(0).remaining() == 64 && player.getInventory().getItem(0).getCount() == 64,
                "withdrawal did not reopen the same amount of free capacity");
        player.getInventory().setItem(9, new ItemStack(Items.DIRT, 64));
        menu.quickMoveStack(player, 2);
        island.dirt = 40001;
        menu.broadcastChanges();
        check(test, menu.supply(0).stored() == 40001 && menu.supply(0).remaining() == 0
                && automation.insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1,
                "legacy stock was clipped, truncated or accepted new items");
        menu.clickMenuButton(player, IslandMenu.WITHDRAW_DIRT);
        check(test, island.dirt == 39937, "legacy overflow could not be withdrawn");
        island.level = IslandShape.MAX_LEVEL;
        island.bricks = 0;
        check(test, automation.getSlotLimit(1) == 0
                && automation.insertItem(1, new ItemStack(Items.STONE_BRICKS), false).getCount() == 1,
                "maximum-level Core accepted bricks");
        island.level = 0;
        test.succeed();
    }

    @GameTest(structure = AREA, maxTicks = 600, environment = "expansion_button_requires_completed_site_check", padding = 16, skyAccess = true)
    public static void expansionButtonRequiresCompletedSiteCheck(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var island = core(world, pos);
        var entity = (IslandCoreEntity) world.getBlockEntity(pos);
        Player player = player(test, pos);
        var menu = new IslandMenu(1, player.getInventory(), pos, entity);
        fund(island);
        menu.broadcastChanges();
        check(test, !menu.clickMenuButton(player, IslandMenu.EXPAND), "construction was authorized before the area was checked");
        var first = IslandShape.plan(1).get(0);
        BlockPos obstruction = pos.offset(first.x(), first.y(), first.z());
        test.startSequence()
                .thenWaitUntil(() -> {
                    menu.broadcastChanges();
                    check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0, "no confirmed preflight");
                })
                .thenExecute(() -> {
                    world.setBlockAndUpdate(obstruction, Blocks.CHEST.defaultBlockState());
                    check(test, !menu.clickMenuButton(player, IslandMenu.EXPAND) && island.xp == 5,
                            "approved check was stale after a world change");
                    world.removeBlock(obstruction, false);
                })
                .thenWaitUntil(() -> {
                    menu.broadcastChanges();
                    check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0, "cleared preflight was not retried");
                })
                .thenExecute(() -> {
                    check(test, menu.clickMenuButton(player, IslandMenu.WITHDRAW_DIRT)
                            && !menu.clickMenuButton(player, IslandMenu.EXPAND) && island.xp == 5,
                            "withdrawing materials did not disable expansion");
                    fund(island);
                })
                .thenWaitUntil(() -> {
                    menu.broadcastChanges();
                    check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0, "refilled Core did not become ready");
                })
                .thenExecute(() -> {
                    check(test, menu.clickMenuButton(player, IslandMenu.EXPAND), "approved expansion did not start");
                    check(test, !menu.clickMenuButton(player, IslandMenu.EXPAND) && island.xp == 0
                            && island.dirt == 0 && island.bricks == 0, "server allowed a duplicate charge");
                    menu.clickMenuButton(player, IslandMenu.WITHDRAW_BRICKS);
                    check(test, player.getInventory().getItem(1).isEmpty(), "withdrawal consumed reserved materials");
                })
                .thenWaitUntil(() -> check(test, island.level == 1, "authorized construction did not finish"))
                .thenExecute(() -> {
                    menu.broadcastChanges();
                    check(test, menu.supply(0).remaining() == IslandConstruction.costs(island).dirt()
                            && menu.supply(1).remaining() == IslandConstruction.costs(island).bricks(),
                            "the next stage did not refresh both counters");
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 850, environment = "stage_delay_and_fixed_cost", padding = 16, skyAccess = true)
    public static void stageDelayAndFixedCost(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var data = IslandData.get(world.getServer());
        var island = core(world, pos);
        island.level = 3;
        island.linked = true;
        island.dirt = 300;
        island.bricks = 125;
        island.xp = 8;
        IslandConstruction.prepare(world, data, island);
        Map<Integer, Long> started = new LinkedHashMap<>();
        long[] deadline = {0};

        test.startSequence()
                .thenWaitUntil(() -> check(test, island.job != null && island.job.ready, "survey did not complete"))
                .thenExecute(() -> {
                    long now = world.getGameTime();
                    check(test, IslandConstruction.request(world, data, island), "level four was not authorized");
                    deadline[0] = now + 50;
                    check(test, island.job.stageAt == deadline[0] && island.job.cursor == 0,
                            "expansion was not scheduled 50 ticks after approval");
                    check(test, island.dirt == 50 && island.bricks == 25 && island.xp == 3,
                            "authorization did not debit exactly 250 dirt, 100 bricks and 5 XP");
                    var restored = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag())).find(world, pos);
                    check(test, restored.job.stageAt == deadline[0] && restored.job.dirt == 250
                            && restored.job.bricks == 100 && restored.job.xp == 5 && !restored.job.legacyMaterials,
                            "the schedule or reservation was not persisted");
                })
                .thenWaitUntil(() -> {
                    if (island.job != null) {
                        var job = island.job;
                        if (world.getGameTime() <= deadline[0]) {
                            if (job.cursor != 0) throw new IllegalStateException("placed before the first scheduled tick");
                        }
                        if (job.cursor > 0) {
                            List<IslandShape.Cell> plan = job.plan.cells();
                            int diameter = plan.get(job.cursor - 1).diameter();
                            if (job.cursor < plan.size() && plan.get(job.cursor).diameter() == diameter) {
                                started.putIfAbsent(diameter, job.stageAt);
                            }
                        }
                    }
                    check(test, island.level == 4, "level four did not finish");
                })
                .thenExecute(() -> {
                    check(test, List.copyOf(started.keySet()).equals(List.of(55, 57, 59, 61, 63)),
                            "wrong intermediate dimensions: " + started);
                    for (int diameter = 55; diameter <= 63; diameter += 2) {
                        check(test, started.get(diameter) == deadline[0] + 50L * ((diameter - 55) / 2),
                                "wrong interval at width " + diameter + ": " + started);
                    }
                    check(test, island.dirt == 50 && island.bricks == 25 && island.xp == 3,
                            "construction consumed more than its quote or credited the old rim");
                    checkEdges(test, world, pos, 30);
                    var next = IslandConstruction.costs(island);
                    check(test, next.dirt() == 300 && next.bricks() == 125, "next-tier cap did not update");
                })
                .thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 850, environment = "expansion_preserves_obstacles_and_requires_current_approval", padding = 16, skyAccess = true)
    public static void expansionPreservesObstaclesAndRequiresCurrentApproval(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var data = IslandData.get(world.getServer());
        var island = core(world, pos);
        island.level = 1;
        island.linked = true;
        IslandCoreBlock.setLocked(world, pos, true);
        fund(island);

        BlockPos wood = pos.offset(-19, -4, 0);
        BlockPos wood2 = wood.below();
        BlockPos glass = pos.west(21);
        BlockPos chestPos = pos.offset(-19, -2, 2);
        BlockPos machinePos = pos.offset(18, -3, 1);
        BlockPos standPos = pos.offset(18, -4, 3);
        BlockPos oldRim = pos.east(16);
        BlockPos playerRim = pos.west(16);
        for (int x : new int[] {-16, 16}) {
            world.setBlockAndUpdate(pos.offset(x, 0, 0), Blocks.STONE_BRICKS.defaultBlockState());
            island.rim.set(new IslandShape.Cell(x, 0, 0, IslandShape.Material.OLD_RIM, 33).rimIndex());
        }
        world.setBlockAndUpdate(playerRim, Blocks.GLASS.defaultBlockState());
        world.setBlockAndUpdate(playerRim, Blocks.STONE_BRICKS.defaultBlockState());
        world.setBlockAndUpdate(wood, Blocks.OAK_PLANKS.defaultBlockState());

        var blockEntity = (IslandCoreEntity) world.getBlockEntity(pos);
        Player first = player(test, pos);
        Player second = player(test, pos);
        var menu = new IslandMenu(1, first.getInventory(), pos, blockEntity);
        var otherMenu = new IslandMenu(2, second.getInventory(), pos, blockEntity);
        var chestState = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST);
        var machineState = Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.WEST);
        var stand = EntityTypes.ARMOR_STAND.create(world, EntitySpawnReason.COMMAND);
        stand.setNoGravity(true);
        stand.setPos(standPos.getX() + 0.5, standPos.getY(), standPos.getZ() + 0.5);
        var nearby = EntityTypes.ARMOR_STAND.create(world, EntitySpawnReason.COMMAND);
        nearby.setNoGravity(true);
        nearby.setPos(standPos.getX() + 0.5, pos.getY() + 1, standPos.getZ() + 0.5);
        BlockPos late = pos.offset(19, -6, 1);
        BlockPos itemPos = late.above();
        var item = new ItemEntity(world, itemPos.getX() + 0.5, itemPos.getY(), itemPos.getZ() + 0.5,
                new ItemStack(Items.DIAMOND, 3));
        item.setNoGravity(true);
        item.setDeltaMovement(0, 0, 0);
        item.setNeverPickUp();
        BlockPos extra = pos.offset(19, -2, 1);
        int[] previousRevision = {0};
        test.startSequence().thenWaitUntil(() -> {
            menu.broadcastChanges();
            check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0, "preflight did not finish");
        }).thenExecute(() -> {
            check(test, menu.clickMenuButton(first, IslandMenu.EXPAND), "single obstacle did not open confirmation");
            var single = menu.expansionPreview(island);
            check(test, single.occupied() == 1 && single.rows().equals(List.of(
                    new ExpansionObstacles.Row(Blocks.OAK_PLANKS.getDescriptionId(), false, 1))),
                    "single obstacle report is incorrect: " + single);
            check(test, menu.respondToExpansion(first, single.revision(), false) && menu.expansionPreview(island) == null
                    && !island.job.authorized && island.dirt == 150 && island.bricks == 50 && island.xp == 5,
                    "cancellation mutated the island or resources");
            check(test, world.getBlockState(wood).is(Blocks.OAK_PLANKS)
                    && world.isEmptyBlock(glass) && world.isEmptyBlock(chestPos), "cancel changed the construction area");

            world.setBlockAndUpdate(wood2, Blocks.OAK_PLANKS.defaultBlockState());
            world.setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
            world.setBlockAndUpdate(chestPos, chestState);
            ((ChestBlockEntity) world.getBlockEntity(chestPos)).setItem(4, new ItemStack(Items.EMERALD, 17));
            world.setBlock(machinePos, machineState, 2);
            var machine = (DispenserBlockEntity) world.getBlockEntity(machinePos);
            machine.applyComponents(net.minecraft.core.component.DataComponentMap.builder()
                    .set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                            net.minecraft.network.chat.Component.literal("Workshop")).build(), net.minecraft.core.component.DataComponentPatch.EMPTY);
            machine.setItem(2, new ItemStack(Items.IRON_INGOT, 23));
            world.addFreshEntity(stand);
            world.addFreshEntity(nearby);
            check(test, otherMenu.clickMenuButton(second, IslandMenu.EXPAND), "multiplayer confirmation did not open");
            var multiple = otherMenu.expansionPreview(island);
            check(test, multiple.level() == 1 && multiple.target() == 2 && multiple.occupied() == 7
                            && multiple.rows().contains(new ExpansionObstacles.Row(Blocks.OAK_PLANKS.getDescriptionId(), false, 2))
                            && multiple.rows().contains(new ExpansionObstacles.Row(EntityTypes.ARMOR_STAND.getDescriptionId(), true, 1)),
                    "grouped obstacle report did not match the construction path: " + multiple);
            var bytes = new FriendlyByteBuf(Unpooled.buffer());
            try {
                multiple.encode(bytes);
                check(test, multiple.equals(ExpansionPackets.Preview.decode(bytes)), "preview data changed on the network");
            } finally {
                bytes.release();
            }
            previousRevision[0] = multiple.revision();
            world.setBlockAndUpdate(extra, Blocks.CRAFTING_TABLE.defaultBlockState());
            check(test, otherMenu.respondToExpansion(second, multiple.revision(), true)
                            && !island.job.authorized && island.xp == 5
                            && otherMenu.expansionPreview(island).occupied() == 8
                            && otherMenu.expansionPreview(island).revision() != previousRevision[0],
                    "new obstacle did not require a fresh confirmation");
        }).thenExecute(() -> {
            var consent = otherMenu.expansionPreview(island);
            var neighbor = data.ensure(world, pos.east(37));
            neighbor.level = 1;
            check(test, !otherMenu.respondToExpansion(second, consent.revision(), true)
                            && island.job == null && island.status == IslandData.Status.TERRITORY,
                    "confirmation bypassed a new island territory");
            check(test, island.dirt == 150 && island.bricks == 50 && island.xp == 5, "blocked confirmation consumed stock");
            neighbor.level = 0;
        }).thenWaitUntil(() -> {
            otherMenu.broadcastChanges();
            check(test, (otherMenu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0, "updated preflight did not finish");
        }).thenExecute(() -> {
            check(test, menu.clickMenuButton(first, IslandMenu.EXPAND)
                            && otherMenu.clickMenuButton(second, IslandMenu.EXPAND), "both players could not inspect the expansion");
            var approved = otherMenu.expansionPreview(island);
            var stale = menu.expansionPreview(island);
            check(test, otherMenu.respondToExpansion(second, approved.revision(), true) && island.job.authorized
                            && !menu.respondToExpansion(first, stale.revision(), true),
                    "one of two simultaneous approvals failed to reserve exactly once");
            check(test, island.dirt == 0 && island.bricks == 0 && island.xp == 0
                            && island.job.dirt == 150 && island.job.bricks == 50 && island.job.xp == 5 && island.level == 1,
                    "reservation or timing changed the fixed cost");
            var restored = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag())).find(world, pos);
            check(test, restored.job.authorized && restored.job.cursor == 0 && restored.job.stageAt == island.job.stageAt,
                    "confirmed plan did not survive serialization");
            world.setBlockAndUpdate(late, Blocks.COBBLESTONE.defaultBlockState());
            world.addFreshEntity(item);
        }).thenWaitUntil(() -> check(test, island.level == 2, "obstacles stopped the scheduled expansion"))
                .thenExecute(() -> {
                    check(test, world.getBlockState(wood).is(Blocks.OAK_PLANKS) && world.getBlockState(wood2).is(Blocks.OAK_PLANKS)
                                    && world.getBlockState(glass).is(Blocks.GLASS)
                                    && world.getBlockState(extra).is(Blocks.CRAFTING_TABLE)
                                    && world.getBlockState(late).is(Blocks.COBBLESTONE),
                            "an existing or late obstacle was overwritten");
                    check(test, world.getBlockState(chestPos).equals(chestState)
                                    && ((ChestBlockEntity) world.getBlockEntity(chestPos)).getItem(4).getCount() == 17,
                            "chest orientation or contents changed");
                    var machine = (DispenserBlockEntity) world.getBlockEntity(machinePos);
                    check(test, world.getBlockState(machinePos).equals(machineState)
                                    && machine.getItem(2).is(Items.IRON_INGOT) && machine.getItem(2).getCount() == 23
                                    && machine.getCustomName().getString().equals("Workshop"),
                            "machine state or inventory changed");
                    check(test, stand.isAlive() && nearby.isAlive() && world.isEmptyBlock(standPos)
                                    && item.isAlive() && item.getItem().getCount() == 3 && world.isEmptyBlock(itemPos),
                            "an entity was displaced or enclosed");
                    check(test, world.getBlockState(oldRim).is(Blocks.DIRT)
                                    && world.getBlockState(playerRim).is(Blocks.STONE_BRICKS)
                                    && world.getBlockState(glass.east().above(-1)).is(Blocks.DIRT)
                                    && island.dirt == 0 && island.bricks == 0 && island.xp == 0,
                            "old rim, surrounding construction or costs changed");
                }).thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 1600, environment = "creative_expansion_checks_current_mode_and_preserves_deposits", padding = 16, skyAccess = true)
    public static void creativeExpansionChecksCurrentModeAndPreservesDeposits(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var data = IslandData.get(world.getServer());
        var island = core(world, pos);
        Player player = player(test, pos);
        player.experienceLevel = 20;
        player.getAbilities().instabuild = true;
        var menu = new IslandMenu(1, player.getInventory(), pos, (IslandCoreEntity) world.getBlockEntity(pos));
        BlockPos obstacle = pos.east(21);
        test.startSequence()
                .thenWaitUntil(() -> awaitExpansionButton(test, menu))
                .thenExecute(() -> {
                    check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CREATIVE) != 0
                            && menu.get(IslandMenu.Field.XP) == 0
                            && menu.supply(0).stored() == 0 && menu.supply(1).stored() == 0,
                            "Creative preview simulated resources");
                    check(test, !menu.clickMenuButton(player, IslandMenu.COLLECT_XP)
                            && menu.clickMenuButton(player, IslandMenu.EXPAND), "free activation failed");
                    check(test, island.job.xp == 0 && island.job.dirt == 0 && island.job.bricks == 0,
                            "free activation reserved resources");
                })
                .thenWaitUntil(() -> check(test, island.level == 1, "free activation did not finish"))
                .thenExecute(() -> {
                    var neighbor = data.ensure(world, pos.east(35));
                    neighbor.level = 1;
                    menu.broadcastChanges();
                    check(test, island.status == IslandData.Status.TERRITORY
                            && !menu.clickMenuButton(player, IslandMenu.EXPAND), "Creative bypassed overlapping territory");
                    neighbor.level = 0;
                    world.setBlockAndUpdate(obstacle, Blocks.GLASS.defaultBlockState());
                })
                .thenWaitUntil(() -> awaitExpansionButton(test, menu))
                .thenExecute(() -> {
                    check(test, menu.clickMenuButton(player, IslandMenu.EXPAND), "Creative did not open obstacle confirmation");
                    var preview = menu.expansionPreview(island);
                    check(test, preview != null && preview.occupied() == 1 && !island.job.authorized,
                            "Creative bypassed obstacle confirmation");
                    player.getAbilities().instabuild = false;
                    check(test, !menu.respondToExpansion(player, preview.revision(), true) && !island.job.authorized,
                            "authorization reused the previous Creative game mode");
                    menu.broadcastChanges();
                    check(test, (menu.get(IslandMenu.Field.FLAGS) & (IslandMenu.CREATIVE | IslandMenu.CAN_EXPAND)) == 0
                            && menu.get(IslandMenu.Field.STATUS) == IslandData.Status.XP.ordinal()
                            && menu.supply(0).remaining() == 150 && menu.supply(1).remaining() == 50,
                            "Survival requirements did not return while the menu was open");
                    player.getAbilities().instabuild = true;
                    check(test, menu.clickMenuButton(player, IslandMenu.EXPAND)
                            && menu.respondToExpansion(player, menu.expansionPreview(island).revision(), true)
                            && island.job.authorized, "Creative could not confirm the free expansion with zero stock");
                    var restored = IslandData.load(data.save(new net.minecraft.nbt.CompoundTag())).find(world, pos);
                    check(test, restored.job.xp == 0 && restored.job.dirt == 0 && restored.job.bricks == 0
                            && !restored.job.legacyMaterials, "free authorization did not round-trip correctly");
                })
                .thenWaitUntil(() -> check(test, island.level == 2, "free expansion did not finish"))
                .thenExecute(() -> {
                    check(test, island.dirt == 0 && island.bricks == 0 && island.xp == 0
                            && world.getBlockState(obstacle).is(Blocks.GLASS), "free expansion created credit or replaced glass");
                    island.dirt = 123;
                    island.bricks = 9;
                    island.xp = 12;
                })
                .thenWaitUntil(() -> awaitExpansionButton(test, menu))
                .thenExecute(() -> check(test, menu.clickMenuButton(player, IslandMenu.EXPAND),
                        "consecutive free expansion failed"))
                .thenWaitUntil(() -> check(test, island.level == 3, "consecutive free expansion did not finish"))
                .thenExecute(() -> {
                    check(test, player.experienceLevel == 20 && island.xp == 12 && island.dirt == 123
                            && island.bricks == 9 && world.getBlockState(obstacle).is(Blocks.GLASS),
                            "Creative debited or credited stored resources");
                    player.getAbilities().instabuild = false;
                    menu.broadcastChanges();
                    check(test, menu.get(IslandMenu.Field.STATUS) == IslandData.Status.DIRT.ordinal()
                            && !menu.clickMenuButton(player, IslandMenu.EXPAND), "Survival expanded with insufficient materials");
                    island.level = IslandShape.MAX_LEVEL;
                    player.getAbilities().instabuild = true;
                    menu.broadcastChanges();
                    check(test, menu.get(IslandMenu.Field.STATUS) == IslandData.Status.MAX.ordinal()
                            && !menu.clickMenuButton(player, IslandMenu.EXPAND), "Creative bypassed the maximum level");
                    island.level = 3;
                }).thenSucceed();
    }

    @GameTest(structure = AREA, maxTicks = 1600, environment = "migrated_islands_preserve_original_bounds_and_expand_from_their_actual_edges", padding = 16, skyAccess = true)
    public static void migratedIslandsPreserveOriginalBoundsAndExpandFromTheirActualEdges(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        var data = IslandData.get(world.getServer());
        BlockPos pos = test.absolutePos(new BlockPos(30, 18, 30));
        var original = core(world, pos);
        original.level = 2;
        original.linked = true;
        original.layout = IslandShape.Layout.OUTER_RIM;
        IslandCoreBlock.setLocked(world, pos, true);
        fund(original);
        original.xp = 12;
        BlockPos originalRim = pos.west(21);
        BlockPos excavation = pos.east(19).below(4);
        BlockPos filledCorner = pos.east(21).north(4);
        world.setBlockAndUpdate(originalRim, Blocks.STONE_BRICKS.defaultBlockState());
        original.rim.set(new IslandShape.Cell(-21, 0, 0, IslandShape.Material.OLD_RIM, 43).rimIndex());
        var aboveCap = core(world, new BlockPos(-1600, 100, -1600));
        aboveCap.level = 66;
        aboveCap.linked = true;
        aboveCap.dirt = 3401;
        aboveCap.xp = 70;
        var disk = data.save(new net.minecraft.nbt.CompoundTag());
        for (var entry : disk.getListOrEmpty("islands")) {
            var record = (net.minecraft.nbt.CompoundTag) entry;
            if (record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(aboveCap.id)) {
                record.remove("shapeLayout");
            }
        }
        var migrated = IslandData.load(disk);
        world.getDataStorage().set(IslandData.TYPE, migrated);
        var island = migrated.find(world, pos);
        var preserved = migrated.find(world, aboveCap.address.core());
        IslandConstruction.prepare(world, migrated, preserved, true);
        check(test, preserved.level == 66 && preserved.territory().diameter() == 350 && preserved.job == null
                        && preserved.status == IslandData.Status.MAX && preserved.dirt == 3401 && preserved.xp == 70,
                "migration changed a legacy island above the modern limit");
        check(test, island.level == 2 && island.layout == IslandShape.Layout.OUTER_RIM
                        && island.footprint().diameter() == 43 && !island.footprint().fits(21, -4)
                        && world.isEmptyBlock(filledCorner) && island.xp == 12,
                "reading an old save resized the existing island");
        start(test, world, migrated, island);
        test.startSequence().thenWaitUntil(() -> check(test, island.level == 3, "migrated expansion did not finish"))
                .thenExecute(() -> {
                    check(test, island.layout == IslandShape.CURRENT_LAYOUT && island.footprint().diameter() == 53
                                    && world.isEmptyBlock(excavation) && world.getBlockState(originalRim).is(Blocks.DIRT)
                                    && world.getBlockState(filledCorner).is(Blocks.DIRT)
                                    && island.xp == 7 && island.dirt == 0 && island.bricks == 0,
                            "migrated expansion changed old excavations, dimensions or balance");
                    checkEdges(test, world, pos, 25);
                }).thenSucceed();
    }

    private static void checkEdges(GameTestHelper test, ServerLevel world, BlockPos center, int dirtRadius) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos edge = center.relative(direction, dirtRadius + 1);
            BlockPos cap = edge.relative(direction.getClockWise(), 4);
            check(test, world.getBlockState(center.relative(direction, dirtRadius)).is(Blocks.DIRT)
                            && world.getBlockState(edge).is(Blocks.STONE_BRICKS)
                            && world.getBlockState(cap).is(Blocks.STONE_BRICKS)
                            && world.getBlockState(cap.below(10)).is(Blocks.STONE_BRICKS)
                            && world.isEmptyBlock(edge.relative(direction)), "wrong surface edge at " + direction);
            for (int depth = 1; depth <= 9; depth++) {
                check(test, world.getBlockState(edge.below(depth)).is(Blocks.DIRT), "wrong outer wall material at " + edge);
            }
            check(test, world.getBlockState(edge.below(10)).is(Blocks.STONE_BRICKS), "wrong outer base at " + edge);
        }
    }

    private static void checkDiagonal(GameTestHelper test, ServerLevel world, BlockPos center, int x, int z) {
        BlockPos inside = center.offset(x, 0, z);
        check(test, world.getBlockState(inside.east()).is(Blocks.STONE_BRICKS)
                        && world.getBlockState(inside.south()).is(Blocks.STONE_BRICKS)
                        && world.getBlockState(inside).is(Blocks.DIRT)
                        && world.getBlockState(inside.below(10)).is(Blocks.STONE_BRICKS),
                "diagonal rim filled the inside corner or changed the base at " + inside);
    }

    private static void awaitExpansionButton(GameTestHelper test, IslandMenu menu) {
        menu.broadcastChanges();
        check(test, (menu.get(IslandMenu.Field.FLAGS) & IslandMenu.CAN_EXPAND) != 0,
                "the expansion button was not enabled");
    }

    private static void start(GameTestHelper test, ServerLevel world, IslandData data, IslandData.Island island) {
        IslandConstruction.prepare(world, data, island);
        var job = island.job;
        test.onEachTick(() -> {
            if (job != null && island.job == job && job.ready) IslandConstruction.request(world, data, island);
        });
    }

    private static void observe(GameTestHelper test, ServerLevel world, IslandData.Island island, int target,
                                BlockPos rim, Set<Integer> widths) {
        if (island.job != null && island.job.authorized && island.job.cursor > 0) {
            var plan = island.job.plan.cells();
            widths.add(plan.get(island.job.cursor - 1).diameter());
            var cell = plan.get(Math.min(island.job.cursor, plan.size() - 1));
            if ((cell.material() == IslandShape.Material.DIRT || cell.material() == IslandShape.Material.BRICKS)
                    && !world.getBlockState(rim).is(Blocks.STONE_BRICKS)) {
                throw new IllegalStateException("old rim changed during horizontal growth");
            }
        }
        if (island.level == target) widths.add(IslandShape.diameter(target));
        check(test, island.level == target, "expansion incomplete");
    }

    private static Player player(GameTestHelper test, BlockPos pos) {
        Player player = new Player(test.getLevel(), new GameProfile(UUID.randomUUID(), "IslandTest")) {
            @Override
            public GameType gameMode() {
                return getAbilities().instabuild ? GameType.CREATIVE : GameType.SURVIVAL;
            }

            @Override
            public boolean isClientAuthoritative() {
                return false;
            }
        };
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        return player;
    }

    private static IslandData.Island core(ServerLevel world, BlockPos pos) {
        world.setBlockAndUpdate(pos, SkyIsland.CORE.get().defaultBlockState());
        return IslandData.get(world.getServer()).ensure(world, pos);
    }

    private static void fund(IslandData.Island island) {
        var costs = IslandConstruction.costs(island);
        island.dirt = costs.dirt();
        island.bricks = costs.bricks();
        island.xp = IslandShape.XP_COST;
    }

    private static void check(GameTestHelper test, boolean condition, String message) {
        if (!condition) test.fail(message);
    }
}
