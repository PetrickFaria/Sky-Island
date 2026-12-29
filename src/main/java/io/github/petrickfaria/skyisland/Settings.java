package io.github.petrickfaria.skyisland;

import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

final class Settings {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue BLOCKS, INTERVAL, JOBS, CHUNKS;
    static final ModConfigSpec.BooleanValue HOPPERS, EFFECTS, AMBIENT_SPAWN_DIAGNOSTICS;
    static final ModConfigSpec.DoubleValue SLIME_BASE_SPAWN_PROBABILITY, DROWNED_SPAWN_PROBABILITY;
    static final ModConfigSpec.IntValue SLIME_MIN_GROUP_SIZE, SLIME_MAX_GROUP_SIZE, SLIME_MIN_DISTANCE;
    static final ModConfigSpec.IntValue DROWNED_LOCAL_LIMIT, DROWNED_MIN_DISTANCE, DROWNED_MAX_DISTANCE;
    static final ModConfigSpec.ConfigValue<List<? extends String>> SLIME_VARIANTS, DROWNED_VARIANTS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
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
        SLIME_VARIANTS = builder.comment("Optional entity IDs and spawn weights in the form mod:entity=weight (0 to disable).")
                .defineListAllowEmpty("variants", List.of(), () -> "minecraft:slime=100", SpawnFamilies::validOverride);
        builder.pop().push("naturalDrowned");
        DROWNED_SPAWN_PROBABILITY = builder.comment(
                "Chance per aquatic spawn pulse, in any daylight phase. There are 30 pulses per 100 ticks.")
                .defineInRange("probability", 0.20, 0.0, 1.0);
        DROWNED_LOCAL_LIMIT = builder.comment("Base nearby drowned limit. The effective limit is ten times this value, up to 144.")
                .defineInRange("localLimit", 3, 1, SkyIslandAquaticSpawns.BASE_LOCAL_LIMIT_MAX);
        DROWNED_MIN_DISTANCE = builder.comment("Minimum 3D distance from every eligible player.")
                .defineInRange("minimumPlayerDistance", 12, 1, 127);
        DROWNED_MAX_DISTANCE = builder.comment("Maximum 3D distance from the player. Must exceed the minimum distance.")
                .defineInRange("maximumSearchDistance", 96, 2, 128);
        DROWNED_VARIANTS = builder.comment("Optional entity IDs and spawn weights in the form mod:entity=weight (0 to disable).")
                .defineListAllowEmpty("variants", List.of(), () -> "minecraft:drowned=100", SpawnFamilies::validOverride);
        builder.pop().push("diagnostics");
        AMBIENT_SPAWN_DIAGNOSTICS = builder.comment("Log ambient spawning decisions per pulse and player. Disabled by default.")
                .define("ambientSpawns", false);
        SPEC = builder.build();
    }

    private Settings() {}
}
