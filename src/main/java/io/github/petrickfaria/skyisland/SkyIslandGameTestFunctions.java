package io.github.petrickfaria.skyisland;

import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.ForgeGameTestHooks;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = SkyIsland.ID)
public final class SkyIslandGameTestFunctions {
    private SkyIslandGameTestFunctions() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            for (Class<?> suite : new Class<?>[] {IslandGameTests.class, BiomeGameTests.class}) {
                ForgeGameTestHooks.gatherTests(suite, null).forEach((id, test) -> registry.register(id, test.function()));
            }
        });
    }
}
