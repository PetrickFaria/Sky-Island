package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.SkyIslandSpawning;
import io.github.petrickfaria.skyisland.SpawnFamilies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Drowned.class)
abstract class DrownedEquipmentMixin {
    @Inject(method = "checkDrownedSpawnRules", at = @At("HEAD"), cancellable = true)
    private static void skyisland$allowInheritedWaterPlacement(EntityType<Drowned> type, ServerLevelAccessor world,
            EntitySpawnReason reason, BlockPos pos, RandomSource random, CallbackInfoReturnable<Boolean> callback) {
        if (SpawnFamilies.allowsInheritedPlacement(SpawnFamilies.Family.DROWNED, world, reason, pos)) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "populateDefaultEquipmentSlots", at = @At("HEAD"), cancellable = true)
    private void skyisland$chooseNaturalEquipment(RandomSource random, DifficultyInstance difficulty, CallbackInfo callback) {
        var drowned = (Drowned) (Object) this;
        if (drowned.getType() != EntityType.DROWNED || drowned.getSpawnType() != EntitySpawnReason.NATURAL
                || !(drowned.level() instanceof ServerLevel world)
                || !SkyIslandSpawning.isSkyBiome(world, drowned.blockPosition())) return;

        // Preserve the vanilla 10% × 6/16 fishing rod chance. Vanilla enchants the chosen item afterward.
        int roll = random.nextInt(400);
        if (roll < 4) drowned.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
        else if (roll < 19) drowned.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.FISHING_ROD));
        callback.cancel();
    }
}
