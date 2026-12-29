package io.github.petrickfaria.skyisland;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

public final class SpawnFamilies {
    public enum Family { SLIME, DROWNED }

    private static final TagKey<EntityType<?>> SLIMES = tag("slime_variants");
    private static final TagKey<EntityType<?>> DROWNED = tag("drowned_variants");
    private static final TagKey<EntityType<?>> EXCLUDED = tag("excluded_spawn_variants");
    static final TagKey<EntityType<?>> TRIDENT_USERS = tag("trident_users");
    private static final Map<MinecraftServer, SpawnFamilies> SERVERS = new WeakHashMap<>();
    private static final ThreadLocal<Placement> INHERITED_PLACEMENT = new ThreadLocal<>();
    private static final int VANILLA_WEIGHT = 100;
    private static final int UNKNOWN_WEIGHT = 5;

    private record Override(Identifier id, int weight) {}
    private record Profile(int weight, int maxGroup) {}
    private record Placement(Family family, ServerLevel world, BlockPos pos) {}

    private final Map<EntityType<?>, Family> families = new LinkedHashMap<>();
    private final Map<EntityType<?>, Profile> profiles = new HashMap<>();
    private final WeightedList<EntityType<?>> slimePool;
    private final WeightedList<EntityType<?>> drownedPool;
    private final boolean drownedVariants;

