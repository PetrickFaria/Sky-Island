package io.github.petrickfaria.skyisland;

import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import io.github.petrickfaria.skyisland.IslandShape.Layout;

final class IslandData extends SavedData {
    static final String TOKEN = "SkyIslandStorage";
    private final Map<Address, Island> islands = new LinkedHashMap<>();
    private final Map<UUID, Vault> vaults = new LinkedHashMap<>();
    private final Set<Island> checking = new HashSet<>();
    private boolean starterCreated;
    int schedulerCursor;

    enum Status {
        READY, CHECKING, BUILDING, WAITING_CHUNK, XP, DIRT, BRICKS, OCCUPIED, TERRITORY,
        BUSY, MAX, DETACHED, LIMITS, PAUSED_BLOCK, MISSING_CORE;
        String translation() { return "skyisland.status." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    record Address(ResourceLocation dimension, BlockPos core) {
        static Address at(ServerLevel level, BlockPos pos) {
            return new Address(level.dimension().location(), pos.immutable());
        }
    }

    static final class Island {
        final Address address;
        final UUID id;
        int level, dirt, bricks, xp;
        boolean linked;
        Layout layout = IslandShape.CURRENT_LAYOUT;
        BitSet rim = new BitSet();
        Job job;
        BlockPos obstruction;
        Status status = Status.READY;

        Island(Address address, UUID id) {
            this.address = address;
            this.id = id;
        }

        int available(int slot) { return slot == 0 ? dirt : bricks; }
        void add(int slot, int amount) {
            if (slot == 0) dirt += amount;
            else bricks += amount;
        }

        int next() { return level + 1; }
        IslandShape.Footprint footprint() { return IslandShape.footprint(level, layout); }
        IslandShape.Footprint territory() { return job != null && job.authorized ? job.plan.target() : footprint(); }
    }

    static final class Job {
        final int target;
        final IslandShape.Plan plan;
        boolean ready, authorized;
        boolean legacyMaterials;
        int cursor, dirt, bricks, xp;
        long stageAt;
        ChunkPos ticket;
        ExpansionPreparation preparation;
        int checkStartedAt;
        long nextRetry;
        BitSet reusable = new BitSet();
        BitSet newRim = new BitSet();
        final Map<BlockPos, Block> obstacles = new LinkedHashMap<>();
        final Map<UUID, ExpansionObstacles.ScannedEntity> scannedEntities = new LinkedHashMap<>();

        Job(Island island, int target, Layout layout) {
            this.target = target;
            this.plan = IslandShape.plan(island.footprint(), target, layout);
        }
    }

    private record Vault(int dirt, int bricks, int xp) {
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putInt("dirt", dirt);
            tag.putInt("bricks", bricks);
            tag.putInt("xp", xp);
            return tag;
        }

        static Vault load(CompoundTag tag) {
            return new Vault(tag.getInt("dirt"), tag.getInt("bricks"), tag.getInt("xp"));
        }
    }

    static IslandData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(IslandData::load, IslandData::new, "skyisland");
    }

    Collection<Island> islands() { return islands.values(); }
    Island find(ServerLevel level, BlockPos pos) { return islands.get(Address.at(level, pos)); }

    void beginCheck(Island island) {
        island.job = new Job(island, island.next(), IslandShape.CURRENT_LAYOUT);
        checking.add(island);
    }

    void endCheck(Island island) { checking.remove(island); }

    void entityLeft(ServerLevel world, Entity entity) {
        for (Island island : checking) {
            if (island.level == 0 || !island.address.dimension().equals(world.dimension().location())) continue;
            ExpansionObstacles.entityLeft(island, island.job, entity);
        }
    }

    void blockChanged(ServerLevel level, BlockPos pos, BlockState previous, BlockState next) {
        if (checking.isEmpty()) return;
        var iterator = checking.iterator();
        while (iterator.hasNext()) {
            Island island = iterator.next();
            if (!island.address.dimension().equals(level.dimension().location())) continue;
            BlockPos center = island.address.core();
            BlockPos offset = pos.subtract(center);
            if (!island.job.plan.addsBlock(offset.getX(), offset.getY(), offset.getZ())) continue;
            if (island.level > 0) {
                IslandConstruction.recordObstacle(island, island.job, pos, next);
                continue;
            }
            if (!previous.isAir() || next.isAir()) continue;
            // Invalidate the check even when the changed cell was already visited.
            IslandConstruction.releaseTicket(level, island);
            island.status = conflicts(island, island.job.target) ? Status.TERRITORY : Status.OCCUPIED;
            island.obstruction = pos.immutable();
            island.job = null;
            iterator.remove();
        }
    }

    Island ensure(ServerLevel level, BlockPos pos) {
        Address address = Address.at(level, pos);
        Island existing = islands.get(address);
        if (existing != null) return existing;
        Island created = new Island(address, UUID.randomUUID());
        islands.put(address, created);
        setDirty();
        return created;
    }

    boolean hasStarter() { return starterCreated; }

    void markStarter() {
        starterCreated = true;
        setDirty();
    }

    void restore(Island island, UUID token) {
        Vault vault = vaults.get(token);
        if (vault == null || island.dirt != 0 || island.bricks != 0 || island.xp != 0) return;
        island.dirt = vault.dirt;
        island.bricks = vault.bricks;
        island.xp = vault.xp;
        vaults.remove(token);
        setDirty();
    }

    UUID removeCore(Island island) {
        if (island.linked) return null;
        endCheck(island);
        island.job = null;
        UUID token = null;
        if (island.dirt != 0 || island.bricks != 0 || island.xp != 0) {
            token = UUID.randomUUID();
            vaults.put(token, new Vault(island.dirt, island.bricks, island.xp));
        }
        island.dirt = island.bricks = island.xp = 0;
        if (island.level == 0) islands.remove(island.address);
        else island.status = Status.DETACHED;
        setDirty();
        return token;
    }

