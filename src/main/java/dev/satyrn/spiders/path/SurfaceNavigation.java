// Navigation of a climber. It follows paths over floors, walls and ceilings.
package dev.satyrn.spiders.path;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class SurfaceNavigation<T extends @NonNull Mob & @NonNull Climber> extends PathNavigation {
	private static final double REACH_XZ = 0.5;
	private static final double REACH_Y = 0.5;
	/** Nodes that the climber may skip. A larger value avoids backtracking when the path updates. */
	private static final int LOOK_AHEAD = 4;
	/** The distance beyond the center of the launch cell at which the mob jumps, in blocks. */
	private static final double LAUNCH_AHEAD = 0.1;
	/** The mob must land within this distance of the center of the landing cell, in blocks. */
	private static final double LANDING_REACH = 1.2;
	private static final int MAX_JUMP_TICKS = 60;
	/** The time in ticks without jump moves after a missed jump. */
	private static final int JUMP_COOLDOWN = 100;

	/** The ticks without progress that make one stall. */
	private static final int STALL_TICKS = 40;
	/** The stalls toward one destination after which the mob gives it up. */
	private static final int MAX_STALLS = 3;
	/** The nodes that the mob must pass to count as progress. A value below 1 means one node. */
	private static final double PROGRESS_STEP = 0.5;
	/** The time in ticks for which the mob does not path to an abandoned destination. */
	private static final int ABANDON_TICKS = 200;
	/** Path ends within this distance in blocks are the same destination. */
	private static final double ABANDON_RADIUS = 2.0;

	private final T climber;
	private @Nullable BlockPos progressEnd;
	private @Nullable Path watchedPath;
	private double bestDistance;
	private int stallTicks;
	private int stalls;
	private @Nullable BlockPos abandoned;
	private int abandonedUntil;
	private @Nullable BlockPos fallbackTarget;
	private int jumpsStarted;
	/** The clearance that the current path was made for. */
	private Clearance clearance = Clearance.DEFAULT;
	private SurfacePathFinder finder;
	/** The landing node of the jump in flight, or null. */
	private @Nullable SurfaceNode jumpNode;
	private int jumpIndex;
	private int jumpTicks;
	/** The game tick count of the mob before which the path finder makes no jump move. */
	private int noJumpUntil;

	public SurfaceNavigation(T mob, Level level) {
		super(mob, level);
		this.climber = mob;
	}

	@Override
	protected @NonNull PathFinder createPathFinder(int maxVisitedNodes) {
		this.nodeEvaluator = new WalkNodeEvaluator();
		SurfacePathFinder created = new SurfacePathFinder(maxVisitedNodes);
		this.finder = created;
		return created;
	}

	/** Returns how many path jumps the mob has started. */
	public int jumpsStarted() {
		return this.jumpsStarted;
	}

	@Override
	protected @NonNull Vec3 getTempMobPos() {
		return this.mob.position();
	}

	@Override
	protected boolean canUpdatePath() {
		return true;
	}

	@Override
	public boolean canNavigateGround() {
		return true;
	}

	/**
	 * Returns a path to the cell without a side effect. A normal createPath call sets the fallback target, which then
	 * steers the mob toward a cell that it may never move to. A goal that tests many cells uses this method.
	 */
	public @Nullable Path probePath(@NonNull BlockPos pos, int reachRange) {
		BlockPos before = this.fallbackTarget;
		Path path = super.createPath(pos, reachRange);
		this.fallbackTarget = before;
		return path;
	}

	/** Follows a path from probePath. The cell that the goal probed becomes the fallback target. */
	public boolean moveToProbed(Path path, double speedModifier) {
		boolean moving = this.moveTo(path, speedModifier);
		if (moving) {
			this.fallbackTarget = path.getTarget();
		}
		return moving;
	}

	@Override
	public @Nullable Path createPath(@NonNull BlockPos pos, int reachRange) {
		this.fallbackTarget = pos;
		return super.createPath(pos, reachRange);
	}

	@Override
	public @Nullable Path createPath(@NonNull Entity target, int reachRange) {
		this.fallbackTarget = target.blockPosition();
		return super.createPath(target, reachRange);
	}

	@Override
	public boolean moveTo(@NonNull Entity target, double speedModifier) {
		Path newPath = this.createPath(target, 0);
		if (newPath != null && !newPath.canReach() && newPath.getNodeCount() <= 1 && this.jumpNode == null
			&& this.mob.getTarget() == target) {
			// The mob is already at the closest node to the target. It cannot get closer, so it gives up the target.
			this.climber.spiders$giveUp(this.mob, target);
			this.fallbackTarget = null;
			this.stop();
			return false;
		}
		if (newPath != null) {
			return this.moveTo(newPath, speedModifier);
		}
		this.fallbackTarget = target.blockPosition();
		this.speedModifier = speedModifier;
		return true;
	}

	@Override
	public void tick() {
		this.finder.setAllowJumps(this.mob.tickCount >= this.noJumpUntil);
		this.checkClearance();
		this.tickPose();
		if (this.jumpNode != null) {
			this.tickJump();
			return;
		}
		if (this.isDone()) {
			this.progressEnd = null;
			this.tickFallback();
			return;
		}
		this.tick++;
		this.followThePath();
		if (!this.isDone()) {
			this.watchProgress();
		}
		if (!this.isDone()) {
			this.steer(Objects.requireNonNull(this.path).getNextNode());
		}
	}

	/** A rider may mount or dismount, or the size may change. The old path may then not fit. */
	private void checkClearance() {
		Clearance current = Clearance.of(this.mob);
		if (!current.equals(this.clearance)) {
			this.clearance = current;
			if (this.jumpNode == null && !this.isDone()) {
				this.recomputePath();
			}
		}
	}

	private void steer(Node next) {
		if (next instanceof SurfaceNode landing && landing.kind == SurfaceNode.Kind.JUMP
			&& Objects.requireNonNull(this.path).getNextNodeIndex() > 0) {
			this.approachJump(landing);
		} else {
			this.steerToNode(next);
		}
	}

	/** True while the mob is in the air of a path jump. */
	public boolean isJumping() {
		return this.jumpNode != null;
	}

	/** Returns the point of the next node, or null if there is no path to follow. */
	public @Nullable Vec3 steeringTarget() {
		return this.isDone() ? null : this.nodeOrigin(Objects.requireNonNull(this.path).getNextNode());
	}

	@Override
	protected void followThePath() {
		Direction ground = this.climber.spiders$state().groundSide;
		Vec3 pos = this.mob.position();
		Path path = Objects.requireNonNull(this.path);
		for (int i = LOOK_AHEAD; i >= 0; i--) {
			int index = path.getNextNodeIndex() + i;
			if (index >= path.getNodeCount()) {
				continue;
			}
			Node node = path.getNode(index);
			boolean sameSide = !(node instanceof SurfaceNode surface) || surface.kind != SurfaceNode.Kind.WALK
				|| surface.side == ground;
			Vec3 target = this.nodeOrigin(node);
			boolean close = node.asBlockPos().equals(BlockPos.containing(this.mob.getBoundingBox().getCenter()))
				|| Math.abs(pos.x - target.x) < REACH_XZ && Math.abs(pos.z - target.z) < REACH_XZ
					&& Math.abs(pos.y - target.y) < REACH_Y;
			if (sameSide && close) {
				path.setNextNodeIndex(index + 1);
				break;
			}
		}
		this.doStuckDetection(pos);
	}

	/**
	 * Tilts the front of the mob up in a jump. The pose rises in 2 ticks and eases out after the landing. The look
	 * pitch of the mob follows the pose, so that a client without the mod sees the head go up.
	 */
	private void tickPose() {
		ClimbState state = this.climber.spiders$state();
		float previous = state.jumpPose;
		if (this.jumpNode != null) {
			state.jumpPose = Math.min(1.0F, previous + 0.5F);
		} else {
			state.jumpPose = Math.max(0.0F, previous - 1.0F / JumpModel.POSE_EASE_TICKS);
		}
		if (state.jumpPose > 0.0F || previous > 0.0F) {
			this.mob.setXRot(-JumpModel.JUMP_PITCH * state.jumpPose);
		}
	}

	/** Moves to the edge of the launch cell, and starts the jump there. The launch node is before the landing node. */
	private void approachJump(SurfaceNode landing) {
		Path path = Objects.requireNonNull(this.path);
		Node launch = path.getNode(path.getNextNodeIndex() - 1);
		Vec3 heading = new Vec3(Integer.signum(landing.x - launch.x), 0, Integer.signum(landing.z - launch.z));
		Vec3 center = new Vec3(launch.x + 0.5, launch.y, launch.z + 0.5);
		Vec3 edge = center.add(heading.scale(0.4));
		if (this.mob.getMoveControl() instanceof SurfaceSteering control) {
			control.setWantedPosition(edge.x, launch.y, edge.z, launch.asBlockPos().below(), Direction.DOWN,
				this.speedModifier);
		}
		if (this.mob.onGround() && this.mob.position().subtract(center).dot(heading) >= LAUNCH_AHEAD) {
			this.startJump(landing, launch, heading);
		}
	}

	/** Launches the mob toward the landing. The speed is set so that the mob lands at the landing cell. */
	private void startJump(SurfaceNode landing, Node launch, Vec3 heading) {
		Vec3 aim = new Vec3(landing.x + 0.5, 0, landing.z + 0.5);
		if (landing.side != Direction.DOWN) {
			// A wall landing: aim a little into the wall, so that the mob touches it.
			aim = aim.add(heading.scale(0.3));
		}
		Vec3 pos = this.mob.position();
		double distance = Math.abs((aim.x - pos.x) * heading.x + (aim.z - pos.z) * heading.z);
		float speed = JumpModel.leapSpeed(distance, launch.y - landing.y);
		this.mob.setDeltaMovement(heading.x * speed, JumpModel.LEAP_VERTICAL, heading.z * speed);
		this.jumpNode = landing;
		this.jumpIndex = Objects.requireNonNull(this.path).getNextNodeIndex();
		this.jumpTicks = 0;
		this.jumpsStarted++;
		if (this.mob.getMoveControl() instanceof SurfaceSteering control) {
			control.hold();
		}
	}

	/** Runs while the mob is in the air. At the landing the path goes on, or the mob finds a new path. */
	private void tickJump() {
		this.jumpTicks++;
		if (this.mob.getMoveControl() instanceof SurfaceSteering control) {
			control.hold();
		}
		SurfaceNode landing = Objects.requireNonNull(this.jumpNode);
		// A wall landing ends at the first touch of the wall. A floor landing ends on the ground.
		boolean touched = this.mob.onGround() || landing.side != Direction.DOWN && this.mob.horizontalCollision;
		if ((this.jumpTicks < 3 || !touched) && this.jumpTicks <= MAX_JUMP_TICKS) {
			return;
		}
		this.jumpNode = null;
		this.land(landing);
	}

	/** Goes on with the path if the jump reached the landing. Otherwise the path stops and jumps wait for a time. */
	private void land(SurfaceNode landing) {
		Vec3 pos = this.mob.getBoundingBox().getCenter();
		boolean hit = Math.abs(pos.x - (landing.x + 0.5)) <= LANDING_REACH && Math.abs(pos.z - (landing.z + 0.5)) <= LANDING_REACH
			&& Math.abs(pos.y - (landing.y + 0.5)) <= LANDING_REACH;
		if (hit) {
			if (landing.side != Direction.DOWN) {
				// The mob touches a wall. It must cling to it and not slide down with the speed of the fall.
				this.mob.setDeltaMovement(Vec3.ZERO);
			}
			// The navigation may stop while the mob is in the air. There is then no path to go on with.
			Path path = this.path;
			if (path != null) {
				path.setNextNodeIndex(this.jumpIndex + 1);
			}
		} else {
			this.noJumpUntil = this.mob.tickCount + JUMP_COOLDOWN;
			this.finder.setAllowJumps(false);
			this.stop();
		}
	}

	@Override
	public boolean moveTo(@Nullable Path path, double speedModifier) {
		BlockPos banned = this.abandoned;
		Node end = path == null ? null : path.getEndNode();
		if (banned != null && end != null && this.mob.tickCount < this.abandonedUntil
			&& end.asBlockPos().closerThan(banned, ABANDON_RADIUS)) {
			// createPath set the fallback target. It must not steer the mob to the banned point.
			this.fallbackTarget = null;
			return false;
		}
		return super.moveTo(path, speedModifier);
	}

	@Override
	public void stop() {
		// A new path starts with new stall counters.
		this.progressEnd = null;
		super.stop();
	}

	/**
	 * Counts the ticks without progress toward the end of the path. A stall restarts the path. After a number of stalls
	 * the mob gives up the destination for a while. Two spiders that want the same block stop in this way.
	 */
	private void watchProgress() {
		Path path = Objects.requireNonNull(this.path);
		Node end = path.getEndNode();
		if (end == null) {
			return;
		}
		BlockPos endPos = end.asBlockPos();
		// Progress is the count of nodes left on the path. A detour around a wall still lowers it.
		double distance = path.getNodeCount() - path.getNextNodeIndex();
		if (this.progressEnd == null || !endPos.closerThan(this.progressEnd, ABANDON_RADIUS)) {
			this.progressEnd = endPos;
			this.watchedPath = this.path;
			this.bestDistance = distance;
			this.stallTicks = 0;
			this.stalls = 0;
			return;
		}
		if (this.path != this.watchedPath) {
			// A new path has its own node count.
			this.watchedPath = this.path;
			this.bestDistance = distance;
			this.stallTicks = 0;
			return;
		}
		if (distance < this.bestDistance - PROGRESS_STEP) {
			this.bestDistance = distance;
			this.stallTicks = 0;
			return;
		}
		if (++this.stallTicks < STALL_TICKS) {
			return;
		}
		this.stallTicks = 0;
		if (++this.stalls >= MAX_STALLS) {
			this.abandoned = endPos;
			this.abandonedUntil = this.mob.tickCount + ABANDON_TICKS;
			this.progressEnd = null;
			this.stalls = 0;
			this.fallbackTarget = null;
			LivingEntity target = this.mob.getTarget();
			if (target != null && target.blockPosition().closerThan(endPos, ABANDON_RADIUS)) {
				this.mob.setTarget(null);
			}
			this.stop();
		} else {
			this.recomputePath();
		}
	}

	/** Returns the speed factor of the current path, as a part of the movement speed of the mob. */
	public double speedModifier() {
		return this.speedModifier;
	}

	private void steerToNode(Node node) {
		Vec3 target = this.nodeOrigin(node);
		if (this.mob.getMoveControl() instanceof SurfaceSteering control && node instanceof SurfaceNode surface) {
			Direction side = Objects.requireNonNull(surface.side);
			control.setWantedPosition(target.x, target.y, target.z, node.asBlockPos().relative(side), side,
				this.speedModifier);
		} else {
			this.mob.getMoveControl().setWantedPosition(target.x, target.y, target.z, this.speedModifier);
		}
	}

	/** Returns the entity position that places the entity in the cell of the node, against its side. */
	private Vec3 nodeOrigin(Node node) {
		double width = this.mob.getBoundingBox().getXsize();
		double height = this.mob.getBoundingBox().getYsize();
		double x = node.x + 0.5;
		double z = node.z + 0.5;
		double y = node.y + 0.5 - height / 2.0;
		if (node instanceof SurfaceNode surface && surface.kind != SurfaceNode.Kind.SWIM) {
			double margin = 1.0 - width % 1.0;
			x += surface.side.getStepX() * margin;
			z += surface.side.getStepZ() * margin;
			if (surface.side == Direction.DOWN) {
				y = node.y;
			} else if (surface.side == Direction.UP) {
				y = node.y + 1.0 - height;
			}
		}
		return new Vec3(x, y, z);
	}

	private void tickFallback() {
		BlockPos target = this.fallbackTarget;
		if (target == null) {
			return;
		}
		Vec3 pos = this.mob.position();
		if (target.closerToCenterThan(pos, Math.max(this.mob.getBbWidth(), 1.0F))) {
			this.fallbackTarget = null;
		} else {
			this.mob.getMoveControl().setWantedPosition(target.getX() + 0.5, target.getY(), target.getZ() + 0.5,
				this.speedModifier);
		}
	}
}
