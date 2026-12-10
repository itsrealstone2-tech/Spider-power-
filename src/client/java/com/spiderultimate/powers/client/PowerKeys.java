package com.spiderultimate.powers.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * Keys of the Powers. All can be changed in the vanilla Controls menu (category "Spider Ultimate - Powers").
 * Glitch Teleport defaults to Y, because G is already the Spider Sense key of this mod.
 */
public final class PowerKeys {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath("spiderultimate", "powers"));

	// GLFW key codes (kept as numbers on purpose, they never change)
	private static final int KEY_Y = 89;
	private static final int KEY_U = 85;
	private static final int KEY_I = 73;
	private static final int KEY_O = 79;

	public static final KeyMapping GLITCH = key("glitch_teleport", KEY_Y);
	public static final KeyMapping GRAB = key("block_grab", KEY_U);
	public static final KeyMapping THROW = key("block_throw", KEY_I);
	public static final KeyMapping DROP = key("block_drop", KEY_O);

	private PowerKeys() {
	}

	private static KeyMapping key(String name, int code) {
		return KeyBindingHelper.registerKeyBinding(
			new KeyMapping("key.spiderultimate." + name, InputConstants.Type.KEYSYM, code, CATEGORY));
	}

	/** Forces class initialisation (registration of the keys). */
	public static void init() {
	}
}
