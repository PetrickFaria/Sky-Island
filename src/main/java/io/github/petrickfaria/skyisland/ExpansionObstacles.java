package io.github.petrickfaria.skyisland;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

final class ExpansionObstacles {
    record ObjectInPath(String description, Set<BlockPos> cells) {}
    record Row(String description, boolean entity, int count) {}

    record Snapshot(Map<BlockPos, Block> blocks, Map<UUID, ObjectInPath> entities) {
        boolean empty() {
            return blocks.isEmpty() && entities.isEmpty();
        }

        boolean hasNewObstacles(Snapshot approved) {
            return !approved.blocks.entrySet().containsAll(blocks.entrySet())
                    || !approved.entities.keySet().containsAll(entities.keySet());
        }

        int occupiedPositions() {
            Set<BlockPos> occupied = new HashSet<>(blocks.keySet());
            entities.values().forEach(entity -> occupied.addAll(entity.cells()));
            return occupied.size();
        }

        List<Row> rows() {
            Map<String, Integer> blockCounts = new HashMap<>();
            Map<String, Integer> entityCounts = new HashMap<>();
            blocks.values().forEach(block -> blockCounts.merge(block.getDescriptionId(), 1, Integer::sum));
            entities.values().forEach(entity -> entityCounts.merge(entity.description(), 1, Integer::sum));
            return java.util.stream.Stream.concat(
                    blockCounts.entrySet().stream().map(entry -> new Row(entry.getKey(), false, entry.getValue())),
                    entityCounts.entrySet().stream().map(entry -> new Row(entry.getKey(), true, entry.getValue())))
                    .sorted(Comparator.comparing(Row::entity)
                            .thenComparing(Comparator.comparingInt(Row::count).reversed())
                            .thenComparing(Row::description))
                    .toList();
        }
    }

    private ExpansionObstacles() {}

    static Snapshot inspect(ServerLevel world, IslandData.Island island, IslandData.Job job) {
        if (island.level == 0) return new Snapshot(Map.of(), Map.of());
        AABB area = buildArea(island, job.target);
        Map<UUID, ObjectInPath> entities = entitiesInPath(world, island, job, area, Entity::isAlive);
        for (var entry : job.scannedEntities.entrySet()) {
            var chunk = entry.getKey();
            if (world.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && world.areEntitiesLoaded(chunk.toLong())) continue;
            // Earlier scanned chunks may unload as the check advances. Keep their
            // last observation until authoritative entity data becomes available again.
            entry.getValue().forEach((id, entity) -> {
                if (entities.containsKey(id) || world.getEntity(id) != null) return;
                Set<BlockPos> openCells = new HashSet<>(entity.cells());
                openCells.removeAll(job.obstacles.keySet());
                if (!openCells.isEmpty()) entities.put(id, new ObjectInPath(entity.description(), Set.copyOf(openCells)));
            });
        }
        return new Snapshot(Map.copyOf(job.obstacles), Map.copyOf(entities));
    }

    static void scanChunk(ServerLevel world, IslandData.Island island, IslandData.Job job, ChunkPos chunk) {
        if (job.scannedEntities.containsKey(chunk)) return;
        AABB area = buildArea(island, job.target);
        var chunkArea = new AABB(chunk.getMinBlockX(), area.minY, chunk.getMinBlockZ(),
                chunk.getMaxBlockX() + 1, area.maxY, chunk.getMaxBlockZ() + 1);
        job.scannedEntities.put(chunk, entitiesInPath(world, island, job, area.intersect(chunkArea),
                entity -> entity.isAlive() && entity.chunkPosition().equals(chunk)));
    }

    private static AABB buildArea(IslandData.Island island, int target) {
        BlockPos center = island.address.core();
        int size = IslandShape.diameter(target);
        BlockPos min = center.offset(IslandShape.min(size), 1 - IslandShape.HEIGHT, IslandShape.min(size));
        BlockPos max = center.offset(IslandShape.max(size), 0, IslandShape.max(size));
        return new AABB(min, max.offset(1, 1, 1));
    }

    private static Map<UUID, ObjectInPath> entitiesInPath(ServerLevel world, IslandData.Island island, IslandData.Job job,
                                                         AABB area, Predicate<Entity> filter) {
        BlockPos center = island.address.core();
        AABB constructionArea = buildArea(island, job.target);
        Map<UUID, ObjectInPath> entities = new HashMap<>();
        for (Entity entity : world.getEntities((Entity) null, area, filter)) {
            AABB box = entity.getBoundingBox().intersect(constructionArea);
            Set<BlockPos> cells = new HashSet<>();
            for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                    Mth.ceil(box.maxX) - 1, Mth.ceil(box.maxY) - 1, Mth.ceil(box.maxZ) - 1)) {
                BlockPos offset = pos.subtract(center);
                if (box.intersects(new AABB(pos)) && !job.obstacles.containsKey(pos)
                        && (IslandShape.addsBlock(job.target, offset.getX(), offset.getY(), offset.getZ())
                        || IslandConstruction.ownsOldRim(island, offset))) {
                    cells.add(pos.immutable());
                }
            }
            if (!cells.isEmpty()) entities.put(entity.getUUID(),
                    new ObjectInPath(entity.getType().getDescriptionId(), Set.copyOf(cells)));
        }
        return entities;
    }

    static boolean intersectsEntity(ServerLevel world, BlockPos pos) {
        return !world.getEntities((Entity) null, new AABB(pos), Entity::isAlive).isEmpty();
    }
}