    private SpawnFamilies(ServerLevel world) {
        var slimeOverrides = overrides(Settings.SLIME_VARIANTS.get());
        var drownedOverrides = overrides(Settings.DROWNED_VARIANTS.get());
        families.put(EntityType.SLIME, Family.SLIME);
        families.put(EntityType.DROWNED, Family.DROWNED);
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            var id = entry.getKey().identifier();
            var type = entry.getValue();
            if (families.containsKey(type) || type.builtInRegistryHolder().is(EXCLUDED)) continue;
            var family = classify(world, type, id, slimeOverrides.containsKey(id), drownedOverrides.containsKey(id));
            if (family != null) families.put(type, family);
        }
        if (families.size() > 2) readProfiles(world);
        slimePool = pool(Family.SLIME, EntityType.SLIME, slimeOverrides);
        drownedPool = pool(Family.DROWNED, EntityType.DROWNED, drownedOverrides);
        drownedVariants = families.entrySet().stream()
                .anyMatch(entry -> entry.getValue() == Family.DROWNED && entry.getKey() != EntityType.DROWNED);
    }

    static synchronized SpawnFamilies get(ServerLevel world) {
        return SERVERS.computeIfAbsent(world.getServer(), server -> new SpawnFamilies(world));
    }

    static synchronized void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) SERVERS.clear();
    }

    static synchronized void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == Settings.SPEC) SERVERS.clear();
    }

    boolean isSlime(Mob mob) {
        return family(mob.getType()) == Family.SLIME;
    }

    boolean isDrowned(Mob mob) {
        return family(mob.getType()) == Family.DROWNED;
    }

    Family family(EntityType<?> type) {
        return families.get(type);
    }

    boolean hasDrownedVariants() {
        return drownedVariants;
    }

    boolean hasVariants() {
        return families.size() > 2;
    }

    int maxSlimeGroup(EntityType<?> type) {
        if (type == EntityType.SLIME) return 2;
        var profile = profiles.get(type);
        return profile == null ? 1 : profile.maxGroup();
    }

    EntityType<?> choose(Family family, RandomSource random) {
        var entries = (family == Family.SLIME ? slimePool : drownedPool);
        if (entries.unwrap().size() == 1) return entries.unwrap().getFirst().value();
        return entries.getRandom(random).orElse(null);
    }

    boolean allowsVanilla(Family family) {
        var type = family == Family.SLIME ? EntityType.SLIME : EntityType.DROWNED;
        return (family == Family.SLIME ? slimePool : drownedPool).unwrap().stream().anyMatch(spawn -> spawn.value() == type);
    }

    private WeightedList<EntityType<?>> pool(Family family, EntityType<?> vanilla, Map<Identifier, Integer> overrides) {
        var pool = WeightedList.<EntityType<?>>builder();
        families.forEach((type, group) -> {
            if (group != family) return;
            var profile = profiles.get(type);
            int defaultWeight = type == vanilla ? VANILLA_WEIGHT : profile == null ? UNKNOWN_WEIGHT : profile.weight();
            int weight = overrides.getOrDefault(EntityType.getKey(type), defaultWeight);
            if (weight > 0) pool.add(type, weight);
        });
        return pool.build();
    }

    private void readProfiles(ServerLevel world) {
        world.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(biome -> {
            for (var category : MobCategory.values()) {
                for (var entry : biome.value().getMobSettings().getMobs(category).unwrap()) {
                    var data = entry.value();
                    if (entry.weight() <= 0 || !families.containsKey(data.type())) continue;
                    profiles.merge(data.type(), new Profile(entry.weight(), data.maxCount()),
                            (a, b) -> new Profile(Math.min(a.weight(), b.weight()), Math.min(a.maxGroup(), b.maxGroup())));
                }
            }
        });
    }

    private static Family classify(ServerLevel world, EntityType<?> type, Identifier id, boolean slime, boolean drowned) {
        slime |= type.builtInRegistryHolder().is(SLIMES);
        drowned |= type.builtInRegistryHolder().is(DROWNED);
        if (slime && drowned) {
            LogUtils.getLogger().warn("Sky Island entity {} is assigned to both spawn families; skipping it", id);
            return null;
        }
        if (slime) return Family.SLIME;
        if (drowned) return Family.DROWNED;
        if (id.getNamespace().equals("minecraft") || !DefaultAttributes.hasSupplier(type)) return null;
        var declared = familyOfClass(type.getBaseClass());
        if (declared != null) return declared;
        // The registry normally exposes only Entity.class. Inspect one unspawned instance per type and reload.
        try {
            var probe = type.create(world, EntitySpawnReason.COMMAND);
            return probe == null ? null : familyOfClass(probe.getClass());
        } catch (RuntimeException problem) {
            LogUtils.getLogger().warn("Sky Island could not inspect entity {}; use a spawn family tag to opt it in", id, problem);
            return null;
        }
    }

    private static Family familyOfClass(Class<? extends Entity> type) {
        if (Drowned.class.isAssignableFrom(type)) return Family.DROWNED;
        return Slime.class.isAssignableFrom(type) && !MagmaCube.class.isAssignableFrom(type) ? Family.SLIME : null;
    }

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(SkyIsland.ID, name));
    }

    static boolean validOverride(Object value) {
        return parse(value) != null;
    }

    private static Override parse(Object raw) {
        if (!(raw instanceof String value)) return null;
        int separator = value.indexOf('=');
        if (separator < 1) return null;
        var id = Identifier.tryParse(value.substring(0, separator).strip());
        if (id == null) return null;
        try {
            int weight = Integer.parseInt(value.substring(separator + 1).strip());
            return weight >= 0 && weight <= 10_000 ? new Override(id, weight) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Map<Identifier, Integer> overrides(List<? extends String> values) {
        var overrides = new HashMap<Identifier, Integer>();
        for (String value : values) {
            var parsed = parse(value);
            if (parsed != null) overrides.put(parsed.id(), parsed.weight());
        }
        return overrides;
    }

    static boolean checkVariantPlacement(Family family, EntityType<?> type, ServerLevel world, BlockPos pos) {
        var previous = INHERITED_PLACEMENT.get();
        INHERITED_PLACEMENT.set(new Placement(family, world, pos));
        try {
            return SpawnPlacements.checkSpawnRules(type, world, EntitySpawnReason.NATURAL, pos, world.getRandom());
        } finally {
            if (previous == null) INHERITED_PLACEMENT.remove();
            else INHERITED_PLACEMENT.set(previous);
        }
    }

    public static boolean allowsInheritedPlacement(Family family, LevelAccessor world, EntitySpawnReason reason, BlockPos pos) {
        var placement = INHERITED_PLACEMENT.get();
        return placement != null && family == placement.family() && reason == EntitySpawnReason.NATURAL
                && world == placement.world() && placement.pos().equals(pos);
    }
}
