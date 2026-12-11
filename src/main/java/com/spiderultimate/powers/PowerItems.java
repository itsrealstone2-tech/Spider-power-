package com.spiderultimate.powers;

import com.spiderultimate.registry.ModItems;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

import java.util.function.Function;

/** Items of the Powers. The Void Trident is listed in the Spider Ultimate creative tab. */
public final class PowerItems {
	public static final String MOD_ID = "spiderultimate";

	public static final Item VOID_TRIDENT = register("void_trident", VoidTridentItem::new,
		new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));

	private PowerItems() {
	}

	private static <T extends Item> T register(String name, Function<Item.Properties, T> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, name));
		T item = factory.apply(props.setId(key));
		Registry.register(BuiltInRegistries.ITEM, key, item);
		return item;
	}

	public static void init() {
		ItemGroupEvents.modifyEntriesEvent(ModItems.TAB_KEY).register(entries -> entries.accept(VOID_TRIDENT));
	}
}
