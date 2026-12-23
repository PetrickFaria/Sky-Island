package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class IslandMenu extends AbstractContainerMenu {
    static final int COLLECT_XP = 0, EXPAND = 2, DETACH = 3, RELINK = 4,
            WITHDRAW_DIRT = 5, WITHDRAW_BRICKS = 6, EXPAND_FIVE = 7, EXPAND_MAX = 8;

    static final int LINKED = 1, BUSY = 2, CAN_EXPAND = 4, CREATIVE = 8, CAN_REQUEST_RAPID = 16;

    enum Field {
        LEVEL, XP, DIRT, BRICKS, NEED_DIRT, NEED_BRICKS, STATUS, CURSOR, TOTAL, FLAGS, SUPPLIED_DIRT, SUPPLIED_BRICKS,
        STEP, DIAMETER, NEXT_DIAMETER, PROGRESS
    }

    private final BlockPos pos;
    private final IslandCoreEntity core;
    private final Player viewer;
    private final SimpleContainerData snapshot = new SimpleContainerData(Field.values().length * 2);
    private ExpansionObstacles.Snapshot offered;
    private IslandData.Job offeredJob;
    private IslandData.Job requested;
    private IslandData.Status requestFailure;
    private int failureUntil;
    private int revision;

    static IslandMenu client(int id, Inventory inventory, FriendlyByteBuf buffer) {
        return new IslandMenu(id, inventory, buffer.readBlockPos(), null);
    }

    IslandMenu(int id, Inventory inventory, BlockPos pos, IslandCoreEntity core) {
        super(SkyIsland.CORE_MENU.get(), id);
        this.pos = pos;
        this.core = core;
        this.viewer = inventory.player;
        var input = new SimpleContainer(2);
        addSlot(new DepositSlot(input, 0, 9, 55));
        addSlot(new DepositSlot(input, 1, 9, 74));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 44 + col * 18, 161 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 44 + col * 18, 219));
        addDataSlots(snapshot);
        refresh();
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64
                && (core == null ? player.level().getBlockState(pos).is(SkyIsland.CORE.get())
                                 : player.level().getBlockEntity(pos) == core && !core.isRemoved());
    }

    @Override
    public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override
    public void broadcastFullState() {
        refresh();
        super.broadcastFullState();
    }

    int get(Field field) {
        int index = field.ordinal() * 2;
        return (snapshot.get(index) & 0xffff) | ((snapshot.get(index + 1) & 0xffff) << 16);
    }

    private void set(Field field, int value) {
        int index = field.ordinal() * 2;
        snapshot.set(index, value & 0xffff);
        snapshot.set(index + 1, value >>> 16);
    }

    IslandCoreEntity.Supply supply(int slot) {
        return new IslandCoreEntity.Supply(get(slot == 0 ? Field.NEED_DIRT : Field.NEED_BRICKS),
                get(slot == 0 ? Field.SUPPLIED_DIRT : Field.SUPPLIED_BRICKS));
    }

    static int xpRemaining(int level, int stored) {
        return level >= IslandShape.MAX_LEVEL ? 0 : Math.max(0, IslandShape.XP_COST - stored);
    }

    private void refresh() {
        if (core == null || !(core.getLevel() instanceof ServerLevel world)) return;
        IslandData.Island island = core.record();
        if (island == null) return;
        boolean creative = viewer.isCreative();
        var data = IslandData.get(world.getServer());
        advanceRequest(world, data, island);
        IslandConstruction.prepare(world, data, island, creative);
        var job = island.job;
        var dirt = IslandCoreEntity.supply(island, 0);
        var bricks = IslandCoreEntity.supply(island, 1);
        set(Field.LEVEL, island.level);
        set(Field.DIAMETER, island.footprint().diameter());
        set(Field.NEXT_DIAMETER, job != null && (job.authorized || job.rapid) ? job.plan.target().diameter()
                : island.level < IslandShape.MAX_LEVEL ? IslandShape.diameter(island.next()) : 0);
        set(Field.XP, island.xp);
        set(Field.DIRT, island.dirt);
        set(Field.BRICKS, island.bricks);
        set(Field.NEED_DIRT, dirt.required());
        set(Field.NEED_BRICKS, bricks.required());
        set(Field.SUPPLIED_DIRT, dirt.stored());
        set(Field.SUPPLIED_BRICKS, bricks.stored());
        var status = IslandConstruction.statusFor(island, creative);
        set(Field.STATUS, (creative && requestFailure != null && world.getServer().getTickCount() < failureUntil
                ? requestFailure : status).ordinal());
        boolean busy = job != null && (!job.ready || job.rapid);
        boolean canExpand = job != null && job.ready && !job.rapid && status == IslandData.Status.READY;
        boolean canRequestRapid = creative && island.linked && island.level > 0 && island.level < IslandShape.MAX_LEVEL
                && (job == null || (!job.rapid && !job.authorized));
        set(Field.FLAGS, (island.linked ? LINKED : 0) | (busy ? BUSY : 0) | (canExpand ? CAN_EXPAND : 0)
                | (creative ? CREATIVE : 0) | (canRequestRapid ? CAN_REQUEST_RAPID : 0));
        if (busy && !job.ready && job.geometry == null && (job.cells != null || !job.plan.large())) {
            set(Field.CURSOR, job.cursor);
            if (job.preparation != null) {
                set(Field.TOTAL, job.preparation.totalCells);
                set(Field.STEP, job.plan.target().diameter());
                int scanned = 1000 * job.cursor / job.preparation.totalCells;
                int elapsed = Math.min(ExpansionPreparation.MIN_TICKS,
                        world.getServer().getTickCount() - job.checkStartedAt);
                set(Field.PROGRESS, Math.min(scanned, Math.min(999, 1000 * elapsed / ExpansionPreparation.MIN_TICKS)));
            } else {
                var plan = IslandConstruction.cells(job);
                set(Field.TOTAL, plan.size());
                set(Field.PROGRESS, 1000 * job.cursor / plan.size());
                int step = job.authorized && job.cursor == 0 ? island.footprint().diameter()
                        : plan.get(Math.min(job.cursor - (job.authorized ? 1 : 0), plan.size() - 1)).diameter();
                set(Field.STEP, step);
            }
        } else {
            set(Field.CURSOR, 0);
            set(Field.TOTAL, 0);
            set(Field.STEP, 0);
            set(Field.PROGRESS, 0);
        }
    }

    private void advanceRequest(ServerLevel world, IslandData data, IslandData.Island island) {
        if (requested == null) return;
        if (island.job != requested) {
            reportFailure(world, island.status);
            requested = null;
        } else if (!viewer.isCreative() || !stillValid(viewer)) {
            cancelRequest(world, data, island);
        } else if (requested.ready && offeredJob != requested) {
            var obstacles = IslandConstruction.reviewCreativeExpansion(world, data, island);
            if (obstacles == null) {
                reportFailure(world, island.status);
                requested = null;
            } else if (obstacles.empty()) {
                IslandConstruction.authorize(world, data, island, true);
                requested = null;
            } else {
                offerExpansion(viewer, island, obstacles);
            }
        }
    }

    private void reportFailure(ServerLevel world, IslandData.Status status) {
        requestFailure = status;
        failureUntil = world.getServer().getTickCount() + 100;
        set(Field.STATUS, status.ordinal());
    }

    private void cancelRequest(ServerLevel world, IslandData data, IslandData.Island island) {
        if (requested != null && island.job == requested && !requested.authorized) {
            IslandConstruction.cancelCheck(world, data, island);
        }
        requested = null;
        offered = null;
        offeredJob = null;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (requested != null && player.level() instanceof ServerLevel world) {
            var data = IslandData.get(world.getServer());
            var island = data.find(world, pos);
            if (island != null) cancelRequest(world, data, island);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (core == null || !stillValid(player) || index < 2 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        ItemStack current = source.getItem();
        if (current.isEmpty()) return ItemStack.EMPTY;
        int material = current.is(IslandCoreEntity.item(0)) ? 0 : 1;
        ItemStack original = current.copy();
        int moved = core.deposit(material, current, false);
        if (moved == 0) return ItemStack.EMPTY;
        current.shrink(moved);
        if (current.isEmpty()) source.set(ItemStack.EMPTY);
        else source.setChanged();
        return original;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (core == null || !(player.level() instanceof ServerLevel world) || !stillValid(player)) return false;
        var data = IslandData.get(world.getServer());
        var island = core.record();
        if (island == null) return false;
        switch (id) {
            case COLLECT_XP -> {
                if (player.isCreative() || (island.job != null && island.job.authorized)
                        || (island.level > 0 && !island.linked) || !depositXp(player, island)) return false;
            }
            case EXPAND -> {
                var obstacles = IslandConstruction.review(world, data, island, player.isCreative());
                if (obstacles == null) return false;
                requestFailure = null;
                if (!obstacles.empty()) {
                    offerExpansion(player, island, obstacles);
                    return true;
                }
                offered = null;
                offeredJob = null;
                IslandConstruction.authorize(world, data, island, player.isCreative());
            }
            case EXPAND_FIVE, EXPAND_MAX -> {
                if (!player.isCreative() || island.level == 0) return false;
                int target = id == EXPAND_MAX ? IslandShape.MAX_LEVEL : Math.min(IslandShape.MAX_LEVEL, island.level + 5);
                var status = IslandConstruction.startCreativeExpansion(world, data, island, target);
                if (status != IslandData.Status.READY) {
                    reportFailure(world, status);
                    return false;
                }
                requestFailure = null;
                requested = island.job;
                offered = null;
                offeredJob = null;
            }
            case DETACH, RELINK -> {
                if ((island.job != null && (!island.job.ready || island.job.rapid)) || island.level == 0
                        || island.linked == (id == RELINK)) return false;
                if (island.job != null) IslandConstruction.cancelCheck(world, data, island);
                island.linked = id == RELINK;
                island.status = island.linked ? (island.level == IslandShape.MAX_LEVEL
                        ? IslandData.Status.MAX : IslandData.Status.READY) : IslandData.Status.DETACHED;
                IslandCoreBlock.setLocked(world, pos, island.linked);
            }
            case WITHDRAW_DIRT, WITHDRAW_BRICKS -> withdraw(player.getInventory(), island, id - WITHDRAW_DIRT);
            default -> { return false; }
        }
        data.setDirty();
        refresh();
        return true;
    }

    private void offerExpansion(Player player, IslandData.Island island, ExpansionObstacles.Snapshot obstacles) {
        offered = obstacles;
        offeredJob = island.job;
        revision++;
        if (player instanceof ServerPlayer remote) ExpansionPackets.offer(remote, expansionPreview(island));
    }

    ExpansionPackets.Preview expansionPreview(IslandData.Island island) {
        if (offered == null) return null;
        return new ExpansionPackets.Preview(containerId, revision, island.level, offeredJob.target,
                island.footprint().diameter(), offeredJob.plan.target().diameter(), offered.occupiedPositions(), offered.rows());
    }

    boolean respondToExpansion(Player player, int responseRevision, boolean confirmed) {
        if (offered == null || responseRevision != revision || core == null
                || !(player.level() instanceof ServerLevel world) || !stillValid(player)) return false;
        var approved = offered;
        var reviewedJob = offeredJob;
        offered = null;
        offeredJob = null;
        var data = IslandData.get(world.getServer());
        var island = core.record();
        if (island == null || island.job != reviewedJob) return false;
        if (reviewedJob.rapid && (!confirmed || !player.isCreative())) {
            cancelRequest(world, data, island);
            refresh();
            return !confirmed;
        }
        if (!confirmed) return true;
        var current = reviewedJob.rapid ? IslandConstruction.reviewCreativeExpansion(world, data, island)
                : IslandConstruction.review(world, data, island, player.isCreative());
        if (current == null) {
            if (reviewedJob.rapid) {
                reportFailure(world, island.status);
                requested = null;
            }
            return false;
        }
        if (current.hasNewObstacles(approved)) {
            offerExpansion(player, island, current);
            return true;
        }
        IslandConstruction.authorize(world, data, island, player.isCreative());
        requested = null;
        refresh();
        return true;
    }

    private static boolean depositXp(Player player, IslandData.Island island) {
        int remaining = xpRemaining(island.level, island.xp);
        if (remaining == 0 || player.experienceLevel < remaining) return false;
        float fraction = player.experienceProgress;
        player.giveExperienceLevels(-remaining);
        player.experienceProgress = fraction;
        island.xp += remaining;
        return true;
    }

    static void withdraw(Inventory inventory, IslandData.Island island, int material) {
        ItemStack payout = new ItemStack(IslandCoreEntity.item(material),
                Math.min(64, island.available(material)));
        for (int index = 0; index < inventory.getNonEquipmentItems().size() && !payout.isEmpty(); index++) {
            ItemStack existing = inventory.getNonEquipmentItems().get(index);
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, payout)) {
                int inserted = Math.min(payout.getCount(), Math.max(0, existing.getMaxStackSize() - existing.getCount()));
                existing.grow(inserted);
                payout.shrink(inserted);
                island.add(material, -inserted);
            }
        }
        int free = inventory.getFreeSlot();
        if (free != -1 && !payout.isEmpty()) {
            inventory.setItem(free, payout);
            island.add(material, -payout.getCount());
        }
        inventory.setChanged();
    }

    private final class DepositSlot extends Slot {
        private final int material;

        DepositSlot(SimpleContainer container, int material, int x, int y) {
            super(container, material, x, y);
            this.material = material;
        }

        private int free() {
            if (core == null) return IslandMenu.this.supply(material).remaining();
            IslandData.Island island = core.record();
            return island == null ? 0 : IslandCoreEntity.supply(island, material).remaining();
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return stack.is(IslandCoreEntity.item(material)) && free() > 0;
        }

        @Override public int getMaxStackSize() { return free(); }

        @Override
        public void set(ItemStack stack) {
            if (core != null) core.deposit(material, stack, false);
        }
    }
}
