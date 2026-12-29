package io.github.petrickfaria.skyisland.fixture;

import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("skyisland_gametest")
public final class SpawnVariantsFixture {
    public SpawnVariantsFixture(IEventBus bus) {
        if (!"skyisland_compat".equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) return;
        var entities = DeferredRegister.createEntities("skyisland_gametest");
        var mossSlime = entities.<MossSlime>registerEntityType("moss_slime", MossSlime::new, MobCategory.MONSTER,
                builder -> builder.sized(0.52f, 0.52f));
        var reefDrowned = entities.<ReefDrowned>registerEntityType("reef_drowned", ReefDrowned::new, MobCategory.MONSTER,
                builder -> builder.sized(0.6f, 1.95f));
        var taggedSlime = entities.<TaggedSlime>registerEntityType("tagged_slime", TaggedSlime::new, MobCategory.CREATURE,
                builder -> builder.sized(0.6f, 1.95f));
        entities.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(mossSlime.get(), Monster.createMonsterAttributes().build());
            event.put(reefDrowned.get(), Zombie.createAttributes().build());
            event.put(taggedSlime.get(), PathfinderMob.createMobAttributes().build());
        });
        bus.addListener((RegisterSpawnPlacementsEvent event) -> {
            event.register(mossSlime.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (type, world, reason, pos, random) -> (pos.getX() & 1) == 0
                            && Slime.checkSlimeSpawnRules(EntityType.SLIME, world, reason, pos, random),
                    RegisterSpawnPlacementsEvent.Operation.REPLACE);
            event.register(reefDrowned.get(), SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (type, world, reason, pos, random) -> (pos.getY() <= 23 || pos.getY() >= 49)
                            && Drowned.checkDrownedSpawnRules(EntityType.DROWNED, world, reason, pos, random),
                    RegisterSpawnPlacementsEvent.Operation.REPLACE);
            event.register(taggedSlime.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (type, world, reason, pos, random) -> true, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
    }

    private static final class MossSlime extends Slime {
        MossSlime(EntityType<? extends Slime> type, Level world) { super(type, world); }
    }

    private static final class TaggedSlime extends PathfinderMob {
        TaggedSlime(EntityType<? extends PathfinderMob> type, Level world) { super(type, world); }
    }

    private static final class ReefDrowned extends Drowned {
        ReefDrowned(EntityType<? extends Drowned> type, Level world) { super(type, world); }

        @Override
        public SpawnGroupData finalizeSpawn(ServerLevelAccessor world, DifficultyInstance difficulty,
                                            EntitySpawnReason reason, SpawnGroupData group) {
            setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.PRISMARINE_SHARD));
            var result = super.finalizeSpawn(world, difficulty, reason, group);
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
            setDropChance(EquipmentSlot.MAINHAND, 0.4f);
            return result;
        }
    }
}