    boolean conflicts(Island island, int target) {
        var footprint = IslandShape.footprint(target);
        BlockPos center = island.address.core();
        for (Island other : islands.values()) {
            if (other == island || other.territory().diameter() == 0
                    || !other.address.dimension().equals(island.address.dimension())) continue;
            BlockPos neighbor = other.address.core();
            if (IslandShape.overlaps(footprint, other.territory(),
                    neighbor.getX() - center.getX(), neighbor.getZ() - center.getZ())) return true;
        }
        return false;
    }

    void changed(ServerLevel level, BlockPos pos) {
        for (Island island : islands.values()) {
            BlockPos center = island.address.core();
            if (pos.getY() != center.getY() || !island.address.dimension().equals(level.dimension().location())) continue;
            int x = pos.getX() - center.getX();
            int z = pos.getZ() - center.getZ();
            if (Math.abs(x) > IslandShape.MAX_RADIUS || Math.abs(z) > IslandShape.MAX_RADIUS) continue;
            int index = new IslandShape.Cell(x, 0, z, IslandShape.Material.OLD_RIM, 0).rimIndex();
            if (island.rim.get(index)) {
                island.rim.clear(index);
                setDirty();
            }
            if (island.job != null && island.job.newRim.get(index)) {
                island.job.newRim.clear(index);
                setDirty();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        var records = new ListTag();
        for (Island island : islands.values()) {
            var tag = new CompoundTag();
            tag.putString("dimension", island.address.dimension().toString());
            tag.putLong("center", island.address.core().asLong());
            tag.putUUID("id", island.id);
            tag.putInt("level", island.level);
            tag.putString("shapeLayout", island.layout.name());
            tag.putBoolean("linked", island.linked);
            tag.putLongArray("rim", island.rim.toLongArray());
            tag.putInt("dirt", island.dirt);
            tag.putInt("bricks", island.bricks);
            tag.putInt("xp", island.xp);
            if (island.job != null && island.job.authorized) tag.put("job", saveJob(island.job));
            records.add(tag);
        }
        root.put("islands", records);
        var tokens = new ListTag();
        vaults.forEach((id, vault) -> {
            CompoundTag tag = vault.save();
            tag.putUUID("id", id);
            tokens.add(tag);
        });
        root.put("vaults", tokens);
        root.putBoolean("starterCreated", starterCreated);
        return root;
    }

    private static CompoundTag saveJob(Job job) {
        var tag = new CompoundTag();
        tag.putInt("target", job.target);
        tag.putString("planLayout", job.plan.target().layout().name());
        tag.putInt("cursor", job.cursor);
        tag.putInt("dirt", job.dirt);
        tag.putInt("bricks", job.bricks);
        tag.putInt("xp", job.xp);
        tag.putBoolean("fixedMaterials", !job.legacyMaterials);
        tag.putLong("stageAt", job.stageAt);
        tag.putLongArray("reusable", job.reusable.toLongArray());
        tag.putLongArray("newRim", job.newRim.toLongArray());
        return tag;
    }

    private static Layout loadLayout(CompoundTag tag, String key, String legacyKey) {
        if (tag.contains(key, Tag.TAG_STRING)) return Layout.valueOf(tag.getString(key));
        // Only 1.0.5 used the centered layout and saved an explicit legacy flag.
        return !tag.contains(legacyKey) || tag.getBoolean(legacyKey) ? Layout.LEGACY : Layout.CENTERED;
    }

    static IslandData load(CompoundTag root) {
        var result = new IslandData();
        result.starterCreated = root.getBoolean("starterCreated");
        ListTag records = root.getList("islands", Tag.TAG_COMPOUND);
        for (int i = 0; i < records.size(); i++) {
            CompoundTag tag = records.getCompound(i);
            var address = new Address(ResourceLocation.tryParse(tag.getString("dimension")), BlockPos.of(tag.getLong("center")));
            var island = new Island(address, tag.getUUID("id"));
            island.level = tag.getInt("level");
            if (island.level > 0) island.layout = loadLayout(tag, "shapeLayout", "legacyShape");
            island.linked = tag.getBoolean("linked");
            island.rim = BitSet.valueOf(tag.getLongArray("rim"));
            island.dirt = tag.getInt("dirt");
            island.bricks = tag.getInt("bricks");
            island.xp = tag.getInt("xp");
            island.status = island.linked || island.level == 0 ? Status.READY : Status.DETACHED;
            if (tag.contains("job", Tag.TAG_COMPOUND)) {
                CompoundTag saved = tag.getCompound("job");
                var job = new Job(island, saved.getInt("target"), loadLayout(saved, "planLayout", "legacyPlan"));
                job.authorized = true;
                job.cursor = saved.getInt("cursor");
                job.dirt = saved.getInt("dirt");
                job.bricks = saved.getInt("bricks");
                job.xp = saved.getInt("xp");
                job.legacyMaterials = !saved.getBoolean("fixedMaterials");
                job.stageAt = saved.getLong("stageAt");
                job.reusable = BitSet.valueOf(saved.getLongArray("reusable"));
                job.newRim = BitSet.valueOf(saved.getLongArray("newRim"));
                island.job = job;
                island.status = Status.BUILDING;
            }
            result.islands.put(address, island);
        }
        ListTag tokens = root.getList("vaults", Tag.TAG_COMPOUND);
        for (int i = 0; i < tokens.size(); i++) {
            CompoundTag tag = tokens.getCompound(i);
            result.vaults.put(tag.getUUID("id"), Vault.load(tag));
        }
        return result;
    }
}
