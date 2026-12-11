package io.github.petrickfaria.skyisland;

record IslandCosts(int dirt, int bricks) {
    static IslandCosts forTarget(int target) {
        if (target < 1 || target > IslandShape.MAX_LEVEL) return new IslandCosts(0, 0);
        return new IslandCosts(100 + 50 * (target - 1), 25 * target);
    }
}
