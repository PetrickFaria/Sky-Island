package io.github.petrickfaria.skyisland;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class IslandShapeTest {
    record Position(int x, int y, int z) {}

    @Test
    void allLevelsMatchDocumentedDimensionsAndVanillaLevelCosts() {
        assertEquals(0, IslandShape.diameter(0));
        assertEquals(25, IslandShape.diameter(1));
        assertEquals(345, IslandShape.diameter(65));
        assertEquals(350, IslandShape.diameter(66));
        assertEquals(11, IslandShape.HEIGHT);
        assertEquals(2475, IntStream.rangeClosed(1, 66).map(IslandShape::xp).sum());
        for (int level = 1; level <= 66; level++) {
            assertEquals(level + 4, IslandShape.xp(level));
            if (level > 1) assertEquals(5, IslandShape.diameter(level) - IslandShape.diameter(level - 1));
        }
        assertThrows(IllegalArgumentException.class, () -> IslandShape.plan(67));
    }

    @Test
    void everyIntermediateDiskHasExactBoundsAndContainsThePreviousDisk() {
        for (int diameter = 25; diameter <= 350; diameter++) {
            int min = IslandShape.min(diameter);
            int max = IslandShape.max(diameter);
            assertEquals(diameter, max - min + 1);
            assertTrue(IslandShape.fits(diameter, 0, min));
            assertTrue(IslandShape.fits(diameter, 0, max));
            assertTrue(IslandShape.fits(diameter, min, 0));
            assertTrue(IslandShape.fits(diameter, max, 0));
            assertFalse(IslandShape.fits(diameter, min, min));
            for (int x = min; x <= max; x++) {
                boolean passedDisk = false;
                for (int z = min; z <= max; z++) {
                    boolean in = IslandShape.fits(diameter, x, z);
                    if (in && passedDisk) fail("Disconnected scan row at width " + diameter);
                    if (!in && z > 0) passedDisk = true;
                    if (diameter > 25 && IslandShape.fits(diameter - 1, x, z) && !in) {
                        fail("Previous disk lost a cell at width " + diameter);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 65, 66})
    void planProducesExactMaterialsAndMonotonicSteps(int target) {
        int old = IslandShape.diameter(target - 1);
        int size = IslandShape.diameter(target);
        Map<Position, IslandShape.Material> physical = new HashMap<>();
        Set<Integer> widths = new HashSet<>();
        int stage = 0;
        int previousWidth = old;
        int bricksPlaced = 0;
        int bricksRecovered = 0;
        int dirtPlaced = 0;
        for (IslandShape.Cell cell : IslandShape.plan(target)) {
            switch (cell.material()) {
                case DIRT, BRICKS -> {
                    assertEquals(0, stage, "new ground and base must precede the rims");
                    assertTrue(cell.diameter() >= previousWidth);
                    assertFalse(IslandShape.fits(old, cell.x(), cell.z()));
                    widths.add(cell.diameter());
                }
                case OLD_RIM -> {
                    assertTrue(stage <= 1, "old rim must precede new rim");
                    assertTrue(IslandShape.rim(old, cell.x(), cell.z()));
                    stage = 1;
                    bricksRecovered++;
                }
                case NEW_RIM -> {
                    assertTrue(old == 0 || stage > 0, "old rim was not visited");
                    stage = 2;
                }
            }
            if (cell.material() == IslandShape.Material.BRICKS || cell.material() == IslandShape.Material.NEW_RIM) bricksPlaced++;
            else dirtPlaced++;
            previousWidth = cell.diameter();
            assertNull(physical.put(new Position(cell.x(), cell.y(), cell.z()), cell.material()));
        }
        for (int width = old == 0 ? 25 : old + 1; width <= size; width++) assertTrue(widths.contains(width));
        int areaDelta = 0;
        int rimDelta = 0;
        for (int x = IslandShape.min(size); x <= IslandShape.max(size); x++) {
            for (int z = IslandShape.min(size); z <= IslandShape.max(size); z++) {
                if (!IslandShape.fits(size, x, z)) continue;
                boolean existed = IslandShape.fits(old, x, z);
                if (!existed) {
                    areaDelta++;
                    assertEquals(IslandShape.Material.BRICKS, physical.get(new Position(x, -10, z)));
                    for (int y = -9; y < 0; y++) {
                        assertEquals(IslandShape.Material.DIRT, physical.get(new Position(x, y, z)));
                    }
                }
                if (IslandShape.rim(size, x, z)) {
                    rimDelta++;
                    assertEquals(IslandShape.Material.NEW_RIM, physical.get(new Position(x, 0, z)));
                } else if (IslandShape.rim(old, x, z)) {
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
        assertFalse(IslandShape.overlaps(25, 25, 25, 0));
        assertTrue(IslandShape.overlaps(25, 25, 24, 0));
        assertFalse(IslandShape.overlaps(25, 25, 24, 24));
        assertFalse(IslandShape.overlaps(25, 30, 28, 0));
        assertFalse(IslandShape.overlaps(30, 25, 28, 0));
        assertTrue(IslandShape.overlaps(30, 30, 28, 0));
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
        assertEquals(new IslandCosts(3350, 1650), IslandCosts.forTarget(66));
        assertEquals(new IslandCosts(0, 0), IslandCosts.forTarget(67));

        for (int level = 2; level <= 66; level++) {
            var previous = IslandCosts.forTarget(level - 1);
            var current = IslandCosts.forTarget(level);
            assertEquals(50, current.dirt() - previous.dirt());
            assertEquals(25, current.bricks() - previous.bricks());
        }
        assertTrue(IslandShape.plan(4).stream().filter(cell -> cell.material() == IslandShape.Material.DIRT).count() > 250);
    }

}
