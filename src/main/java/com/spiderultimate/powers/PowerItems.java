package com.spiderultimate.powers;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

import java.util.function.Function;

/** Items of the Hero Powers mod, and its creative tab. */
public final class PowerItems {
	public static final String MOD_ID = "heropowers";

	public static final Item VOID_TRIDENT = register("void_trident", VoidTridentItem::new,
		new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));

	public static final ResourceKey<CreativeModeTab> TAB_KEY = ResourceKey.create(
		BuiltInRegistries.CREATIVE_MODE_TAB.key(), Identifier.fromNamespaceAndPath(MOD_ID, "powers"));

	public static final CreativeModeTab TAB = FabricItemGroup.builder()
		.icon(() -> new ItemStack(PowerItems.VOID_TRIDENT))
		.title(Component.translatable("itemGroup.heropowers"))
		.displayItems((params, output) -> output.accept(PowerItems.VOID_TRIDENT))
		.build();

	private PowerItems() {
	}

	private static <T extends Item> T register(String name, Function<Item.Properties, T> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, name));
		T item = factory.apply(props.setId(key));
		Registry.register(BuiltInRegistries.ITEM, key, item);
		return item;
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB_KEY, TAB);
	}
}
