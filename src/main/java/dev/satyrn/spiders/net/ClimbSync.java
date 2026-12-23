// Sends the climb state of a spider to the players that have the mod. The server calls this every tick.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.climb.ClimbState;
import java.util.Objects;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

public final class ClimbSync {
	/** Ticks between two full updates. A full update covers a player that starts to track a spider. */
	private static final int REFRESH_TICKS = 20;
	private static final double EPSILON = 1.0E-4;

	private ClimbSync() {
	}

	/** True if the player has the mod and can use the payload. */
	public static boolean hasMod(ServerPlayer player) {
		return ServerPlayNetworking.canSend(Objects.requireNonNull(player), ClimbStatePayload.TYPE);
	}

	public static ClimbStatePayload payload(Mob mob, ClimbState s) {
		return new ClimbStatePayload(mob.getId(), (float) s.attachmentNormal.x, (float) s.attachmentNormal.y,
			(float) s.attachmentNormal.z, (float) s.attachmentOffsetX, (float) s.attachmentOffsetY,
			(float) s.attachmentOffsetZ, mob.yBodyRot, s.jumpPose);
	}

	/** Sends the state if it changed or if a refresh is due. */
	public static void sync(Mob mob, ClimbState s) {
		boolean changed = s.attachmentNormal.distanceToSqr(Objects.requireNonNull(s.sent.normal)) > EPSILON
			|| Math.abs(s.attachmentOffsetX - s.sent.offsetX) > EPSILON
			|| Math.abs(s.attachmentOffsetY - s.sent.offsetY) > EPSILON
			|| Math.abs(s.attachmentOffsetZ - s.sent.offsetZ) > EPSILON
			|| Math.abs(mob.yBodyRot - s.sent.bodyYaw) > 0.01F
			|| Math.abs(s.jumpPose - s.sent.jumpPose) > 0.005F;
		if (!changed && mob.tickCount % REFRESH_TICKS != 0) {
			return;
		}
		s.sent.normal = s.attachmentNormal;
		s.sent.offsetX = s.attachmentOffsetX;
		s.sent.offsetY = s.attachmentOffsetY;
		s.sent.offsetZ = s.attachmentOffsetZ;
		s.sent.bodyYaw = mob.yBodyRot;
		s.sent.jumpPose = s.jumpPose;
		sendToTrackers(mob, ClimbSync::hasMod, payload(mob, s));
	}

	/** Sends the payload to each player that tracks the mob and passes the test. */
	static void sendToTrackers(Mob mob, Predicate<ServerPlayer> wanted, CustomPacketPayload payload) {
		Objects.requireNonNull(payload);
		for (ServerPlayer player : PlayerLookup.tracking(Objects.requireNonNull(mob))) {
			Objects.requireNonNull(player);
			if (wanted.test(player)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
