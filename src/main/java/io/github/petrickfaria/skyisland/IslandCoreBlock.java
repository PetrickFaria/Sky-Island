package io.github.petrickfaria.skyisland;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

final class IslandCoreBlock extends BaseEntityBlock {
    static final BooleanProperty LOCKED = BooleanProperty.create("locked");

    IslandCoreBlock() {
        super(BlockBehaviour.Properties.of(Material.METAL).strength(3.5f, 8));
        registerDefaultState(stateDefinition.any().setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LOCKED);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new IslandCoreEntity(pos, state); }

    @Override
    public PushReaction getPistonPushReaction(BlockState state) { return PushReaction.BLOCK; }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return state.getValue(LOCKED) ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        return !state.getValue(LOCKED) && super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return !state.getValue(LOCKED) && super.canEntityDestroy(state, level, pos, entity);
    }

    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
        return state.getValue(LOCKED) ? 3_600_000 : super.getExplosionResistance(state, level, pos, explosion);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (!state.getValue(LOCKED)) super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!(level instanceof ServerLevel server)) return;
        IslandData data = IslandData.get(server.getServer());
        IslandData.Island island = data.ensure(server, pos);
        if (stack.hasTag() && stack.getTag().hasUUID(IslandData.TOKEN)) {
            data.restore(island, stack.getTag().getUUID(IslandData.TOKEN));
        }
        setLocked(server, pos, island.linked);
    }

    static void setLocked(ServerLevel level, BlockPos pos, boolean locked) {
        BlockState state = level.getBlockState(pos);
        if (state.is(SkyIsland.CORE.get()) && state.getValue(LOCKED) != locked) {
            level.setBlock(pos, state.setValue(LOCKED, locked), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof IslandCoreEntity core) {
            NetworkHooks.openScreen(serverPlayer, core, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootContext.Builder context) {
        if (state.getValue(LOCKED)) return List.of();
        if (context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof IslandCoreEntity core
                && (core.droppedVault || core.hasStorage())) return List.of();
        return super.getDrops(state, context);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!replacement.is(this) && level instanceof ServerLevel server) {
            IslandData data = IslandData.get(server.getServer());
            IslandData.Island island = data.find(server, pos);
            if (island != null && !island.linked) {
                IslandConstruction.releaseTicket(server, island);
                UUID token = data.removeCore(island);
                if (token != null) {
                    if (level.getBlockEntity(pos) instanceof IslandCoreEntity core) core.droppedVault = true;
                    ItemStack stack = new ItemStack(SkyIsland.CORE_ITEM.get());
                    stack.getOrCreateTag().putUUID(IslandData.TOKEN, token);
                    var drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
                    drop.setDefaultPickUpDelay();
                    level.addFreshEntity(drop);
                }
            }
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
