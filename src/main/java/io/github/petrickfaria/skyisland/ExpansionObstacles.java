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
    record ScannedEntity(ChunkPos chunk, ObjectInPath obstacle) {}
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
        AABB area = buildArea(island, job.plan.target());
        Map<UUID, ObjectInPath> entities = entitiesInPath(world, island, job, area, Entity::isAlive);
        job.scannedEntities.forEach((id, observation) -> {
            ChunkPos chunk = observation.chunk();
            if (world.areEntitiesLoaded(chunk.toLong()) || entities.containsKey(id) || world.getEntity(id) != null) return;
            entities.put(id, observation.obstacle());
        });
        entities.replaceAll((id, entity) -> openCells(entity, job.obstacles));
        entities.values().removeIf(java.util.Objects::isNull);
        return new Snapshot(Map.copyOf(job.obstacles), Map.copyOf(entities));
    }

    private static ObjectInPath openCells(ObjectInPath entity, Map<BlockPos, Block> obstacles) {
        if (entity.cells().stream().noneMatch(obstacles::containsKey)) return entity;
        Set<BlockPos> open = new HashSet<>(entity.cells());
        open.removeAll(obstacles.keySet());
        return open.isEmpty() ? null : new ObjectInPath(entity.description(), Set.copyOf(open));
    }

    static void scanChunk(ServerLevel world, IslandData.Island island, IslandData.Job job, ChunkPos chunk) {
        AABB area = buildArea(island, job.plan.target());
        var chunkArea = new AABB(chunk.getMinBlockX(), area.minY, chunk.getMinBlockZ(),
                chunk.getMaxBlockX() + 1, area.maxY, chunk.getMaxBlockZ() + 1);
        entitiesInPath(world, island, job, area.intersect(chunkArea),
                entity -> entity.isAlive() && entity.chunkPosition().equals(chunk))
                .forEach((id, obstacle) -> job.scannedEntities.put(id, new ScannedEntity(chunk, obstacle)));
    }

    static void entityLeft(IslandData.Island island, IslandData.Job job, Entity entity) {
        UUID id = entity.getUUID();
        job.scannedEntities.remove(id);
        if (entity.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK) return;
        // Persist only the last position that will be saved with the unloading chunk.
        AABB area = buildArea(island, job.plan.target());
        if (!area.intersects(entity.getBoundingBox())) return;
        var obstacle = obstacleFor(island, job, entity, area);
        if (obstacle != null) job.scannedEntities.put(id, new ScannedEntity(entity.chunkPosition(), obstacle));
    }

    private static AABB buildArea(IslandData.Island island, IslandShape.Footprint target) {
        BlockPos center = island.address.core();
        BlockPos min = center.offset(target.min(), 1 - IslandShape.HEIGHT, target.min());
        BlockPos max = center.offset(target.max(), 0, target.max());
        return AABB.encapsulatingFullBlocks(min, max);
    }

    private static Map<UUID, ObjectInPath> entitiesInPath(ServerLevel world, IslandData.Island island, IslandData.Job job,
                                                         AABB area, Predicate<Entity> filter) {
        AABB constructionArea = buildArea(island, job.plan.target());
        Map<UUID, ObjectInPath> entities = new HashMap<>();
        for (Entity entity : world.getEntities((Entity) null, area, filter)) {
            var obstacle = obstacleFor(island, job, entity, constructionArea);
            if (obstacle != null) entities.put(entity.getUUID(), obstacle);
        }
        return entities;
    }

    private static ObjectInPath obstacleFor(IslandData.Island island, IslandData.Job job, Entity entity, AABB area) {
        AABB box = entity.getBoundingBox().intersect(area);
        Set<BlockPos> cells = new HashSet<>();
        BlockPos center = island.address.core();
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.ceil(box.maxX) - 1, Mth.ceil(box.maxY) - 1, Mth.ceil(box.maxZ) - 1)) {
            BlockPos offset = pos.subtract(center);
            if (box.intersects(new AABB(pos)) && (job.plan.addsBlock(offset.getX(), offset.getY(), offset.getZ())
                    || IslandConstruction.ownsOldRim(island, offset))) {
                cells.add(pos.immutable());
            }
        }
        return cells.isEmpty() ? null : new ObjectInPath(entity.getType().getDescriptionId(), Set.copyOf(cells));
    }

    static boolean intersectsEntity(ServerLevel world, BlockPos pos) {
        return !world.getEntities((Entity) null, new AABB(pos), Entity::isAlive).isEmpty();
    }
}
