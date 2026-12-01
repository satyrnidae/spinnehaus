// Move control of a climber. It turns toward the target in the local frame of the surface.
// Ported from ClimberMoveController in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.climb.Orientation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public class ClimberMoveControl<T extends Mob & Climber> extends MoveControl<T> {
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

	/** Sets the target and the block side that the path uses. */
	public void setWantedPosition(double x, double y, double z, @Nullable BlockPos block, @Nullable Direction side,
		double speedModifier) {
		super.setWantedPosition(x, y, z, speedModifier);
		this.block = block;
		this.side = side;
	}

	/** Stops the move input. The mob keeps its motion, for example in the air during a jump. */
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
			float forward = this.strafeForwards;
			float strafe = this.strafeRight;
			float moveSpeed = Mth.sqrt(forward * forward + strafe * strafe);
			if (moveSpeed < 1.0F) {
				moveSpeed = 1.0F;
			}
			moveSpeed = (float) speed / moveSpeed;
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
		double dx = this.wantedX - this.mob.getX();
		double dy = this.wantedY - this.mob.getY();
		double dz = this.wantedZ - this.mob.getZ();

		if (this.side != null && this.block != null) {
			Vec3 offset = this.sideOffset();
			dx += offset.x;
			dy += offset.y;
			dz += offset.z;
		}

		Direction mainOffsetDir = Direction.getApproximateNearest(dx, dy, dz);
		float reach = switch (mainOffsetDir) {
			case DOWN -> 0;
			case UP -> this.mob.getBbHeight();
			default -> this.mob.getBbWidth() * 0.5f;
		};
		double verticalOffset = Math.abs(mainOffsetDir.getStepX() * dx) + Math.abs(mainOffsetDir.getStepY() * dy)
			+ Math.abs(mainOffsetDir.getStepZ() * dz);

		Direction groundDir = state.groundSide;
		Vec3 jumpDir = null;

		if (this.side != null && verticalOffset > reach - 0.05f && groundDir != this.side
			&& groundDir.getAxis() != this.side.getAxis()) {
			double hdx = (1 - Math.abs(mainOffsetDir.getStepX())) * dx;
			double hdy = (1 - Math.abs(mainOffsetDir.getStepY())) * dy;
			double hdz = (1 - Math.abs(mainOffsetDir.getStepZ())) * dz;
			double hdsq = hdx * hdx + hdy * hdy + hdz * hdz;
			if (hdsq < 0.707f) {
				dx -= this.side.getStepX() * 0.2f;
				dy -= this.side.getStepY() * 0.2f;
				dz -= this.side.getStepZ() * 0.2f;
				if (hdsq < 0.1f) {
					jumpDir = new Vec3(mainOffsetDir.getStepX(), mainOffsetDir.getStepY(), mainOffsetDir.getStepZ());
				}
			}
		}

		Orientation orientation = state.orientation;
		Vec3 up = orientation.getGlobal(this.mob.getYRot(), -90);
		Vec3 offset = new Vec3(dx, dy, dz);
		Vec3 targetDir = offset.subtract(up.scale(offset.dot(up)));
		double targetDist = targetDir.length();
		targetDir = targetDir.normalize();

		if (targetDist < 0.0001D) {
			this.mob.setZza(0);
			return;
		}

		float rx = (float) orientation.localZ.dot(targetDir);
		float ry = (float) orientation.localX.dot(targetDir);
		// Near the target the direction is noise, and it can point backward. The mob keeps its yaw then.
		if (targetDist >= TURN_DEAD_ZONE) {
			this.mob.setYRot(this.rotlerp(this.mob.getYRot(), 270.0f - (float) Math.toDegrees(Mth.atan2(rx, ry)), 90.0f));
		}

		if (jumpDir == null && this.side != null && targetDist < 0.1D && groundDir == this.side.getOpposite()) {
			jumpDir = new Vec3(this.side.getStepX(), this.side.getStepY(), this.side.getStepZ());
		}
		if (jumpDir == null && this.side != null && Math.abs(state.groundDirection.y) > 0.5f
			&& (!this.mob.spiders$rules().canAttachToSide(this.mob, this.side)
				|| !this.mob.spiders$rules().canAttachToSide(this.mob, Direction.getApproximateNearest(dx, dy, dz)))
			&& this.wantedY > this.mob.getY() + 0.1f && verticalOffset > this.mob.maxUpStep()) {
			jumpDir = new Vec3(0, 1, 0);
		}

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
	private Vec3 sideOffset() {
		VoxelShape shape = this.mob.level().getBlockState(this.block).getCollisionShape(this.mob.level(), this.block);
		AABB aabb = this.mob.getBoundingBox();
		double ox = 0;
		double oy = 0;
		double oz = 0;
		BlockPos b = this.block;

		switch (this.side) {
			case DOWN -> {
				if (aabb.minY >= b.getY() + shape.max(Direction.Axis.Y) - 0.01D) {
					ox -= 0.1D;
				}
			}
			case UP -> {
				if (aabb.maxY <= b.getY() + shape.min(Direction.Axis.Y) + 0.01D) {
					oy += 0.1D;
				}
			}
			case WEST -> {
				if (aabb.minX >= b.getX() + shape.max(Direction.Axis.X) - 0.01D) {
					ox -= 0.1D;
				}
			}
			case EAST -> {
				if (aabb.maxX <= b.getX() + shape.min(Direction.Axis.X) + 0.01D) {
					ox += 0.1D;
				}
			}
			case NORTH -> {
				if (aabb.minZ >= b.getZ() + shape.max(Direction.Axis.Z) - 0.01D) {
					oz -= 0.1D;
				}
			}
			case SOUTH -> {
				if (aabb.maxZ <= b.getZ() + shape.min(Direction.Axis.Z) + 0.01D) {
					oz += 0.1D;
				}
			}
		}

		AABB blockAabb = new AABB(b.relative(this.side.getOpposite()));
		// If the mob is on the path side block, apply the offsets only above that side of the shape
		if (aabb.intersects(blockAabb)) {
			Direction.Axis axis = this.side.getAxis();
			double offset = switch (axis) {
				case X -> this.side.getStepX() * 0.5f;
				case Y -> this.side.getStepY() * 0.5f;
				case Z -> this.side.getStepZ() * 0.5f;
			};
			double allowed = shape.collide(axis, aabb.move(-b.getX(), -b.getY(), -b.getZ()), offset);
			switch (this.side) {
				case DOWN -> {
					if (aabb.minY + allowed < b.getY() + shape.max(Direction.Axis.Y) - 0.01D) {
						oy = 0;
					}
				}
				case UP -> {
					if (aabb.maxY + allowed > b.getY() + shape.min(Direction.Axis.Y) + 0.01D) {
						oy = 0;
					}
				}
				case WEST -> {
					if (aabb.minX + allowed < b.getX() + shape.max(Direction.Axis.X) - 0.01D) {
						ox = 0;
					}
				}
				case EAST -> {
					if (aabb.maxX + allowed > b.getX() + shape.min(Direction.Axis.X) + 0.01D) {
						ox = 0;
					}
				}
				case NORTH -> {
					if (aabb.minZ + allowed < b.getZ() + shape.max(Direction.Axis.Z) - 0.01D) {
						oz = 0;
					}
				}
				case SOUTH -> {
					if (aabb.maxZ + allowed > b.getZ() + shape.min(Direction.Axis.Z) + 0.01D) {
						oz = 0;
					}
				}
			}
		}
		return new Vec3(ox, oy, oz);
	}
}
