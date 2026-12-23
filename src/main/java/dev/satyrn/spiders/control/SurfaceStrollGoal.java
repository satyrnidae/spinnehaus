// A random stroll goal for a climber. It picks points next to walls and ceilings, not only on the floor.
// A climber on the floor may also walk to a plain floor point. A climber on a wall or a ceiling walks to surface points
// only.
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbRules;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.path.SurfacePathFinder;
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
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class SurfaceStrollGoal extends RandomStrollGoal {
	/** The number of random points that the goal tries before it gives up. */
	private static final int TRIES = 8;
	/** The number of floor points that one check tests with a path search. */
	private static final int FLOOR_PROBES = 3;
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
		Vec3 point = this.surfacePoint();
		if (point != null || Climber.stateOf(this.mob).groundSide != Direction.DOWN) {
			return point;
		}
		// No wall point is in reach. A mob on the floor walks to a floor point.
		return this.floorPoint();
	}

	/** Returns a reachable point next to a wall or a ceiling, or null. */
	private @Nullable Vec3 surfacePoint() {
		BlockPos origin = this.mob.blockPosition();
		Vec3 from = this.mob.getBoundingBox().getCenter();
		for (int i = 0; i < TRIES; i++) {
			BlockPos pos = this.cellAtRayEnd(from);
			if (pos == null || pos.distSqr(origin) < MIN_DISTANCE * MIN_DISTANCE || !isSurfaceCell(this.mob, pos)) {
				continue;
			}
			Path path = this.probe(pos);
			if (path != null && path.canReach() && path.getNodeCount() > 1) {
				return Vec3.atCenterOf(pos);
			}
		}
		return null;
	}

	/** Casts a ray in a random direction. Returns the free cell in front of the surface that it hits, or null. */
	private @Nullable BlockPos cellAtRayEnd(Vec3 from) {
		Vec3 direction = new Vec3(this.mob.getRandom().nextGaussian(), this.mob.getRandom().nextGaussian(),
			this.mob.getRandom().nextGaussian());
		if (direction.lengthSqr() < 1.0E-4) {
			return null;
		}
		Vec3 to = from.add(direction.normalize().scale(RANGE_XZ));
		BlockHitResult hit = this.mob.level().clip(
			new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.mob));
		return hit.getType() != HitResult.Type.BLOCK || hit.getDirection() == Direction.UP ? null
			: hit.getBlockPos().relative(hit.getDirection());
	}

	/** Returns a reachable floor point that is not too near, or null. */
	private @Nullable Vec3 floorPoint() {
		int probes = 0;
		for (int i = 0; i < TRIES && probes < FLOOR_PROBES; i++) {
			Vec3 floor = DefaultRandomPos.getPos(this.mob, RANGE_XZ, RANGE_Y);
			if (floor == null || floor.distanceToSqr(this.mob.position()) < MIN_DISTANCE * MIN_DISTANCE) {
				continue;
			}
			probes++;
			Path path = this.probe(BlockPos.containing(floor));
			if (path != null && path.canReach()) {
				return floor;
			}
		}
		return null;
	}

	/** Tests a cell without a change to the steering of the mob. A test counts the calls. */
	protected @Nullable Path probe(@NonNull BlockPos pos) {
		return this.mob.getNavigation() instanceof SurfaceNavigation<?> navigation ? navigation.probePath(pos, 0)
			: this.mob.getNavigation().createPath(pos, 0);
	}

	/** Returns true if the cell is free and the mob can cling to a wall or a ceiling there. */
	public static boolean isSurfaceCell(PathfinderMob mob, BlockPos pos) {
		if (!SurfacePathFinder.isFree(mob.level(), pos)) {
			return false;
		}
		ClimbRules rules = ((Climber) mob).spiders$rules();
		for (Direction direction : Direction.values()) {
			if (direction != Direction.DOWN && SurfacePathFinder.isSupported(mob.level(), pos, direction, rules)) {
				return true;
			}
		}
		return false;
	}
}
