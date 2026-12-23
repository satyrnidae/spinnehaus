// Sends the path of a spider to the players that turned the path preview on.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.path.SurfaceNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class PathDebugSync {
	/** Ticks between two full updates. A full update covers a player that starts to track a spider. */
	private static final int REFRESH_TICKS = 20;
	private static final Set<UUID> SUBSCRIBERS = ConcurrentHashMap.newKeySet();
	private static final Map<Mob, Signature> SENT = new WeakHashMap<>();
	private static final Map<Mob, List<BlockPos>> SENT_HOUSES = new WeakHashMap<>();

	private PathDebugSync() {
	}

	/** Identifies what the server sent last, so that the server sends only a change. */
	private record Signature(@Nullable Path path, int index, @Nullable Vec3 target) {
	}

	public static void setEnabled(ServerPlayer player, boolean enabled) {
		// The refresh gives a new subscriber the current data, so the cache for the other players stays.
		if (enabled && maySubscribe(player)) {
			SUBSCRIBERS.add(player.getUUID());
		} else {
			SUBSCRIBERS.remove(player.getUUID());
		}
	}

	/** The preview shows house positions. Only an operator or the owner of a single player world may see them. */
	private static boolean maySubscribe(ServerPlayer player) {
		return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
			|| player.level().getServer().isSingleplayerOwner(player.nameAndId());
	}

	public static void remove(ServerPlayer player) {
		SUBSCRIBERS.remove(player.getUUID());
	}

	/** Sends the path of the mob if it changed. A null path means that the mob has no path. */
	public static void update(Mob mob, @Nullable Path path, @Nullable Vec3 target) {
		if (SUBSCRIBERS.isEmpty()) {
			return;
		}
		Signature signature = new Signature(path, path != null ? path.getNextNodeIndex() : 0, target);
		if (!due(!signature.equals(SENT.get(mob)), mob.tickCount)) {
			return;
		}
		SENT.put(mob, signature);
		PathDebugPayload payload = payload(mob, path, target);
		ClimbSync.sendToTrackers(mob, player -> wants(player, PathDebugPayload.TYPE), payload);
	}

	/** Sends the cells of the house of the spider if they changed. An empty list means that the spider has no house. */
	public static void updateHouse(Mob mob, List<BlockPos> cells) {
		if (SUBSCRIBERS.isEmpty()) {
			return;
		}
		boolean changed = !cells.equals(SENT_HOUSES.getOrDefault(mob, List.of()));
		// An unchanged house goes out again for a new tracker. An empty house does not.
		if (!changed && cells.isEmpty()) {
			return;
		}
		SENT_HOUSES.put(mob, List.copyOf(cells));
		HouseDebugPayload payload = new HouseDebugPayload(mob.getId(), cells);
		ClimbSync.sendToTrackers(mob, player -> wants(player, HouseDebugPayload.TYPE), payload);
	}

	private static boolean wants(ServerPlayer player, CustomPacketPayload.Type<?> type) {
		Objects.requireNonNull(player);
		Objects.requireNonNull(type);
		return isViewer(player) && ServerPlayNetworking.canSend(player, type);
	}

	/** A subscriber can lose the operator rights, so each send tests the permission again. */
	private static boolean isViewer(ServerPlayer player) {
		return SUBSCRIBERS.contains(player.getUUID()) && maySubscribe(player);
	}

	static boolean due(boolean changed, int tickCount) {
		return changed || tickCount % REFRESH_TICKS == 0;
	}

	static PathDebugPayload payload(Mob mob, @Nullable Path path, @Nullable Vec3 target) {
		List<PathDebugPayload.Step> steps = new ArrayList<>();
		if (path != null) {
			for (int i = 0; i < path.getNodeCount(); i++) {
				Node node = path.getNode(i);
				if (node instanceof SurfaceNode surface) {
					steps.add(new PathDebugPayload.Step(node.asBlockPos(), surface.side.ordinal(), surface.kind.ordinal()));
				} else {
					steps.add(new PathDebugPayload.Step(node.asBlockPos(), 0, 0));
				}
			}
		}
		return new PathDebugPayload(mob.getId(), path != null ? path.getNextNodeIndex() : 0, steps, target != null,
			target != null ? (float) target.x : 0.0F, target != null ? (float) target.y : 0.0F,
			target != null ? (float) target.z : 0.0F);
	}
}
