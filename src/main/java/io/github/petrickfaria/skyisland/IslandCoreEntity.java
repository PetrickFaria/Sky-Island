package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

final class IslandCoreEntity extends BlockEntity implements MenuProvider {
    boolean droppedVault;
    private LazyOptional<IItemHandler> handler = LazyOptional.of(Input::new);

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

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && !isRemoved()) return handler.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        handler.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        handler = LazyOptional.of(Input::new);
    }

    private final class Input implements IItemHandler {
        @Override public int getSlots() { return 2; }
        @Override
        public int getSlotLimit(int slot) {
            if (slot < 0 || slot >= getSlots()) return 0;
            var island = record();
            return island == null ? 0 : supply(island, slot).required();
        }
        @Override public ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int slot, int count, boolean simulate) { return ItemStack.EMPTY; }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot >= 0 && slot < 2 && Settings.HOPPERS.get() && stack.is(item(slot));
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!isItemValid(slot, stack)) return stack;
            int count = deposit(slot, stack, simulate);
            if (count == 0) return stack;
            if (count >= stack.getCount()) return ItemStack.EMPTY;
            ItemStack remainder = stack.copy();
            remainder.shrink(count);
            return remainder;
        }
    }
}
