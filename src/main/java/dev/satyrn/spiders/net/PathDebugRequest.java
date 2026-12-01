// Optional payload from a client with the mod. It turns the path preview on or off for the player.
package dev.satyrn.spiders.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PathDebugRequest(boolean enabled) implements CustomPacketPayload {
	public static final Type<PathDebugRequest> TYPE =
		new Type<>(Identifier.fromNamespaceAndPath("spiders", "path_debug_request"));

	public static final StreamCodec<RegistryFriendlyByteBuf, PathDebugRequest> CODEC =
		StreamCodec.of((buf, p) -> buf.writeBoolean(p.enabled), buf -> new PathDebugRequest(buf.readBoolean()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
