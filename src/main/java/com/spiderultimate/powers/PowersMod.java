package com.spiderultimate.powers;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entrypoint of the Powers: Glitch Teleport, Block Carry and the Void Trident. Runs on the client and on servers. */
public class PowersMod implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("spiderultimate.powers");

	@Override
	public void onInitialize() {
		PowersConfig.load();
		PowerPackets.register();
		PowerItems.init();
		DisplayEntities.init();
		GlitchServer.init();
		BlockCarry.init();
		VoidTrident.init();
		LOGGER.info("Powers loaded: Glitch Teleport range {} blocks, Block Carry up to {} blocks, Void Trident radius {} for {} ticks",
			PowersConfig.get().glitch.rangeBlocks, PowersConfig.get().carry.maxBlocks,
			PowersConfig.get().voidTrident.radius, PowersConfig.get().voidTrident.durationTicks);
	}
}
