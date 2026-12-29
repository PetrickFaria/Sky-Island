package io.github.petrickfaria.skyisland;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = SkyIsland.ID)
public final class SkyIslandGameTestFunctions {
    private SkyIslandGameTestFunctions() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "atomic_experience_and_legacy_balance"),
                    IslandGameTests::atomicExperienceAndLegacyBalance);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "concurrent_reservations_and_occupied_space"),
                    IslandGameTests::concurrentReservationsAndOccupiedSpace);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "creative_expansion_checks_current_mode_and_preserves_deposits"),
                    IslandGameTests::creativeExpansionChecksCurrentModeAndPreservesDeposits);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "creative_expansion_shortcuts_validate_target_and_mode"),
                    IslandGameTests::creativeExpansionShortcutsValidateTargetAndMode);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "direct_creative_expansion_resumes_to_maximum"),
                    IslandGameTests::directCreativeExpansionResumesToMaximum);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "dynamic_material_capacity_and_remainders"),
                    IslandGameTests::dynamicMaterialCapacityAndRemainders);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "expansion_button_requires_completed_site_check"),
                    IslandGameTests::expansionButtonRequiresCompletedSiteCheck);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "expansion_preparation_has_minimum_and_rechecks_late_obstacles"),
                    IslandGameTests::expansionPreparationHasMinimumAndRechecksLateObstacles);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "expansion_preserves_obstacles_and_requires_current_approval"),
                    IslandGameTests::expansionPreservesObstaclesAndRequiresCurrentApproval);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "late_obstruction_before_authorization_does_not_charge"),
                    IslandGameTests::lateObstructionBeforeAuthorizationDoesNotCharge);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "migrated_islands_preserve_original_bounds_and_expand_from_their_actual_edges"),
                    IslandGameTests::migratedIslandsPreserveOriginalBoundsAndExpandFromTheirActualEdges);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "pause_persist_and_resume"),
                    IslandGameTests::pausePersistAndResume);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "progressive_construction_and_edits"),
                    IslandGameTests::progressiveConstructionAndEdits);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "protection_and_single_use_vault"),
                    IslandGameTests::protectionAndSingleUseVault);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "saved_level33_expands_through37"),
                    IslandGameTests::savedLevel33ExpandsThrough37);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "stage_delay_and_fixed_cost"),
                    IslandGameTests::stageDelayAndFixedCost);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "storage_and_vanilla_levels"),
                    IslandGameTests::storageAndVanillaLevels);
            registry.register(Identifier.fromNamespaceAndPath("skyisland", "superflat_slime_population"),
                    IslandGameTests::superflatSlimePopulation);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "authorized_spawners_and_summons"),
                    BiomeGameTests::authorizedSpawnersAndSummons);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "biome_colors_and_dimensions"),
                    BiomeGameTests::biomeColorsAndDimensions);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "dark_artificial_floor_can_spawn_night_monsters_until_lit"),
                    BiomeGameTests::darkArtificialFloorCanSpawnNightMonstersUntilLit);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "drowned_respect_darkness_and_independent_limits"),
                    BiomeGameTests::drownedRespectDarknessAndIndependentLimits);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "drowned_spawn_frequency"),
                    BiomeGameTests::drownedSpawnFrequency);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "drowned_trident_equipment"),
                    BiomeGameTests::drownedTridentEquipment);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "drowned_spawn_from_server_ticks_below_both_islands"),
                    BiomeGameTests::drownedSpawnFromServerTicksBelowBothIslands);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "drowned_spawn_in_open_ocean_far_from_islands"),
                    BiomeGameTests::drownedSpawnInOpenOceanFarFromIslands);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "level_one_creative_spawns_from_server_ticks"),
                    BiomeGameTests::levelOneCreativeSpawnsFromServerTicks);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "level_one_night_species_and_population_limits"),
                    BiomeGameTests::levelOneNightSpeciesAndPopulationLimits);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "level_one_spawns_from_server_ticks_across_dusk_and_dawn"),
                    BiomeGameTests::levelOneSpawnsFromServerTicksAcrossDuskAndDawn);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "natural_hostiles_and_passive_mobs"),
                    BiomeGameTests::naturalHostilesAndPassiveMobs);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "natural_slimes_near_each_island_core"),
                    BiomeGameTests::naturalSlimesNearEachIslandCore);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_biome", "open_daytime_habitat"),
                    BiomeGameTests::openDaytimeHabitat);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_compat", "modded_natural_spawn_families"),
                    BiomeGameTests::moddedNaturalSpawnFamilies);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_compat", "modded_drowned_equipment"),
                    BiomeGameTests::moddedDrownedEquipment);
            registry.register(Identifier.fromNamespaceAndPath("skyisland_compat", "drowned_natural_spawn_height"),
                    BiomeGameTests::drownedNaturalSpawnHeight);
        });
    }
}
