package io.github.petrickfaria.skyisland;

import com.mojang.logging.LogUtils;
import java.util.EnumMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

final class SpawnDiagnostics {
    enum Rejection {
        PROBABILITY, POPULATION, DISTANCE, CHUNK, BOUNDS, BIOME, SURFACE, LIGHT, SKY, PHASE,
        VANILLA_PLACEMENT, SPAWN_PLACEMENT, COLLISION, CREATION, FORGE_CHECK_SPAWN, MOB_RULE,
        OBSTRUCTION, FINAL_COLLISION, JOIN_REJECTED
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private final EnumMap<Rejection, Integer> rejections = new EnumMap<>(Rejection.class);
    int columns, positions, creationAttempts, joinAttempts, births, forgeFinalizations;
    double roll;
    int population;
    String species = "none";

    static void pulse(ServerLevel world, String status, int eligible) {
        LOGGER.info("Ambient spawn pulse world={} dimensionType={} difficulty={} time={} phase={} eligible={}/{} status={}",
                world.dimension().identifier(), world.dimensionTypeRegistration().getRegisteredName(), world.getDifficulty(),
                world.getOverworldClockTime(), SkyIslandSpawning.isSlimeDay(world) ? "day" : "night",
                eligible, world.players().size(), status);
    }

    void log(ServerLevel world, ServerPlayer player, double probability) {
        LOGGER.info("Ambient spawn player={} pos={} biome={} roll={} probability={} population={} species={} columns={} positions={} "
                        + "create={} join={} births={} forgeFinalizations={} rejected={}",
                player.getGameProfile().name(), player.blockPosition(),
                world.getBiome(player.blockPosition()).unwrapKey().map(key -> key.identifier().toString()).orElse("unregistered"),
                roll, probability, population, species, columns, positions, creationAttempts, joinAttempts, births,
                forgeFinalizations, rejections);
    }

    static boolean reject(SpawnDiagnostics diagnostics, Rejection reason) {
        if (diagnostics != null) diagnostics.rejections.merge(reason, 1, Integer::sum);
        return false;
    }
}
