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
		DisplayEntities.init();
		GlitchServer.init();
		BlockCarry.init();
		LOGGER.info("Powers loaded: Glitch Teleport range {} blocks, Block Carry up to {} blocks",
			PowersConfig.get().glitch.rangeBlocks, PowersConfig.get().carry.maxBlocks);
	}
}
