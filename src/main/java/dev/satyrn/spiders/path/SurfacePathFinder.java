// A* path finder for climbers. A state is a free cell plus the side of the solid block that the climber clings to.
package dev.satyrn.spiders.path;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BinaryHeap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class SurfacePathFinder extends PathFinder {
	private static final Direction[] DIRECTIONS = Direction.values();

	/** Extra cost of a swim node, so that the climber prefers dry cells. */
	private static final float SWIM_MALUS = 1.0F;
	/**
	 * The longest fall that a drop node covers, in blocks. A spider takes no fall damage, so it only limits the search.
	 */
	private static final int DROP_LIMIT = 64;
	/** Extra cost of each block of a fall. */
	private static final float DROP_MALUS = 0.1F;
	/** A cell has up to 6 states, one for each side, so the node limit of a ground mob is too low. */
	private static final int STATE_FACTOR = 4;

	private int maxVisitedNodes;
	/** True if the mob has an attack target. Only a chasing mob uses jump moves. */
	private boolean chasing;
	/** False while the mob waits after a missed jump. */
	private boolean allowJumps = true;
	private Level level;
	/** The climb rules of the mob that the path is for. */
	private ClimbRules rules = ClimbRules.SPIDER;
	/** The space that the mob needs. A cell that is too small is not a node. */
	private Clearance clearance = Clearance.DEFAULT;

	private record Key(long pos, int side) {
	}

	/** Turns the jump moves on or off. The navigation turns them off for a time after a missed jump. */
	public void setAllowJumps(boolean allowJumps) {
		this.allowJumps = allowJumps;
	}

	public SurfacePathFinder(int maxVisitedNodes) {
		super(new WalkNodeEvaluator(), maxVisitedNodes);
		this.maxVisitedNodes = maxVisitedNodes;
	}

	@Override
	public void setMaxVisitedNodes(int maxVisitedNodes) {
		super.setMaxVisitedNodes(maxVisitedNodes);
		this.maxVisitedNodes = maxVisitedNodes;
	}

	@Override
	public @Nullable Path findPath(@NonNull PathNavigationRegion level, @NonNull Mob mob,
		@NonNull Set<BlockPos> targets, float maxPathLength, int reachRange, float maxVisitedNodesMultiplier) {
		if (targets.isEmpty()) {
			return null;
		}
		this.level = mob.level();
		this.chasing = mob.getTarget() != null;
		this.clearance = Clearance.of(mob);
		this.rules = mob instanceof Climber climber ? climber.spiders$rules() : ClimbRules.SPIDER;
		Direction startSide = mob instanceof Climber walker ? walker.spiders$state().groundSide : Direction.DOWN;
		BlockPos startPos = mob.blockPosition();
		startSide = this.findStartSide(level, startPos, startSide);

		Map<Key, SurfaceNode> nodes = new HashMap<>();
		SurfaceNode.Kind startKind = isWater(level, startPos) ? SurfaceNode.Kind.SWIM : SurfaceNode.Kind.WALK;
		SurfaceNode start = this.node(nodes, startPos.getX(), startPos.getY(), startPos.getZ(), startSide, startKind);
		int limit = (int) (this.maxVisitedNodes * maxVisitedNodesMultiplier * STATE_FACTOR);
		return this.search(level, nodes, start, targets, new Limits(maxPathLength, reachRange, limit));
	}

	private record Limits(float pathLength, int reachRange, int visited) {
	}

	/** Runs the A* search. Without a way to a target, the path ends at the node nearest to one. */
	private Path search(BlockGetter level, Map<Key, SurfaceNode> nodes, SurfaceNode start,
		Set<BlockPos> targets, Limits limits) {
		BinaryHeap open = new BinaryHeap();
		start.g = 0.0F;
		start.h = this.bestH(start, targets);
		start.f = start.h;
		open.insert(start);

		SurfaceNode best = start;
		int count = 0;
		while (!open.isEmpty() && ++count < limits.visited()) {
			SurfaceNode current = (SurfaceNode) open.pop();
			current.closed = true;
			BlockPos hit = reachedTarget(current, targets, limits.reachRange());
			if (hit != null) {
				return path(current, hit, true);
			}
			if (current.distanceTo(start) >= limits.pathLength()) {
				continue;
			}
			for (SurfaceNode next : this.neighbors(level, nodes, current)) {
				if (this.relax(open, current, next, targets) && next.h < best.h) {
					best = next;
				}
			}
		}
		return path(best, this.closest(targets, best), false);
	}

	private static @Nullable BlockPos reachedTarget(SurfaceNode node, Set<BlockPos> targets, int reachRange) {
		for (BlockPos target : targets) {
			if (node.distanceManhattan(Objects.requireNonNull(target)) <= reachRange) {
				return target;
			}
		}
		return null;
	}

	/** Takes the way through the current node if it is better. Returns true if it did. */
	private boolean relax(BinaryHeap open, SurfaceNode current, SurfaceNode next, Set<BlockPos> targets) {
		boolean turn = next.side != current.side && next.kind == SurfaceNode.Kind.WALK
			&& current.kind == SurfaceNode.Kind.WALK;
		float distance = current.distanceTo(next) + (turn ? 0.2F : 0.0F);
		float score = current.g + distance + next.costMalus;
		if (next.closed || next.inOpenSet() && score >= next.g) {
			return false;
		}
		next.cameFrom = current;
		next.g = score;
		next.h = this.bestH(next, targets);
		if (next.inOpenSet()) {
			open.changeCost(next, next.g + next.h);
		} else {
			next.f = next.g + next.h;
			open.insert(next);
		}
		return true;
	}

	private static Path path(SurfaceNode end, @NonNull BlockPos target, boolean reached) {
		List<Node> list = new ArrayList<>();
		for (Node node = end; node != null; node = node.cameFrom) {
			list.add(node);
		}
		Collections.reverse(list);
		return new Path(list, target, reached);
	}

	private Direction findStartSide(BlockGetter level, BlockPos pos, Direction preferred) {
		if (isSupported(level, pos, preferred)) {
			return preferred;
		}
		for (Direction side : DIRECTIONS) {
			if (isSupported(level, pos, side)) {
				return side;
			}
		}
		return preferred;
	}

	private SurfaceNode node(Map<Key, SurfaceNode> nodes, int x, int y, int z, Direction side) {
		return this.node(nodes, x, y, z, side, SurfaceNode.Kind.WALK);
	}

	private SurfaceNode node(Map<Key, SurfaceNode> nodes, int x, int y, int z, Direction side, SurfaceNode.Kind kind) {
		return nodes.computeIfAbsent(new Key(BlockPos.asLong(x, y, z), side.ordinal() + kind.ordinal() * 6), key -> {
			SurfaceNode node = new SurfaceNode(x, y, z, side, kind);
			node.costMalus = kind == SurfaceNode.Kind.SWIM ? SWIM_MALUS : 0.0F;
			return node;
		});
	}

	private List<SurfaceNode> neighbors(BlockGetter level, Map<Key, SurfaceNode> nodes, SurfaceNode current) {
		List<SurfaceNode> result = new ArrayList<>(12);
		BlockPos pos = new BlockPos(current.x, current.y, current.z);
		if (current.kind == SurfaceNode.Kind.SWIM) {
			this.swimNeighbors(level, nodes, pos, result);
			return result;
		}
		Direction side = current.side;
		for (Direction d : DIRECTIONS) {
			if (d.getAxis() == side.getAxis()) {
				continue;
			}
			BlockPos c = pos.relative(d);
			if (isFree(level, c)) {
				this.addOpenMoves(level, nodes, current, d, result);
			} else if (isWater(level, c)) {
				result.add(this.node(nodes, c.getX(), c.getY(), c.getZ(), Direction.DOWN, SurfaceNode.Kind.SWIM));
			} else if (isSupported(level, pos, d)) {
				// Concave edge: turn onto the block in front.
				result.add(this.node(nodes, pos.getX(), pos.getY(), pos.getZ(), d));
			}
		}
		this.addDiagonals(level, nodes, pos, side, result);
		this.removeUnusable(level, result);
		return result;
	}

	/** Adds the moves toward a free cell: a step, or a turn, drop or jump at a convex edge. */
	private void addOpenMoves(BlockGetter level, Map<Key, SurfaceNode> nodes, SurfaceNode current, Direction d,
		List<SurfaceNode> result) {
		Objects.requireNonNull(d);
		BlockPos pos = new BlockPos(current.x, current.y, current.z);
		BlockPos c = pos.relative(d);
		Direction side = Objects.requireNonNull(current.side);
		if (isSupported(level, c, side)) {
			result.add(this.node(nodes, c.getX(), c.getY(), c.getZ(), side));
			return;
		}
		// Convex edge: turn around the block that the climber clings to.
		BlockPos wrapped = c.relative(side);
		if (isFree(level, wrapped) && isSupported(level, wrapped, d.getOpposite())) {
			result.add(this.node(nodes, wrapped.getX(), wrapped.getY(), wrapped.getZ(), d.getOpposite()));
		}
		if (side == Direction.DOWN) {
			this.addDrop(level, nodes, c, result);
			if (this.chasing && this.allowJumps && current.kind == SurfaceNode.Kind.WALK) {
				this.addJumps(level, nodes, pos, d, result);
			}
		}
	}

	/** Removes the nodes that are too small, dangerous or wet. */
	private void removeUnusable(BlockGetter level, List<SurfaceNode> result) {
		result.removeIf(n -> n.kind != SurfaceNode.Kind.SWIM && !this.clearance.fits(level, n.asBlockPos(), n.side));
		result.removeIf(n -> n.kind != SurfaceNode.Kind.SWIM && HazardCheck.isHazard(level, n.asBlockPos()));
		result.removeIf(n -> n.kind == SurfaceNode.Kind.WALK && ClimbRules.rainStops(this.level, n.side, n.asBlockPos()));
	}

	/** Adds the moves across the diagonal of the plane of the side. A move must not cut a corner. */
	private void addDiagonals(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos pos, Direction side,
		List<SurfaceNode> result) {
		for (Direction a : DIRECTIONS) {
			if (a.getAxis() == side.getAxis()) {
				continue;
			}
			for (Direction b : DIRECTIONS) {
				if (b.getAxis() == side.getAxis() || b.getAxis() == a.getAxis() || b.ordinal() < a.ordinal()) {
					continue;
				}
				this.addDiagonal(level, nodes, pos, side, a, b, result);
			}
		}
	}

	private void addDiagonal(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos pos, Direction side, Direction a,
		Direction b, List<SurfaceNode> result) {
		Objects.requireNonNull(a);
		Objects.requireNonNull(b);
		BlockPos c = pos.relative(a).relative(b);
		if (isFree(level, pos.relative(a)) && isFree(level, pos.relative(b)) && isFree(level, c)
			&& isSupported(level, c, side)) {
			result.add(this.node(nodes, c.getX(), c.getY(), c.getZ(), side));
		}
	}

	/**
	 * Adds the landings of jumps from a launch cell at the edge of a floor, in the direction of the edge. The gap is
	 * the number of empty columns after the launch cell. A landing is a floor after the gap, or a cell with a wall
	 * after the gap. The landing may be up to {@link JumpModel#MAX_DROP} blocks below the launch cell.
	 */
	private void addJumps(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos launch, Direction d,
		List<SurfaceNode> result) {
		for (int drop = 0; drop <= JumpModel.MAX_DROP; drop++) {
			for (int gap = 2; gap <= JumpModel.maxFaceGap(drop); gap++) {
				this.addFloorJump(level, nodes, launch, d, drop, gap, result);
				this.addWallJump(level, nodes, launch, d, drop, gap, result);
			}
		}
	}

	private void addFloorJump(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos launch, Direction d, int drop,
		int gap, List<SurfaceNode> result) {
		Objects.requireNonNull(d);
		BlockPos floor = launch.relative(d, gap + 1).below(drop);
		if (gap <= JumpModel.maxGap(drop) && isFree(level, floor) && isSupported(level, floor, Direction.DOWN)
			&& JumpModel.arcFree(level, launch, floor)) {
			this.addJump(nodes, floor, Direction.DOWN, drop, result);
		}
	}

	private void addWallJump(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos launch, Direction d, int drop,
		int gap, List<SurfaceNode> result) {
		Objects.requireNonNull(d);
		BlockPos wall = launch.relative(d, gap).below(drop);
		if (isFree(level, wall) && !isSupported(level, wall, Direction.DOWN) && isSupported(level, wall, d)
			&& JumpModel.arcFree(level, launch, wall)) {
			this.addJump(nodes, wall, d, drop, result);
		}
	}

	private void addJump(Map<Key, SurfaceNode> nodes, BlockPos landing, Direction side, int drop, List<SurfaceNode> result) {
		SurfaceNode node = this.node(nodes, landing.getX(), landing.getY(), landing.getZ(), side, SurfaceNode.Kind.JUMP);
		node.costMalus = JumpModel.JUMP_MALUS + DROP_MALUS * drop;
		result.add(node);
	}

	/** Adds the node where a fall from the free cell ends, if a floor is within DROP_LIMIT blocks. */
	private void addDrop(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos edge, List<SurfaceNode> result) {
		BlockPos cell = edge;
		for (int fall = 1; fall <= DROP_LIMIT; fall++) {
			cell = cell.below();
			if (!isFree(level, cell) || HazardCheck.isHazard(level, cell)) {
				return;
			}
			if (isSupported(level, cell, Direction.DOWN)) {
				SurfaceNode node = this.node(nodes, cell.getX(), cell.getY(), cell.getZ(), Direction.DOWN,
					SurfaceNode.Kind.DROP);
				node.costMalus = DROP_MALUS * fall;
				result.add(node);
				return;
			}
		}
	}

	/** Adds the moves of a climber in water. A move may leave the water onto any supported cell. */
	private void swimNeighbors(BlockGetter level, Map<Key, SurfaceNode> nodes, BlockPos pos, List<SurfaceNode> result) {
		for (Direction d : DIRECTIONS) {
			BlockPos c = pos.relative(Objects.requireNonNull(d));
			if (isWater(level, c)) {
				result.add(this.node(nodes, c.getX(), c.getY(), c.getZ(), Direction.DOWN, SurfaceNode.Kind.SWIM));
			} else if (isFree(level, c)) {
				for (Direction side : DIRECTIONS) {
					if (isSupported(level, c, side)) {
						result.add(this.node(nodes, c.getX(), c.getY(), c.getZ(), side));
						break;
					}
				}
			}
		}
	}

	/** Returns true if a climber fits into the cell. Open doors and gates have no collision, so they are free. */
	public static boolean isFree(BlockGetter level, BlockPos pos) {
		Objects.requireNonNull(pos);
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
	}

	/** Returns true if the cell holds water that the climber can swim in. */
	static boolean isWater(BlockGetter level, BlockPos pos) {
		Objects.requireNonNull(pos);
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().is(FluidTags.WATER);
	}

	/** Returns true if the cell has a block that the climber can cling to on the given side. */
	private boolean isSupported(BlockGetter level, BlockPos pos, Direction side) {
		return isSupported(level, pos, side, this.rules);
	}

	/** Same, for a climber with the given rules. */
	public static boolean isSupported(BlockGetter level, BlockPos pos, Direction side, ClimbRules rules) {
		Objects.requireNonNull(side);
		BlockPos block = pos.relative(side);
		BlockState state = level.getBlockState(block);
		return state.isFaceSturdy(level, block, side.getOpposite())
			&& rules.canClimbOnBlock(state);
	}

	private float bestH(Node node, Set<BlockPos> targets) {
		float best = Float.MAX_VALUE;
		for (BlockPos target : targets) {
			best = Math.min(best, distance(node, target));
		}
		return best;
	}

	/** Straight line distance. It never exceeds the cost of a path, so it keeps the search efficient. */
	private static float distance(Node node, BlockPos target) {
		float dx = node.x - target.getX();
		float dy = node.y - target.getY();
		float dz = node.z - target.getZ();
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Returns the target nearest to the node. The set has at least one target. */
	private @NonNull BlockPos closest(Set<BlockPos> targets, Node node) {
		BlockPos best = null;
		float bestDistance = Float.MAX_VALUE;
		for (BlockPos target : targets) {
			float distance = distance(node, target);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = target;
			}
		}
		return Objects.requireNonNull(best);
	}
}
