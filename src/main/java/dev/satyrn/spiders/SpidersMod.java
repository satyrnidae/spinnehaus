// Entry point of the Spiders Fabric mod.
package dev.satyrn.spiders;

import dev.satyrn.spiders.net.ClimbStatePayload;
import dev.satyrn.spiders.net.PathDebugPayload;
import dev.satyrn.spiders.net.PathDebugRequest;
import dev.satyrn.spiders.net.PathDebugSync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class SpidersMod implements ModInitializer {
	@Override
	public void onInitialize() {
		SpidersConfig.load();
		dev.satyrn.spiders.house.SpiderHouse.register();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.register(
			level -> dev.satyrn.spiders.web.WebDecay.get(level).tick(level));
		PayloadTypeRegistry.clientboundPlay().register(ClimbStatePayload.TYPE, ClimbStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PathDebugPayload.TYPE, PathDebugPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PathDebugRequest.TYPE, PathDebugRequest.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(PathDebugRequest.TYPE,
			(request, context) -> PathDebugSync.setEnabled(context.player(), request.enabled()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PathDebugSync.remove(handler.getPlayer()));
	}
}
