package io.github.petrickfaria.skyisland;

import net.minecraftforge.common.ForgeConfigSpec;

final class Settings {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.IntValue BLOCKS, INTERVAL, JOBS, CHUNKS;
    static final ForgeConfigSpec.BooleanValue HOPPERS, EFFECTS, AMBIENT_SPAWN_DIAGNOSTICS;
    static final ForgeConfigSpec.DoubleValue SLIME_BASE_SPAWN_PROBABILITY;
    static final ForgeConfigSpec.IntValue SLIME_MIN_GROUP_SIZE, SLIME_MAX_GROUP_SIZE, SLIME_MIN_DISTANCE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("storage");
        HOPPERS = builder.define("hopperInsertion", true);
        builder.pop().push("construction");
        BLOCKS = builder.comment("Global block budget per construction tick.")
                .defineInRange("blocksPerTick", 192, 1, 4096);
        INTERVAL = builder.defineInRange("tickInterval", 1, 1, 1200);
        JOBS = builder.defineInRange("simultaneousJobs", 4, 1, 32);
        CHUNKS = builder.comment("Global limit on new chunk requests per construction tick.")
                .defineInRange("chunkRequestsPerTick", 2, 1, 8);
        EFFECTS = builder.define("visualEffects", true);
        builder.pop().push("naturalSlimes");
        SLIME_BASE_SPAWN_PROBABILITY = builder.comment(
                "Base chance for a slime group per environmental spawn pulse. The effective chance is twice this value, capped at 100%.")
                .defineInRange("probability", 0.25, 0.0, 1.0);
        SLIME_MIN_GROUP_SIZE = builder.comment("Minimum group size. Capped at maxGroupSize.")
                .defineInRange("minGroupSize", 1, 1, 2);
        SLIME_MAX_GROUP_SIZE = builder.defineInRange("maxGroupSize", 2, 1, 2);
        SLIME_MIN_DISTANCE = builder.comment("Minimum distance in blocks from the closest player for natural Sky Island slimes.")
                .defineInRange("minimumPlayerDistance", 8, 0, 128);
        builder.pop().push("diagnostics");
        AMBIENT_SPAWN_DIAGNOSTICS = builder.comment("Log ambient spawning decisions per pulse and player. Disabled by default.")
                .define("ambientSpawns", false);
        SPEC = builder.build();
    }

    private Settings() {}
}
