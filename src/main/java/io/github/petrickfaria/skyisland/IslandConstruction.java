package io.github.petrickfaria.skyisland;

import java.util.ArrayList;
import java.util.UUID;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.petrickfaria.skyisland.IslandData.Status;
import static io.github.petrickfaria.skyisland.IslandShape.Material;

final class IslandConstruction {
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState BRICKS = Blocks.STONE_BRICKS.defaultBlockState();
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    static final int STAGE_TICKS = 50;

    // Expiration releases abandoned requests if the dimension no longer ticks.
    private static final Map<ChunkRequest, Set<UUID>> TICKET_OWNERS = new HashMap<>();

    record ChunkRequest(ServerLevel level, long position) {}

    private IslandConstruction() {}

    static IslandCosts costs(IslandData.Island island) {
        return IslandCosts.forTarget(island.next());
    }

    static void prepare(ServerLevel level, IslandData data, IslandData.Island island) {
        prepare(level, data, island, false);
    }

    static void prepare(ServerLevel level, IslandData data, IslandData.Island island, boolean creative) {
        var job = island.job;
        if (job != null && (job.rapid || !job.ready)) return;
        Status state = siteRequirements(level, data, island, island.next());
        if (state == Status.READY) {
            if (job == null && !creative) {
                state = materialStatus(island, costs(island));
                if (state != Status.READY) {
                    island.status = state;
                    return;
                }
            }
            if (island.obstruction != null) {
                var chunk = level.getChunkSource().getChunkNow(island.obstruction.getX() >> 4, island.obstruction.getZ() >> 4);
                if (chunk != null && !chunk.getBlockState(island.obstruction).isAir()) {
                    island.status = Status.OCCUPIED;
                    return;
                }
                island.obstruction = null;
            }
            if (!hasBuildSlot(data, island)) state = Status.BUSY;
            else if (job == null) {
                beginCheck(level, data, island, island.next(), false);
                state = Status.CHECKING;
            }
        } else if (job != null) {
            cancelCheck(level, data, island);
        }
        island.status = state;
    }

    static Status startCreativeExpansion(ServerLevel world, IslandData data, IslandData.Island island, int target) {
        var job = island.job;
        if (job != null && (job.rapid || job.authorized)) return Status.BUSY;
        Status status = siteRequirements(world, data, island, target);
        if (status != Status.READY) return status;
        if (!hasBuildSlot(data, island)) return Status.BUSY;
        if (job != null) cancelCheck(world, data, island);
        beginCheck(world, data, island, target, true);
        island.status = Status.CHECKING;
        return Status.READY;
    }

    private static void beginCheck(ServerLevel world, IslandData data, IslandData.Island island, int target,
                                   boolean rapid) {
        data.beginCheck(island, target, rapid);
        var job = island.job;
        job.checkStartedAt = world.getServer().getTickCount();
        if (island.level == 0) return;
        if (job.plan.large()) {
            prepareGeometry(island.address.core(), job, true);
        } else {
            job.cells = job.plan.cells();
            job.preparation = new ExpansionPreparation(island.address.core(), job.cells);
        }
    }

    private static void prepareGeometry(BlockPos center, IslandData.Job job, boolean inspect) {
        var plan = job.plan;
        job.geometry = CompletableFuture.supplyAsync(() -> ExpansionPreparation.Geometry.create(center, plan, inspect),
                Util.backgroundExecutor());
    }

    static boolean request(ServerLevel level, IslandData data, IslandData.Island island) {
        return request(level, data, island, null, null);
    }

    static Status statusFor(IslandData.Island island, boolean creative) {
        if (island.status == Status.READY && !creative) return materialStatus(island, costs(island));
        return island.status;
    }

    static ExpansionObstacles.Snapshot review(ServerLevel level, IslandData data, IslandData.Island island,
                                             boolean creative) {
        prepare(level, data, island, creative);
        var job = island.job;
        if (job == null || job.rapid || !job.ready || statusFor(island, creative) != Status.READY) return null;
        return ExpansionObstacles.inspect(level, island, job);
    }

