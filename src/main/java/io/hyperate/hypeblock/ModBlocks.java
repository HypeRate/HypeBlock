package io.hyperate.hypeblock;

import io.hyperate.hypeblock.block.HypeBlockBlock;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockStatus;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.Set;

public final class ModBlocks {
	public static final ResourceKey<net.minecraft.world.level.block.Block> HYPEBLOCK_KEY =
			ResourceKey.create(Registries.BLOCK, HypeBlock.id("hypeblock"));

	public static final HypeBlockBlock HYPEBLOCK = Registry.register(BuiltInRegistries.BLOCK, HYPEBLOCK_KEY,
			new HypeBlockBlock(BlockBehaviour.Properties.of()
					.setId(HYPEBLOCK_KEY)
					.mapColor(MapColor.COLOR_RED)
					.strength(1.5f, 6f)
					.sound(SoundType.METAL)
					.lightLevel(state -> state.getValue(HypeBlockBlock.STATUS) == HypeBlockStatus.ACTIVE ? 7 : 0)));

	public static final Item HYPEBLOCK_ITEM = Registry.register(BuiltInRegistries.ITEM, HypeBlock.id("hypeblock"),
			new BlockItem(HYPEBLOCK, new Item.Properties()
					.setId(ResourceKey.create(Registries.ITEM, HypeBlock.id("hypeblock")))
					.useBlockDescriptionPrefix()));

	public static final BlockEntityType<HypeBlockEntity> HYPEBLOCK_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, HypeBlock.id("hypeblock"),
			new BlockEntityType<>(HypeBlockEntity::new, Set.of(HYPEBLOCK)));

	private ModBlocks() {}

	static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(output -> output.accept(HYPEBLOCK_ITEM));
	}
}
