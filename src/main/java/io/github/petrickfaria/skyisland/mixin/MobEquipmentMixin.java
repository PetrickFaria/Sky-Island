package io.github.petrickfaria.skyisland.mixin;

import io.github.petrickfaria.skyisland.VariantTridents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Mob.class)
abstract class MobEquipmentMixin implements VariantTridents.EquipmentAccess {
    @Unique private boolean skyisland$tridentChecked;

    @Shadow protected abstract void enchantSpawnedWeapon(ServerLevelAccessor world, RandomSource random, DifficultyInstance difficulty);

    @Override
    public boolean skyisland$markTridentChecked() {
        if (skyisland$tridentChecked) return false;
        skyisland$tridentChecked = true;
        return true;
    }

    @Override
    public void skyisland$enchantNewWeapon(ServerLevel world) {
        var mob = (Mob) (Object) this;
        enchantSpawnedWeapon(world, world.getRandom(), world.getCurrentDifficultyAt(mob.blockPosition()));
    }
}
