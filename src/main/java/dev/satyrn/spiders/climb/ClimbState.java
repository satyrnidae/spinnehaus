// Mutable climb state of one spider. Server logic reads and writes it.
// Ported from the fields of ClimberEntityMixin in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.climb;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;

public final class ClimbState {
	public static final Vec3 UP = new Vec3(0, 1, 0);
	public static final int MAX_ATTACHED_TICKS = 5;

	public double prevAttachmentOffsetX;
	public double prevAttachmentOffsetY;
	public double prevAttachmentOffsetZ;
	public double attachmentOffsetX;
	public double attachmentOffsetY;
	public double attachmentOffsetZ;

	public Vec3 attachmentNormal = UP;
	public Vec3 prevAttachmentNormal = UP;

	public double lastAttachmentOffsetX;
	public double lastAttachmentOffsetY;
	public double lastAttachmentOffsetZ;
	public Vec3 lastAttachmentOrientationNormal = UP;

	public int attachedTicks = MAX_ATTACHED_TICKS;

	public Vec3 attachedSides = Vec3.ZERO;
	public Vec3 prevAttachedSides = Vec3.ZERO;

	public boolean climbingDisabled;
	public float collisionsInclusionRange = 2.0f;
	public float collisionsSmoothingRange = 1.25f;

	public Orientation orientation = Orientation.fromNormal(UP);
	public Direction groundSide = Direction.DOWN;
	public Vec3 groundDirection = new Vec3(0, -1, 0);

	public Vec3 jumpDirection;

	public Vec3 preMovePosition;
	public double preMoveY;

	/** The jump pose, 0 to 1. At 1 the front of the mob is tilted up by the jump pitch. */
	public float jumpPose;

	public final Sent sent = new Sent();
	public final Behavior behavior = new Behavior();

	/** What the server told the clients last. */
	public static final class Sent {
		/** The ceiling state that the vanilla clients know. */
		public boolean ceiling;
		/** The state that clients with the mod know. */
		public Vec3 normal = Vec3.ZERO;
		public double offsetX;
		public double offsetY;
		public double offsetZ;
		public float bodyYaw;
		public float jumpPose;
	}

	/** Flags and timers of the goals. */
	public static final class Behavior {
		/** The mob tick count before which the mob throws no web. */
		public int nextWebTick;
		/** True if a spawner made the spider. It builds no house. */
		public boolean spawnerSpawned;
		/** The kills of the house that the spider holds as an infinite buff. 0 if it holds none. */
		public int buffKills;
		/** True if the spider left its house to fight. It flees at a lower health until it is healed at home. */
		public boolean emboldened;
		/** True while the flee goal runs: the spider runs to its house or waits in it. */
		public boolean fleeing;
		/** True if the spider lost its house while it fled. It runs from its target. */
		public boolean retreat;
		/** True while the spider walks away from its house on purpose. The return goal waits. */
		public boolean wandering;
		/** The tick count of the spider before which it does not leave its house. A return sets it. */
		public int homeUntil;
		/** The target of the spider in the last tick, or null. */
		public LivingEntity lastTarget;
		/** The number of ticks in a row that the spider has had a player as its target. */
		public int playerTargetTicks;
	}

	/** True if the spider hangs on a ceiling. A vanilla client then draws it upside down. */
	public boolean isOnCeiling() {
		return this.attachmentNormal.y < -0.5;
	}

	public Vec3 normalAt(float partialTicks) {
		return this.prevAttachmentNormal.add(this.attachmentNormal.subtract(this.prevAttachmentNormal).scale(partialTicks));
	}

	public float attachmentOffset(Direction.Axis axis, float partialTicks) {
		double prev;
		double cur;
		switch (axis) {
			case X -> {
				prev = this.prevAttachmentOffsetX;
				cur = this.attachmentOffsetX;
			}
			case Y -> {
				prev = this.prevAttachmentOffsetY;
				cur = this.attachmentOffsetY;
			}
			default -> {
				prev = this.prevAttachmentOffsetZ;
				cur = this.attachmentOffsetZ;
			}
		}
		return (float) (prev + (cur - prev) * partialTicks);
	}
}
