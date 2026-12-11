package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class IslandMenu extends AbstractContainerMenu {
    static final int XP_ONE = 0, XP_SHIFT = 1, EXPAND = 2, DETACH = 3, RELINK = 4,
            WITHDRAW_DIRT = 5, WITHDRAW_BRICKS = 6;

    enum Field {
        LEVEL, XP, DIRT, BRICKS, NEED_DIRT, NEED_BRICKS, STATUS, CURSOR, TOTAL, FLAGS, FREE_DIRT, FREE_BRICKS, STEP
    }

    private final BlockPos pos;
    private final IslandCoreEntity core;
    private final SimpleContainerData snapshot = new SimpleContainerData(Field.values().length * 2);

    static IslandMenu client(int id, Inventory inventory, FriendlyByteBuf buffer) {
        return new IslandMenu(id, inventory, buffer.readBlockPos(), null);
    }

    IslandMenu(int id, Inventory inventory, BlockPos pos, IslandCoreEntity core) {
        super(SkyIsland.CORE_MENU.get(), id);
        this.pos = pos;
        this.core = core;
        var input = new SimpleContainer(2);
        addSlot(new DepositSlot(input, 0, 221, 49));
        addSlot(new DepositSlot(input, 1, 221, 68));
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
                && (core == null ? player.level.getBlockState(pos).is(SkyIsland.CORE.get())
                                 : player.level.getBlockEntity(pos) == core && !core.isRemoved());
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

    private void refresh() {
        if (core == null) return;
        IslandData.Island island = core.record();
        if (island == null) return;
        var job = island.job;
        IslandConstruction.Costs cost = job != null && job.authorized
                ? new IslandConstruction.Costs(job.quotedDirt, job.quotedBricks) : IslandConstruction.costs(island);
        set(Field.LEVEL, island.level);
        set(Field.XP, island.xp);
        set(Field.DIRT, island.dirt);
        set(Field.BRICKS, island.bricks);
        set(Field.NEED_DIRT, cost.dirt());
        set(Field.NEED_BRICKS, cost.bricks());
        IslandData.Status visibleStatus = switch (island.status) {
            case XP, DIRT, BRICKS -> IslandConstruction.materialStatus(island, cost);
            default -> island.status;
        };
        set(Field.STATUS, visibleStatus.ordinal());
        set(Field.FREE_DIRT, IslandCoreEntity.free(island, 0));
        set(Field.FREE_BRICKS, IslandCoreEntity.free(island, 1));
        set(Field.FLAGS, (island.linked ? 1 : 0) | (island.job != null ? 2 : 0));
        if (job != null) {
            var plan = IslandShape.plan(job.target);
            set(Field.CURSOR, job.cursor);
            set(Field.TOTAL, plan.size());
            set(Field.STEP, plan.get(Math.min(job.cursor, plan.size() - 1)).diameter());
        } else {
            set(Field.CURSOR, 0);
            set(Field.TOTAL, 0);
            set(Field.STEP, 0);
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
        if (core == null || !(player.level instanceof ServerLevel world) || !stillValid(player)) return false;
        var data = IslandData.get(world.getServer());
        var island = core.record();
        if (island == null) return false;
        switch (id) {
            case XP_ONE, XP_SHIFT -> {
                if (island.job != null || island.level >= IslandShape.MAX_LEVEL
                        || (island.level > 0 && !island.linked)) return false;
                depositXp(player, island, id == XP_SHIFT);
            }
            case EXPAND -> IslandConstruction.request(world, data, island);
            case DETACH, RELINK -> {
                if (island.job != null || island.level == 0 || island.linked == (id == RELINK)) return false;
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

    static void depositXp(Player player, IslandData.Island island, boolean bulk) {
        int remaining = IslandShape.xp(island.next()) - island.xp;
        int count = Math.min(player.experienceLevel, bulk ? remaining : Math.min(remaining, 1));
        if (count <= 0) return;
        float fraction = player.experienceProgress;
        player.giveExperienceLevels(-count);
        player.experienceProgress = fraction;
        island.xp += count;
    }

    static void withdraw(Inventory inventory, IslandData.Island island, int material) {
        ItemStack payout = new ItemStack(IslandCoreEntity.item(material),
                Math.min(64, island.available(material)));
        for (int index = 0; index < inventory.items.size() && !payout.isEmpty(); index++) {
            ItemStack existing = inventory.items.get(index);
            if (!existing.isEmpty() && ItemStack.isSameItemSameTags(existing, payout)) {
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
            if (core == null) return IslandMenu.this.get(material == 0 ? Field.FREE_DIRT : Field.FREE_BRICKS);
            IslandData.Island island = core.record();
            return island == null ? 0 : IslandCoreEntity.free(island, material);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return stack.is(IslandCoreEntity.item(material)) && free() > 0;
        }

        @Override public int getMaxStackSize() { return Math.min(64, free()); }

        @Override
        public void set(ItemStack stack) {
            if (core != null) core.deposit(material, stack, false);
        }
    }
}
