package io.github.petrickfaria.skyisland;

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
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

@Mod(SkyIsland.ID)
public final class SkyIsland {
    public static final String ID = "skyisland";
    private static final Identifier CORE_ID = Identifier.fromNamespaceAndPath(ID, "island_core");
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);

    private static final DeferredRegister<TicketType> TICKETS = DeferredRegister.create(Registries.TICKET_TYPE, ID);
    static final DeferredHolder<TicketType, TicketType> CONSTRUCTION_TICKET = TICKETS.register("construction",
            () -> new TicketType(2500, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION
                    | TicketType.FLAG_KEEP_DIMENSION_ACTIVE));

    static final DeferredHolder<Block, Block> CORE = BLOCKS.register("island_core",
            () -> new IslandCoreBlock(BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, CORE_ID))));
    static final DeferredHolder<Item, Item> CORE_ITEM = ITEMS.register("island_core",
            () -> new BlockItem(CORE.get(), new Item.Properties().setId(ResourceKey.create(Registries.ITEM, CORE_ID))));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<IslandCoreEntity>> CORE_ENTITY = ENTITIES.register("island_core",
            () -> new BlockEntityType<>(IslandCoreEntity::new, CORE.get()));
    static final DeferredHolder<MenuType<?>, MenuType<IslandMenu>> CORE_MENU = MENUS.register("island_core",
            () -> IMenuTypeExtension.create(IslandMenu::client));

    public static void recordBlockChange(ServerLevel level, BlockPos pos, BlockState previous, BlockState next) {
        var server = level.getServer();
        if (!server.isSameThread() || server.overworld() == null) return;
        IslandData data = IslandData.get(server);
        if (previous.is(Blocks.STONE_BRICKS) && !next.is(Blocks.STONE_BRICKS)) data.changed(level, pos);
        data.blockChanged(level, pos, previous, next);
    }

    public SkyIsland(IEventBus bus, ModContainer container) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        TICKETS.register(bus);
        bus.addListener(SkyIslandSpawning::registerPlacements);
        bus.addListener(ExpansionPackets::register);
        bus.addListener(IslandCoreEntity::registerCapabilities);
        bus.addListener(SkyIsland::addCoreToCreativeTab);
        bus.addListener(SpawnFamilies::onConfigReload);

        var gameplay = NeoForge.EVENT_BUS;
        gameplay.addListener(IslandEvents::tick);
        gameplay.addListener(SkyIslandAmbientSpawns::onLevelTick);
        gameplay.addListener(IslandEvents::onEntityLeave);
        gameplay.addListener(IslandEvents::onBreak);
        gameplay.addListener(IslandEvents::onExplosion);
        gameplay.addListener(SkyIsland::unload);
        gameplay.addListener(IslandEvents::createSpawn);
        gameplay.addListener(EventPriority.LOWEST, SkyIslandSpawning::filterMonsterList);
        gameplay.addListener(EventPriority.LOWEST, SkyIslandSpawning::checkSpawn);
        gameplay.addListener(EventPriority.LOWEST, VariantTridents::onJoin);
        gameplay.addListener(SpawnFamilies::onTagsUpdated);
        container.registerConfig(ModConfig.Type.SERVER, Settings.SPEC);
    }

    private static void addCoreToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("functional_blocks"))) event.accept(CORE_ITEM.get());
    }

    private static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel world) IslandConstruction.unload(world);
    }
}
