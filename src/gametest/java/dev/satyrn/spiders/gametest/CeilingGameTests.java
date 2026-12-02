// Game tests for the climber port. They run a live spider and check the movement and the name rewrite.
package dev.satyrn.spiders.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.mixin.MobAccessor;
import dev.satyrn.spiders.path.JumpModel;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.path.SurfaceNode;
import net.minecraft.world.level.pathfinder.Path;
import dev.satyrn.spiders.net.NameRewrite;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.spawn.DeepSpiders;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.RetreatGoal;
import dev.satyrn.spiders.house.IdleWebGoal;
import dev.satyrn.spiders.house.ReturnHouseGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.SpiderWebs;
import dev.satyrn.spiders.web.WebDecay;
import dev.satyrn.spiders.web.WebThrowGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class CeilingGameTests {
	/** A 24 x 20 x 24 empty structure for the tests that need more room than the default 8 x 8 x 8. */
	private static final String ARENA = "spiders_test:arena";

	private static String clientName(Packet<?> packet) {
		if (!(packet instanceof ClientboundSetEntityDataPacket data)) {
			return null;
		}
		for (DataValue<?> item : data.packedItems()) {
			if (item.value() instanceof Optional<?> optional && optional.isPresent()
				&& optional.get() instanceof Component component) {
				return component.getString();
			}
		}
		return null;
	}

	private static Spider idleSpider(GameTestHelper helper, double x, double y, double z) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(x, y, z));
		MobAccessor mob = (MobAccessor) spider;
		mob.spiders$goalSelector().removeAllGoals(goal -> true);
		mob.spiders$targetSelector().removeAllGoals(goal -> true);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void ceilingSpiderGetsFlipName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		((Climber) spider).spiders$state().attachmentNormal = new Vec3(0, -1, 0);
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue(NameRewrite.FLIP_NAME.equals(clientName(out)),
			Component.literal("The client name is " + clientName(out)));
		helper.assertTrue("Alice".equals(spider.getCustomName().getString()),
			Component.literal("The server lost the real name"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void floorSpiderKeepsRealName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue("Alice".equals(clientName(out)), Component.literal("The client name is " + clientName(out)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void spiderHasReducedHitbox(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		double width = spider.getBoundingBox().getXsize();
		double height = spider.getBoundingBox().getYsize();
		helper.assertTrue(Math.abs(width - 0.95) < 0.01 && Math.abs(height - 0.85) < 0.01,
			Component.literal("The hitbox is " + width + " x " + height));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60)
	public void spiderStaysOnFloor(GameTestHelper helper) {
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 3.5, 1, 3.5);
		helper.runAfterDelay(30, () -> {
			ClimbState state = ((Climber) spider).spiders$state();
			double floorTop = helper.absolutePos(new BlockPos(3, 1, 3)).getY();
			helper.assertTrue(Math.abs(spider.getY() - floorTop) < 0.1,
				Component.literal("The spider y is " + spider.getY() + ", the floor top is " + floorTop));
			helper.assertTrue(state.attachmentNormal.y > 0.9,
				Component.literal("The normal is " + state.attachmentNormal));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 140, structure = ARENA)
	public void spiderClimbsWall(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int y = 1; y <= 9; y++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 10, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 4.5);
		double startY = spider.getY();
		double[] maxY = { startY };
		boolean[] sawWall = { false };
		boolean[] sawCeiling = { false };
		float[] maxWallAnimation = { 0.0F };
		spider.setYRot(-90.0F);
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			ClimbState state = ((Climber) spider).spiders$state();
			maxY[0] = Math.max(maxY[0], spider.getY());
			sawWall[0] |= state.attachmentNormal.x < -0.95;
			sawCeiling[0] |= state.isOnCeiling();
			if (state.attachmentNormal.x < -0.95 && spider.getDeltaMovement().y > 0.01) {
				maxWallAnimation[0] = Math.max(maxWallAnimation[0], spider.walkAnimation.speed());
			}
		});
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(maxY[0] > startY + 6.0, Component.literal("The highest y is " + maxY[0] + ", it started at " + startY));
			helper.assertTrue(sawWall[0], Component.literal("The spider never had a wall normal"));
			helper.assertTrue(sawCeiling[0], Component.literal("The spider never hung on a ceiling"));
			helper.assertTrue(maxWallAnimation[0] > 0.1F,
				Component.literal("The leg animation speed on the wall is " + maxWallAnimation[0]));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 200)
	public void spiderStopsAnimatingWhenStoppedOnWall(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int y = 1; y <= 20; y++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 4.5);
		spider.setYRot(-90.0F);
		boolean[] stopped = { false };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			if (!stopped[0] && state.attachmentNormal.x < -0.95 && spider.getY() > helper.absolutePos(new BlockPos(0, 4, 0)).getY()) {
				stopped[0] = true;
				helper.runAfterDelay(40, () -> {
					helper.assertTrue(state.attachmentNormal.x < -0.95, Component.literal("The spider left the wall"));
					helper.assertTrue(spider.walkAnimation.speed() < 0.05F,
						Component.literal("The leg animation speed is " + spider.walkAnimation.speed() + " after the stop"));
					helper.succeed();
				});
			}
			if (!stopped[0]) {
				((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			}
		});
	}

	/**
	 * The overhang route, as cells that the spider occupies (x right, y up): floor from x=2 to x=5, wall W up from
	 * y=0 to y=3 (the spider is on its west face), ceiling from x=5 to x=3 under a slab, then the spider turns around the
	 * end of the slab and climbs the west face of the slab end and of a stack on the slab, from y=4 to y=7.
	 * The gap from the floor to the slab end is 3 blocks, more than a spider can jump.
	 */
	static void buildOverhang(GameTestHelper helper) {
		for (int x = 0; x <= 9; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
			for (int y = 0; y <= 10; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, 4), Blocks.BARRIER);
			}
		}
		for (int z = 1; z <= 3; z++) {
			for (int y = 0; y <= 3; y++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
			for (int x = 3; x <= 6; x++) {
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
			for (int y = 5; y <= 7; y++) {
				helper.setBlock(new BlockPos(3, y, z), Blocks.STONE);
			}
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsWallCeilingAndEndFace(GameTestHelper helper) {
		// Floor, up the west face of W, left along the ceiling, around the end of the slab (a convex turn), and up.
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(2, 7, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			String surface = surface(((Climber) spider).spiders$state().attachmentNormal);
			if (surface != null && (surfaces.isEmpty() || !surfaces.get(surfaces.size() - 1).equals(surface))) {
				surfaces.add(surface);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
			}
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing -x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

	private static Path pathTo(GameTestHelper helper, Spider spider, BlockPos target) {
		return spider.getNavigation().createPath(helper.absolutePos(target), 0);
	}

	private static boolean hasKind(Path path, SurfaceNode.Kind kind) {
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode node && node.kind == kind) {
				return true;
			}
		}
		return false;
	}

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

	private static String describe(GameTestHelper helper, Path path) {
		if (path == null) {
			return "null";
		}
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		StringBuilder text = new StringBuilder(path.getNodeCount() + " nodes:");
		for (int i = 0; i < path.getNodeCount(); i++) {
			net.minecraft.world.level.pathfinder.Node node = path.getNode(i);
			text.append(" (").append(node.x - origin.getX()).append(',').append(node.y - origin.getY()).append(',')
				.append(node.z - origin.getZ());
			if (node instanceof SurfaceNode surface) {
				text.append(' ').append(surface.side).append(' ').append(surface.kind);
			}
			text.append(')');
		}
		return text.toString();
	}

	/** Returns the first diagonal step that cuts a corner, or null. A diagonal step needs both side cells free. */
	private static String findCornerCut(GameTestHelper helper, Path path) {
		for (int i = 1; i < path.getNodeCount(); i++) {
			net.minecraft.world.level.pathfinder.Node a = path.getNode(i - 1);
			net.minecraft.world.level.pathfinder.Node b = path.getNode(i);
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
		java.util.Set<String> normals, Runnable onDone) {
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
		java.util.Set<String> normals = new java.util.HashSet<>();
		BlockPos[] waypoints = { new BlockPos(4, 3, 2), new BlockPos(7, 5, 2), new BlockPos(10, 3, 2), new BlockPos(13, 1, 2) };
		followWaypoints(helper, spider, waypoints, normals, () -> {
			double height = spider.getY() - helper.absolutePos(BlockPos.ZERO).getY();
			// The hill top is 5 blocks high. The last waypoint is on the low ground, so the spider may still be falling.
			helper.assertTrue(height < 3.0, Component.literal("The spider ended high at " + height));
			helper.succeed();
		});
	}

	/** Returns the surface that a normal belongs to, or null if the normal is between two surfaces. */
	private static String surface(Vec3 normal) {
		if (normal.y > 0.85) {
			return "floor";
		} else if (normal.y < -0.85) {
			return "ceiling";
		} else if (normal.x > 0.85) {
			return "wall facing +x";
		} else if (normal.x < -0.85) {
			return "wall facing -x";
		}
		return null;
	}

	/**
	 * The route of the tetromino test, as cells that the spider occupies (x right, y up):
	 * floor from x=4 to x=2, wall W1 up from y=0 to y=3, ceiling from x=2 to x=4, wall W2 up from y=3 to y=6.
	 * W2 has no blocks below y=3.
	 */
	static void buildTetromino(GameTestHelper helper) {
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
			// Barrier walls along the lane. A spider cannot cling to a barrier, so it cannot leave by the barrier of the structure.
			for (int y = 0; y <= 9; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, 4), Blocks.BARRIER);
			}
		}
		for (int z = 1; z <= 3; z++) {
			for (int y = 0; y <= 3; y++) {
				helper.setBlock(new BlockPos(1, y, z), Blocks.STONE);
			}
			for (int x = 1; x <= 3; x++) {
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
			// W2 starts at the ceiling height. The gap below it is 3 blocks, more than a spider can jump.
			for (int y = 3; y <= 8; y++) {
				helper.setBlock(new BlockPos(5, y, z), Blocks.STONE);
			}
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsFloorWallCeilingWall(GameTestHelper helper) {
		// The spider starts on the floor, walks across it, climbs W1, crosses the ceiling, and climbs W2. It paths to
		// the final target only. The surfaces must come in this order, and none may repeat.
		buildTetromino(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(4, 6, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			String surface = surface(((Climber) spider).spiders$state().attachmentNormal);
			if (surface != null && (surfaces.isEmpty() || !surfaces.get(surfaces.size() - 1).equals(surface))) {
				surfaces.add(surface);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
			}
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing +x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

	/**
	 * Replaces the blocks of a box with air. The gametest world has a solid floor below the structure, so a test with a
	 * gap or a drop must clear it. The corners are relative to the structure origin.
	 */
	private static void clearBox(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
	}

	/**
	 * Clears a pit and closes it with a ring of barriers, so that a spider cannot walk out onto the world floor. The corners
	 * are relative to the structure origin. The pit is 8 blocks deep. Its floor is barriers, which a spider cannot land on,
	 * so the spider cannot drop into the pit. The ring is 1 block outside the box.
	 */
	private static void isolate(GameTestHelper helper, int x0, int z0, int x1, int z1) {
		clearBox(helper, x0, -8, z0, x1, 8, z1);
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x, -9, z), Blocks.BARRIER);
			}
		}
		for (int y = -9; y <= 8; y++) {
			for (int x = x0 - 1; x <= x1 + 1; x++) {
				helper.setBlock(new BlockPos(x, y, z0 - 1), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, z1 + 1), Blocks.BARRIER);
			}
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x0 - 1, y, z), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x1 + 1, y, z), Blocks.BARRIER);
			}
		}
	}

	private static void floor(GameTestHelper helper, int x0, int x1, int z0, int z1, int y) {
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
			}
		}
	}

	/** Gives the spider an attack target away from the pit, so that the path finder may use jump moves. */
	private static void chase(GameTestHelper helper, Spider spider) {
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(16.5, 0, 16.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsFlatGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the far floor: " + describe(helper, path)));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.JUMP), Component.literal("The path has no jump: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsToWallFace(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		// The wall is 3 empty columns away and goes below the floor level. The target is on the wall, 2 blocks down.
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, -2, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the wall: " + describe(helper, path)));
		boolean wallJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			wallJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == net.minecraft.core.Direction.EAST;
		}
		helper.assertTrue(wallJump, Component.literal("The path has no jump to the wall face: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathPrefersWalking(GameTestHelper helper) {
		isolate(helper, 0, 0, 9, 4);
		floor(helper, 0, 3, 0, 4, -1);
		floor(helper, 6, 9, 0, 4, -1);
		// A bridge along z=4 joins the two floors. The walk is shorter than a jump with its cost.
		floor(helper, 4, 5, 4, 4, -1);
		Spider spider = idleSpider(helper, 3.5, 0, 1.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, 0, 1));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the far floor"));
		helper.assertTrue(!hasKind(path, SurfaceNode.Kind.JUMP), Component.literal("The path jumps: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOverWideGap(GameTestHelper helper) {
		int gap = JumpModel.maxGap(0) + 2;
		isolate(helper, 0, 1, 12, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 4 + gap, 12, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(12, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps over a gap of " + gap + ": " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpUnderLowCeiling(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		// A slab over the gap, 1 block above the floor. The arc of a jump would hit it.
		floor(helper, 4, 5, 1, 3, 1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps under the slab: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpWithoutTarget(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps without a target: " + describe(helper, path)));
		helper.succeed();
	}

	/** Sends the spider to a point again and again until the test ends. The spider has an attack target. */
	private static void chaseTo(GameTestHelper helper, Spider spider, BlockPos goal) {
		BlockPos abs = helper.absolutePos(goal);
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5, 1.0);
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderJumpsFlatGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 1.5, Component.literal("The spider fell into the gap"));
			if (spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2 && spider.onGround()) {
				helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1,
					Component.literal("The spider crossed without a path jump"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void jumpSetsPoseAndPitch(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		float[] maxPose = { 0.0F };
		float[] minPitch = { 0.0F };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			maxPose[0] = Math.max(maxPose[0], state.jumpPose);
			minPitch[0] = Math.min(minPitch[0], spider.getXRot());
			// After the landing the pose returns to 0. The look at the target may leave a small pitch.
			if (maxPose[0] >= 0.99F && spider.onGround() && state.jumpPose == 0.0F) {
				helper.assertTrue(minPitch[0] <= -JumpModel.JUMP_PITCH + 1.0F, Component.literal("The pitch in the jump was " + minPitch[0]));
				helper.assertTrue(Math.abs(spider.getXRot()) < 5.0F, Component.literal("The pitch after the jump is " + spider.getXRot()));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderJumpsToWallAndClimbs(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(6, 1, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 4.0, Component.literal("The spider fell into the pit"));
			// The spider is on the wall column, at the height of the target. It can only get there by the jump.
			if (spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2 && spider.getY() > floorY + 0.5) {
				helper.succeed();
			}
		});
	}

	/** A ledge that is too far to land on, but its vertical face is in reach. The spider lands on the face and climbs. */
	private static void buildFarLedge(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= -1; y++) {
			floor(helper, 8, 9, 1, 3, y);
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsToFaceOfFarLedge(GameTestHelper helper) {
		buildFarLedge(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(9, 0, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the ledge: " + describe(helper, path)));
		boolean faceJump = false;
		boolean floorJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP) {
				faceJump |= n.side == net.minecraft.core.Direction.EAST;
				floorJump |= n.side == net.minecraft.core.Direction.DOWN;
			}
		}
		helper.assertTrue(faceJump && !floorJump, Component.literal("The path does not jump to the face: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderJumpsToFaceOfFarLedgeAndClimbs(GameTestHelper helper) {
		buildFarLedge(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(9, 0, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 4.0, Component.literal("The spider fell into the pit"));
			if (spider.getX() > helper.absolutePos(new BlockPos(8, 0, 0)).getX() + 0.5 && spider.getY() > floorY - 0.3) {
				helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1,
					Component.literal("The spider crossed without a path jump"));
				helper.succeed();
			}
		});
	}

	/** A wall with a stub 2 blocks before it. The target is in the 1 block slot between them. The stub is in the arc. */
	private static void buildBetweenWalls(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		for (int y = -3; y <= 1; y++) {
			floor(helper, 5, 5, 1, 3, y);
		}
	}

	/** The arc to the face would meet the stub, so the path has no jump to the face. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpToFaceBetweenWalls(GameTestHelper helper) {
		buildBetweenWalls(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, -3, 2));
		boolean faceJump = false;
		for (int i = 0; path != null && i < path.getNodeCount(); i++) {
			faceJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == net.minecraft.core.Direction.EAST;
		}
		helper.assertTrue(!faceJump, Component.literal("The path jumps to the face through the stub: " + describe(helper, path)));
		helper.succeed();
	}

	/** The spider with a target in the slot never takes damage. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderStaysSafeBetweenWalls(GameTestHelper helper) {
		buildBetweenWalls(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(6, -3, 2));
		float health = spider.getHealth();
		helper.onEachTick(() -> helper.assertTrue(spider.getHealth() >= health, Component.literal("The spider took damage")));
		helper.runAfterDelay(250, helper::succeed);
	}

	/**
	 * The far platform has a wall below its edge, and an outcrop at the bottom of the wall that sticks out toward the
	 * spider, 3 blocks below the floor of the spider. The face of the wall is too far to reach. The outcrop is in reach,
	 * but a spider that lands on it falls too far and takes damage.
	 */
	private static void buildOutcropBelow(GameTestHelper helper) {
		isolate(helper, 0, 1, 15, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 12, 15, 1, 3, -1);
		for (int y = -4; y <= -2; y++) {
			floor(helper, 12, 12, 1, 3, y);
		}
		floor(helper, 7, 12, 1, 3, -4);
		for (int y = -8; y <= -5; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(13, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps onto the outcrop: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderDoesNotLaunchOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(13, 0, 2));
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() == 0, Component.literal("The spider jumped"));
			helper.assertTrue(spider.getHealth() >= health, Component.literal("The spider took damage"));
		});
		helper.runAfterDelay(250, helper::succeed);
	}

	/** Two level platforms, 5 empty columns apart, and no ledge face. The far platform has a mannequin. */
	private static void buildFiveBlockGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 9, 13, 1, 3, -1);
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOverFiveBlockGap(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(11, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps over 5 blocks: " + describe(helper, path)));
		helper.succeed();
	}

	/** The spider tracks a mannequin on the far platform. It does not jump, and it drops the target. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderDropsUnreachableTargetAcrossGap(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
		spider.setTarget(mannequin);
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			// The attack goal of a spider paths to its target again and again, while it has one.
			if (spider.getTarget() != null && spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(spider.getTarget(), 1.0);
			}
			helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() == 0, Component.literal("The spider jumped"));
			// The spider may cling to the end face of the platform, but it must not fall into the pit.
			helper.assertTrue(spider.getY() > floorY - 2.5 && spider.getHealth() >= health, Component.literal("The spider fell"));
			if (spider.getTarget() == null) {
				helper.succeed();
			}
		});
	}

	/** Runs a deep cave spider check with a rule that spans the test height and always passes the roll. */
	private static net.minecraft.world.entity.Mob deepRule(GameTestHelper helper, net.minecraft.world.entity.Mob mob,
		boolean enabled, int maxYOffset) {
		SpidersConfig.DeepCaveSpiders saved = SpidersConfig.deepCaveSpiders;
		try {
			SpidersConfig.DeepCaveSpiders rule = new SpidersConfig.DeepCaveSpiders();
			int y = helper.absolutePos(BlockPos.ZERO).getY();
			rule.enabled = enabled;
			rule.curve = "CONSTANT";
			rule.minY = y - 100;
			rule.maxY = y + maxYOffset;
			rule.easyChance = 1.0;
			rule.normalChance = 1.0;
			rule.hardChance = 1.0;
			rule.dimensions = java.util.List.of("minecraft:overworld");
			SpidersConfig.deepCaveSpiders = rule;
			return DeepSpiders.maybeReplace(helper.getLevel(), mob, net.minecraft.util.RandomSource.create(1L));
		} finally {
			SpidersConfig.deepCaveSpiders = saved;
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void deepSpiderBecomesCaveSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		net.minecraft.world.entity.Mob result = deepRule(helper, spider, true, 10);
		helper.assertTrue(result.getType() == EntityTypes.CAVE_SPIDER, Component.literal("The spider did not change"));
		helper.assertTrue(spider.isRemoved(), Component.literal("The old spider is still there"));
		helper.assertTrue(result.position().distanceTo(new Vec3(helper.absolutePos(new BlockPos(2, 0, 2)).getX() + 0.5,
			helper.absolutePos(BlockPos.ZERO).getY(), helper.absolutePos(new BlockPos(2, 0, 2)).getZ() + 0.5)) < 0.01,
			Component.literal("The cave spider is not at the same place"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void shallowSpiderStaysSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		// The rule ends 5 blocks below the spider.
		net.minecraft.world.entity.Mob result = deepRule(helper, spider, true, -5);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed above the rule"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void disabledRuleKeepsSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		net.minecraft.world.entity.Mob result = deepRule(helper, spider, false, 10);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed with the rule off"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderStaysCaveSpider(GameTestHelper helper) {
		net.minecraft.world.entity.Mob cave = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(2.5, 0, 2.5));
		net.minecraft.world.entity.Mob result = deepRule(helper, cave, true, 10);
		helper.assertTrue(result == cave && !cave.isRemoved(), Component.literal("The cave spider was replaced"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 800, structure = ARENA)
	public void spiderRecoversFromMissedJump(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		// A is a block of stone. A spider that falls into the gap can climb its east face and jump again.
		for (int y = -4; y <= -1; y++) {
			floor(helper, 0, 3, 1, 3, y);
		}
		floor(helper, 4, 9, 1, 3, -5);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		SurfaceNavigation<?> navigation = (SurfaceNavigation<?>) spider.getNavigation();
		boolean[] sabotaged = { false };
		helper.onEachTick(() -> {
			// The first jump loses its speed in the air, so the spider misses the landing.
			if (!sabotaged[0] && navigation.jumpsStarted() == 1 && !spider.onGround() && spider.getDeltaMovement().x > 0.2) {
				spider.setDeltaMovement(0.03, spider.getDeltaMovement().y, spider.getDeltaMovement().z);
				sabotaged[0] = true;
			}
			if (sabotaged[0] && navigation.jumpsStarted() >= 2 && spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2
				&& spider.onGround()) {
				helper.assertTrue(navigation.jumpsStarted() <= 3, Component.literal("The spider jumped " + navigation.jumpsStarted() + " times"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 120, structure = ARENA)
	public void jumpReachMatchesModel(GameTestHelper helper) {
		// A floor along the x axis, with nothing after the edge. The spider runs, jumps at the edge, and the test
		// records how far it flew when it had fallen 0 to 3 blocks below the floor. The void is cleared below the edge.
		clearBox(helper, 8, -9, 0, 23, -1, 4);
		for (int x = 0; x <= 7; x++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		spider.setYRot(-90.0F);
		double edge = helper.absolutePos(new BlockPos(8, 0, 0)).getX();
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		double[] reach = { -1, -1, -1, -1 };
		boolean[] jumped = { false };
		helper.onEachTick(() -> {
			if (!jumped[0]) {
				((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			}
			if (!jumped[0] && spider.getX() >= edge - 0.4 && spider.onGround()) {
				// The launch of a path jump. The mob has no input in the air.
				spider.setDeltaMovement(JumpModel.LEAP_SPEED, JumpModel.LEAP_VERTICAL, 0.0);
				jumped[0] = true;
			}
			if (jumped[0]) {
				for (int drop = 0; drop <= 3; drop++) {
					// The spider has fallen below the floor level by the drop. The first time it passes the level counts.
					if (reach[drop] < 0 && spider.getY() <= floorY - drop && spider.getX() > edge - 0.5) {
						reach[drop] = spider.getX() - edge;
					}
				}
			}
			if (reach[3] >= 0) {
								for (int drop = 0; drop <= 3; drop++) {
					helper.assertTrue(JumpModel.maxGap(drop) <= Math.floor(reach[drop] - 1.5),
						Component.literal("Drop " + drop + ": the model gap " + JumpModel.maxGap(drop) + " is more than the reach "
							+ reach[drop]));
				}
				helper.assertTrue(JumpModel.maxGap(0) >= 2, Component.literal("The gap for drop 0 is below 2"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathDropsOffLedge(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 3; x++) {
			for (int y = 1; y <= 3; y++) {
				for (int z = 0; z <= 6; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		Spider spider = idleSpider(helper, 1.5, 4, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(6, 1, 1));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.DROP), Component.literal("The path has no drop"));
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
			.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, true));
		Spider spider = idleSpider(helper, 4.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(4, 1, 7));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80)
	public void spiderWalksOnFloor(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 12; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 6.5);
		double startX = spider.getX();
		spider.setYRot(-90.0F);
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
		});
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(Math.abs(spider.getX() - startX) > 2.0,
				Component.literal("The spider moved " + Math.abs(spider.getX() - startX) + " blocks"));
			helper.succeed();
		});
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
		spider.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(scale);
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
		net.minecraft.world.entity.monster.skeleton.Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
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

	/** A flat floor 14 blocks long inside a closed box. */
	private static void buildWebFloor(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
	}

	private static boolean hasWeb(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBWEB)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static net.minecraft.world.entity.animal.pig.Pig webTarget(GameTestHelper helper, double x) {
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(x, 0, 2.5));
		pig.setNoAi(true);
		return pig;
	}

	private static net.minecraft.world.phys.BlockHitResult floorHit(GameTestHelper helper, int x, int z) {
		BlockPos floorPos = helper.absolutePos(new BlockPos(x, -1, z));
		return new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(floorPos).add(0, 0.5, 0),
			net.minecraft.core.Direction.UP, floorPos, false);
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80, structure = ARENA)
	public void spiderThrowsWebAtTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 8.5);
		spider.setTarget(pig);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("The spider did not throw"));
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(hasWeb(helper, 5, 0, 1, 13, 2, 3), Component.literal("No web near the target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderWebThrowHasCooldown(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 8.5);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("The first throw failed"));
		helper.assertTrue(!SpiderWebs.tryThrow(spider, pig), Component.literal("The second throw had no cooldown"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webLandsInCellAboveFloor(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		SpiderWebs.land(helper.getLevel(), spider, floorHit(helper, 8, 2));
		helper.assertTrue(helper.getBlockState(new BlockPos(8, 0, 2)).is(Blocks.COBWEB), Component.literal("No web above the floor"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webOnEntityGivesWeavingAndSlowness(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, new net.minecraft.world.phys.EntityHitResult(pig));
		helper.assertTrue(pig.hasEffect(net.minecraft.world.effect.MobEffects.WEAVING), Component.literal("No weaving"));
		helper.assertTrue(pig.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), Component.literal("No slowness"));
		helper.assertTrue(hasWeb(helper, 8, 0, 2, 8, 0, 2), Component.literal("No web in the cell of the target"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void webEffectLastsLongerOnHigherDifficulty(GameTestHelper helper) {
		int easy = SpiderWebs.effectTicks(net.minecraft.world.Difficulty.EASY);
		int normal = SpiderWebs.effectTicks(net.minecraft.world.Difficulty.NORMAL);
		int hard = SpiderWebs.effectTicks(net.minecraft.world.Difficulty.HARD);
		helper.assertTrue(easy > 0 && easy < normal && normal < hard, Component.literal("Durations " + easy + ", " + normal + ", " + hard));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void thrownWebDecays(GameTestHelper helper) {
		buildWebFloor(helper);
		BlockPos web = helper.absolutePos(new BlockPos(8, 0, 2));
		helper.setBlock(new BlockPos(8, 0, 2), Blocks.COBWEB);
		WebDecay.get(helper.getLevel()).add(web, helper.getLevel().getGameTime() + 10);
		helper.assertTrue(hasWeb(helper, 8, 0, 2, 8, 0, 2), Component.literal("No web placed"));
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(!hasWeb(helper, 8, 0, 2, 8, 0, 2), Component.literal("The web did not decay"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderNeverThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		net.minecraft.world.entity.monster.spider.CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(1.5, 0, 2.5));
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A cave spider threw a web"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderWithRiderNeverThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.monster.skeleton.Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A spider with a rider threw a web"));
		helper.succeed();
	}

	private static boolean snowballNear(Spider spider) {
		return !spider.level().getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball.class,
			spider.getBoundingBox().inflate(30.0)).isEmpty();
	}

	/** The spider cannot path to a mannequin across the gap. It throws a web before it drops the target. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderThrowsWebAtUnreachableTarget(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
		spider.setTarget(mannequin);
		boolean[] thrown = new boolean[1];
		helper.onEachTick(() -> {
			thrown[0] |= snowballNear(spider);
			if (spider.getTarget() != null && spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(spider.getTarget(), 1.0);
			}
			if (spider.getTarget() == null) {
				helper.assertTrue(thrown[0] || snowballNear(spider), Component.literal("The spider dropped the target and threw no web"));
				helper.succeed();
			}
		});
	}

	/** A far target that the spider can reach. The goal throws with the chance of each tick. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderThrowsWebAtFarTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		((MobAccessor) spider).spiders$goalSelector().addGoal(3, new WebThrowGoal(spider, () -> 1.0));
		spider.setTarget(webTarget(helper, 12.5));
		helper.onEachTick(() -> {
			if (snowballNear(spider)) {
				helper.succeed();
			}
		});
	}

	/** A floor 14 blocks long, 3 cells high. A wall of stone stands at x = 3, so the cell (2, 2, 2) is an upper corner. */
	private static void buildHouseRoom(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
		for (int y = 0; y <= 2; y++) {
			floor(helper, 3, 3, 1, 3, y);
		}
		floor(helper, 0, 13, 1, 3, 3);
	}

	private static Spider houseSpider(GameTestHelper helper, double x, double y, double z) {
		Spider spider = idleSpider(helper, x, y, z);
		boolean[] used = new boolean[1];
		((MobAccessor) spider).spiders$goalSelector().addGoal(4, new IdleWebGoal(spider, () -> {
			// The first check passes. Later checks do not, so the house grows by one cell.
			boolean first = !used[0];
			used[0] = true;
			return first ? 1.0 : 0.0;
		}));
		return spider;
	}

	private static BlockPos absolute(GameTestHelper helper, int x, int y, int z) {
		return helper.absolutePos(new BlockPos(x, y, z));
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderInCornerBuildsHouseWeb(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		helper.runAfterDelay(30, () -> {
			List<BlockPos> house = SpiderHouse.cells(spider);
			helper.assertTrue(house.size() == 1, Component.literal("The house has " + house.size() + " cells"));
			helper.assertTrue(helper.getLevel().getBlockState(house.get(0)).is(Blocks.COBWEB), Component.literal("No web in the house cell"));
			helper.assertTrue(SpiderHouse.wallOf(helper.getLevel(), house.get(0)) != null, Component.literal("The first web is not in an upper corner"));
			boolean decays = WebDecay.get(helper.getLevel()).entries().stream().anyMatch(e -> e.pos().equals(house.get(0)));
			helper.assertTrue(!decays, Component.literal("A house web decays"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderOnOpenFloorBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 8.5, 0, 2.5);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The spider built a web away from a corner"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderWithRiderBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		net.minecraft.world.entity.monster.skeleton.Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(2.5, 2.0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spider with a rider built a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderWithTargetBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.setTarget(webTarget(helper, 10.5));
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spider with a target built a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void houseGrowsAsOvoidFromCorner(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		BlockPos corner = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(corner, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, corner);
		helper.runAfterDelay(30, () -> {
			List<BlockPos> house = SpiderHouse.cells(spider);
			List<BlockPos> ovoid = SpiderHouse.ovoid(helper.getLevel(), corner);
			helper.assertTrue(house.size() >= 2, Component.literal("The house has " + house.size() + " cells"));
			helper.assertTrue(ovoid.containsAll(house), Component.literal("A cell is outside of the ovoid: " + house));
			helper.assertTrue(house.stream().allMatch(p -> p.getY() >= corner.getY() - 2 && p.getX() <= corner.getX()),
				Component.literal("A cell is below the ovoid or behind the wall: " + house));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderInGroundCornerBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 0, 2.5);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The spider built a web in a corner on the ground"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void houseSizeIsLimited(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		for (int i = 0; i < SpidersConfig.house.maxCells + 5; i++) {
			SpiderHouse.add(spider, absolute(helper, 4 + i % 8, 0, 1 + i / 8));
		}
		helper.assertTrue(SpiderHouse.cells(spider).size() == SpidersConfig.house.maxCells,
			Component.literal("The house has " + SpiderHouse.cells(spider).size() + " cells"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void brokenHouseWebLeavesMemory(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		BlockPos kept = absolute(helper, 9, 0, 2);
		BlockPos broken = absolute(helper, 10, 0, 2);
		helper.getLevel().setBlockAndUpdate(kept, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, kept);
		SpiderHouse.add(spider, broken);
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(SpiderHouse.cells(spider).equals(List.of(kept)), Component.literal("The house is " + SpiderHouse.cells(spider)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderReturnsToHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		((MobAccessor) spider).spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseSurvivesSaveAndLoad(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		BlockPos cell = absolute(helper, 9, 0, 2);
		SpiderHouse.add(spider, cell);
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput
			.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(spider, out);
		Spider other = idleSpider(helper, 6.5, 0, 2.5);
		SpiderHouse.load(other, net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(SpiderHouse.cells(other).equals(List.of(cell)), Component.literal("The loaded house is " + SpiderHouse.cells(other)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spawnerSpiderBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			net.minecraft.world.entity.EntitySpawnReason.SPAWNER, null);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spawner spider built a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void naturalSpawnSpiderBuildsHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			net.minecraft.world.entity.EntitySpawnReason.NATURAL, null);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).size() == 1, Component.literal("The house has " + SpiderHouse.cells(spider).size() + " cells"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spawnerMarkSurvivesSaveAndLoad(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((Climber) spider).spiders$state().spawnerSpawned = true;
		net.minecraft.world.level.storage.TagValueOutput out = net.minecraft.world.level.storage.TagValueOutput
			.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(spider, out);
		Spider other = idleSpider(helper, 6.5, 0, 2.5);
		SpiderHouse.load(other, net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(((Climber) other).spiders$state().spawnerSpawned, Component.literal("The spawner mark was lost"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseMayThrowWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 8.5);
		BlockPos cell = absolute(helper, 2, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("A spider at its house did not throw at a target in range"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAwayFromHouseThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 12.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("A spider away from its house did not throw"));
		helper.succeed();
	}

	/** A spider with a house cell at x = 12. The spider is at x = 2.5 and has the given part of its health. */
	private static Spider hurtSpiderWithHouse(GameTestHelper helper, double healthPart) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth((float) (spider.getMaxHealth() * healthPart));
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void hurtSpiderFleesToHouse(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		// The attack goal pulls toward the pig, which is behind the spider. The flee goal must replace it.
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		MobAccessor access = (MobAccessor) spider;
		access.spiders$goalSelector().addGoal(4, new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(spider, 1.0, true));
		access.spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		float pigHealth = pig.getHealth();
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.assertTrue(pig.getHealth() == pigHealth, Component.literal("The spider attacked while it fled"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void healthySpiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.9);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A healthy spider flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void emboldenedSpiderFleesAtLowerHealth(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A hurt spider does not flee"));
		((Climber) spider).spiders$state().emboldened = true;
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider flees at 40 percent"));
		spider.setHealth(spider.getMaxHealth() * 0.2F);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider does not flee at 20 percent"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderLeavingHouseBecomesEmboldened(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.stop();
		helper.assertTrue(((Climber) spider).spiders$state().emboldened, Component.literal("The spider is not bold after it left"));
		spider.setHealth(spider.getMaxHealth());
		SpiderHouse.tickHome(spider);
		helper.assertTrue(!((Climber) spider).spiders$state().emboldened, Component.literal("A healed spider is still bold"));
		helper.assertTrue(!spider.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH),
			Component.literal("A spider that is not bold has Strength"));
		spider.setHealth(spider.getMaxHealth() * 0.5F);
		((Climber) spider).spiders$state().emboldened = true;
		SpiderHouse.tickHome(spider);
		helper.assertTrue(spider.hasEffect(net.minecraft.world.effect.MobEffects.RESISTANCE),
			Component.literal("A bold spider has no Resistance"));
		net.minecraft.world.effect.MobEffectInstance strength = spider.getEffect(net.minecraft.world.effect.MobEffects.STRENGTH);
		helper.assertTrue(strength != null && strength.getAmplifier() == 0
			&& strength.getDuration() > 0, Component.literal("A bold spider has no Strength I"));
		helper.assertTrue(SpiderHouse.boldTicks(net.minecraft.world.Difficulty.HARD)
			> SpiderHouse.boldTicks(net.minecraft.world.Difficulty.EASY), Component.literal("Strength is not longer on hard"));
		helper.succeed();
	}

	private Spider spiderAtHouse(GameTestHelper helper, double healthPart) {
		Spider spider = hurtSpiderWithHouse(helper, healthPart);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderRestsMakesItFight(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		net.minecraft.world.entity.animal.pig.Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(8.5, 0, 2.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == culprit, Component.literal("The spider does not fight the culprit"));
		helper.assertTrue(!((Climber) spider).spiders$state().retreat, Component.literal("A spider that did not flee runs away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderFledMakesItRunAway(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 0.4);
		net.minecraft.world.entity.animal.pig.Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.start();
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("A spider that fled does not run away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenFarFromSpiderOnlyClearsMemory(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		net.minecraft.world.entity.animal.pig.Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == null, Component.literal("A spider away from its house reacts"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderFindsHouseGoneAndRunsAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		net.minecraft.world.entity.animal.pig.Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		new FleeToHouseGoal(spider).start();
		helper.getLevel().setBlockAndUpdate(absolute(helper, 12, 0, 2), Blocks.AIR.defaultBlockState());
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("The spider does not run away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderFightsWhenCornered(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(3.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((Climber) spider).spiders$state().retreat = true;
		RetreatGoal goal = new RetreatGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The retreat does not start"));
		goal.tick();
		helper.assertTrue(!((Climber) spider).spiders$state().retreat, Component.literal("A cornered spider keeps running"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderThrowsWebFromFarAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 0, 2.5));
		spider.teleportTo(start.x, start.y, start.z);
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(12.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		spider.tickCount = 1000;
		((Climber) spider).spiders$state().retreat = true;
		new RetreatGoal(spider).tick();
		helper.assertTrue(((Climber) spider).spiders$state().nextWebTick > 1000, Component.literal("The spider threw no web"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("The spider stopped the retreat"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderWandersAwayThenReturns(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		MobAccessor access = (MobAccessor) spider;
		boolean[] fired = {false};
		access.spiders$goalSelector().addGoal(4, new dev.satyrn.spiders.house.WanderAwayGoal(spider, () -> {
			boolean first = !fired[0];
			fired[0] = true;
			return first ? 1.0 : 0.0;
		}, 6, 7, 20));
		access.spiders$goalSelector().addGoal(4, new dev.satyrn.spiders.house.ReturnHouseGoal(spider));
		BlockPos cell = absolute(helper, 12, 0, 2);
		boolean[] away = {false};
		helper.onEachTick(() -> {
			double distance = spider.position().distanceTo(Vec3.atCenterOf(cell));
			if (distance > 5.5) {
				away[0] = true;
			}
			if (away[0] && distance < 4.0) {
				helper.assertTrue(!((Climber) spider).spiders$state().wandering, Component.literal("The spider still wanders"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void wanderingSpiderIsNotCalledHome(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		helper.assertTrue(new dev.satyrn.spiders.house.ReturnHouseGoal(spider).canUse(), Component.literal("The spider is not called home"));
		((Climber) spider).spiders$state().wandering = true;
		helper.assertTrue(!new dev.satyrn.spiders.house.ReturnHouseGoal(spider).canUse(), Component.literal("A wandering spider is called home"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtOrTargetingSpiderDoesNotWander(GameTestHelper helper) {
		Spider hurt = spiderAtHouse(helper, 0.4);
		helper.assertTrue(!new dev.satyrn.spiders.house.WanderAwayGoal(hurt, () -> 0.0, 6, 7, 20).canUse(), Component.literal("A spider at 40 percent wanders"));
		Spider fit = spiderAtHouse(helper, 1.0);
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		fit.setTarget(pig);
		helper.assertTrue(!new dev.satyrn.spiders.house.WanderAwayGoal(fit, () -> 1.0, 6, 7, 20).canUse(), Component.literal("A spider with a target wanders"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithoutHouseDoesNotFlee(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		spider.setHealth(spider.getMaxHealth() * 0.3F);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider without a house flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithRiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		net.minecraft.world.entity.monster.skeleton.Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(2.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider with a rider flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderAtHouseWaitsUnlessTargetIsClose(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		net.minecraft.world.entity.animal.pig.Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The spider at its house does not wait for a far target"));
		pig.teleportTo(helper.absoluteVec(new Vec3(11.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(11.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(11.5, 0, 2.5)).z);
		helper.assertTrue(!goal.canUse(), Component.literal("The spider at its house does not fight a close target"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 160, structure = ARENA)
	public void spiderAtHouseRegeneratesAndRefreshes(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth(spider.getMaxHealth() * 0.4F);
		float health = spider.getHealth();
		// The effect lasts 60 ticks. It must still be there after 120 ticks, so it must refresh.
		helper.runAfterDelay(120, () -> {
			helper.assertTrue(spider.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION), Component.literal("No regeneration"));
			helper.assertTrue(spider.getHealth() > health, Component.literal("The spider did not heal"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderAwayFromHouseDoesNotRegenerate(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(!spider.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION), Component.literal("Regeneration away from the house"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderHoldingAtHouseThrowsWebs(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		spider.setTarget(webTarget(helper, 4.5));
		((MobAccessor) spider).spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		helper.onEachTick(() -> {
			if (snowballNear(spider)) {
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseWaitsUntilFullyHealed(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		spider.setTarget(webTarget(helper, 4.5));
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("A spider at 80% health does not wait"));
		spider.setHealth(spider.getMaxHealth());
		helper.assertTrue(!goal.canUse(), Component.literal("A healed spider still waits"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseLeavesEarlierForWebbedTarget(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		net.minecraft.world.entity.animal.pig.Pig pig = webTarget(helper, 4.5);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		pig.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAVING, 100, 0));
		helper.assertTrue(!goal.canUse(), Component.literal("The spider does not leave for a webbed target at 80% health"));
		spider.setHealth(spider.getMaxHealth() * 0.6F);
		helper.assertTrue(goal.canUse(), Component.literal("The spider leaves for a webbed target at 60% health"));
		helper.succeed();
	}
}
