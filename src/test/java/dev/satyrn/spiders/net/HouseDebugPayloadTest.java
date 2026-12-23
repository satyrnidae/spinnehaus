// Unit test for the house preview payload.
package dev.satyrn.spiders.net;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HouseDebugPayloadTest {
	@Test
	void payloadSurvivesTheCodec() {
		HouseDebugPayload sent =
			new HouseDebugPayload(7, List.<BlockPos>of(new BlockPos(1, 2, 3), new BlockPos(4, 0, -2)));
		RegistryFriendlyByteBuf buf =
			new RegistryFriendlyByteBuf(Objects.requireNonNull(Unpooled.buffer()), RegistryAccess.EMPTY);
		HouseDebugPayload.CODEC.encode(buf, sent);
		assertEquals(sent, HouseDebugPayload.CODEC.decode(buf));
	}

	/** The cube covers every cell of the house, from the low corner of the first to the high corner of the last. */
	@Test
	void boundsCoverAllCells() {
		HouseDebugPayload payload =
			new HouseDebugPayload(1, List.<BlockPos>of(new BlockPos(1, 2, 3), new BlockPos(4, 0, -2)));
		assertEquals(new AABB(1, 0, -2, 5, 3, 4), payload.bounds());
	}

	@Test
	void emptyHouseHasNoBounds() {
		assertNull(new HouseDebugPayload(1, List.of()).bounds());
	}
}
