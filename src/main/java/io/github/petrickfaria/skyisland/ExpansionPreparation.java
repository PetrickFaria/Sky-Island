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
    static final int CELLS_PER_TICK = 4096;
    private static final int TICKETS_PER_ISLAND = 12;
    private static final int TICKET_RENEWAL_TICKS = 200;

    private static final class ChunkCheck {
        final ChunkPos pos;
        final List<IslandShape.Cell> cells = new ArrayList<>();
        int cursor;
        boolean ticket;
        int requestedAt;

        ChunkCheck(long position) {
            pos = ChunkPos.unpack(position);
        }
    }

    private final List<ChunkCheck> pending;
    final int totalCells;
    private int tickets;

    ExpansionPreparation(IslandData.Island island) {
        BlockPos center = island.address.core();
        var byChunk = new LinkedHashMap<Long, ChunkCheck>();
        var geometry = island.job.plan.cells();
        totalCells = geometry.size();
        for (var cell : geometry) {
            long chunk = ChunkPos.pack((center.getX() + cell.x()) >> 4, (center.getZ() + cell.z()) >> 4);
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
            LevelChunk chunk = source.getChunkNow(check.pos.x(), check.pos.z());
            if (chunk == null || !world.areEntitiesLoaded(check.pos.pack())) {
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
            island.job.cursor += inspected;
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
        int end = Math.min(start + budget, check.cells.size());
        // Site validation brackets the scan and checks the corners of the entire volume.
        for (; check.cursor < end; check.cursor++) {
            var cell = check.cells.get(check.cursor);
            int y = center.getY() + cell.y();
            if (chunk.getSection(world.getSectionIndex(y)).hasOnlyAir()) continue;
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
        return end - start;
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
