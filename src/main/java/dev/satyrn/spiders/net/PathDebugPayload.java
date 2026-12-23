// Optional payload. It gives a client with the mod the path of a spider, with the side of each node.
// The server sends it only to a player that asked for it with PathDebugRequest.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.SpidersMod;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

/**
 * A path of a spider. An empty node list means that the spider has no path.
 *
 * @param nextIndex index of the node that the spider moves to
 * @param hasTarget true if targetX, targetY and targetZ hold the exact move target
 */
public record PathDebugPayload(int entityId, int nextIndex, List<Step> nodes, boolean hasTarget, float targetX,
	float targetY, float targetZ) implements CustomPacketPayload {
	public static final @NonNull Type<PathDebugPayload> TYPE =
		new Type<>(SpidersMod.id("path_debug"));

	public static final @NonNull StreamCodec<RegistryFriendlyByteBuf, PathDebugPayload> CODEC =
		StreamCodec.of(PathDebugPayload::write, PathDebugPayload::read);

	/** A node of the path. Side is a direction index. Kind is the ordinal of SurfaceNode.Kind. */
	public record Step(BlockPos pos, int side, int kind) {
	}

	private static void write(RegistryFriendlyByteBuf buf, PathDebugPayload p) {
		buf.writeVarInt(p.entityId);
		buf.writeVarInt(p.nextIndex);
		buf.writeVarInt(p.nodes.size());
		for (Step step : p.nodes) {
			buf.writeBlockPos(Objects.requireNonNull(step.pos));
			buf.writeByte(step.side);
			buf.writeByte(step.kind);
		}
		buf.writeBoolean(p.hasTarget);
		if (p.hasTarget) {
			buf.writeFloat(p.targetX);
			buf.writeFloat(p.targetY);
			buf.writeFloat(p.targetZ);
		}
	}

	private static PathDebugPayload read(RegistryFriendlyByteBuf buf) {
		int entityId = buf.readVarInt();
		int nextIndex = buf.readVarInt();
		int count = buf.readVarInt();
		List<Step> nodes = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			nodes.add(new Step(buf.readBlockPos(), buf.readByte(), buf.readByte()));
		}
		boolean hasTarget = buf.readBoolean();
		float x = 0.0F;
		float y = 0.0F;
		float z = 0.0F;
		if (hasTarget) {
			x = buf.readFloat();
			y = buf.readFloat();
			z = buf.readFloat();
		}
		return new PathDebugPayload(entityId, nextIndex, nodes, hasTarget, x, y, z);
	}

	@Override
	public @NonNull Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
