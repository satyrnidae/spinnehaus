// Optional payload. It gives a client with the mod the cells of the house of a spider, for the house preview.
// The server sends it only to a player that asked for the path preview with PathDebugRequest.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.SpidersMod;
import dev.satyrn.spiders.house.HouseBounds;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/** The house of a spider. An empty cell list means that the spider has no house. */
public record HouseDebugPayload(int entityId, List<BlockPos> cells) implements CustomPacketPayload {
	public static final @NonNull Type<HouseDebugPayload> TYPE =
		new Type<>(SpidersMod.id("house_debug"));

	public static final @NonNull StreamCodec<RegistryFriendlyByteBuf, HouseDebugPayload> CODEC =
		StreamCodec.of(HouseDebugPayload::write, HouseDebugPayload::read);

	private static void write(RegistryFriendlyByteBuf buf, HouseDebugPayload p) {
		buf.writeVarInt(p.entityId);
		buf.writeVarInt(p.cells.size());
		for (BlockPos cell : p.cells) {
			buf.writeBlockPos(Objects.requireNonNull(cell));
		}
	}

	private static HouseDebugPayload read(RegistryFriendlyByteBuf buf) {
		int entityId = buf.readVarInt();
		int count = buf.readVarInt();
		List<BlockPos> cells = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			cells.add(buf.readBlockPos());
		}
		return new HouseDebugPayload(entityId, cells);
	}

	/** Returns the smallest box that contains every cell, or null if the house has no cell. */
	public @Nullable AABB bounds() {
		return HouseBounds.of(this.cells);
	}

	@Override
	public @NonNull Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
