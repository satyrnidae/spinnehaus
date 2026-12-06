// Entry point of the Spiders Fabric mod.
package dev.satyrn.spiders;

import dev.satyrn.spiders.net.ClimbStatePayload;
import dev.satyrn.spiders.net.HouseDebugPayload;
import dev.satyrn.spiders.net.PathDebugPayload;
import dev.satyrn.spiders.net.PathDebugRequest;
import dev.satyrn.spiders.net.PathDebugSync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import dev.satyrn.spiders.house.HouseRegistry;
import dev.satyrn.spiders.house.HouseTrap;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.WebDecay;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

public class SpidersMod implements ModInitializer {
	/** The time in ticks between two checks for expired houses. */
	private static final int EXPIRE_INTERVAL = 200;

	@Override
	public void onInitialize() {
		SpidersConfig.load();
		SpiderHouse.register();
		ServerTickEvents.END_LEVEL_TICK.register(
			level -> WebDecay.get(level).tick(level));
		// The registry deletes the abandoned houses that nobody claimed. It needs no check in each tick.
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % EXPIRE_INTERVAL == 0) {
				HouseRegistry.get(level).expire(level);
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(HouseTrap::tick);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (state.is(Blocks.COBWEB)
				&& level instanceof ServerLevel server) {
				SpiderHouse.onWebBroken(server, player, pos);
			}
		});
		PayloadTypeRegistry.clientboundPlay().register(ClimbStatePayload.TYPE, ClimbStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PathDebugPayload.TYPE, PathDebugPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HouseDebugPayload.TYPE, HouseDebugPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PathDebugRequest.TYPE, PathDebugRequest.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(PathDebugRequest.TYPE,
			(request, context) -> PathDebugSync.setEnabled(context.player(), request.enabled()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PathDebugSync.remove(handler.getPlayer()));
	}
}
