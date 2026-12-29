package io.github.petrickfaria.skyisland;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

public final class VariantTridents {
    public interface EquipmentAccess {
        boolean skyisland$markTridentChecked();
        void skyisland$enchantNewWeapon(ServerLevel world);
    }

    private VariantTridents() {}

    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel world)
                || !(event.getEntity() instanceof Mob mob) || mob.getSpawnType() != EntitySpawnReason.NATURAL
                || mob.getType() == EntityType.DROWNED || !SkyIslandSpawning.isSkyWorld(world)) return;
        if (!SpawnFamilies.get(world).isDrowned(mob) || !SkyIslandSpawning.isSkyBiome(world, mob.blockPosition())) return;

        boolean mainTrident = mob.getMainHandItem().getItem() instanceof TridentItem;
        boolean offTrident = mob.getOffhandItem().getItem() instanceof TridentItem;
        boolean canUseTrident = mob instanceof Drowned || mob.getType().builtInRegistryHolder().is(SpawnFamilies.TRIDENT_USERS);
        if (!mainTrident && !offTrident && !canUseTrident) return;
        var access = (EquipmentAccess) mob;
        if (!access.skyisland$markTridentChecked()) return;

        // Finalize first so inherited equipment, mod overrides and loot tables use the same roll.
        if (world.getRandom().nextInt(100) != 0) {
            if (mainTrident) mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            if (offTrident) mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        } else if (!mainTrident && !offTrident && mob.getMainHandItem().isEmpty()) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
            access.skyisland$enchantNewWeapon(world);
        }
    }
}
