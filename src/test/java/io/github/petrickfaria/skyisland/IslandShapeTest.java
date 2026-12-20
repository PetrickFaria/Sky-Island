package io.github.petrickfaria.skyisland;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.petrickfaria.skyisland.IslandShape.Layout.*;
import static org.junit.jupiter.api.Assertions.*;

class IslandShapeTest {
    record Position(int x, int y, int z) {}
    record SurfacePosition(int x, int z) {}

    @Test
    void allLevelsMatchDocumentedDimensionsAndExperienceCost() {
        assertEquals(0, IslandShape.diameter(0));
        assertEquals(33, IslandShape.diameter(1));
        assertEquals(43, IslandShape.diameter(2));
        assertEquals(343, IslandShape.diameter(32));
        assertEquals(353, IslandShape.diameter(33));
        assertEquals(363, IslandShape.diameter(34));
        assertEquals(373, IslandShape.diameter(35));
        assertEquals(383, IslandShape.diameter(36));
        assertEquals(393, IslandShape.diameter(37));
        assertEquals(37, IslandShape.MAX_LEVEL);
        assertEquals(196, IslandShape.MAX_RADIUS);
        assertEquals(11, IslandShape.HEIGHT);
        assertEquals(5, IslandShape.XP_COST);
        for (int level = 1; level <= IslandShape.MAX_LEVEL; level++) {
            assertEquals(33 + (level - 1) * 10, IslandShape.diameter(level));
            if (level > 1) assertEquals(10, IslandShape.diameter(level) - IslandShape.diameter(level - 1));
        }
        assertThrows(IllegalArgumentException.class, () -> IslandShape.plan(38));
    }

