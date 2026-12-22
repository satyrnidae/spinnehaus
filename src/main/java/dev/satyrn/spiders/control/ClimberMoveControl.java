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
		Vec3 offset = this.targetOffset();
		Direction mainDir = Direction.getApproximateNearest(offset.x, offset.y, offset.z);
		double mainDistance = Math.abs(mainDir.getStepX() * offset.x) + Math.abs(mainDir.getStepY() * offset.y)
			+ Math.abs(mainDir.getStepZ() * offset.z);

		Vec3 jumpDir = null;
		if (this.turnsOntoSide(state.groundSide, mainDir, mainDistance)) {
			double across = acrossSqr(offset, mainDir);
			if (across < 0.707f) {
				offset = offset.subtract(this.side.getStepX() * 0.2f, this.side.getStepY() * 0.2f, this.side.getStepZ() * 0.2f);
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
		Vec3 offset = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getY(), this.wantedZ - this.mob.getZ());
		return this.side != null && this.block != null ? offset.add(this.sideOffset()) : offset;
	}

	/** Returns true if the target is far enough along its main direction that the mob must change to the path side. */
	private boolean turnsOntoSide(Direction ground, Direction mainDir, double mainDistance) {
		float reach = switch (mainDir) {
			case DOWN -> 0;
			case UP -> this.mob.getBbHeight();
			default -> this.mob.getBbWidth() * 0.5f;
		};
		return this.side != null && mainDistance > reach - 0.05f && ground != this.side
			&& ground.getAxis() != this.side.getAxis();
	}

	/** Returns the squared length of the part of the offset that is across the direction. */
	private static double acrossSqr(Vec3 offset, Direction direction) {
		double x = (1 - Math.abs(direction.getStepX())) * offset.x;
		double y = (1 - Math.abs(direction.getStepY())) * offset.y;
		double z = (1 - Math.abs(direction.getStepZ())) * offset.z;
		return x * x + y * y + z * z;
	}

	private void turnToward(Orientation orientation, Vec3 targetDir, double targetDist) {
		float rx = (float) orientation.localZ.dot(targetDir);
		float ry = (float) orientation.localX.dot(targetDir);
		// Near the target the direction is noise, and it can point backward. The mob keeps its yaw then.
		if (targetDist >= TURN_DEAD_ZONE) {
			this.mob.setYRot(this.rotlerp(this.mob.getYRot(), 270.0f - (float) Math.toDegrees(Mth.atan2(rx, ry)), 90.0f));
		}
	}

	/** Returns the direction of the jump that the mob needs to reach the target, or null. */
	private @Nullable Vec3 jumpDirection(ClimbState state, Vec3 offset, double targetDist, double mainDistance) {
		if (this.side == null) {
			return null;
		}
		if (targetDist < 0.1D && state.groundSide == this.side.getOpposite()) {
			return new Vec3(this.side.getStepX(), this.side.getStepY(), this.side.getStepZ());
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
					oy -= 0.1D;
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
