// Move control of a climber. It turns toward the target in the local frame of the surface.
// Ported from ClimberMoveController in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.path.SurfaceSteering;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class ClimberMoveControl<T extends @NonNull Mob & @NonNull Climber> extends MoveControl<T>
	implements SurfaceSteering {
	/** The distance to the target in blocks below which the mob does not turn. */
	private static final double TURN_DEAD_ZONE = 0.1D;

	protected @Nullable BlockPos block;
	protected @Nullable Direction side;

	public ClimberMoveControl(T mob) {
		super(mob);
	}

	@Override
	public void setWantedPosition(double x, double y, double z, double speedModifier) {
		this.setWantedPosition(x, y, z, null, null, speedModifier);
	}

	@Override
	public void setWantedPosition(double x, double y, double z, @Nullable BlockPos block, @Nullable Direction side,
		double speedModifier) {
		super.setWantedPosition(x, y, z, speedModifier);
		this.block = block;
		this.side = side;
	}

	@Override
	public void hold() {
		this.operation = Operation.WAIT;
		this.mob.setZza(0);
		this.mob.setXxa(0);
	}

	@Override
	public void tick() {
		ClimbState state = this.mob.spiders$state();
		double baseSpeed = this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
		double speed = baseSpeed * this.speedModifier;

		if (this.operation == Operation.STRAFE) {
			this.operation = Operation.WAIT;
			this.mob.setSpeed((float) speed);
			this.mob.setZza(this.strafeForwards);
			this.mob.setXxa(this.strafeRight);
		} else if (this.operation == Operation.MOVE_TO) {
			this.operation = Operation.WAIT;
			this.moveTo(state, speed);
		} else if (this.operation == Operation.JUMPING) {
			this.mob.setSpeed((float) speed);
			if (this.mob.onGround()) {
				this.operation = Operation.WAIT;
			}
		} else {
			this.mob.setZza(0);
		}
	}

	private void moveTo(ClimbState state, double speed) {
		Vec3 offset = this.targetOffset();
		Direction mainDir = Direction.getApproximateNearest(offset.x, offset.y, offset.z);
		double mainDistance = Math.abs(mainDir.getStepX() * offset.x) + Math.abs(mainDir.getStepY() * offset.y)
			+ Math.abs(mainDir.getStepZ() * offset.z);

		Vec3 jumpDir = null;
		if (this.turnsOntoSide(state.groundSide, mainDir, mainDistance)) {
			double across = acrossSqr(offset, mainDir);
			if (across < 0.707f) {
				Direction side = Objects.requireNonNull(this.side);
				offset = offset.subtract(side.getStepX() * 0.2f, side.getStepY() * 0.2f, side.getStepZ() * 0.2f);
				if (across < 0.1f) {
					jumpDir = new Vec3(mainDir.getStepX(), mainDir.getStepY(), mainDir.getStepZ());
				}
			}
		}

		Orientation orientation = state.orientation;
		Vec3 up = orientation.getGlobal(this.mob.getYRot(), -90);
		Vec3 targetDir = offset.subtract(up.scale(offset.dot(up)));
		double targetDist = targetDir.length();

		if (targetDist < 0.0001D) {
			this.mob.setZza(0);
			return;
		}

		this.turnToward(orientation, targetDir.normalize(), targetDist);
		if (jumpDir == null) {
			jumpDir = this.jumpDirection(state, offset, targetDist, mainDistance);
		}
		this.advance(speed, jumpDir);
	}

	/** Returns the way from the mob to the wanted position, with the offset toward the path side. */
	private Vec3 targetOffset() {
		Vec3 offset = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getY(),
			this.wantedZ - this.mob.getZ());
		return this.side != null && this.block != null ? offset.add(this.sideOffset()) : offset;
	}

	/** Returns true if the target is far enough along its main direction that the mob must change to the path side. */
	private boolean turnsOntoSide(Direction ground, Direction mainDir, double mainDistance) {
		float reach = switch (mainDir) {
			case DOWN -> 0;
			case UP -> this.mob.getBbHeight();
			default -> this.mob.getBbWidth() * 0.5f;
		};
		Direction side = this.side;
		return side != null && mainDistance > reach - 0.05f && ground != side && ground.getAxis() != side.getAxis();
	}

	/** Returns the squared length of the part of the offset that is across the direction. */
	private static double acrossSqr(Vec3 offset, Direction direction) {
		double x = (1 - Math.abs(direction.getStepX())) * offset.x;
		double y = (1 - Math.abs(direction.getStepY())) * offset.y;
		double z = (1 - Math.abs(direction.getStepZ())) * offset.z;
		return x * x + y * y + z * z;
	}

	private void turnToward(Orientation orientation, @NonNull Vec3 targetDir, double targetDist) {
		float rx = (float) orientation.localZ.dot(targetDir);
		float ry = (float) orientation.localX.dot(targetDir);
		// Near the target the direction is noise, and it can point backward. The mob keeps its yaw then.
		if (targetDist >= TURN_DEAD_ZONE) {
			this.mob.setYRot(this.rotlerp(this.mob.getYRot(), 270.0f - (float) Math.toDegrees(Mth.atan2(rx, ry)), 90.0f));
		}
	}

	/** Returns the direction of the jump that the mob needs to reach the target, or null. */
	private @Nullable Vec3 jumpDirection(ClimbState state, Vec3 offset, double targetDist, double mainDistance) {
		Direction side = this.side;
		if (side == null) {
			return null;
		}
		if (targetDist < 0.1D && state.groundSide == side.getOpposite()) {
			return new Vec3(side.getStepX(), side.getStepY(), side.getStepZ());
		}
		boolean upright = Math.abs(state.groundDirection.y) > 0.5f;
		if (upright && !this.canAttachToward(offset) && this.wantedY > this.mob.getY() + 0.1f
			&& mainDistance > this.mob.maxUpStep()) {
			return new Vec3(0, 1, 0);
		}
		return null;
	}

	/** Returns true if the mob can attach to the path side and to the side toward the target. */
	private boolean canAttachToward(Vec3 offset) {
		return this.mob.spiders$rules().canAttachToSide(this.mob, this.side)
			&& this.mob.spiders$rules().canAttachToSide(this.mob, Direction.getApproximateNearest(offset.x, offset.y, offset.z));
	}

	/** Moves forward, or starts the jump. */
	private void advance(double speed, @Nullable Vec3 jumpDir) {
		this.mob.setZza((float) 1.0);
		if (jumpDir != null) {
			this.mob.setSpeed((float) speed * 0.5f);
			if (this.mob.getJumpControl() instanceof ClimberJumpControl jumpControl) {
				jumpControl.jump(jumpDir);
			}
		} else {
			this.mob.setSpeed((float) speed);
		}
	}

	/** Offset toward the path side, if the mob is above that side of the path block. */
	private @NonNull Vec3 sideOffset() {
		BlockPos block = Objects.requireNonNull(this.block);
		Direction side = Objects.requireNonNull(this.side);
		VoxelShape shape = this.mob.level().getBlockState(block).getCollisionShape(this.mob.level(), block);
		AABB aabb = this.mob.getBoundingBox();
		Direction.Axis axis = side.getAxis();
		int sign = side.getAxisDirection().getStep();

		if (!clearsFace(shape, aabb, 0.0)) {
			return Vec3.ZERO;
		}
		// If the mob is on the path side block, apply the offset only above that side of the shape
		if (aabb.intersects(new AABB(block.relative(side.getOpposite())))) {
			double allowed = shape.collide(axis, aabb.move(-block.getX(), -block.getY(), -block.getZ()), sign * 0.5f);
			if (!clearsFace(shape, aabb, allowed)) {
				return Vec3.ZERO;
			}
		}
		return new Vec3(side.getStepX() * 0.1D, side.getStepY() * 0.1D, side.getStepZ() * 0.1D);
	}

	/** True if the box, moved along the path side axis, is still in front of the face that the path side points at. */
	private boolean clearsFace(VoxelShape shape, AABB aabb, double move) {
		Direction side = Objects.requireNonNull(this.side);
		Direction.Axis axis = side.getAxis();
		double origin = Objects.requireNonNull(this.block).get(axis);
		if (side.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
			return aabb.min(axis) + move >= origin + shape.max(axis) - 0.01D;
		}
		return aabb.max(axis) + move <= origin + shape.min(axis) + 0.01D;
	}
}
