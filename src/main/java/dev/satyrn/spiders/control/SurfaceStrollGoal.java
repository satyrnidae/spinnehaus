// A random stroll goal for a climber. It picks points next to walls and ceilings, not only on the floor.
// A climber on the floor may also walk to a plain floor point. A climber on a wall or a ceiling walks to surface points only.
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.path.SurfaceNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class SurfaceStrollGoal extends RandomStrollGoal {
	/** The number of random points that the goal tries before it gives up. */
	private static final int TRIES = 8;
	private static final int RANGE_XZ = 10;
	private static final int RANGE_Y = 7;
	/** A point nearer than this to the mob, in blocks, makes a short shuffle, so the goal skips it. */
	private static final double MIN_DISTANCE = 3.0;

	public SurfaceStrollGoal(PathfinderMob mob, double speedModifier) {
		super(mob, speedModifier);
	}

	/** Returns the cell of the point that the goal chose last. */
	public BlockPos wanted() {
		return BlockPos.containing(this.wantedX, this.wantedY, this.wantedZ);
	}

	@Override
	protected @Nullable Vec3 getPosition() {
		BlockPos origin = this.mob.blockPosition();
		Vec3 from = this.mob.getBoundingBox().getCenter();
		for (int i = 0; i < TRIES; i++) {
			// A ray in a random direction ends at a surface. The free cell in front of the surface is the point.
			Vec3 direction = new Vec3(this.mob.getRandom().nextGaussian(), this.mob.getRandom().nextGaussian(),
				this.mob.getRandom().nextGaussian());
			if (direction.lengthSqr() < 1.0E-4) {
				continue;
			}
			Vec3 to = from.add(direction.normalize().scale(RANGE_XZ));
			BlockHitResult hit = this.mob.level().clip(
				new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.mob));
			if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() == Direction.UP) {
				continue;
			}
			BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
			if (pos.distSqr(origin) >= MIN_DISTANCE * MIN_DISTANCE && isSurfaceCell(this.mob, pos)) {
				Path path = this.probe(pos);
				if (path != null && path.canReach() && path.getNodeCount() > 1) {
					return Vec3.atCenterOf(pos);
				}
			}
		}
		if (((Climber) this.mob).spiders$state().groundSide == Direction.DOWN) {
			// No wall point is in reach. A mob on the floor walks to a floor point.
			Vec3 floor = DefaultRandomPos.getPos(this.mob, RANGE_XZ, RANGE_Y);
			if (floor != null) {
				Path path = this.probe(BlockPos.containing(floor));
				if (path != null && path.canReach()) {
					return floor;
				}
			}
		}
		return null;
	}

	/** Tests a cell without a change to the steering of the mob. */
	private @Nullable Path probe(BlockPos pos) {
		return this.mob.getNavigation() instanceof SurfaceNavigation<?> navigation ? navigation.probePath(pos, 0)
			: this.mob.getNavigation().createPath(pos, 0);
	}

	/** Returns true if the cell is free and touches a wall or a ceiling. */
	static boolean isSurfaceCell(PathfinderMob mob, BlockPos pos) {
		if (!mob.level().getBlockState(pos).getCollisionShape(mob.level(), pos).isEmpty()) {
			return false;
		}
		for (Direction direction : Direction.values()) {
			if (direction != Direction.DOWN) {
				BlockPos neighbor = pos.relative(direction);
				if (!mob.level().getBlockState(neighbor).getCollisionShape(mob.level(), neighbor).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}
}
