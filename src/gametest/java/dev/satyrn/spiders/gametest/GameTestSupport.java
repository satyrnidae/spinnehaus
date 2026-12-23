// Shared helpers of the game test bundles: the arena, spawn helpers and block builders.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.house.IdleWebGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.mixin.MobAccessor;
import dev.satyrn.spiders.path.SurfaceNode;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

final class GameTestSupport {
	private GameTestSupport() {
	}

	/** A 24 x 20 x 24 empty structure for the tests that need more room than the default 8 x 8 x 8. */
	static final String ARENA = "spiders_test:arena";

	static @NonNull Spider idleSpider(GameTestHelper helper, double x, double y, double z) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(x, y, z));
		MobAccessor mob = (MobAccessor) spider;
		mob.spiders$goalSelector().removeAllGoals(goal -> true);
		mob.spiders$targetSelector().removeAllGoals(goal -> true);
		return Objects.requireNonNull(spider);
	}

	/**
	 * The overhang route, as cells that the spider occupies (x right, y up): floor from x=2 to x=5, wall W up from
	 * y=0 to y=3 (the spider is on its west face), ceiling from x=5 to x=3 under a slab, then the spider turns around
	 * the end of the slab and climbs the west face of the slab end and of a stack on the slab, from y=4 to y=7.
	 * The gap from the floor to the slab end is 3 blocks, more than a spider can jump.
	 */
	static void buildOverhang(GameTestHelper helper) {
		buildLane(helper, 9, 10);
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

	/**
	 * A stone floor with a wall of barriers on each side, along x. A spider cannot cling to a barrier, so it cannot
	 * leave the lane by the barrier of the structure.
	 */
	static void buildLane(GameTestHelper helper, int endX, int height) {
		for (int x = 0; x <= endX; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
			for (int y = 0; y <= height; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, 4), Blocks.BARRIER);
			}
		}
	}

	/** Two level platforms in a closed box, 2 empty columns apart, with a spider on the first one. */
	static @NonNull Spider spiderAtFlatGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		return idleSpider(helper, 1.5, 0, 2.5);
	}

	/** Two cave spiders in the house room. The first one has a house of one web. The second one has no house. */
	record CaveSpiderPair(CaveSpider first, CaveSpider second, BlockPos cell) {
	}

	static @NonNull CaveSpiderPair caveSpiderPair(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(first, cell);
		return new CaveSpiderPair(first, second, cell);
	}

	/** Saves the house data of a spider and loads it into another spider. */
	static void copyHouseData(GameTestHelper helper, Spider from, Spider to) {
		TagValueOutput out = TagValueOutput
			.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(from, out);
		SpiderHouse.load(to, TagValueInput.create(ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
	}

	/** A spider at 80% health that holds at its house, with a target in front of it. */
	static @NonNull Spider spiderHoldingAtHouse(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		spider.setTarget(webTarget(helper, 4.5));
		return spider;
	}

	static Path pathTo(GameTestHelper helper, Spider spider, @NonNull BlockPos target) {
		return spider.getNavigation().createPath(helper.absolutePos(target), 0);
	}

	static boolean hasKind(Path path, SurfaceNode.Kind kind) {
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode node && node.kind == kind) {
				return true;
			}
		}
		return false;
	}

	static String describe(GameTestHelper helper, Path path) {
		if (path == null) {
			return "null";
		}
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		StringBuilder text = new StringBuilder(path.getNodeCount() + " nodes:");
		for (int i = 0; i < path.getNodeCount(); i++) {
			Node node = path.getNode(i);
			text.append(" (").append(node.x - origin.getX()).append(',').append(node.y - origin.getY()).append(',')
				.append(node.z - origin.getZ());
			if (node instanceof SurfaceNode surface) {
				text.append(' ').append(surface.side).append(' ').append(surface.kind);
			}
			text.append(')');
		}
		return text.toString();
	}

	/** Returns the surface that a normal belongs to, or null if the normal is between two surfaces. */
	static String surface(Vec3 normal) {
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
	 * Replaces the blocks of a box with air. The gametest world has a solid floor below the structure, so a test with a
	 * gap or a drop must clear it. The corners are relative to the structure origin.
	 */
	static void clearBox(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
	}

	/**
	 * Clears a pit and closes it with a ring of barriers, so that a spider cannot walk out onto the world floor. The
	 * corners are relative to the structure origin. The pit is 8 blocks deep. Its floor is barriers, which a spider
	 * cannot land on, so the spider cannot drop into the pit. The ring is 1 block outside the box.
	 */
	static void isolate(GameTestHelper helper, int x0, int z0, int x1, int z1) {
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

	static void floor(GameTestHelper helper, int x0, int x1, int z0, int z1, int y) {
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
			}
		}
	}

	/** Gives the spider an attack target away from the pit, so that the path finder may use jump moves. */
	static void chase(GameTestHelper helper, Spider spider) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(16.5, 0, 16.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
	}

	/** Two level platforms, 5 empty columns apart, and no ledge face. The far platform has a mannequin. */
	static void buildFiveBlockGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 9, 13, 1, 3, -1);
	}

	/** A flat floor 14 blocks long inside a closed box. */
	static void buildWebFloor(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
	}

	static @NonNull Pig webTarget(GameTestHelper helper, double x) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(x, 0, 2.5));
		pig.setNoAi(true);
		return pig;
	}

	/**
	 * A floor 14 blocks long, 3 cells high. A wall of stone stands at x = 3, so the cell (2, 2, 2) is an upper corner.
	 */
	static void buildHouseRoom(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
		for (int y = 0; y <= 2; y++) {
			floor(helper, 3, 3, 1, 3, y);
		}
		floor(helper, 0, 13, 1, 3, 3);
	}

	static @NonNull Spider houseSpider(GameTestHelper helper, double x, double y, double z) {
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

	static @NonNull BlockPos absolute(GameTestHelper helper, int x, int y, int z) {
		return helper.absolutePos(new BlockPos(x, y, z));
	}

	static CaveSpider caveSpider(GameTestHelper helper, double x, double y, double z) {
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(x, y, z));
		((MobAccessor) spider).spiders$goalSelector().removeAllGoals(goal -> true);
		((MobAccessor) spider).spiders$targetSelector().removeAllGoals(goal -> true);
		return spider;
	}

	/** A spider with a house cell at x = 12. The spider is at x = 2.5 and has the given part of its health. */
	static @NonNull Spider hurtSpiderWithHouse(GameTestHelper helper, double healthPart) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth((float) (spider.getMaxHealth() * healthPart));
		return spider;
	}

	/** Sends the spider on to the target each time its path ends. */
	static void keepWalkingTo(Spider spider, BlockPos target) {
		if (spider.getNavigation().isDone()) {
			spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
		}
	}

	/** Adds the surface that the spider is on to the list, if it is not the last one in the list. */
	static void recordSurface(Spider spider, List<String> surfaces) {
		String surface = surface(Climber.stateOf(spider).attachmentNormal);
		if (surface != null && (surfaces.isEmpty() || !surfaces.get(surfaces.size() - 1).equals(surface))) {
			surfaces.add(surface);
		}
	}
}
