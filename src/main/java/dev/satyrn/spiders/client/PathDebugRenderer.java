// Client side of the path preview. It stores the paths from the server and draws them as gizmos.
// The preview shows when the entity hitbox debug option is on (F3 + B). It also draws the house of each spider as a
// pink cube.
package dev.satyrn.spiders.client;

import dev.satyrn.spiders.net.HouseDebugPayload;
import dev.satyrn.spiders.net.PathDebugPayload;
import dev.satyrn.spiders.net.PathDebugRequest;
import dev.satyrn.spiders.path.JumpModel;
import dev.satyrn.spiders.path.SurfaceNode;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class PathDebugRenderer {
	private static final Map<Integer, PathDebugPayload> PATHS = new HashMap<>();
	private static final Map<Integer, HouseDebugPayload> HOUSES = new HashMap<>();
	/** The color of the house cube. */
	private static final int HOUSE_COLOR = 0xFF69B4;
	private static final float MAX_DISTANCE = 64.0F;
	private static boolean requested;

	private PathDebugRenderer() {
	}

	public static void receive(PathDebugPayload payload) {
		if (payload.nodes().isEmpty()) {
			PATHS.remove(payload.entityId());
		} else {
			PATHS.put(payload.entityId(), payload);
		}
	}

	public static void receiveHouse(HouseDebugPayload payload) {
		if (payload.cells().isEmpty()) {
			HOUSES.remove(payload.entityId());
		} else {
			HOUSES.put(payload.entityId(), payload);
		}
	}

	/** Returns the stored paths, one for each spider. */
	public static Collection<PathDebugPayload> paths() {
		return Collections.unmodifiableCollection(PATHS.values());
	}

	public static void remove(int entityId) {
		PATHS.remove(entityId);
		HOUSES.remove(entityId);
	}

	public static void clear() {
		PATHS.clear();
		HOUSES.clear();
		requested = false;
	}

	/** Runs at the end of each client tick. It tells the server when the preview turns on or off. */
	public static void tick(Minecraft client) {
		if (client.getConnection() == null || !ClientPlayNetworking.canSend(PathDebugRequest.TYPE)) {
			return;
		}
		boolean enabled = client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES);
		if (enabled != requested) {
			requested = enabled;
			ClientPlayNetworking.send(new PathDebugRequest(enabled));
			if (!enabled) {
				PATHS.clear();
				HOUSES.clear();
			}
		}
	}

	/** Adds the gizmos of all paths for one frame. */
	public static void emit() {
		if (!requested || PATHS.isEmpty() && HOUSES.isEmpty()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		Vec3 eye = client.player.position();
		for (PathDebugPayload path : PATHS.values()) {
			emitPath(path, eye);
		}
		for (HouseDebugPayload house : HOUSES.values()) {
			AABB box = house.bounds();
			if (box != null && box.getCenter().distanceTo(eye) <= MAX_DISTANCE) {
				Gizmos.cuboid(box, GizmoStyle.strokeAndFill(ARGB.opaque(HOUSE_COLOR), 2.0F, ARGB.color(64, HOUSE_COLOR)));
			}
		}
	}

	private static void emitPath(PathDebugPayload path, Vec3 eye) {
		Objects.requireNonNull(eye);
		List<PathDebugPayload.Step> nodes = path.nodes();
		Vec3 previous = null;
		for (int i = 0; i < nodes.size(); i++) {
			PathDebugPayload.Step step = nodes.get(i);
			BlockPos pos = Objects.requireNonNull(step.pos());
			Vec3 center = Vec3.atCenterOf(pos);
			if (center.distanceTo(eye) > MAX_DISTANCE) {
				previous = null;
				continue;
			}
			boolean next = i == path.nextIndex();
			int color = next ? ARGB.opaque(0xFFFF00) : ARGB.opaque(Mth.hsvToRgb((float) i / nodes.size() * 0.33F, 0.9F, 0.9F));
			SurfaceNode.Kind kind = SurfaceNode.Kind.values()[Mth.clamp(step.kind(), 0, SurfaceNode.Kind.values().length - 1)];
			if (kind == SurfaceNode.Kind.WALK) {
				Direction side = Direction.values()[Mth.clamp(step.side(), 0, 5)];
				Gizmos.rect(Vec3.atLowerCornerOf(pos), Vec3.atLowerCornerOf(pos).add(1.0, 1.0, 1.0), side,
					GizmoStyle.strokeAndFill(color, 2.0F, ARGB.color(96, color)));
			} else {
				int shape = switch (kind) {
					case DROP -> ARGB.opaque(0xFF8000);
					case JUMP -> ARGB.opaque(0x20FF40);
					default -> ARGB.opaque(0x2080FF);
				};
				Gizmos.cuboid(new AABB(pos).deflate(0.3), GizmoStyle.stroke(shape));
			}
			if (previous != null) {
				if (kind == SurfaceNode.Kind.JUMP) {
					emitArc(previous, center);
				} else {
					Gizmos.arrow(previous, center, color);
				}
			}
			previous = center;
		}
		if (path.hasTarget()) {
			Vec3 target = new Vec3(path.targetX(), path.targetY(), path.targetZ());
			Gizmos.cuboid(new AABB(target, target).inflate(0.15), GizmoStyle.stroke(ARGB.opaque(0xFF00FF)));
		}
	}

	/** Draws the jump arc as a green line strip. The arc is a parabola with the apex of the jump model. */
	private static void emitArc(Vec3 from, Vec3 to) {
		int green = ARGB.opaque(0x20FF40);
		Objects.requireNonNull(to);
		Vec3 last = Objects.requireNonNull(from);
		for (int i = 1; i <= 12; i++) {
			double t = i / 12.0;
			double lift = 4.0 * JumpModel.APEX * t * (1.0 - t);
			Vec3 point = Objects.requireNonNull(from.lerp(to, t).add(0.0, lift, 0.0));
			Gizmos.line(last, point, green);
			last = point;
		}
	}
}
