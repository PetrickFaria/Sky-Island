package io.github.petrickfaria.skyisland;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AquaticSpawnScheduleTest {
    @Test
    void threeSeparatedAquaticPulsesFitInEachTerrestrialInterval() {
        var phases = IntStream.range(0, SkyIslandAmbientSpawns.INTERVAL)
                .filter(SkyIslandAquaticSpawns::isPulse).boxed().toList();
        assertEquals(List.of(0, 33, 66), phases);
    }
}
