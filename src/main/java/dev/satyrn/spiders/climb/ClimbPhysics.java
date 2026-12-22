// Movement of a climber on any surface. The class works on a mob and a ClimbState.
// Ported from ClimberEntityMixin in Spiders 2.0 by TheCyberBrick (LGPL 2.1) to the 26.3 API.
package dev.satyrn.spiders.climb;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import dev.satyrn.spiders.mixin.LivingEntityInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ClimbPhysics {
	public static final float VERTICAL_OFFSET = 0.4f;

	private ClimbPhysics() {
	}

	// ---- collision boxes ----

	/** Calls the consumer for each box of a block that the mob can climb in the area. */
	public static void forEachClimbableBox(Mob mob, ClimbRules rules, AABB area, CollisionSmoothing.BoxConsumer consumer) {
		Level level = mob.level();
		CollisionContext context = CollisionContext.of(mob);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = Mth.floor(area.minX); x <= Mth.floor(area.maxX); x++) {
			for (int y = Mth.floor(area.minY); y <= Mth.floor(area.maxY); y++) {
				for (int z = Mth.floor(area.minZ); z <= Mth.floor(area.maxZ); z++) {
					pos.set(x, y, z);
					BlockState state = level.getBlockState(pos);
					if (state.isAir() || !rules.canClimbOnBlock(state)) {
						continue;
					}
					VoxelShape shape = state.getCollisionShape(level, pos, context);
					if (!shape.isEmpty()) {
						shape.move(pos.getX(), pos.getY(), pos.getZ())
							.forAllBoxes((x1, y1, z1, x2, y2, z2) -> consumer.accept(x1, y1, z1, x2, y2, z2));
					}
				}
			}
		}
	}

	private static List<AABB> climbableBoxes(Mob mob, ClimbRules rules, AABB area) {
		List<AABB> boxes = new ArrayList<>();
		forEachClimbableBox(mob, rules, area, (a, b, c, d, e, f) -> boxes.add(new AABB(a, b, c, d, e, f)));
		return boxes;
	}

	private static double offsetX(AABB aabb, AABB other, double offsetX) {
		if (other.maxY > aabb.minY && other.minY < aabb.maxY && other.maxZ > aabb.minZ && other.minZ < aabb.maxZ) {
			if (offsetX > 0.0D && other.maxX <= aabb.minX) {
				double dx = aabb.minX - other.maxX;
				if (dx < offsetX) {
					offsetX = dx;
				}
			} else if (offsetX < 0.0D && other.minX >= aabb.maxX) {
				double dx = aabb.maxX - other.minX;
				if (dx > offsetX) {
					offsetX = dx;
				}
			}
		}
		return offsetX;
	}

	private static double offsetY(AABB aabb, AABB other, double offsetY) {
		if (other.maxX > aabb.minX && other.minX < aabb.maxX && other.maxZ > aabb.minZ && other.minZ < aabb.maxZ) {
			if (offsetY > 0.0D && other.maxY <= aabb.minY) {
				double dy = aabb.minY - other.maxY;
				if (dy < offsetY) {
					offsetY = dy;
				}
			} else if (offsetY < 0.0D && other.minY >= aabb.maxY) {
				double dy = aabb.maxY - other.minY;
				if (dy > offsetY) {
					offsetY = dy;
				}
			}
		}
		return offsetY;
	}

	private static double offsetZ(AABB aabb, AABB other, double offsetZ) {
		if (other.maxX > aabb.minX && other.minX < aabb.maxX && other.maxY > aabb.minY && other.minY < aabb.maxY) {
			if (offsetZ > 0.0D && other.maxZ <= aabb.minZ) {
				double dz = aabb.minZ - other.maxZ;
				if (dz < offsetZ) {
					offsetZ = dz;
				}
			} else if (offsetZ < 0.0D && other.minZ >= aabb.maxZ) {
				double dz = aabb.maxZ - other.minZ;
				if (dz > offsetZ) {
					offsetZ = dz;
				}
			}
		}
		return offsetZ;
	}

	// ---- walking side ----

	/** Chooses the side of the mob that touches the surface. Runs at the start of each AI step. */
	public static void updateWalkingSide(Mob mob, ClimbState s, ClimbRules rules) {
		AABB entityBox = mob.getBoundingBox();
		double closestFacingDst = Double.MAX_VALUE;
		Direction closestFacing = null;
		Vec3 weighting = Vec3.ZERO;
		float stickingDistance = mob.zza != 0 ? 1.5f : 0.1f;

		for (Direction facing : Direction.values()) {
			if (!rules.canAttachToSide(mob, facing)) {
				continue;
			}
			AABB area = entityBox.inflate(0.2f).expandTowards(facing.getStepX() * stickingDistance,
				facing.getStepY() * stickingDistance, facing.getStepZ() * stickingDistance);
			double closestDst = Double.MAX_VALUE;
			for (AABB box : climbableBoxes(mob, rules, area)) {
				double d = switch (facing) {
					case EAST, WEST -> Math.abs(offsetX(entityBox, box, -facing.getStepX() * stickingDistance));
					case UP, DOWN -> Math.abs(offsetY(entityBox, box, -facing.getStepY() * stickingDistance));
					case NORTH, SOUTH -> Math.abs(offsetZ(entityBox, box, -facing.getStepZ() * stickingDistance));
				};
				closestDst = Math.min(closestDst, d);
			}
			if (closestDst < closestFacingDst) {
				closestFacingDst = closestDst;
				closestFacing = facing;
			}
			if (closestDst < Double.MAX_VALUE) {
				weighting = weighting.add(new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ())
					.scale(1 - Math.min(closestDst, stickingDistance) / stickingDistance));
			}
		}

		if (closestFacing == null) {
			s.groundSide = Direction.DOWN;
			s.groundDirection = new Vec3(0, -1, 0);
		} else {
			s.groundSide = closestFacing;
			s.groundDirection = weighting.normalize().add(0, -0.001f, 0).normalize();
		}
	}

	/** The farthest gap, in blocks, that a placed mob closes to a surface. */
	private static final double SNAP_RANGE = 0.3;
	private static final double SNAP_STEP = 0.02;

	/**
	 * Moves a mob that a player placed to the nearest surface in range, except the floor. A narrow mob that a spawn egg
	 * puts next to a wall has a gap of more than the sticking distance and would fall. A wide mob overlaps the wall
	 * already, so it needs no move.
	 */
	public static void snapToSurface(Mob mob) {
		AABB box = mob.getBoundingBox();
		Direction best = null;
		double bestGap = Double.MAX_VALUE;
		for (Direction facing : Direction.values()) {
			if (facing == Direction.DOWN) {
				continue;
			}
			for (double gap = 0.0; gap <= SNAP_RANGE; gap += SNAP_STEP) {
				AABB moved = box.move(facing.getStepX() * gap, facing.getStepY() * gap, facing.getStepZ() * gap);
				if (!mob.level().noCollision(mob, moved)) {
					// The box touches a block at this gap. The last free gap is the move.
					if (gap > 0.0 && gap < bestGap) {
						best = facing;
						bestGap = gap;
					}
					break;
				}
			}
		}
		if (best != null) {
			double move = Math.max(0.0, bestGap - SNAP_STEP);
			mob.setPos(mob.getX() + best.getStepX() * move, mob.getY() + best.getStepY() * move,
				mob.getZ() + best.getStepZ() * move);
		}
	}

	// ---- offsets and orientation ----

	/** Updates the attachment point, the surface normal, and the rotation of the mob. */
	public static void updateOffsetsAndOrientation(Mob mob, ClimbState s, ClimbRules rules) {
		Vec3 direction = s.orientation.getGlobal(mob.getYRot(), mob.getXRot());
		boolean isAttached = false;

		double baseStickingOffsetY = VERTICAL_OFFSET;
		Vec3 baseOrientationNormal = ClimbState.UP;

		if (!s.climbingDisabled && mob.onGround() && mob.getVehicle() == null) {
			Vec3 p = mob.position();
			Vec3 center = p.add(0, mob.getBbHeight() * 0.5f, 0);
			Vec3 pp = center;
			Vec3 pn = s.attachmentNormal.scale(-1);

			// Give a nudge toward the ground direction so that the mob does not stay in a wrong orientation
			double blend = 0.25D;
			Vec3 scaledGround = s.groundDirection.scale(blend);
			pp = pp.add(scaledGround.scale(-1));
			pn = pn.scale(1.0D - blend).add(scaledGround);

			AABB inclusionBox = new AABB(center, center).inflate(s.collisionsInclusionRange);
			CollisionSmoothing.Point point = CollisionSmoothing.findClosestPoint(
				(Consumer<CollisionSmoothing.BoxConsumer>) c -> forEachClimbableBox(mob, rules, inclusionBox, c),
				pp, pn, s.collisionsSmoothingRange, 0.5f, 1.0f, 0.001f, 20, 0.05f, center);

			AABB entityBox = mob.getBoundingBox();
			if (point != null) {
				Vec3 pos = point.position();
				double dx = Math.max(entityBox.minX - pos.x, pos.x - entityBox.maxX);
				double dy = Math.max(entityBox.minY - pos.y, pos.y - entityBox.maxY);
				double dz = Math.max(entityBox.minZ - pos.z, pos.z - entityBox.maxZ);
				if (Math.max(dx, Math.max(dy, dz)) < 0.5f) {
					isAttached = true;
					s.lastAttachmentOffsetX = Mth.clamp(pos.x - p.x, -mob.getBbWidth() / 2, mob.getBbWidth() / 2);
					s.lastAttachmentOffsetY = Mth.clamp(pos.y - p.y, 0, mob.getBbHeight());
					s.lastAttachmentOffsetZ = Mth.clamp(pos.z - p.z, -mob.getBbWidth() / 2, mob.getBbWidth() / 2);
					s.lastAttachmentOrientationNormal = point.normal();
				}
			}
		}

		s.prevAttachmentOffsetX = s.attachmentOffsetX;
		s.prevAttachmentOffsetY = s.attachmentOffsetY;
		s.prevAttachmentOffsetZ = s.attachmentOffsetZ;
		s.prevAttachmentNormal = s.attachmentNormal;

		float attachmentBlend = s.attachedTicks * 0.2f;
		s.attachmentOffsetX = (s.lastAttachmentOffsetX) * attachmentBlend;
		s.attachmentOffsetY = baseStickingOffsetY + (s.lastAttachmentOffsetY - baseStickingOffsetY) * attachmentBlend;
		s.attachmentOffsetZ = (s.lastAttachmentOffsetZ) * attachmentBlend;
		s.attachmentNormal = baseOrientationNormal
			.add(s.lastAttachmentOrientationNormal.subtract(baseOrientationNormal).scale(attachmentBlend)).normalize();

		s.attachedTicks = isAttached ? Math.min(ClimbState.MAX_ATTACHED_TICKS, s.attachedTicks + 1)
			: Math.max(0, s.attachedTicks - 1);

		s.orientation = Orientation.fromNormal(s.attachmentNormal);

		float[] rotations = s.orientation.getLocalRotation(direction);
		float yawDelta = rotations[0] - mob.getYRot();
		float pitchDelta = rotations[1] - mob.getXRot();

		mob.setYRot(Mth.wrapDegrees(mob.getYRot() + yawDelta));
		mob.yRotO = wrapAngleInRange(mob.yRotO, mob.getYRot());
		mob.yBodyRot = Mth.wrapDegrees(mob.yBodyRot + yawDelta);
		mob.yBodyRotO = wrapAngleInRange(mob.yBodyRotO, mob.yBodyRot);
		mob.yHeadRot = Mth.wrapDegrees(mob.yHeadRot + yawDelta);
		mob.yHeadRotO = wrapAngleInRange(mob.yHeadRotO, mob.yHeadRot);
		mob.setXRot(Mth.wrapDegrees(mob.getXRot() + pitchDelta));
		mob.xRotO = wrapAngleInRange(mob.xRotO, mob.getXRot());
	}

	private static float wrapAngleInRange(float angle, float target) {
		while (target - angle < -180.0F) {
			angle -= 360.0F;
		}
		while (target - angle >= 180.0F) {
			angle += 360.0F;
		}
		return angle;
	}

	// ---- travel ----

	/** Runs instead of LivingEntity.travel. Returns true if the climber travel replaced the vanilla travel. */
	public static boolean travel(Mob mob, ClimbState s, ClimbRules rules, Vec3 input) {
		s.climbingDisabled = false;
		if (mob.isInWater() && mob.isAffectedByFluids() && !mob.canStandOnFluid(mob.level().getFluidState(mob.blockPosition()))
			&& !rules.canClimbInWater()) {
			s.climbingDisabled = true;
			return false;
		}
		if (mob.isInLava() && mob.isAffectedByFluids() && !mob.canStandOnFluid(mob.level().getFluidState(mob.blockPosition()))
			&& !rules.canClimbInLava()) {
			s.climbingDisabled = true;
			return false;
		}
		travelOnGround(mob, s, rules, input);
		updateOffsetsAndOrientation(mob, s, rules);
		return true;
	}

	private static double stickingGravity(Mob mob) {
		return mob.isNoGravity() ? 0 : ((LivingEntityInvoker) mob).spiders$effectiveGravity();
	}

	private static Vec3 stickingForce(Mob mob, ClimbState s) {
		double uprightness = Math.max(s.attachmentNormal.y, 0);
		double gravity = stickingGravity(mob);
		double force = gravity * uprightness + 0.08D * (1 - uprightness);
		return s.groundDirection.scale(force);
	}

	private static float blockFriction(Mob mob, ClimbState s, ClimbRules rules) {
		if (!mob.onGround()) {
			return 1.0f;
		}
		BlockPos pos = BlockPos.containing(mob.position()).relative(s.groundSide);
		return rules.blockFriction(mob, pos);
	}

	private static void travelOnGround(Mob mob, ClimbState s, ClimbRules rules, Vec3 relative) {
		Orientation orientation = s.orientation;
		Vec3 forwardVector = orientation.getGlobal(mob.getYRot(), 0);
		Vec3 strafeVector = orientation.getGlobal(mob.getYRot() - 90.0f, 0);
		Vec3 upVector = orientation.getGlobal(mob.getYRot(), -90.0f);
		Vec3 stickingForce = stickingForce(mob, s);

		float forward = (float) relative.z;
		float strafe = (float) relative.x;

		if (forward != 0 || strafe != 0) {
			float friction = blockFriction(mob, s, rules);
			float f = forward * forward + strafe * strafe;
			if (f >= 1.0E-4F) {
				f = inputSpeed(mob, friction) / Math.max(Mth.sqrt(f), 1.0f);
				forward *= f;
				strafe *= f;

				Vec3 movementOffset = new Vec3(forwardVector.x * forward + strafeVector.x * strafe,
					forwardVector.y * forward + strafeVector.y * strafe, forwardVector.z * forward + strafeVector.z * strafe);
				float moveSpeed = Mth.sqrt(forward * forward + strafe * strafe);
				stickingForce = accelerate(mob, movementOffset, moveSpeed, upVector, stickingForce);
			}
		}

		mob.setDeltaMovement(mob.getDeltaMovement().add(stickingForce));
		moveAndRecordSides(mob, s);
		Vec3 motion = applyDrag(mob, s, rules, upVector);
		followSurface(mob, s, upVector, motion);
		mob.calculateEntityAnimation(true);
	}

	/** Returns the speed that the movement input of the mob gives on its surface. */
	private static float inputSpeed(Mob mob, float friction) {
		if (!mob.onGround()) {
			return ((LivingEntityInvoker) mob).spiders$flyingSpeed();
		}
		return friction > 0.6f ? mob.getSpeed() * (0.21600002F / (friction * friction * friction)) : mob.getSpeed();
	}

	/**
	 * Adds the movement input to the motion of the mob, along the surface. Returns the sticking force without its part
	 * along the surface movement.
	 */
	private static Vec3 accelerate(Mob mob, Vec3 movementOffset, float moveSpeed, Vec3 upVector, Vec3 stickingForce) {
		Vec3 movementDir = probeMovement(mob, movementOffset);
		Vec3 collisionNormal = probeCollisionNormal(mob, movementDir, upVector);

		// Movement vector projected to the surface
		Vec3 surfaceMovementDir = movementDir.subtract(collisionNormal.scale(collisionNormal.dot(movementDir))).normalize();
		boolean isInnerCorner = Math.abs(collisionNormal.x) + Math.abs(collisionNormal.y)
			+ Math.abs(collisionNormal.z) > 1.0001f;
		// Do not project across an inner corner, or the mob gets stuck in the corner
		if (!isInnerCorner) {
			movementDir = surfaceMovementDir;
		}
		mob.setDeltaMovement(mob.getDeltaMovement().add(movementDir.scale(moveSpeed)));
		// Remove the sticking force along the surface movement
		return stickingForce.subtract(surfaceMovementDir.scale(surfaceMovementDir.normalize().dot(stickingForce)));
	}

	/** Returns the direction in which the mob would move. The mob does not move. */
	private static Vec3 probeMovement(Mob mob, Vec3 movementOffset) {
		Vec3 start = mob.position();
		Vec3 motion = mob.getDeltaMovement();
		mob.move(MoverType.SELF, movementOffset);
		Vec3 movementDir = mob.position().subtract(start).normalize();
		mob.setPos(start);
		mob.setDeltaMovement(motion);
		return movementDir;
	}

	/** Returns the normal of the surfaces that stop a small move toward the ground. The mob does not move. */
	private static Vec3 probeCollisionNormal(Mob mob, Vec3 movementDir, Vec3 upVector) {
		Vec3 start = mob.position();
		Vec3 motion = mob.getDeltaMovement();
		Vec3 probeVector = new Vec3(
			Math.abs(movementDir.x) < 0.001D ? -Math.signum(upVector.x) : 0,
			Math.abs(movementDir.y) < 0.001D ? -Math.signum(upVector.y) : 0,
			Math.abs(movementDir.z) < 0.001D ? -Math.signum(upVector.z) : 0).normalize().scale(0.0001D);
		mob.move(MoverType.SELF, probeVector);
		Vec3 moved = mob.position().subtract(start);
		Vec3 collisionNormal = new Vec3(
			Math.abs(moved.x - probeVector.x) > 0.000001D ? Math.signum(-probeVector.x) : 0,
			Math.abs(moved.y - probeVector.y) > 0.000001D ? Math.signum(-probeVector.y) : 0,
			Math.abs(moved.z - probeVector.z) > 0.000001D ? Math.signum(-probeVector.z) : 0).normalize();
		mob.setPos(start);
		mob.setDeltaMovement(motion);
		return collisionNormal;
	}

	/** Moves the mob by its motion, and records the sides that stop it. */
	private static void moveAndRecordSides(Mob mob, ClimbState s) {
		Vec3 before = mob.position();
		Vec3 motion = mob.getDeltaMovement();
		mob.move(MoverType.SELF, motion);
		Vec3 after = mob.position();

		s.prevAttachedSides = s.attachedSides;
		s.attachedSides = new Vec3(
			Math.abs(after.x - before.x - motion.x) > 0.001D ? -Math.signum(motion.x) : 0,
			Math.abs(after.y - before.y - motion.y) > 0.001D ? -Math.signum(motion.y) : 0,
			Math.abs(after.z - before.z - motion.z) > 0.001D ? -Math.signum(motion.z) : 0);
	}

	/**
	 * Slows the motion along the surface by the friction of the block, and across it by the air. Returns the motion before
	 * the drag.
	 */
	private static Vec3 applyDrag(Mob mob, ClimbState s, ClimbRules rules, Vec3 upVector) {
		float slipperiness = 0.91f;
		if (mob.onGround()) {
			mob.resetFallDistance();
			slipperiness = blockFriction(mob, s, rules) * 0.91f;
		}

		Vec3 motion = mob.getDeltaMovement();
		Vec3 orthogonalMotion = upVector.scale(upVector.dot(motion));
		Vec3 tangentialMotion = motion.subtract(orthogonalMotion);
		mob.setDeltaMovement(tangentialMotion.x * slipperiness + orthogonalMotion.x * 0.98f,
			tangentialMotion.y * slipperiness + orthogonalMotion.y * 0.98f,
			tangentialMotion.z * slipperiness + orthogonalMotion.z * 0.98f);
		return motion;
	}

	/** Moves the mob to the new surface if it left the surface that stopped it in the move before. */
	private static void followSurface(Mob mob, ClimbState s, Vec3 upVector, Vec3 motion) {
		boolean detachedX = s.attachedSides.x != s.prevAttachedSides.x && Math.abs(s.attachedSides.x) < 0.001D;
		boolean detachedY = s.attachedSides.y != s.prevAttachedSides.y && Math.abs(s.attachedSides.y) < 0.001D;
		boolean detachedZ = s.attachedSides.z != s.prevAttachedSides.z && Math.abs(s.attachedSides.z) < 0.001D;

		if (detachedX || detachedY || detachedZ) {
			attachToNewSurface(mob, s, upVector, motion, detachedX, detachedY, detachedZ);
		}
	}

	private static void attachToNewSurface(Mob mob, ClimbState s, Vec3 upVector, Vec3 motion, boolean detachedX,
		boolean detachedY, boolean detachedZ) {
		var stepAttribute = mob.getAttribute(Attributes.STEP_HEIGHT);
		double stepHeight = stepAttribute.getBaseValue();
		stepAttribute.setBaseValue(0);

		boolean prevOnGround = mob.onGround();
		boolean prevHorizontal = mob.horizontalCollision;
		boolean prevVertical = mob.verticalCollision;

		Vec3 start = mob.position();

		// Offset so that the box moves above the new surface
		mob.move(MoverType.SELF, new Vec3(detachedX ? -s.prevAttachedSides.x * 0.25f : 0,
			detachedY ? -s.prevAttachedSides.y * 0.25f : 0, detachedZ ? -s.prevAttachedSides.z * 0.25f : 0));

		Vec3 axis = s.prevAttachedSides.normalize();
		Vec3 attachVector = upVector.scale(-1);
		attachVector = attachVector.subtract(axis.scale(axis.dot(attachVector)));
		if (Math.abs(attachVector.x) > Math.abs(attachVector.y) && Math.abs(attachVector.x) > Math.abs(attachVector.z)) {
			attachVector = new Vec3(Math.signum(attachVector.x), 0, 0);
		} else if (Math.abs(attachVector.y) > Math.abs(attachVector.z)) {
			attachVector = new Vec3(0, Math.signum(attachVector.y), 0);
		} else {
			attachVector = new Vec3(0, 0, Math.signum(attachVector.z));
		}

		double attachDst = motion.length() + 0.1f;
		Vec3 motionAfter = mob.getDeltaMovement();

		// Offset the box toward the new surface until it touches
		for (int i = 0; i < 2 && !mob.onGround(); i++) {
			mob.move(MoverType.SELF, attachVector.scale(attachDst));
		}

		stepAttribute.setBaseValue(stepHeight);

		if (!mob.onGround()) {
			// Attaching failed, fall back to the previous position
			mob.setPos(start);
			mob.setDeltaMovement(motionAfter);
			mob.setOnGround(prevOnGround);
			mob.horizontalCollision = prevHorizontal;
			mob.verticalCollision = prevVertical;
		} else {
			mob.setDeltaMovement(Vec3.ZERO);
		}
	}

	// ---- move hooks ----

	public static void beforeMove(Mob mob, ClimbState s) {
		s.preMovePosition = mob.position();
		s.preMoveY = mob.getY();
	}

	public static void afterMove(Mob mob, ClimbState s, Vec3 requested) {
		if (Math.abs(mob.getY() - s.preMoveY - requested.y) > 0.000001D) {
			mob.setDeltaMovement(mob.getDeltaMovement().multiply(1, 0, 1));
		}
		if (mob.horizontalCollision || mob.verticalCollision) {
			mob.setOnGround(true);
		}
	}

	// ---- jump ----

	/** Replaces the vanilla jump if the climber has a jump direction. Returns true if it jumped. */
	public static boolean jump(Mob mob, ClimbState s) {
		if (s.jumpDirection == null) {
			return false;
		}
		float jumpStrength = ((LivingEntityInvoker) mob).spiders$jumpPower();
		if (jumpStrength <= 1.0E-5F) {
			return true;
		}
		Vec3 dir = s.jumpDirection;
		Vec3 motion = mob.getDeltaMovement();
		Vec3 orthogonal = dir.scale(dir.dot(motion));
		Vec3 tangential = motion.subtract(orthogonal);
		mob.setDeltaMovement(tangential.x + dir.x * jumpStrength, tangential.y + dir.y * jumpStrength,
			tangential.z + dir.z * jumpStrength);
		if (mob.isSprinting()) {
			mob.setDeltaMovement(mob.getDeltaMovement().add(s.orientation.getGlobal(mob.getYRot(), 0).scale(0.2f)));
		}
		return true;
	}

	// ---- on position ----

	/** Returns the block under the climber, relative to its surface. Returns null to keep the vanilla position. */
	public static BlockPos adjustedOnPos(Mob mob, ClimbState s) {
		float offset = VERTICAL_OFFSET + 0.2f;
		int x = Mth.floor(mob.getX() + s.attachmentOffsetX - (float) s.attachmentNormal.x * offset);
		int y = Mth.floor(mob.getY() + s.attachmentOffsetY - (float) s.attachmentNormal.y * offset);
		int z = Mth.floor(mob.getZ() + s.attachmentOffsetZ - (float) s.attachmentNormal.z * offset);
		BlockPos pos = new BlockPos(x, y, z);
		Level level = mob.level();
		if (level.getBlockState(pos).isAir() && s.attachmentNormal.y < 0.0f) {
			BlockPos below = pos.below();
			BlockState belowState = level.getBlockState(below);
			if (belowState.getCollisionShape(level, below, CollisionContext.of(mob)).max(Direction.Axis.Y) > 1.0) {
				return below;
			}
		}
		return pos;
	}
}
