// Optional payload. It gives a client with the mod the surface normal and the attachment offset of a spider.
// A client without the mod never receives it.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.SpidersMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

public record ClimbStatePayload(int entityId, float normalX, float normalY, float normalZ, float offsetX,
	float offsetY, float offsetZ, float bodyYaw, float jumpPose) implements CustomPacketPayload {
	public static final @NonNull Type<ClimbStatePayload> TYPE =
		new Type<>(SpidersMod.id("climb_state"));

	public static final @NonNull StreamCodec<RegistryFriendlyByteBuf, ClimbStatePayload> CODEC =
		StreamCodec.of(ClimbStatePayload::write, ClimbStatePayload::read);

	private static void write(RegistryFriendlyByteBuf buf, ClimbStatePayload p) {
		buf.writeVarInt(p.entityId);
		buf.writeFloat(p.normalX);
		buf.writeFloat(p.normalY);
		buf.writeFloat(p.normalZ);
		buf.writeFloat(p.offsetX);
		buf.writeFloat(p.offsetY);
		buf.writeFloat(p.offsetZ);
		buf.writeFloat(p.bodyYaw);
		buf.writeFloat(p.jumpPose);
	}

	private static ClimbStatePayload read(RegistryFriendlyByteBuf buf) {
		return new ClimbStatePayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
			buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
	}

	@Override
	public @NonNull Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
