package io.github.petrickfaria.skyisland.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameTestServer.class)
abstract class BiomeGameTestServerMixin {
    @Redirect(method = "lambda$create$1", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/HolderLookup$RegistryLookup;getOrThrow(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/core/Holder$Reference;"))
    private static Holder.Reference<WorldPreset> skyisland$useSkyIslandPreset(
            HolderLookup.RegistryLookup<WorldPreset> presets, ResourceKey<WorldPreset> selected) {
        return presets.getOrThrow(skyBiomeSuite() ? ResourceKey.create(Registries.WORLD_PRESET,
                Identifier.fromNamespaceAndPath("skyisland", "sky_island")) : selected);
    }

    @ModifyVariable(method = "startTests", at = @At("STORE"), ordinal = 0)
    private BlockPos skyisland$placeFixturesAboveOcean(BlockPos original) {
        return skyBiomeSuite() ? new BlockPos(1600, 100, 1600) : original;
    }

    @Inject(method = "startTests", at = @At("HEAD"))
    private void skyisland$enableNaturalSpawns(ServerLevel world, CallbackInfo callback) {
        world.getGameRules().set(GameRules.SPAWN_MOBS, true, world.getServer());
    }

    private static boolean skyBiomeSuite() {
        var namespace = System.getProperty("neoforge.enabledGameTestNamespaces");
        return "skyisland_biome".equals(namespace) || "skyisland_compat".equals(namespace);
    }
}
