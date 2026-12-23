package io.github.petrickfaria.skyisland;

import com.mojang.serialization.MapCodec;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

final class IslandCoreBlock extends BaseEntityBlock {
    private static final MapCodec<IslandCoreBlock> CODEC = simpleCodec(IslandCoreBlock::new);
    static final BooleanProperty LOCKED = BooleanProperty.create("locked");

    IslandCoreBlock(BlockBehaviour.Properties properties) {
        super(properties.mapColor(MapColor.METAL).strength(3.5f, 8).pushReaction(PushReaction.BLOCK));
        registerDefaultState(stateDefinition.any().setValue(LOCKED, false));
    }

    @Override
    protected MapCodec<IslandCoreBlock> codec() {
        return CODEC;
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
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return state.getValue(LOCKED) ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       ItemStack toolStack, boolean willHarvest, FluidState fluid) {
        return !state.getValue(LOCKED) && super.onDestroyedByPlayer(state, level, pos, player, toolStack, willHarvest, fluid);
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
    public void onBlockExploded(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion) {
        if (!state.getValue(LOCKED)) super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!(level instanceof ServerLevel server)) return;
        IslandData data = IslandData.get(server.getServer());
        IslandData.Island island = data.ensure(server, pos);
        stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
                .read(IslandData.TOKEN, UUIDUtil.CODEC).ifPresent(token -> data.restore(island, token));
        setLocked(server, pos, island.linked);
    }

    static void setLocked(ServerLevel level, BlockPos pos, boolean locked) {
        BlockState state = level.getBlockState(pos);
        if (state.is(SkyIsland.CORE.get()) && state.getValue(LOCKED) != locked) {
            level.setBlock(pos, state.setValue(LOCKED, locked), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof IslandCoreEntity core) {
            serverPlayer.openMenu(core, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder context) {
        if (state.getValue(LOCKED)) return List.of();
        if (context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof IslandCoreEntity core
                && (core.droppedVault || core.hasStorage())) return List.of();
        return super.getDrops(state, context);
    }

}
