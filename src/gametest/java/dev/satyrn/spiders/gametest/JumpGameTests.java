// Game tests for jumps and drops: the jump model, the launch and the paths across gaps.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.path.JumpModel;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.path.SurfaceNode;
import java.lang.reflect.Field;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildFiveBlockGap;
import static dev.satyrn.spiders.gametest.GameTestSupport.chase;
import static dev.satyrn.spiders.gametest.GameTestSupport.clearBox;
import static dev.satyrn.spiders.gametest.GameTestSupport.describe;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.hasKind;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;
import static dev.satyrn.spiders.gametest.GameTestSupport.keepWalkingTo;
import static dev.satyrn.spiders.gametest.GameTestSupport.pathTo;

public class JumpGameTests {
	/** The arc check of a jump uses the height of a spider without the random spawn scale. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void jumpModelUsesSpiderHeight(GameTestHelper helper) throws ReflectiveOperationException {
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		TestSpiders.resetScale(spider);
		Field field = JumpModel.class.getDeclaredField("BODY_HEIGHT");
		field.setAccessible(true);
		float model = field.getFloat(null);
		helper.assertTrue(Math.abs(spider.getBbHeight() - model) < 0.001F,
			Component.literal("The spider is " + spider.getBbHeight() + " high and the model uses " + model));
		helper.succeed();
	}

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
		Objects.requireNonNull(path);
		boolean wallJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			wallJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == Direction.EAST;
		}
		helper.assertTrue(wallJump, Component.literal("The path has no jump to the wall face: " + describe(helper, path)));
		helper.succeed();
	}

	/** A bridge far to the side makes the crawl longer than a jump with its cost. The spider jumps. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsWhenCrawlIsLonger(GameTestHelper helper) {
		isolate(helper, 0, 0, 9, 4);
		floor(helper, 0, 3, 0, 4, -1);
		floor(helper, 6, 9, 0, 4, -1);
		floor(helper, 4, 5, 4, 4, -1);
		Spider spider = idleSpider(helper, 3.5, 0, 1.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, 0, 1));
		helper.assertTrue(path != null && path.canReach() && hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path does not jump: " + describe(helper, path)));
		helper.succeed();
	}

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
	private static void chaseTo(GameTestHelper helper, Spider spider, @NonNull BlockPos goal) {
		BlockPos abs = helper.absolutePos(goal);
		helper.onEachTick(() -> {
			keepWalkingTo(spider, abs);
		});
	}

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

	/** A goal may stop the navigation while the spider is in the air. The landing must then not use the path. */
	@GameTest(maxTicks = 300, structure = ARENA)
	public void navigationStopInJumpIsSafe(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		SurfaceNavigation<?> navigation = (SurfaceNavigation<?>) spider.getNavigation();
		BlockPos goal = helper.absolutePos(new BlockPos(8, 0, 2));
		boolean[] stopped = { false };
		helper.onEachTick(() -> {
			if (!stopped[0]) {
				keepWalkingTo(spider, goal);
				if (navigation.isJumping()) {
					navigation.stop();
					stopped[0] = true;
				}
			} else if (!navigation.isJumping()) {
				helper.succeed();
			}
		});
	}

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

	/**
	 * A ledge that is too far to land on, but its vertical face is in reach. The spider lands on the face and climbs.
	 */
	private static void buildFarLedge(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= -1; y++) {
			floor(helper, 8, 9, 1, 3, y);
		}
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsToFaceOfFarLedge(GameTestHelper helper) {
		buildFarLedge(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(9, 0, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the ledge: " + describe(helper, path)));
		Objects.requireNonNull(path);
		boolean faceJump = false;
		boolean floorJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP) {
				faceJump |= n.side == Direction.EAST;
				floorJump |= n.side == Direction.DOWN;
			}
		}
		helper.assertTrue(faceJump && !floorJump, Component.literal("The path does not jump to the face: " + describe(helper, path)));
		helper.succeed();
	}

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

	/**
	 * A wall with a stub 2 blocks before it. The target is in the 1 block slot between them. The stub is in the arc.
	 */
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
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpToFaceBetweenWalls(GameTestHelper helper) {
		buildBetweenWalls(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, -3, 2));
		boolean faceJump = false;
		for (int i = 0; path != null && i < path.getNodeCount(); i++) {
			faceJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == Direction.EAST;
		}
		helper.assertTrue(!faceJump, Component.literal("The path jumps to the face through the stub: " + describe(helper, path)));
		helper.succeed();
	}

	/** The spider with a target in the slot never takes damage. */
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
	 * spider, 3 blocks below the floor of the spider. The face of the wall is too far to reach. The outcrop is in
	 * reach. A spider takes no fall damage, so it may jump onto the outcrop.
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

	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(13, 0, 2));
		helper.assertTrue(path != null && hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path does not jump onto the outcrop: " + describe(helper, path)));
		helper.succeed();
	}

	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderLaunchesOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(13, 0, 2));
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getHealth() >= health, Component.literal("The spider took damage"));
			if (((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1) {
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDropsFromHighLedge(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, 5);
		floor(helper, 4, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 6, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(7, 0, 2));
		helper.assertTrue(path != null && path.canReach() && hasKind(path, SurfaceNode.Kind.DROP),
			Component.literal("The path has no drop from the high ledge: " + describe(helper, path)));
		helper.succeed();
	}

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
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderDropsUnreachableTargetAcrossGap(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
		spider.setTarget(mannequin);
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			// The attack goal of a spider paths to its target again and again, while it has one.
			if (spider.getTarget() != null && spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(Objects.requireNonNull(spider.getTarget()), 1.0);
			}
			helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() == 0, Component.literal("The spider jumped"));
			// The spider may cling to the end face of the platform, but it must not fall into the pit.
			helper.assertTrue(spider.getY() > floorY - 2.5 && spider.getHealth() >= health, Component.literal("The spider fell"));
			if (spider.getTarget() == null) {
				helper.succeed();
			}
		});
	}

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
					// The spider has fallen below the floor level by the drop. The first time it passes the level
					// counts.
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
}
