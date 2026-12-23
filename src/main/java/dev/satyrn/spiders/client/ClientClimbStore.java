// Client store of the climb state that the server sent. It interpolates the state between two ticks.
package dev.satyrn.spiders.client;

import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.net.ClimbStatePayload;
import dev.satyrn.spiders.path.JumpModel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public final class ClientClimbStore {
	private static final Map<Integer, Entry> ENTRIES = new HashMap<>();
	private static long tick;

	private ClientClimbStore() {
	}

	private static final class Entry {
		Vec3 prevNormal;
		Vec3 normal;
		Vec3 prevOffset;
		Vec3 offset;
		float prevYaw;
		float yaw;
		float prevPose;
		float pose;
		long updatedTick;
	}

	/**
	 * Returns the model rotation for a normal and a body yaw. The rotation is the surface orientation followed by the
	 * yaw of the body. The orientation changes its frame at one point of a turn, and the server changes the local
	 * yaw at the same time. The result stays continuous in world space when both come from the same tick.
	 */
	public static @NonNull Quaternionf rotation(Vec3 normal, float bodyYaw) {
		return rotation(normal, bodyYaw, 0.0F);
	}

	/**
	 * Returns the model rotation with a jump pose. The pose is 0 to 1. At 1 the front of the model is tilted up by the
	 * jump pitch, about the axis across the body.
	 */
	public static @NonNull Quaternionf rotation(Vec3 normal, float bodyYaw, float jumpPose) {
		Orientation o = Orientation.fromNormal(normal);
		float flip = Orientation.flip(o.componentZ, o.componentY, o.componentX, o.yaw);
		return new Quaternionf().rotateY((float) Math.toRadians(o.yaw)).rotateX((float) Math.toRadians(o.pitch))
			.rotateY((float) Math.toRadians(flip)).rotateY((float) Math.toRadians(180.0F - bodyYaw))
			// The model front is at -Z in model space. A positive rotation about X lifts that front.
			.rotateX((float) Math.toRadians(JumpModel.JUMP_PITCH * jumpPose));
	}

	public static void receive(ClimbStatePayload p) {
		Vec3 normal = new Vec3(p.normalX(), p.normalY(), p.normalZ());
		Vec3 offset = new Vec3(p.offsetX(), p.offsetY(), p.offsetZ());
		Entry e = ENTRIES.get(p.entityId());
		if (e == null) {
			e = new Entry();
			e.prevNormal = normal;
			e.prevOffset = offset;
			e.prevYaw = p.bodyYaw();
			e.prevPose = p.jumpPose();
		} else {
			e.prevNormal = e.normal;
			e.prevOffset = e.offset;
			e.prevYaw = e.yaw;
			e.prevPose = e.pose;
		}
		e.normal = normal;
		e.offset = offset;
		e.yaw = p.bodyYaw();
		e.pose = p.jumpPose();
		e.updatedTick = tick;
		ENTRIES.put(p.entityId(), e);
	}

	/** Runs at the end of each client tick. An entry without a new update stops its interpolation. */
	public static void tick() {
		tick++;
		for (Entry e : ENTRIES.values()) {
			if (e.updatedTick < tick - 1) {
				e.prevNormal = e.normal;
				e.prevOffset = e.offset;
				e.prevYaw = e.yaw;
				e.prevPose = e.pose;
			}
		}
	}

	public static void remove(int entityId) {
		ENTRIES.remove(entityId);
	}

	public static void clear() {
		ENTRIES.clear();
	}

	/** Returns the render data for a partial tick, or null if the server sent nothing for the entity. */
	public static @Nullable ClimbRenderData get(int entityId, float partialTicks) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return null;
		}
		Vec3 normal = e.prevNormal.add(e.normal.subtract(e.prevNormal).scale(partialTicks));
		if (normal.lengthSqr() < 1.0E-6) {
			return null;
		}
		normal = normal.normalize();
		Vec3 offset = e.prevOffset.add(e.offset.subtract(e.prevOffset).scale(partialTicks));
		Orientation orientation = Orientation.fromNormal(normal);
		float x = (float) (offset.x - normal.x * ClimbPhysics.VERTICAL_OFFSET);
		float y = (float) (offset.y - normal.y * ClimbPhysics.VERTICAL_OFFSET);
		float z = (float) (offset.z - normal.z * ClimbPhysics.VERTICAL_OFFSET);
		Vec3 prevNormal = e.prevNormal.lengthSqr() < 1.0E-6 ? normal : e.prevNormal.normalize();
		Quaternionf rotation = rotation(prevNormal, e.prevYaw, e.prevPose)
			.slerp(rotation(e.normal.lengthSqr() < 1.0E-6 ? normal : e.normal.normalize(), e.yaw, e.pose), partialTicks);
		return new ClimbRenderData(orientation, rotation, x, y, z);
	}
}
