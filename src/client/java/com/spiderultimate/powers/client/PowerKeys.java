package com.spiderultimate.powers.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * Keys of the Hero Powers. All can be changed in the vanilla Controls menu (category "Hero Powers").
 * Glitch Teleport keeps its original key G. (If the Spider Ultimate mod is installed too, G is also its Spider Sense
 * key: change one of the two in the Controls menu.)
 */
public final class PowerKeys {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath("spiderultimate", "powers"));

	// GLFW key codes (kept as numbers on purpose, they never change)
	private static final int KEY_G = 71;
	private static final int KEY_U = 85;
	private static final int KEY_I = 73;
	private static final int KEY_O = 79;
	private static final int KEY_V = 86;
	private static final int KEY_R = 82;

	public static final KeyMapping GLITCH = key("glitch_teleport", KEY_G);
	public static final KeyMapping GRAB = key("block_grab", KEY_U);
	public static final KeyMapping THROW = key("block_throw", KEY_I);
	public static final KeyMapping DROP = key("block_drop", KEY_O);
	public static final KeyMapping SUMMON = key("stone_summon", KEY_V);
	public static final KeyMapping ROPE = key("rope_capture", KEY_R);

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
