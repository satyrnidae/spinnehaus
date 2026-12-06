// Game tests for the surface path finder: diagonals, corners, hazards, water and body clearance.
package dev.satyrn.spiders.gametest;

import java.util.ArrayList;
import java.util.List;
import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.path.SurfaceNode;
import net.minecraft.world.level.pathfinder.Path;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.chase;
import static dev.satyrn.spiders.gametest.GameTestSupport.clearBox;
import static dev.satyrn.spiders.gametest.GameTestSupport.describe;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.hasKind;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;
import static dev.satyrn.spiders.gametest.GameTestSupport.pathTo;

public class PathGameTests {
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathUsesDiagonals(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(6, 1, 6));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		// A path without diagonals needs 10 steps. A diagonal path needs 5.
		helper.assertTrue(path.getNodeCount() <= 8, Component.literal("The path has " + path.getNodeCount() + " nodes"));
		helper.succeed();
	}

	/** Returns the first diagonal step that cuts a corner, or null. A diagonal step needs both side cells free. */
	private static String findCornerCut(GameTestHelper helper, Path path) {
		for (int i = 1; i < path.getNodeCount(); i++) {
			Node a = path.getNode(i - 1);
			Node b = path.getNode(i);
			int dx = b.x - a.x;
			int dy = b.y - a.y;
			int dz = b.z - a.z;
			int moved = (dx != 0 ? 1 : 0) + (dy != 0 ? 1 : 0) + (dz != 0 ? 1 : 0);
			if (moved != 2 || Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1) {
				continue;
			}
			BlockPos from = new BlockPos(a.x, a.y, a.z);
			// The two cells that share a face with the start cell and with the end cell.
			List<BlockPos> sides = new ArrayList<>();
			if (dx != 0) {
				sides.add(from.offset(dx, 0, 0));
			}
			if (dy != 0) {
				sides.add(from.offset(0, dy, 0));
			}
			if (dz != 0) {
				sides.add(from.offset(0, 0, dz));
			}
			for (BlockPos side : sides) {
				if (!helper.getLevel().getBlockState(side).getCollisionShape(helper.getLevel(), side).isEmpty()) {
					return "Step " + i + " from " + from + " to " + b.asBlockPos() + " cuts the corner at " + side;
				}
			}
		}
		return null;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 200)
	public void spiderWalksDiagonallyToTarget(GameTestHelper helper) {
		for (int x = 0; x <= 9; x++) {
			for (int z = 0; z <= 9; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 1, 1.5);
		BlockPos target = new BlockPos(7, 1, 7);
		BlockPos absTarget = helper.absolutePos(target);
		double startX = spider.getX();
		double startZ = spider.getZ();
		double[] maxOffLine = { 0.0 };
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(absTarget.getX() + 0.5, absTarget.getY(), absTarget.getZ() + 0.5, 1.0);
			}
			// Distance from the straight diagonal line. A diagonal path stays near it. A path with right angles does not.
			double offLine = Math.abs((spider.getX() - startX) - (spider.getZ() - startZ)) / Math.sqrt(2.0);
			maxOffLine[0] = Math.max(maxOffLine[0], offLine);
			if (Math.abs(spider.getX() - (absTarget.getX() + 0.5)) < 0.8 && Math.abs(spider.getZ() - (absTarget.getZ() + 0.5)) < 0.8) {
				helper.assertTrue(maxOffLine[0] < 1.3, Component.literal("The spider left the diagonal by " + maxOffLine[0]));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDoesNotCutCorners(GameTestHelper helper) {
		// The arena is a strip along the z axis. Neighbor tests use the space beside it.
		for (int x = 1; x <= 6; x++) {
			for (int z = 0; z <= 12; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		// Pairs of pillars at a diagonal. A diagonal step between a pair cuts a corner.
		int[][] pillars = { { 2, 4 }, { 3, 5 }, { 4, 7 }, { 5, 8 }, { 2, 9 }, { 3, 10 }, { 5, 3 }, { 4, 2 } };
		for (int[] p : pillars) {
			for (int y = 1; y <= 4; y++) {
				helper.setBlock(new BlockPos(p[0], y, p[1]), Blocks.GLASS);
			}
		}
		// The path length limit of a position path is 8 blocks, so the spider starts in the middle.
		Spider spider = idleSpider(helper, 3.5, 1, 6.5);
		for (BlockPos target : new BlockPos[] { new BlockPos(6, 1, 10), new BlockPos(1, 1, 10), new BlockPos(6, 1, 2),
			new BlockPos(1, 1, 2) }) {
			Path path = pathTo(helper, spider, target);
			helper.assertTrue(path != null && path.canReach(), Component.literal("No path to " + target + ": "
				+ (path == null ? "null" : describe(helper, path))));
			String cut = findCornerCut(helper, path);
			helper.assertTrue(cut == null, Component.literal(String.valueOf(cut)));
		}
		helper.succeed();
	}

	/** Moves the spider through the waypoints in order and returns the normals that it clung to on the way. */
	private static void followWaypoints(GameTestHelper helper, Spider spider, BlockPos[] waypoints,
		Set<String> normals, Runnable onDone) {
		int[] index = { 0 };
		helper.onEachTick(() -> {
			Vec3 n = ((Climber) spider).spiders$state().attachmentNormal;
			normals.add(Math.round(n.x) + "," + Math.round(n.y) + "," + Math.round(n.z));
			if (index[0] >= waypoints.length) {
				return;
			}
			BlockPos wp = helper.absolutePos(waypoints[index[0]]);
			Vec3 center = Vec3.atBottomCenterOf(wp);
			if (spider.position().distanceTo(center.add(0, 0.4, 0)) < 1.3 && spider.getBoundingBox().inflate(0.6).contains(center.add(0, 0.4, 0))) {
				index[0]++;
				if (index[0] >= waypoints.length) {
					onDone.run();
					return;
				}
				wp = helper.absolutePos(waypoints[index[0]]);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5, 1.0);
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 600, structure = ARENA)
	public void spiderCrossesHillside(GameTestHelper helper) {
		// A hill with steps up and down, 5 blocks wide. The profile is the height of the top block of each column.
		int[] profile = { 0, 0, 1, 1, 2, 3, 3, 4, 3, 2, 2, 1, 0, 0 };
		for (int x = 0; x < profile.length; x++) {
			for (int z = 0; z <= 4; z++) {
				for (int y = 0; y <= profile[x]; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		Spider spider = idleSpider(helper, 0.5, 1, 2.5);
		Set<String> normals = new HashSet<>();
		BlockPos[] waypoints = { new BlockPos(4, 3, 2), new BlockPos(7, 5, 2), new BlockPos(10, 3, 2), new BlockPos(13, 1, 2) };
		followWaypoints(helper, spider, waypoints, normals, () -> {
			double height = spider.getY() - helper.absolutePos(BlockPos.ZERO).getY();
			// The hill top is 5 blocks high. The last waypoint is on the low ground, so the spider may still be falling.
			helper.assertTrue(height < 3.0, Component.literal("The spider ended high at " + height));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathPrefersWalking(GameTestHelper helper) {
		isolate(helper, 0, 0, 9, 4);
		floor(helper, 0, 3, 0, 4, -1);
		floor(helper, 6, 9, 0, 4, -1);
		// A bridge joins the two floors straight. The walk is shorter than a jump with its cost.
		floor(helper, 4, 5, 0, 4, -1);
		Spider spider = idleSpider(helper, 3.5, 0, 1.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, 0, 1));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the far floor"));
		helper.assertTrue(!hasKind(path, SurfaceNode.Kind.JUMP), Component.literal("The path jumps: " + describe(helper, path)));
		helper.succeed();
	}

	/** Returns true if a node of the path is a node of the given kind at the given column, relative to the structure. */
	private static boolean hasKindAt(GameTestHelper helper, Path path, SurfaceNode.Kind kind, int x, int z) {
		if (path == null) {
			return false;
		}
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode node && node.kind == kind && node.x - origin.getX() == x
				&& node.z - origin.getZ() == z) {
				return true;
			}
		}
		return false;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathAvoidsFireCell(GameTestHelper helper) {
		isolate(helper, 0, 2, 9, 2);
		floor(helper, 0, 9, 2, 2, -1);
		helper.setBlock(new BlockPos(5, 0, 2), Blocks.FIRE);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.WALK, 5, 2),
			Component.literal("The path enters the fire cell: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoDropOntoBerryBush(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 4, 9, 1, 3, -3);
		for (int z = 1; z <= 3; z++) {
			// A berry bush needs dirt below it, or it breaks at once.
			helper.setBlock(new BlockPos(4, -3, z), Blocks.DIRT);
			helper.setBlock(new BlockPos(4, -2, z), Blocks.SWEET_BERRY_BUSH);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(7, -2, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.DROP, 4, z),
				Component.literal("The path drops onto the berry bush: " + describe(helper, path)));
		}
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOntoFire(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		for (int z = 1; z <= 3; z++) {
			helper.setBlock(new BlockPos(6, 0, z), Blocks.FIRE);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.JUMP, 6, z),
				Component.literal("The path jumps onto the fire: " + describe(helper, path)));
		}
		helper.succeed();
	}

	/** A stalagmite is not free and has no sturdy top face, so no node can land on it. This test keeps that so. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOntoStalagmite(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		BlockState tip = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(
			PointedDripstoneBlock.TIP_DIRECTION, Direction.UP);
		for (int z = 1; z <= 3; z++) {
			helper.setBlock(new BlockPos(6, 0, z), tip);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.JUMP, 6, z),
				Component.literal("The path jumps onto the stalagmite: " + describe(helper, path)));
		}
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathSwimsAcrossWater(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 8; x++) {
			for (int z = 3; z <= 5; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
			}
		}
		Spider spider = idleSpider(helper, 4.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(4, 1, 7));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.SWIM), Component.literal("The path has no swim node"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathPassesOpenGate(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		// A glass wall with one open fence gate. A spider cannot cling to glass, so the gate is the only way.
		for (int x = 0; x <= 8; x++) {
			for (int y = 1; y <= 30; y++) {
				if (x != 4) {
					helper.setBlock(new BlockPos(x, y, 4), Blocks.GLASS);
				}
			}
		}
		helper.setBlock(new BlockPos(4, 1, 4), Blocks.OAK_FENCE_GATE.defaultBlockState()
			.setValue(FenceGateBlock.OPEN, true));
		Spider spider = idleSpider(helper, 4.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(4, 1, 7));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.succeed();
	}

	/**
	 * A closed box with a stone block in the middle. A corridor through the block is the only way to the far side.
	 * The corridor is the given number of cells wide and high.
	 */
	private static void buildCorridor(GameTestHelper helper, int width, int height) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		floor(helper, 0, 9, 1, 3, 9);
		for (int y = 0; y <= 8; y++) {
			floor(helper, 3, 6, 1, 3, y);
		}
		for (int y = 0; y < height; y++) {
			clearBox(helper, 3, y, 2, 6, y, 1 + width);
		}
	}

	private static boolean reachesFarSide(GameTestHelper helper, Spider spider) {
		spider.refreshDimensions();
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		return path != null && path.canReach();
	}

	private static Spider scaledSpider(GameTestHelper helper, double scale) {
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		spider.getAttribute(Attributes.SCALE).setBaseValue(scale);
		spider.refreshDimensions();
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDefaultSpiderFitsSlot(GameTestHelper helper) {
		buildCorridor(helper, 1, 1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("The default spider does not fit a slot of 1 x 1"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderRefusesSlot(GameTestHelper helper) {
		buildCorridor(helper, 1, 3);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 fits a slot that is 1 wide"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderUsesWideCorridor(GameTestHelper helper) {
		buildCorridor(helper, 2, 3);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 does not fit a corridor that is 2 wide"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderRefusesLowCorridor(GameTestHelper helper) {
		buildCorridor(helper, 2, 1);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 fits a corridor that is 1 high"));
		helper.succeed();
	}

	private static Spider jockeySpider(GameTestHelper helper) {
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJockeyRefusesLowOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 2);
		Spider spider = jockeySpider(helper);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider with a skeleton fits an opening that is 2 high"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJockeyUsesTallOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 3);
		Spider spider = jockeySpider(helper);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("A spider with a skeleton does not fit an opening that is 3 high"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathUnmountedSpiderUsesLowOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 2);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("The spider without a rider does not fit an opening that is 2 high"));
		helper.succeed();
	}
}
