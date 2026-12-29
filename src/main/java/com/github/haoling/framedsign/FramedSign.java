package com.github.haoling.framedsign;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(FramedSign.ID)
public final class FramedSign {
    public static final String ID = "framedsign";

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ID);

    /** 外した看板のアイテムが覚えている中身。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> CONTENT = COMPONENTS.register("content",
            () -> DataComponentType.<CustomData>builder().persistent(CustomData.CODEC).networkSynchronized(CustomData.STREAM_CODEC).build());
    public static final DeferredHolder<EntityType<?>, EntityType<SignEntity>> ENTITY = ENTITIES.register("framed_sign",
            () -> EntityType.Builder.<SignEntity>of(SignEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE).build(ID + ":framed_sign"));
    public static final DeferredItem<SignItem> ITEM = ITEMS.register("framed_sign", () -> new SignItem(new Item.Properties()));

    public FramedSign(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        COMPONENTS.register(bus);
        bus.addListener(Net::register);
        bus.addListener(FramedSign::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ITEM);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
