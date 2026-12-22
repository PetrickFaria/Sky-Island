package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.IslandScreen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MenuScreens.class)
abstract class MenuScreensMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void skyisland$registerCoreScreen(
            WritableRegistry<MenuScreens.ScreenConstructor<?, ?>> registry, CallbackInfo ci) {
        IslandScreen.register(registry);
    }
}
