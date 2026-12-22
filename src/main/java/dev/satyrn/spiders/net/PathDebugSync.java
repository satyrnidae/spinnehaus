// Sends the path of a spider to the players that turned the path preview on.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.path.SurfaceNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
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
		if (enabled) {
			SUBSCRIBERS.add(player.getUUID());
		} else {
			SUBSCRIBERS.remove(player.getUUID());
		}
		// A new subscriber needs the current path of each spider.
		SENT.clear();
		SENT_HOUSES.clear();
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
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (SUBSCRIBERS.contains(player.getUUID()) && ServerPlayNetworking.canSend(player, PathDebugPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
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
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (SUBSCRIBERS.contains(player.getUUID()) && ServerPlayNetworking.canSend(player, HouseDebugPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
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
