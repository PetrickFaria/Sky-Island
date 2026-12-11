package io.github.petrickfaria.skyisland;

import net.minecraftforge.common.ForgeConfigSpec;

final class Settings {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.IntValue BLOCKS, INTERVAL, JOBS, CHUNKS;
    static final ForgeConfigSpec.BooleanValue HOPPERS, EFFECTS;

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
        SPEC = builder.build();
    }

    private Settings() {}
}
