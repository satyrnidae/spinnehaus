// Client entry point. It receives the optional climb payload.
package dev.satyrn.spiders.client;

import dev.satyrn.spiders.net.ClimbStatePayload;
import dev.satyrn.spiders.net.HouseDebugPayload;
import dev.satyrn.spiders.net.PathDebugPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class SpidersClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ClimbStatePayload.TYPE,
			(payload, context) -> ClientClimbStore.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(PathDebugPayload.TYPE,
			(payload, context) -> PathDebugRenderer.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(HouseDebugPayload.TYPE,
			(payload, context) -> PathDebugRenderer.receiveHouse(payload));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientClimbStore.tick();
			PathDebugRenderer.tick(client);
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			ClientClimbStore.remove(entity.getId());
			PathDebugRenderer.remove(entity.getId());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientClimbStore.clear();
			PathDebugRenderer.clear();
		});
	}
}
