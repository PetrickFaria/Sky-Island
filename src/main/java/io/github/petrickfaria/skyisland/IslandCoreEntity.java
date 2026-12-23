package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class IslandCoreEntity extends BlockEntity implements MenuProvider {
    boolean droppedVault;
    private final Input input = new Input();

    IslandCoreEntity(BlockPos pos, BlockState state) { super(SkyIsland.CORE_ENTITY.get(), pos, state); }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (!(level instanceof ServerLevel world)) return;
        IslandData data = IslandData.get(world.getServer());
        IslandData.Island island = data.find(world, pos);
        if (island == null || island.linked) return;
        IslandConstruction.releaseTicket(world, island);
        var token = data.removeCore(island);
        if (token != null) {
            droppedVault = true;
            ItemStack stack = new ItemStack(SkyIsland.CORE_ITEM.get());
            CompoundTag tag = new CompoundTag();
            tag.store(IslandData.TOKEN, UUIDUtil.CODEC, token);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            var drop = new ItemEntity(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
            drop.setDefaultPickUpDelay();
            world.addFreshEntity(drop);
        }
    }

    @Override
    public Component getDisplayName() { return Component.translatable("block.skyisland.island_core"); }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new IslandMenu(containerId, inventory, worldPosition, this);
    }

    IslandData.Island record() {
        return level instanceof ServerLevel world && world.getServer().isSameThread() && !isRemoved()
                ? IslandData.get(world.getServer()).ensure(world, worldPosition) : null;
    }

    boolean hasStorage() {
        if (!(level instanceof ServerLevel world)) return false;
        var island = IslandData.get(world.getServer()).find(world, worldPosition);
        return island != null && (island.dirt != 0 || island.bricks != 0 || island.xp != 0);
    }

    static Item item(int slot) { return slot == 0 ? Items.DIRT : Items.STONE_BRICKS; }

    record Supply(int required, int stored) {
        int remaining() { return (int) Math.max(0L, (long) required - stored); }
    }

    static Supply supply(IslandData.Island island, int slot) {
        var job = island.job;
        if (job != null && job.authorized) {
            return new Supply(0, island.available(slot));
        }
        var cost = IslandConstruction.costs(island);
        return new Supply(slot == 0 ? cost.dirt() : cost.bricks(), island.available(slot));
    }

    int deposit(int slot, ItemStack stack, boolean simulate) {
        if (slot < 0 || slot > 1 || !stack.is(item(slot))) return 0;
        var island = record();
        if (island == null) return 0;
        int count = Math.min(stack.getCount(), supply(island, slot).remaining());
        if (!simulate && count > 0) {
            island.add(slot, count);
            changed();
        }
        return count;
    }

    void changed() {
        if (level instanceof ServerLevel world) IslandData.get(world.getServer()).setDirty();
    }

    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, SkyIsland.CORE_ENTITY.get(), (entity, side) -> entity.input);
    }

    private record Stock(IslandData.Island island, int dirt, int bricks) {}

    private final class Input extends SnapshotJournal<Stock> implements ResourceHandler<ItemResource> {
        @Override public int size() { return 2; }
        @Override public ItemResource getResource(int slot) { return ItemResource.EMPTY; }
        @Override public long getAmountAsLong(int slot) { return 0; }

        @Override
        public long getCapacityAsLong(int slot, ItemResource resource) {
            if (slot < 0 || slot >= size() || !Settings.HOPPERS.get()) return 0;
            if (!resource.isEmpty() && !resource.is(item(slot))) return 0;
            var island = record();
            if (island == null) return 0;
            var supply = supply(island, slot);
            // Hoppers probe general capacity before offering an item. Stored deposits are not exposed.
            return resource.isEmpty() ? supply.remaining() : supply.required();
        }

        @Override
        public boolean isValid(int slot, ItemResource resource) {
            return slot >= 0 && slot < size() && Settings.HOPPERS.get() && resource.is(item(slot));
        }

        @Override
        public int insert(int slot, ItemResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (!isValid(slot, resource)) return 0;
            var island = record();
            if (island == null) return 0;
            int accepted = Math.min(amount, supply(island, slot).remaining());
            if (accepted > 0) {
                updateSnapshots(transaction);
                island.add(slot, accepted);
            }
            return accepted;
        }

        @Override
        public int extract(int slot, ItemResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            return 0;
        }

        @Override
        protected Stock createSnapshot() {
            var island = record();
            return new Stock(island, island.dirt, island.bricks);
        }

        @Override
        protected void revertToSnapshot(Stock stock) {
            stock.island().dirt = stock.dirt();
            stock.island().bricks = stock.bricks();
        }

        @Override
        protected void onRootCommit(Stock original) { changed(); }
    }
}
