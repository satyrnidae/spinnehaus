// Optional payload from a client with the mod. It turns the path preview on or off for the player.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.SpidersMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

public record PathDebugRequest(boolean enabled) implements CustomPacketPayload {
	public static final @NonNull Type<PathDebugRequest> TYPE =
		new Type<>(SpidersMod.id("path_debug_request"));

	public static final @NonNull StreamCodec<RegistryFriendlyByteBuf, PathDebugRequest> CODEC =
		StreamCodec.of((buf, p) -> buf.writeBoolean(p.enabled), buf -> new PathDebugRequest(buf.readBoolean()));

	@Override
	public @NonNull Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