    static ExpansionObstacles.Snapshot reviewCreativeExpansion(ServerLevel world, IslandData data, IslandData.Island island) {
        var job = island.job;
        if (job == null || !job.rapid || !job.ready) return null;
        Status status = siteRequirements(world, data, island, job.target);
        if (status == Status.READY && !hasBuildSlot(data, island)) status = Status.BUSY;
        if (status != Status.READY) {
            blocked(data, island, status, 0, world);
            return null;
        }
        return ExpansionObstacles.inspect(world, island, job);
    }

    static boolean request(ServerLevel level, IslandData data, IslandData.Island island,
                           ExpansionObstacles.Snapshot approved, Player player) {
        boolean creative = player != null && player.isCreative();
        var current = review(level, data, island, creative);
        if (current == null || (approved == null ? !current.empty() : current.hasNewObstacles(approved))) return false;
        authorize(level, data, island, creative);
        return true;
    }

    static void recordObstacle(IslandData.Island island, IslandData.Job job, BlockPos pos, BlockState state) {
        if (state.isAir() || (state.is(Blocks.STONE_BRICKS) && ownsOldRim(island, pos.subtract(island.address.core())))) {
            job.obstacles.remove(pos);
        } else {
            job.obstacles.put(pos.immutable(), state.getBlock());
        }
    }

    static boolean ownsOldRim(IslandData.Island island, BlockPos offset) {
        return offset.getY() == 0 && island.footprint().rim(offset.getX(), offset.getZ())
                && island.rim.get(new IslandShape.Cell(offset.getX(), 0, offset.getZ(), Material.OLD_RIM, 0).rimIndex());
    }

    private static boolean hasBuildSlot(IslandData data, IslandData.Island island) {
        return data.islands().stream().filter(other -> other != island && other.job != null && !other.job.ready).count()
                < Settings.JOBS.get();
    }

    static void cancelCheck(ServerLevel level, IslandData data, IslandData.Island island) {
        releaseTicket(level, island);
        if (island.job.geometry != null) island.job.geometry.cancel(false);
        data.endCheck(island);
        island.job = null;
    }

    private static Status siteRequirements(ServerLevel world, IslandData data, IslandData.Island island, int targetLevel) {
        if (island.level >= IslandShape.MAX_LEVEL) return Status.MAX;
        if (island.level != 0 && !island.linked) return Status.DETACHED;
        if (!world.getBlockState(island.address.core()).is(SkyIsland.CORE.get())) return Status.MISSING_CORE;
        var target = IslandShape.footprint(targetLevel);
        BlockPos center = island.address.core();
        if (!valid(world, center.offset(target.min(), 1 - IslandShape.HEIGHT, target.min()))
                || !valid(world, center.offset(target.max(), 0, target.max()))) return Status.LIMITS;
        if (data.conflicts(island, targetLevel)) return Status.TERRITORY;
        return Status.READY;
    }

    static Status materialStatus(IslandData.Island island, IslandCosts cost) {
        if (island.xp < IslandShape.XP_COST) return Status.XP;
        if (island.dirt < cost.dirt()) return Status.DIRT;
        if (island.bricks < cost.bricks()) return Status.BRICKS;
        return Status.READY;
    }

