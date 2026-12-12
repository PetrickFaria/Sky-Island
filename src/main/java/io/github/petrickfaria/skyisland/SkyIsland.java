package io.github.petrickfaria.skyisland;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.extensions.IForgeMenuType;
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

    static final RegistryObject<Block> CORE = BLOCKS.register("island_core", IslandCoreBlock::new);
    static final RegistryObject<Item> CORE_ITEM = ITEMS.register("island_core",
            () -> new BlockItem(CORE.get(), new Item.Properties().tab(CreativeModeTab.TAB_DECORATIONS)));
    static final RegistryObject<BlockEntityType<IslandCoreEntity>> CORE_ENTITY = ENTITIES.register("island_core",
            () -> BlockEntityType.Builder.of(IslandCoreEntity::new, CORE.get()).build(null));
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
        var bus = context.getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(SkyIslandSpawning::registerPlacements);
        context.registerConfig(ModConfig.Type.SERVER, Settings.SPEC);
    }
}