    @Test
    void intermediateDisksHaveExactSymmetricBoundsAndContainThePreviousDisk() {
        for (int radius = 16; radius <= IslandShape.MAX_RADIUS; radius++) {
            var disk = new IslandShape.Footprint(2 * radius + 1, THIN_RIM);
            var previous = new IslandShape.Footprint(2 * radius - 1, THIN_RIM);
            assertEquals(-radius, disk.min());
            assertEquals(radius, disk.max());
            for (int cap = -4; cap <= 4; cap++) {
                assertTrue(disk.rim(cap, -radius) && disk.rim(cap, radius));
                assertTrue(disk.rim(-radius, cap) && disk.rim(radius, cap));
            }
            assertFalse(disk.fits(0, radius + 1));
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    int distance = 4 * (x * x + z * z);
                    boolean centered = distance <= (2 * radius + 1) * (2 * radius + 1);
                    if (centered != disk.fits(x, z) || previous.fits(x, z) && !centered) {
                        fail("Wrong cell at " + x + ", " + z + " for radius " + radius);
                    }
                    if (disk.rim(x, z)) {
                        int neighbors = (disk.fits(x - 1, z) ? 1 : 0) + (disk.fits(x + 1, z) ? 1 : 0)
                                + (disk.fits(x, z - 1) ? 1 : 0) + (disk.fits(x, z + 1) ? 1 : 0);
                        assertTrue(neighbors >= 2, "single-block protrusion at the outer edge");
                    }
                }
            }
        }
    }

    @Test
    void eachContourIsOneSymmetricCycleWithExactlyTwoNeighborsPerBrick() {
        for (int radius = 16; radius <= IslandShape.MAX_RADIUS; radius++) {
            var disk = new IslandShape.Footprint(2 * radius + 1, THIN_RIM);
            var old = new IslandShape.Footprint(disk.diameter(), HALF_BLOCK);
            int brickCount = 0;
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (!disk.rim(x, z)) continue;
                    brickCount++;
                    assertTrue(old.rim(x, z));
                    assertTrue(disk.rim(z, x) && disk.rim(-x, z) && disk.rim(x, -z));
                }
            }
            var first = new SurfacePosition(radius, 0);
            var visited = new HashSet<SurfacePosition>();
            var frontier = new ArrayDeque<SurfacePosition>();
            visited.add(first);
            frontier.add(first);
            while (!frontier.isEmpty()) {
                var point = frontier.removeFirst();
                int neighbors = 0;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if ((dx == 0 && dz == 0) || !disk.rim(point.x() + dx, point.z() + dz)) continue;
                        neighbors++;
                        var neighbor = new SurfacePosition(point.x() + dx, point.z() + dz);
                        if (visited.add(neighbor)) frontier.addLast(neighbor);
                    }
                }
                assertEquals(2, neighbors, "corner must meet two bricks without a face filler");
            }
            assertEquals(brickCount, visited.size(), "all rim blocks must belong to the same cycle");
            if (radius == 16) assertEquals(92, brickCount);
        }
    }

    @Test
    void starterHasBroadCardinalEdgesAndBalancedSteps() {
        var starter = IslandShape.footprint(1);
        int[] widths = IntStream.rangeClosed(-16, 0).map(z ->
                (int) IntStream.rangeClosed(-16, 16).filter(x -> starter.fits(x, z)).count()).toArray();
        assertArrayEquals(new int[]{9, 13, 17, 21, 23, 25, 27, 27, 29, 29, 31, 31, 33, 33, 33, 33, 33}, widths);
        assertTrue(starter.rim(4, 16) && starter.rim(5, 15));
        assertTrue(starter.fits(4, 15) && !starter.rim(4, 15));
        assertTrue(starter.rim(11, 12) && starter.rim(12, 11));
        assertTrue(starter.fits(11, 11) && !starter.rim(11, 11));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 32, 33, 34, 35, 36, 37})
    void planProducesExactMaterialsAndMonotonicSteps(int target) {
        var old = IslandShape.footprint(target - 1);
        var targetDisk = IslandShape.footprint(target);
        int size = targetDisk.diameter();
        Map<Position, IslandShape.Material> physical = new HashMap<>();
        Set<Integer> widths = new HashSet<>();
        int stage = 0;
        int previousWidth = old.diameter();
        int bricksPlaced = 0;
        int bricksRecovered = 0;
        int dirtPlaced = 0;
        for (IslandShape.Cell cell : IslandShape.plan(target)) {
            switch (cell.material()) {
                case DIRT, BRICKS -> {
                    assertEquals(0, stage, "new ground and base must precede the rims");
                    assertTrue(cell.diameter() >= previousWidth);
                    assertFalse(old.fits(cell.x(), cell.z()));
                    widths.add(cell.diameter());
                }
                case OLD_RIM -> {
                    assertTrue(stage <= 1, "old rim must precede new rim");
                    assertTrue(old.rim(cell.x(), cell.z()));
                    stage = 1;
                    bricksRecovered++;
                }
                case NEW_RIM -> {
                    assertTrue(old.diameter() == 0 || stage > 0, "old rim was not visited");
                    stage = 2;
                }
            }
            if (cell.material() == IslandShape.Material.BRICKS || cell.material() == IslandShape.Material.NEW_RIM) bricksPlaced++;
            else dirtPlaced++;
            previousWidth = cell.diameter();
            assertNull(physical.put(new Position(cell.x(), cell.y(), cell.z()), cell.material()));
        }
        for (int width = old.diameter() == 0 ? 33 : old.diameter() + 2; width <= size; width += 2) assertTrue(widths.contains(width));
        int areaDelta = 0;
        int rimDelta = 0;
        for (int x = targetDisk.min(); x <= targetDisk.max(); x++) {
            for (int z = targetDisk.min(); z <= targetDisk.max(); z++) {
                if (!targetDisk.fits(x, z)) continue;
                boolean existed = old.fits(x, z);
                if (!existed) {
                    areaDelta++;
                    assertEquals(IslandShape.Material.BRICKS, physical.get(new Position(x, -10, z)));
                    for (int y = -9; y < 0; y++) {
                        assertEquals(IslandShape.Material.DIRT, physical.get(new Position(x, y, z)));
                    }
                }
                if (targetDisk.rim(x, z)) {
                    rimDelta++;
                    assertEquals(IslandShape.Material.NEW_RIM, physical.get(new Position(x, 0, z)));
                } else if (old.rim(x, z)) {
                    rimDelta--;
                    assertEquals(IslandShape.Material.OLD_RIM, physical.get(new Position(x, 0, z)));
                } else if (!existed && (x != 0 || z != 0)) {
                    assertEquals(IslandShape.Material.DIRT, physical.get(new Position(x, 0, z)));
                }
            }
        }
        assertEquals(areaDelta + rimDelta, bricksPlaced - bricksRecovered);
        assertEquals(10 * areaDelta - rimDelta - (target == 1 ? 1 : 0), dirtPlaced);
        assertNull(physical.get(new Position(0, 0, 0)));
    }

    @Test
    void territoryUsesActualDisksAndCanTouchBoundsWithoutOverlapping() {
        var first = IslandShape.footprint(1);
        var second = IslandShape.footprint(2);
        var legacy = IslandShape.footprint(2, LEGACY);
        var max = IslandShape.footprint(37);
        assertFalse(IslandShape.overlaps(first, first, 33, 0));
        assertTrue(IslandShape.overlaps(first, first, 32, 0));
        assertTrue(IslandShape.overlaps(first, first, 32, 8));
        assertFalse(IslandShape.overlaps(first, first, 32, 9));
        var previous = IslandShape.footprint(1, OUTER_RIM);
        assertFalse(IslandShape.overlaps(previous, previous, 32, 8));
        assertFalse(IslandShape.overlaps(first, first, 30, 30));
        assertTrue(IslandShape.overlaps(first, second, 37, 0));
        assertFalse(IslandShape.overlaps(first, second, 38, 0));
        assertTrue(IslandShape.overlaps(second, second, 38, 0));
        assertTrue(IslandShape.overlaps(second, legacy, 36, 0));
        assertFalse(IslandShape.overlaps(legacy, second, 36, 0));
        assertTrue(IslandShape.overlaps(max, max, 392, 0));
        assertFalse(IslandShape.overlaps(max, max, 393, 0));
    }

    @Test
    void migrationBuildsOutsideTheExactLegacyFootprintAndRetainsRimIndices() {
        var old = IslandShape.footprint(2, LEGACY);
        assertEquals(-15, old.min());
        assertEquals(14, old.max());
        assertTrue(old.fits(-15, 0));
        assertFalse(old.fits(15, 0));

        var plan = IslandShape.plan(old, 3, THIN_RIM);
        assertEquals(53, plan.target().diameter());
        assertEquals(Set.of(33, 35, 37, 39, 41, 43, 45, 47, 49, 51, 53),
                plan.cells().stream().map(IslandShape.Cell::diameter).collect(Collectors.toSet()));
        for (var cell : plan.cells()) {
            if (cell.material() != IslandShape.Material.OLD_RIM) assertFalse(old.fits(cell.x(), cell.z()));
        }
    }

    @Test
    void rimIndicesExtendTheSavedGridWithoutMovingAnyBits() {
        var indices = new HashSet<Integer>();
        for (int x = -196; x <= 196; x++) {
            for (int z = -196; z <= 196; z++) {
                int index = new IslandShape.Cell(x, 0, z, IslandShape.Material.NEW_RIM, 393).rimIndex();
                assertTrue(indices.add(index));
                if (Math.abs(x) <= 175 && Math.abs(z) <= 175) assertEquals((x + 175) * 351 + z + 175, index);
                else if (x == -176 && Math.abs(z) <= 176) assertEquals(351 * 351 + z + 176, index);
                else if (x == 176 && Math.abs(z) <= 176) assertEquals(351 * 351 + 353 + z + 176, index);
                else if (z == -176 && Math.abs(x) <= 175) assertEquals(351 * 351 + 706 + x + 175, index);
                else if (z == 176 && Math.abs(x) <= 175) assertEquals(351 * 351 + 1057 + x + 175, index);
                else assertTrue(index >= 353 * 353);
            }
        }
        assertEquals(393 * 393 - 1, indices.stream().mapToInt(Integer::intValue).max().orElseThrow());
    }

    @Test
    void materialRequirementsUseFullWidthIntegersAndClampOverstock() {
        assertEquals(50_000, new IslandCoreEntity.Supply(50_000, 0).remaining());
        assertEquals(17_232, new IslandCoreEntity.Supply(50_000, 32_768).remaining());
        assertEquals(1, new IslandCoreEntity.Supply(50_000, 49_999).remaining());
        assertEquals(0, new IslandCoreEntity.Supply(50_000, 50_000).remaining());
        assertEquals(0, new IslandCoreEntity.Supply(50_000, Integer.MAX_VALUE).remaining());
    }

    @Test
    void economicCostIsFixedForAllTargets() {
        assertEquals(new IslandCosts(100, 25), IslandCosts.forTarget(1));
        assertEquals(new IslandCosts(150, 50), IslandCosts.forTarget(2));
        assertEquals(new IslandCosts(200, 75), IslandCosts.forTarget(3));
        assertEquals(new IslandCosts(250, 100), IslandCosts.forTarget(4));
        assertEquals(new IslandCosts(1700, 825), IslandCosts.forTarget(33));
        assertEquals(new IslandCosts(1750, 850), IslandCosts.forTarget(34));
        assertEquals(new IslandCosts(1800, 875), IslandCosts.forTarget(35));
        assertEquals(new IslandCosts(1850, 900), IslandCosts.forTarget(36));
        assertEquals(new IslandCosts(1900, 925), IslandCosts.forTarget(37));
        assertEquals(new IslandCosts(0, 0), IslandCosts.forTarget(38));

        for (int level = 2; level <= IslandShape.MAX_LEVEL; level++) {
            var previous = IslandCosts.forTarget(level - 1);
            var current = IslandCosts.forTarget(level);
            assertEquals(50, current.dirt() - previous.dirt());
            assertEquals(25, current.bricks() - previous.bricks());
        }
        assertTrue(IslandShape.plan(4).stream().filter(cell -> cell.material() == IslandShape.Material.DIRT).count() > 250);
    }

}
