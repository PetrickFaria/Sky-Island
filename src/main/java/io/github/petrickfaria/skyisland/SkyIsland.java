package io.github.petrickfaria.skyisland;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(SkyIsland.ID)
public final class SkyIsland {
    public static final String ID = "skyisland";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ID);

    private static final DeferredRegister<TicketType> TICKETS = DeferredRegister.create(Registries.TICKET_TYPE, ID);
    static final RegistryObject<TicketType> CONSTRUCTION_TICKET = TICKETS.register("construction",
            () -> new TicketType(2500, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION
                    | TicketType.FLAG_KEEP_DIMENSION_ACTIVE));

    static final RegistryObject<Block> CORE = BLOCKS.register("island_core",
            () -> new IslandCoreBlock(BlockBehaviour.Properties.of().setId(BLOCKS.key("island_core"))));
    static final RegistryObject<Item> CORE_ITEM = ITEMS.register("island_core",
            () -> new BlockItem(CORE.get(), new Item.Properties().setId(ITEMS.key("island_core"))));
    static final RegistryObject<BlockEntityType<IslandCoreEntity>> CORE_ENTITY = ENTITIES.register("island_core",
            () -> new BlockEntityType<>(IslandCoreEntity::new, Set.of(CORE.get())));
    static final RegistryObject<MenuType<IslandMenu>> CORE_MENU = MENUS.register("island_core",
            () -> IForgeMenuType.create(IslandMenu::client));

    public static void recordBlockChange(ServerLevel level, BlockPos pos, BlockState previous, BlockState next) {
        var server = level.getServer();
        if (!server.isSameThread() || server.overworld() == null) return;
        IslandData data = IslandData.get(server);
        if (previous.is(Blocks.STONE_BRICKS) && !next.is(Blocks.STONE_BRICKS)) data.changed(level, pos);
        data.blockChanged(level, pos, previous, next);
    }

    public SkyIsland(FMLJavaModLoadingContext context) {
        ExpansionPackets.register();
        var bus = context.getModBusGroup();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        TICKETS.register(bus);
        SpawnPlacementRegisterEvent.BUS.addListener(SkyIslandSpawning::registerPlacements);
        BuildCreativeModeTabContentsEvent.BUS.addListener(event -> {
            if (event.getTabKey() == ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                    Identifier.withDefaultNamespace("functional_blocks"))) event.accept(CORE_ITEM);
        });
        TickEvent.ServerTickEvent.Post.BUS.addListener(IslandEvents::tick);
        TickEvent.LevelTickEvent.Post.BUS.addListener(SkyIslandAmbientSpawns::onLevelTick);
        EntityLeaveLevelEvent.BUS.addListener(IslandEvents::onEntityLeave);
        BlockEvent.BreakEvent.BUS.addListener(IslandEvents::onBreak);
        ExplosionEvent.Detonate.BUS.addListener(IslandEvents::onExplosion);
        LevelEvent.Unload.BUS.addListener(event -> {
            if (event.getLevel() instanceof ServerLevel world) IslandConstruction.unload(world);
        });
        LevelEvent.CreateSpawnPosition.BUS.addListener(IslandEvents::createSpawn);
        LevelEvent.PotentialSpawns.BUS.addListener(Priority.LOWEST, SkyIslandSpawning::filterMonsterList);
        MobSpawnEvent.PositionCheck.BUS.addListener(Priority.LOWEST, SkyIslandSpawning::checkSpawn);
        context.registerConfig(ModConfig.Type.SERVER, Settings.SPEC);
    }
}
