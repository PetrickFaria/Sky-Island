package io.github.petrickfaria.skyisland;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class IslandShape {
    static final int HEIGHT = 11;
    static final int MAX_LEVEL = 66;
    private static final int MAX_DIAMETER = diameter(MAX_LEVEL);
    private static final int RIM_OFFSET = MAX_DIAMETER / 2;
    private static final int RIM_STRIDE = MAX_DIAMETER + 1;
    private static final Map<Integer, List<Cell>> PLANS = new LinkedHashMap<>(8, 0.75f, true);

    enum Material { DIRT, BRICKS, OLD_RIM, NEW_RIM }
    record Cell(int x, int y, int z, Material material, int diameter) {
        int rimIndex() { return (x + RIM_OFFSET) * RIM_STRIDE + z + RIM_OFFSET; }
    }

    private IslandShape() {}

    static int diameter(int level) { return level == 0 ? 0 : 20 + 5 * level; }
    static int xp(int target) { return target + 4; }
    static int min(int diameter) { return -diameter / 2; }
    static int max(int diameter) { return (diameter - 1) / 2; }
    static boolean fits(int diameter, int x, int z) {
        if (diameter <= 0 || x < min(diameter) || x > max(diameter)
                || z < min(diameter) || z > max(diameter)) return false;
        if ((diameter & 1) != 0) return centeredDisk(diameter, x, z);

        // The half-block shift in both axes can otherwise lose cells between adjacent
        // diameters. Clamp the even disk between the surrounding concentric odd disks.
        int dx = 2 * x + 1;
        int dz = 2 * z + 1;
        return centeredDisk(diameter - 1, x, z)
                || (dx * dx + dz * dz <= diameter * diameter && centeredDisk(diameter + 1, x, z));
    }

    private static boolean centeredDisk(int diameter, int x, int z) {
        return 4 * (x * x + z * z) <= diameter * diameter;
    }

    static boolean rim(int diameter, int x, int z) {
        return fits(diameter, x, z) && (!fits(diameter, x - 1, z) || !fits(diameter, x + 1, z)
                || !fits(diameter, x, z - 1) || !fits(diameter, x, z + 1));
    }

    static boolean addsBlock(int target, int x, int y, int z) {
        if (y < 1 - HEIGHT || y > 0 || (x == 0 && y == 0 && z == 0)) return false;
        int size = diameter(target);
        return fits(size, x, z) && (!fits(diameter(target - 1), x, z) || (y == 0 && rim(size, x, z)));
    }

    static boolean overlaps(int first, int second, int dx, int dz) {
        if (Math.abs((long) dx) > MAX_DIAMETER || Math.abs((long) dz) > MAX_DIAMETER) return false;
        int xMin = Math.max(min(first), dx + min(second));
        int xMax = Math.min(max(first), dx + max(second));
        int zMin = Math.max(min(first), dz + min(second));
        int zMax = Math.min(max(first), dz + max(second));
        for (int x = xMin; x <= xMax; x++) {
            for (int z = zMin; z <= zMax; z++) {
                if (fits(first, x, z) && fits(second, x - dx, z - dz)) return true;
            }
        }
        return false;
    }

    static List<Cell> plan(int target) {
        if (target < 1 || target > MAX_LEVEL) throw new IllegalArgumentException("Invalid target level");
        synchronized (PLANS) {
            List<Cell> plan = PLANS.computeIfAbsent(target, IslandShape::createPlan);
            if (PLANS.size() > 8) PLANS.remove(PLANS.keySet().iterator().next());
            return plan;
        }
    }

    private static List<Cell> createPlan(int target) {
        int old = diameter(target - 1);
        int size = diameter(target);
        List<Cell> cells = new ArrayList<>();
        for (int step = old == 0 ? size : old + 1; step <= size; step++) {
            int previous = old == 0 ? 0 : step - 1;
            List<Cell> ring = new ArrayList<>();
            for (int x = min(step); x <= max(step); x++) {
                for (int z = min(step); z <= max(step); z++) {
                    if (!fits(step, x, z) || fits(previous, x, z)) continue;
                    ring.add(new Cell(x, -10, z, Material.BRICKS, step));
                    for (int y = -9; y < 0; y++) ring.add(new Cell(x, y, z, Material.DIRT, step));
                    if ((x != 0 || z != 0) && !rim(size, x, z)) {
                        ring.add(new Cell(x, 0, z, Material.DIRT, step));
                    }
                }
            }
            appendByChunk(cells, ring);
        }
        appendRim(cells, old, size, Material.OLD_RIM);
        appendRim(cells, size, size, Material.NEW_RIM);
        return List.copyOf(cells);
    }

    private static void appendRim(List<Cell> cells, int diameter, int target, Material material) {
        if (diameter == 0) return;
        List<Cell> ring = new ArrayList<>();
        for (int x = min(diameter); x <= max(diameter); x++) {
            for (int z = min(diameter); z <= max(diameter); z++) {
                if (rim(diameter, x, z)) ring.add(new Cell(x, 0, z, material, target));
            }
        }
        appendByChunk(cells, ring);
    }

    private static void appendByChunk(List<Cell> cells, List<Cell> batch) {
        batch.sort(Comparator.comparingInt((Cell cell) -> cell.x() >> 4).thenComparingInt(cell -> cell.z() >> 4));
        cells.addAll(batch);
    }
}
