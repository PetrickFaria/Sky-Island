package io.github.petrickfaria.skyisland;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

import static io.github.petrickfaria.skyisland.IslandData.Status;
import static io.github.petrickfaria.skyisland.IslandShape.Material;

final class ExpansionPreparation {
    static final int MIN_TICKS = 100;
    static final int SOLID_SECTION_COST = 8;
    static final int WORK_PER_TICK = 4096 * SOLID_SECTION_COST;
    private static final int TICKETS_PER_ISLAND = 12;
    private static final int TICKET_RENEWAL_TICKS = 200;

    private static final class ChunkCheck {
        final ChunkPos pos;
        final List<IslandShape.Cell> cells = new ArrayList<>();
        int cursor;
        boolean ticket;
        int requestedAt;

        ChunkCheck(long position) {
            pos = new ChunkPos(position);
        }
    }

    private final List<ChunkCheck> pending;
    final int totalCells;
    private int tickets;

    record Geometry(List<IslandShape.Cell> cells, ExpansionPreparation preparation) {
        static Geometry create(BlockPos center, IslandShape.Plan plan, boolean inspect) {
            var cells = plan.cells();
            return new Geometry(cells, inspect ? new ExpansionPreparation(center, cells) : null);
        }
    }

    ExpansionPreparation(BlockPos center, List<IslandShape.Cell> geometry) {
        var byChunk = new LinkedHashMap<Long, ChunkCheck>();
        totalCells = geometry.size();
        for (var cell : geometry) {
            long chunk = ChunkPos.asLong((center.getX() + cell.x()) >> 4, (center.getZ() + cell.z()) >> 4);
            byChunk.computeIfAbsent(chunk, ChunkCheck::new).cells.add(cell);
        }
        pending = new ArrayList<>(byChunk.values());
    }

    int scan(ServerLevel world, IslandData.Island island, int budget, Set<IslandConstruction.ChunkRequest> requests) {
        var source = world.getChunkSource();
        int remaining = budget;
        int tick = world.getServer().getTickCount();
        for (Iterator<ChunkCheck> it = pending.iterator(); it.hasNext() && remaining > 0;) {
            ChunkCheck check = it.next();
            LevelChunk chunk = source.getChunkNow(check.pos.x, check.pos.z);
            if (chunk == null || !world.areEntitiesLoaded(check.pos.toLong())) {
                boolean canRequest = check.ticket ? tick - check.requestedAt >= TICKET_RENEWAL_TICKS
                        : tickets < TICKETS_PER_ISLAND;
                if (canRequest
                        && IslandConstruction.requestChunk(world, island, check.pos, requests)) {
                    if (!check.ticket) tickets++;
                    check.ticket = true;
                    check.requestedAt = tick;
                }
                continue;
            }
            int inspected = scanBlocks(world, island, chunk, check, remaining);
            remaining -= inspected;
            if (check.cursor == check.cells.size()) {
                ExpansionObstacles.scanChunk(world, island, island.job, check.pos);
                release(world, island, check);
                it.remove();
            }
        }
        island.status = remaining == budget && !pending.isEmpty() ? Status.WAITING_CHUNK : Status.CHECKING;
        return budget - remaining;
    }

    boolean complete() {
        return pending.isEmpty();
    }

    private static int scanBlocks(ServerLevel world, IslandData.Island island, LevelChunk chunk, ChunkCheck check,
                                  int budget) {
        BlockPos center = island.address.core();
        var job = island.job;
        var pos = new BlockPos.MutableBlockPos();
        int start = check.cursor;
        int work = 0;
        // Site validation brackets the scan and checks the corners of the entire volume.
        while (check.cursor < check.cells.size() && work < budget) {
            var cell = check.cells.get(check.cursor);
            int y = center.getY() + cell.y();
            boolean empty = chunk.getSection(world.getSectionIndex(y)).hasOnlyAir();
            int cost = empty && job.rapid ? 1 : SOLID_SECTION_COST;
            // Allow a first cell even when scheduler fairness assigned a smaller share.
            if (work != 0 && cost > budget - work) break;
            work += cost;
            check.cursor++;
            if (empty) continue;
            pos.set(center.getX() + cell.x(), y, center.getZ() + cell.z());
            var state = chunk.getBlockState(pos);
            if (cell.material() == Material.OLD_RIM) {
                if (state.is(Blocks.STONE_BRICKS) && island.rim.get(cell.rimIndex())) {
                    job.reusable.set(cell.rimIndex());
                }
            } else {
                IslandConstruction.recordObstacle(island, job, pos, state);
            }
        }
        job.cursor += check.cursor - start;
        return Math.min(work, budget);
    }

    void releaseTickets(ServerLevel world, IslandData.Island island) {
        for (ChunkCheck check : pending) release(world, island, check);
    }

    private void release(ServerLevel world, IslandData.Island island, ChunkCheck check) {
        if (!check.ticket) return;
        IslandConstruction.removeChunkRequest(world, island, check.pos);
        check.ticket = false;
        tickets--;
    }
}
