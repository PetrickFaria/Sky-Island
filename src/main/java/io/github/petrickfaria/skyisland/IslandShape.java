package io.github.petrickfaria.skyisland;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class IslandShape {
    static final int HEIGHT = 11;
    static final int MAX_LEVEL = 37;
    static final int MAX_RADIUS = diameter(MAX_LEVEL) / 2;
    static final int XP_COST = 5;

    // Keep the exact coordinate-to-bit mapping used by existing worlds.
    private static final int SAVED_GRID_RADIUS = 175;
    private static final int SAVED_GRID_WIDTH = 2 * SAVED_GRID_RADIUS + 1;
    private static final Map<Plan, List<Cell>> PLANS = new LinkedHashMap<>(8, 0.75f, true);

    enum Material { DIRT, BRICKS, OLD_RIM, NEW_RIM }
    enum Layout { LEGACY, CENTERED, OUTER_RIM, HALF_BLOCK, THIN_RIM }
    static final Layout CURRENT_LAYOUT = Layout.THIN_RIM;

    record Cell(int x, int y, int z, Material material, int diameter) {
        int rimIndex() {
            int radius = Math.max(Math.abs(x), Math.abs(z));
            if (radius <= SAVED_GRID_RADIUS) return (x + SAVED_GRID_RADIUS) * SAVED_GRID_WIDTH + z + SAVED_GRID_RADIUS;
            // Append each square perimeter in the order already used at radius 176.
            int width = 2 * radius + 1;
            int previousWidth = width - 2;
            int offset = previousWidth * previousWidth;
            if (x == -radius) return offset + z + radius;
            if (x == radius) return offset + width + z + radius;
            return offset + 2 * width + (z == radius ? previousWidth : 0) + x + radius - 1;
        }
    }

    record Footprint(int diameter, Layout layout) {
        int min() { return -diameter / 2; }
        int max() { return (diameter - 1) / 2; }

        boolean fits(int x, int z) {
            if (diameter <= 0 || x < min() || x > max() || z < min() || z > max()) return false;
            if (layout != Layout.LEGACY) return insideDisk(x, z, max());

            // Reproduce the old symmetric odd and offset even disks, including
            // the extra diagonal cells held by the old territory.
            if ((diameter & 1) != 0) return legacyDisk(diameter, x, z);
            int dx = 2 * x + 1;
            int dz = 2 * z + 1;
            return legacyDisk(diameter - 1, x, z)
                    || (dx * dx + dz * dz <= diameter * diameter && legacyDisk(diameter + 1, x, z));
        }

        boolean rim(int x, int z) {
            if (!fits(x, z)) return false;
            if (layout == Layout.THIN_RIM) {
                int minor = Math.min(Math.abs(x), Math.abs(z));
                int major = Math.max(Math.abs(x), Math.abs(z));
                // Trace the outermost cell per row of one octant, then reflect it.
                // At the diagonal, omit the corner if both steps already meet across it.
                return !fits(minor, major + 1) && (minor != major || fits(minor - 1, major + 1));
            }
            if (layout == Layout.OUTER_RIM || layout == Layout.HALF_BLOCK) {
                return !insideDisk(x, z, max() - 1);
            }
            return !fits(x - 1, z) || !fits(x + 1, z) || !fits(x, z - 1) || !fits(x, z + 1);
        }

        // A nonempty row contains z=0 and is contiguous, including in the
        // offset legacy layout. Find either end without visiting its interior.
        int rowEdge(int x, int sign) {
            int inside = 0;
            int outside = (sign < 0 ? -min() : max()) + 1;
            while (outside - inside > 1) {
                int middle = (outside + inside) / 2;
                if (fits(x, sign * middle)) inside = middle;
                else outside = middle;
            }
            return sign * inside;
        }

        private boolean insideDisk(int x, int z, int radius) {
            // With integer block centers, floor((radius + 0.5)^2) is radius^2 + radius.
            int threshold = radius * radius + (layout == Layout.HALF_BLOCK || layout == Layout.THIN_RIM ? radius : 0);
            return x * x + z * z <= threshold;
        }
    }

    record Plan(Footprint source, Footprint target) {
        boolean addsBlock(int x, int y, int z) {
            if (y < 1 - HEIGHT || y > 0 || (x == 0 && y == 0 && z == 0)) return false;
            return target.fits(x, z) && (!source.fits(x, z) || (y == 0 && target.rim(x, z)));
        }

        List<Cell> cells() {
            if (large()) return createPlan(this);
            synchronized (PLANS) {
                List<Cell> cells = PLANS.computeIfAbsent(this, IslandShape::createPlan);
                if (PLANS.size() > 8) PLANS.remove(PLANS.keySet().iterator().next());
                return cells;
            }
        }

        boolean large() {
            return target.diameter() - source.diameter() > 40;
        }
    }

    private IslandShape() {}

    static int diameter(int level) { return level == 0 ? 0 : 2 * (15 + 5 * (level - 1) + 1) + 1; }

    static Footprint footprint(int level) {
        return footprint(level, CURRENT_LAYOUT);
    }

    static Footprint footprint(int level, Layout layout) {
        if (level == 0) return new Footprint(0, CURRENT_LAYOUT);
        int width = switch (layout) {
            case LEGACY -> 20 + 5 * level;
            case CENTERED -> 21 + 10 * level;
            case OUTER_RIM, HALF_BLOCK, THIN_RIM -> diameter(level);
        };
        return new Footprint(width, layout);
    }

    private static boolean legacyDisk(int diameter, int x, int z) {
        return 4 * (x * x + z * z) <= diameter * diameter;
    }

    static boolean overlaps(Footprint first, Footprint second, int dx, int dz) {
        if (first.diameter() == 0 || second.diameter() == 0
                || Math.abs((long) dx) > 2 * MAX_RADIUS || Math.abs((long) dz) > 2 * MAX_RADIUS) return false;
        int xMin = Math.max(first.min(), dx + second.min());
        int xMax = Math.min(first.max(), dx + second.max());
        int zMin = Math.max(first.min(), dz + second.min());
        int zMax = Math.min(first.max(), dz + second.max());
        if (zMin > zMax) return false;
        for (int x = xMin; x <= xMax; x++) {
            int otherX = x - dx;
            if (!first.fits(x, 0) || !second.fits(otherX, 0)) continue;
            if (first.rowEdge(x, -1) <= dz + second.rowEdge(otherX, 1)
                    && dz + second.rowEdge(otherX, -1) <= first.rowEdge(x, 1)) return true;
        }
        return false;
    }

    static Plan plan(Footprint source, int targetLevel, Layout layout) {
        if (targetLevel < 1 || targetLevel > (layout == Layout.LEGACY ? 66 : MAX_LEVEL)) {
            throw new IllegalArgumentException("Invalid target level");
        }
        return new Plan(source, footprint(targetLevel, layout));
    }

    static List<Cell> plan(int targetLevel) {
        return plan(footprint(targetLevel - 1), targetLevel, CURRENT_LAYOUT).cells();
    }

    private static List<Cell> createPlan(Plan plan) {
        Footprint previous = plan.source();
        Footprint target = plan.target();
        boolean legacy = target.layout() == Layout.LEGACY;
        int first = previous.diameter() == 0 ? target.diameter()
                : legacy ? previous.diameter() + 1 : 2 * (previous.diameter() / 2 + 1) + 1;
        List<Cell> cells = new ArrayList<>();
        for (int width = first; width <= target.diameter(); width += legacy ? 1 : 2) {
            Footprint step = new Footprint(width, target.layout());
            List<Cell> ring = new ArrayList<>();
            for (int x = step.min(); x <= step.max(); x++) {
                if (!step.fits(x, 0)) continue;
                int left = step.rowEdge(x, -1);
                int right = step.rowEdge(x, 1);
                if (previous.fits(x, 0)) {
                    appendRow(ring, target, width, x, left, Math.min(right, previous.rowEdge(x, -1) - 1));
                    left = Math.max(left, previous.rowEdge(x, 1) + 1);
                }
                appendRow(ring, target, width, x, left, right);
            }
            appendByChunk(cells, ring);
            previous = step;
        }
        appendRim(cells, plan.source(), target.diameter(), Material.OLD_RIM);
        appendRim(cells, target, target.diameter(), Material.NEW_RIM);
        return List.copyOf(cells);
    }

    private static void appendRow(List<Cell> ring, Footprint target, int width, int x, int left, int right) {
        for (int z = left; z <= right; z++) {
            ring.add(new Cell(x, -10, z, Material.BRICKS, width));
            for (int y = -9; y < 0; y++) ring.add(new Cell(x, y, z, Material.DIRT, width));
            if ((x != 0 || z != 0) && !target.rim(x, z)) ring.add(new Cell(x, 0, z, Material.DIRT, width));
        }
    }

    private static void appendRim(List<Cell> cells, Footprint footprint, int target, Material material) {
        if (footprint.diameter() == 0) return;
        List<Cell> ring = new ArrayList<>();
        for (int x = footprint.min(); x <= footprint.max(); x++) {
            for (int z = footprint.min(); z <= footprint.max(); z++) {
                if (footprint.rim(x, z)) ring.add(new Cell(x, 0, z, material, target));
            }
        }
        appendByChunk(cells, ring);
    }

    private static void appendByChunk(List<Cell> cells, List<Cell> batch) {
        batch.sort(Comparator.comparingInt((Cell cell) -> cell.x() >> 4).thenComparingInt(cell -> cell.z() >> 4));
        cells.addAll(batch);
    }
}