    private static boolean valid(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    static void tick(MinecraftServer server) {
        IslandData data = IslandData.get(server);
        var active = new ArrayList<IslandData.Island>();
        var preparing = new ArrayList<IslandData.Island>();
        for (IslandData.Island island : data.islands()) {
            if (island.job == null || island.job.ready || island.job.nextRetry > server.getTickCount()) continue;
            var job = island.job;
            if (job.cells == null && job.plan.large() && job.geometry == null) {
                prepareGeometry(island.address.core(), job, !job.authorized && island.level != 0);
            }
            if (job.geometry != null) {
                if (!job.geometry.isDone()) continue;
                try {
                    var geometry = job.geometry.join();
                    job.cells = geometry.cells();
                    job.preparation = geometry.preparation();
                } catch (CompletionException e) {
                    LogUtils.getLogger().error("Could not prepare island expansion at {}", island.address.core(), e);
                    ServerLevel world = server.getLevel(ResourceKey.create(Registries.DIMENSION, island.address.dimension()));
                    job.geometry = null;
                    if (world != null) blocked(data, island, Status.LIMITS, 0, world);
                    continue;
                }
                job.geometry = null;
            }
            if (job.preparation == null) active.add(island);
            else preparing.add(island);
        }
        if (active.isEmpty() && preparing.isEmpty()) return;
        Set<ChunkRequest> requests = new HashSet<>();
        int first = data.schedulerCursor++;
        if (server.getTickCount() % Settings.INTERVAL.get() == 0) {
            advanceJobs(server, data, active, Settings.BLOCKS.get(), first, requests);
        }
        advanceJobs(server, data, preparing, ExpansionPreparation.WORK_PER_TICK, first, requests);
    }

    private static void advanceJobs(MinecraftServer server, IslandData data, List<IslandData.Island> active, int budget,
                                    int first, Set<ChunkRequest> requests) {
        for (int i = 0; i < active.size() && budget > 0; i++) {
            IslandData.Island island = active.get(Math.floorMod(first + i, active.size()));
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, island.address.dimension()));
            if (level == null || island.job == null || island.job.nextRetry > server.getTickCount()) continue;
            int max = Math.max(1, budget / (active.size() - i));
            budget -= island.job.preparation == null ? advance(level, data, island, max, requests)
                    : advancePreparation(level, data, island, max, requests);
        }
    }

    private static int advancePreparation(ServerLevel world, IslandData data, IslandData.Island island, int budget,
                                          Set<ChunkRequest> requests) {
        var job = island.job;
        BlockPos center = island.address.core();
        if (world.hasChunkAt(center) && !world.getBlockState(center).is(SkyIsland.CORE.get())) {
            return blocked(data, island, Status.MISSING_CORE, 0, world);
        }
        int inspected = job.preparation.scan(world, island, budget, requests);
        if (job.preparation.complete() && world.getServer().getTickCount() - job.checkStartedAt >= ExpansionPreparation.MIN_TICKS
                && available(world, island, center, requests)) {
            completeCheck(world, data, island, job);
        }
        return inspected;
    }

    private static int advance(ServerLevel world, IslandData data, IslandData.Island island, int budget,
                               Set<ChunkRequest> requests) {
        BlockPos center = island.address.core();
        IslandData.Job job = island.job;
        List<IslandShape.Cell> plan = cells(job);
        long now = world.getGameTime();
        if (job.authorized && now < job.stageAt) return 0;
        if (world.hasChunkAt(center) && !world.getBlockState(center).is(SkyIsland.CORE.get())) {
            return blocked(data, island, Status.MISSING_CORE, 0, world);
        }

        int attempted = 0;
        while (attempted < budget && job.cursor < plan.size()) {
            var cell = plan.get(job.cursor);
            BlockPos pos = center.offset(cell.x(), cell.y(), cell.z());
            if (!available(world, island, pos, requests)
                    || (job.authorized && !world.areEntitiesLoaded(ChunkPos.asLong(pos)))) {
                island.status = Status.WAITING_CHUNK;
                return attempted;
            }
            attempted++;
            BlockState existing = world.getBlockState(pos);
            if (!valid(world, pos)) return blocked(data, island, Status.LIMITS, attempted, world);
            if (!job.authorized) {
                if (!existing.isAir()) {
                    island.obstruction = pos;
                    return blocked(data, island, Status.OCCUPIED, attempted, world);
                }
            } else {
                Status result = place(world, island, job, cell, pos, existing);
                if (result != Status.BUILDING) return blocked(data, island, result, attempted, world);
                if (job.target > 1 && (job.stageAt == 0 || job.cursor == 0
                        || plan.get(job.cursor - 1).diameter() != cell.diameter())) {
                    job.stageAt = now;
                }
                if (attempted == 1 && Settings.EFFECTS.get() && (world.getGameTime() & 3) == 0) {
                    world.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.8,
                            pos.getZ() + 0.5, 1, 0.1, 0.15, 0.1, 0);
                }
            }
            job.cursor++;
            if (job.authorized) {
                data.setDirty();
                if (job.cursor < plan.size() && plan.get(job.cursor).diameter() != cell.diameter()) {
                    job.stageAt = Math.max(job.stageAt + STAGE_TICKS, now + 1);
                    break;
                }
            }
        }
        island.status = job.authorized ? Status.BUILDING : Status.CHECKING;
        if (job.cursor == plan.size() && available(world, island, center, requests)) {
            if (!job.authorized) completeCheck(world, data, island, job);
            else finish(world, data, island, job);
        }
        return attempted;
    }

    private static boolean available(ServerLevel level, IslandData.Island island, BlockPos pos,
                                     Set<ChunkRequest> requests) {
        var chunks = level.getChunkSource();
        var chunk = new ChunkPos(pos);
        if (chunks.getChunkNow(chunk.x, chunk.z) != null) return true;
        if (requestChunk(level, island, chunk, requests)) {
            if (island.job.ticket != null && !chunk.equals(island.job.ticket)) {
                removeChunkRequest(level, island, island.job.ticket);
            }
            island.job.ticket = chunk;
        }
        return false;
    }

    static boolean requestChunk(ServerLevel world, IslandData.Island island, ChunkPos chunk, Set<ChunkRequest> requests) {
        if (requests.size() >= Settings.CHUNKS.get() || !requests.add(new ChunkRequest(world, chunk.toLong()))) return false;
        var request = new ChunkRequest(world, chunk.toLong());
        TICKET_OWNERS.computeIfAbsent(request, ignored -> new HashSet<>()).add(island.id);
        world.getChunkSource().addTicketWithRadius(SkyIsland.CONSTRUCTION_TICKET.get(), chunk, 0);
        return true;
    }

    static void removeChunkRequest(ServerLevel world, IslandData.Island island, ChunkPos chunk) {
        var request = new ChunkRequest(world, chunk.toLong());
        var owners = TICKET_OWNERS.get(request);
        if (owners != null && owners.remove(island.id) && owners.isEmpty()) {
            TICKET_OWNERS.remove(request);
            world.getChunkSource().removeTicketWithRadius(SkyIsland.CONSTRUCTION_TICKET.get(), chunk, 0);
        }
    }

    static void unload(ServerLevel world) {
        TICKET_OWNERS.keySet().removeIf(request -> request.level() == world);
    }

    static void releaseTicket(ServerLevel world, IslandData.Island island) {
        var job = island.job;
        if (job == null) return;
        if (job.ticket != null) {
            removeChunkRequest(world, island, job.ticket);
            job.ticket = null;
        }
        if (job.preparation != null) job.preparation.releaseTickets(world, island);
    }

    private static int blocked(IslandData data, IslandData.Island island, Status status, int attempts, ServerLevel world) {
        island.status = status;
        if (island.job.authorized) {
            releaseTicket(world, island);
            island.job.nextRetry = (long) world.getServer().getTickCount() + 20;
        } else {
            cancelCheck(world, data, island);
        }
        data.setDirty();
        return attempts;
    }

    private static void completeCheck(ServerLevel world, IslandData data, IslandData.Island island, IslandData.Job job) {
        job.reusable.and(island.rim);
        if (job.reusable.cardinality() != island.rim.cardinality()) {
            island.rim.and(job.reusable);
            data.setDirty();
        }
        Status result = siteRequirements(world, data, island, job.target);
        if (result != Status.READY) {
            blocked(data, island, result, 0, world);
            return;
        }
        releaseTicket(world, island);
        job.preparation = null;
        job.ready = true;
        island.status = Status.READY;
    }

    static void authorize(ServerLevel world, IslandData data, IslandData.Island island, boolean creative) {
        var job = island.job;
        IslandCosts cost = costs(island);
        job.reusable.and(island.rim);
        job.xp = creative ? 0 : IslandShape.XP_COST;
        job.dirt = creative ? 0 : cost.dirt();
        job.bricks = creative ? 0 : cost.bricks();
        job.cursor = 0;
        job.stageAt = job.target == 1 ? 0 : world.getGameTime() + STAGE_TICKS;
        data.endCheck(island);
        job.ready = false;
        job.authorized = true;
        job.obstacles.clear();
        job.scannedEntities.clear();
        island.xp -= job.xp;
        island.dirt -= job.dirt;
        island.bricks -= job.bricks;
        island.linked = true;
        IslandCoreBlock.setLocked(world, island.address.core(), true);
        island.status = Status.BUILDING;
        data.setDirty();
        effects(world, island.address.core(), false);
    }

    static List<IslandShape.Cell> cells(IslandData.Job job) {
        if (job.cells == null) job.cells = job.plan.cells();
        return job.cells;
    }

    private static Status place(ServerLevel world, IslandData.Island island, IslandData.Job job,
                                IslandShape.Cell cell, BlockPos pos, BlockState existing) {
        Material type = cell.material();
        if (type == Material.OLD_RIM) {
            if (!job.reusable.get(cell.rimIndex()) || !island.rim.get(cell.rimIndex())
                    || !existing.is(Blocks.STONE_BRICKS)) return Status.BUILDING;
            if (ExpansionObstacles.intersectsEntity(world, pos)) return Status.BUILDING;
            if (!world.setBlock(pos, DIRT, FLAGS)) return Status.PAUSED_BLOCK;
            if (job.legacyMaterials) {
                job.dirt--;
                job.bricks++;
            }
            island.rim.clear(cell.rimIndex());
            return Status.BUILDING;
        }
        if (!existing.isAir()) return job.target == 1 ? Status.PAUSED_BLOCK : Status.BUILDING;
        if (ExpansionObstacles.intersectsEntity(world, pos)) {
            return job.target == 1 ? Status.PAUSED_BLOCK : Status.BUILDING;
        }
        boolean brick = type != Material.DIRT;
        if (!world.setBlock(pos, brick ? BRICKS : DIRT, FLAGS)) return Status.PAUSED_BLOCK;
        if (job.legacyMaterials) {
            if (brick) job.bricks--;
            else job.dirt--;
        }
        if (type == Material.NEW_RIM) job.newRim.set(cell.rimIndex());
        return Status.BUILDING;
    }

    private static void finish(ServerLevel world, IslandData data, IslandData.Island island, IslandData.Job job) {
        island.level = job.target;
        island.layout = job.plan.target().layout();
        island.rim = job.newRim;
        // Older authorized jobs already paid their original quote. Refund only unused
        // parts of that reservation, without drawing from the current stock a second time.
        if (job.legacyMaterials) {
            island.dirt += Math.max(0, job.dirt);
            island.bricks += Math.max(0, job.bricks);
        }
        releaseTicket(world, island);
        island.job = null;
        island.status = island.level >= IslandShape.MAX_LEVEL ? Status.MAX : Status.READY;
        data.setDirty();
        effects(world, island.address.core(), true);
    }

    private static void effects(ServerLevel world, BlockPos pos, boolean done) {
        world.playSound(null, pos, done ? SoundEvents.PLAYER_LEVELUP : SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, 0.6f, 1.0f);
        if (Settings.EFFECTS.get()) {
            world.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5,
                    done ? 12 : 8, 0.35, 0.35, 0.35, 0.02);
        }
    }

    static void generateStarter(ServerLevel world, IslandData data, BlockPos center) {
        IslandData.Island island = data.ensure(world, center);
        for (IslandShape.Cell cell : IslandShape.plan(1)) {
            boolean brick = cell.material() != Material.DIRT;
            world.setBlock(center.offset(cell.x(), cell.y(), cell.z()), brick ? BRICKS : DIRT, FLAGS);
            if (cell.material() == Material.NEW_RIM) island.rim.set(cell.rimIndex());
        }
        world.setBlock(center, SkyIsland.CORE.get().defaultBlockState().setValue(IslandCoreBlock.LOCKED, true), FLAGS);
        island.level = 1;
        island.layout = IslandShape.CURRENT_LAYOUT;
        island.linked = true;
        data.markStarter();
    }
}
