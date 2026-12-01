// The house of a spider: the cobwebs that it built. The cells are a memory of the brain of the spider, as for allays.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class SpiderHouse {
	/** The memory of the house cells. The brain saves it in the vanilla format. */
	public static final MemoryModuleType<List<BlockPos>> HOUSE = new MemoryModuleType<>(Optional.of(BlockPos.CODEC.listOf()));

	private static final String BRAIN_KEY = "SpidersBrain";
	private static final String SPAWNER_KEY = "SpidersSpawner";

	/** The brain of a spider. It has the house memory and no sensors or behaviors. */
	private static final Brain.Provider<Spider> PROVIDER = Brain.<Spider>provider(List.of(HOUSE), List.of(), body -> List.of());

	private SpiderHouse() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.MEMORY_MODULE_TYPE, Identifier.fromNamespaceAndPath("spiders", "house"), HOUSE);
	}

	public static Brain<Spider> newBrain(Spider spider, Brain.Packed packed) {
		return PROVIDER.makeBrain(spider, packed);
	}

	private static Brain<Spider> brain(Spider spider) {
		return ((Climber) spider).spiders$brain();
	}

	/** Returns the cells of the house. */
	public static List<BlockPos> cells(Spider spider) {
		return brain(spider).getMemory(HOUSE).orElse(List.of());
	}

	private static void setCells(Spider spider, List<BlockPos> cells) {
		brain(spider).setMemory(HOUSE, List.copyOf(cells));
	}

	/** Adds a cell to the house, unless the house is full or already has the cell. */
	public static void add(Spider spider, BlockPos pos) {
		List<BlockPos> cells = new ArrayList<>(cells(spider));
		if (cells.size() < SpidersConfig.house.maxCells && !cells.contains(pos)) {
			cells.add(pos.immutable());
			setCells(spider, cells);
		}
	}

	/** Removes the cells that are loaded and no longer hold a cobweb. */
	public static void prune(ServerLevel level, Spider spider) {
		List<BlockPos> cells = cells(spider);
		List<BlockPos> kept = new ArrayList<>(cells.size());
		for (BlockPos pos : cells) {
			if (!level.hasChunkAt(pos) || level.getBlockState(pos).is(Blocks.COBWEB)) {
				kept.add(pos);
			}
		}
		if (kept.size() != cells.size()) {
			setCells(spider, kept);
		}
	}

	/** Returns true if the spider is at its house: a cell of the house is within the rest distance. */
	public static boolean isAtHome(Spider spider) {
		BlockPos near = nearest(spider);
		double distance = SpidersConfig.house.restDistance;
		return near != null && near.distToCenterSqr(spider.position()) <= distance * distance;
	}

	/** Returns the house cell that is nearest to the spider, or null. */
	public static BlockPos nearest(Spider spider) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : cells(spider)) {
			double distance = pos.distToCenterSqr(spider.position());
			if (distance < bestDistance) {
				bestDistance = distance;
				best = pos;
			}
		}
		return best;
	}

	/** Returns true if the cell has a solid block next to it on the side. */
	private static boolean sturdy(BlockGetter level, BlockPos pos, Direction side) {
		BlockPos next = pos.relative(side);
		return level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite());
	}

	/** Returns the direction of a wall next to an upper corner cell, or null if the cell is not an upper corner. */
	public static Direction wallOf(BlockGetter level, BlockPos cell) {
		if (!sturdy(level, cell, Direction.UP)) {
			return null;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (sturdy(level, cell, d)) {
				return d;
			}
		}
		return null;
	}

	/**
	 * Returns the corner cell of the house: the first cell that is still an upper corner. A web in the air under the
	 * ceiling is not a corner. Returns null if the house has no corner.
	 */
	public static BlockPos corner(BlockGetter level, List<BlockPos> cells) {
		for (BlockPos pos : cells) {
			if (wallOf(level, pos) != null) {
				return pos;
			}
		}
		return null;
	}

	/**
	 * Returns the size of a cell in the ovoid of the house: 1.0 or less is inside. The ovoid has its center in the corner
	 * cell. It reaches along the wall, out from the wall under the ceiling, and down the wall. Cells behind the wall or
	 * above the corner are outside.
	 */
	public static double ovoidNorm(Direction wall, BlockPos corner, BlockPos cell) {
		int dx = cell.getX() - corner.getX();
		int dz = cell.getZ() - corner.getZ();
		int along = wall.getAxis() == Direction.Axis.X ? dz : dx;
		int out = -(dx * wall.getStepX() + dz * wall.getStepZ());
		int down = corner.getY() - cell.getY();
		if (out < 0 || down < 0) {
			return Double.POSITIVE_INFINITY;
		}
		SpidersConfig.House size = SpidersConfig.house;
		double a = (double) along / (size.along + 0.5);
		double b = (double) out / (size.out + 0.5);
		double c = (double) down / (size.down + 0.5);
		return a * a + b * b + c * c;
	}

	/** Returns the cells of the ovoid for the corner, from the center outward. */
	public static List<BlockPos> ovoid(BlockGetter level, BlockPos corner) {
		Direction wall = wallOf(level, corner);
		List<BlockPos> cells = new ArrayList<>();
		if (wall == null) {
			return cells;
		}
		SpidersConfig.House size = SpidersConfig.house;
		int reach = Math.max(size.along, Math.max(size.out, size.down));
		for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-reach, -reach, -reach), corner.offset(reach, 0, reach))) {
			if (ovoidNorm(wall, corner, pos) <= 1.0) {
				cells.add(pos.immutable());
			}
		}
		cells.sort(java.util.Comparator.comparingDouble(pos -> ovoidNorm(wall, corner, pos)));
		return cells;
	}

	/** Returns the number of solid sides of a cell. */
	public static int solidSides(BlockGetter level, BlockPos pos) {
		int count = 0;
		for (Direction d : Direction.values()) {
			BlockPos side = pos.relative(d);
			BlockState state = level.getBlockState(side);
			if (state.isFaceSturdy(level, side, d.getOpposite())) {
				count++;
			}
		}
		return count;
	}

	/** Returns true if the cell is inside a mineshaft. A spider of a mineshaft builds no house. */
	public static boolean inMineshaft(ServerLevel level, BlockPos pos) {
		return level.structureManager().getStructureWithPieceAt(pos, StructureTags.MINESHAFT).isValid();
	}

	public static void save(Spider spider, ValueOutput output) {
		output.store(BRAIN_KEY, Brain.Packed.CODEC, brain(spider).pack());
		output.putBoolean(SPAWNER_KEY, ((Climber) spider).spiders$state().spawnerSpawned);
	}

	public static void load(Spider spider, ValueInput input) {
		Brain.Packed packed = input.read(BRAIN_KEY, Brain.Packed.CODEC).orElse(Brain.Packed.EMPTY);
		((Climber) spider).spiders$setBrain(newBrain(spider, packed));
		((Climber) spider).spiders$state().spawnerSpawned = input.getBooleanOr(SPAWNER_KEY, false);
	}
}
