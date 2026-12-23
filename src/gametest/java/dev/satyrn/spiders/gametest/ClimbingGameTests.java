// Game tests for climbing: name rewrite, hitbox, walls, ceilings, corners and settling.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.control.ClimberMoveControl;
import dev.satyrn.spiders.mixin.EntityAccessor;
import dev.satyrn.spiders.net.NameRewrite;
import dev.satyrn.spiders.path.SurfaceNavigation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.minecraft.world.entity.Mob;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.jspecify.annotations.NonNull;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildOverhang;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;
import static dev.satyrn.spiders.gametest.GameTestSupport.keepWalkingTo;
import static dev.satyrn.spiders.gametest.GameTestSupport.recordSurface;

public class ClimbingGameTests {
	/** The move onto a new surface sets the step height to 0. A failure in the move must not keep that value. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void failedSurfaceChangeRestoresStepHeight(GameTestHelper helper) throws ReflectiveOperationException {
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		double before = spider.getAttributeBaseValue(Attributes.STEP_HEIGHT);
		ClimbState state = new ClimbState();
		// The move reads this vector first, so the null makes it fail.
		state.prevAttachedSides = null;
		Method attach = ClimbPhysics.class.getDeclaredMethod("attachToNewSurface", Mob.class, ClimbState.class,
			Vec3.class, Vec3.class, boolean.class, boolean.class, boolean.class);
		attach.setAccessible(true);
		boolean failed = false;
		try {
			attach.invoke(null, spider, state, new Vec3(0, 1, 0), Vec3.ZERO, true, false, false);
		} catch (InvocationTargetException e) {
			failed = true;
		}
		helper.assertTrue(failed, Component.literal("The move did not fail"));
		double after = spider.getAttributeBaseValue(Attributes.STEP_HEIGHT);
		helper.assertTrue(after == before, Component.literal("The step height is " + after));
		helper.succeed();
	}

	/**
	 * A spider on a floor steers straight at a target in front of it. The floor offset must not pull it to the side.
	 */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void floorOffsetDoesNotPullSideways(GameTestHelper helper) {
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(spider.onGround(), Component.literal("The spider is not on the floor"));
			ClimberMoveControl<?> control = (ClimberMoveControl<?>) spider.getMoveControl();
			spider.setYRot(0.0F);
			control.setWantedPosition(spider.getX(), spider.getY(), spider.getZ() + 2.0, spider.blockPosition().below(),
				Direction.DOWN, 1.0);
			control.tick();
			float yaw = Mth.wrapDegrees(spider.getYRot());
			helper.assertTrue(Math.abs(yaw) < 0.5F, Component.literal("The spider turned to " + yaw + " degrees"));
			helper.succeed();
		});
	}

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

	@GameTest(maxTicks = 20)
	public void ceilingSpiderGetsFlipName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		((Climber) spider).spiders$state().attachmentNormal = new Vec3(0, -1, 0);
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue(NameRewrite.FLIP_NAME.equals(clientName(out)),
			Component.literal("The client name is " + clientName(out)));
		Component name = spider.getCustomName();
		helper.assertTrue(name != null && "Alice".equals(name.getString()),
			Component.literal("The server lost the real name"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void floorSpiderKeepsRealName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue("Alice".equals(clientName(out)), Component.literal("The client name is " + clientName(out)));
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void spiderHasReducedHitbox(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		double width = spider.getBoundingBox().getXsize();
		double height = spider.getBoundingBox().getYsize();
		helper.assertTrue(Math.abs(width - 0.95) < 0.01 && Math.abs(height - 0.85) < 0.01,
			Component.literal("The hitbox is " + width + " x " + height));
		helper.succeed();
	}

	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderTakesNoFallDamage(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		// The spider falls 8 blocks. A mob without the rule takes 5 points of damage.
		Spider spider = idleSpider(helper, 1.5, 7, 2.5);
		float health = spider.getHealth();
		helper.runAfterDelay(80, () -> {
			helper.assertTrue(spider.onGround(), Component.literal("The spider did not land"));
			helper.assertTrue(spider.getHealth() == health, Component.literal("The spider took fall damage: " + spider.getHealth()));
			helper.succeed();
		});
	}

	/** A spider that climbs a wall of 8 blocks must play step sounds. Vanilla counts only the horizontal distance. */
	@GameTest(maxTicks = 120, structure = ARENA)
	public void spiderStepsOnWall(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		for (int y = 0; y <= 8; y++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		spider.setYRot(-90.0F);
		float[] last = { ((EntityAccessor) spider).spiders$nextStep() };
		int[] wallSteps = { 0 };
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			float next = ((EntityAccessor) spider).spiders$nextStep();
			if (next != last[0] && Math.abs(((Climber) spider).spiders$state().attachmentNormal.y) < 0.3) {
				wallSteps[0]++;
			}
			last[0] = next;
		});
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(wallSteps[0] >= 3, Component.literal("The spider played " + wallSteps[0] + " steps on the wall; next "
				+ last[0] + " pos " + spider.position() + " ground " + spider.onGround() + " side "
				+ ((Climber) spider).spiders$state().groundSide + " normal " + ((Climber) spider).spiders$state().attachmentNormal));
			helper.succeed();
		});
	}

	/**
	 * A spider that walks on a ceiling must play step sounds. Vanilla needs onGround, which is false against a ceiling.
	 */
	@GameTest(maxTicks = 220, structure = ARENA)
	public void spiderStepsOnCeiling(GameTestHelper helper) {
		isolate(helper, 0, 1, 14, 3);
		floor(helper, 0, 14, 1, 3, -1);
		for (int y = 0; y <= 4; y++) {
			floor(helper, 6, 6, 1, 3, y);
		}
		floor(helper, 0, 14, 1, 3, 5);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		spider.setYRot(-90.0F);
		float[] last = { ((EntityAccessor) spider).spiders$nextStep() };
		int[] ceilingSteps = { 0 };
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			float next = ((EntityAccessor) spider).spiders$nextStep();
			if (next != last[0] && ((Climber) spider).spiders$state().attachmentNormal.y < -0.95) {
				ceilingSteps[0]++;
			}
			last[0] = next;
		});
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(ceilingSteps[0] >= 3, Component.literal("The spider played " + ceilingSteps[0] + " steps on the ceiling; normal "
				+ ((Climber) spider).spiders$state().attachmentNormal + " pos " + spider.position()));
			helper.succeed();
		});
	}

	/**
	 * A pool of 3 blocks depth with a stone overhang at the top of the water. The spider starts under the overhang, the
	 * target stands on the shore.
	 */
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderLeavesWaterFromUnderOverhang(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		for (int x = 2; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				for (int y = 0; y <= 2; y++) {
					helper.setBlock(new BlockPos(x, y, z), x <= 6 && y == 2 ? Blocks.STONE : Blocks.WATER);
				}
			}
		}
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(0.5, 0, 2.5));
		pig.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(5.5, 0.5, 2.5));
		spider.setTarget(pig);
		// The test passes when the spider reaches the shore. After it kills the pig, it may stroll back onto the
		// overhang.
		helper.succeedWhen(() -> helper.assertTrue(spider.getX() < helper.absoluteVec(new Vec3(2.0, 0, 0)).x,
			Component.literal("The spider is at " + spider.position() + " and in water " + spider.isInWater())));
	}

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

	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsWallCeilingAndEndFace(GameTestHelper helper) {
		// Floor, up the west face of W, left along the ceiling, around the end of the slab (a convex turn), and up.
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(2, 7, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			recordSurface(spider, surfaces);
			keepWalkingTo(spider, target);
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing -x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

	/**
	 * The spider climbs a wall, crosses the underside of a ceiling, goes up the end face of the slab, and then goes
	 * across a concave corner onto a perpendicular wall. It must not stop at the corner.
	 */
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderRoundsConcaveCornerAfterCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		for (int x = 0; x <= 3; x++) {
			for (int y = 5; y <= 8; y++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(1, 7, 3));
		helper.onEachTick(() -> {
			keepWalkingTo(spider, target);
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				helper.succeed();
			}
		});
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
			// Barrier walls along the lane. A spider cannot cling to a barrier, so it cannot leave by the barrier of
			// the structure.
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

	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsFloorWallCeilingWall(GameTestHelper helper) {
		// The spider starts on the floor, walks across it, climbs W1, crosses the ceiling, and climbs W2. It paths to
		// the final target only. The surfaces must come in this order, and none may repeat.
		buildTetromino(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(4, 6, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			recordSurface(spider, surfaces);
			keepWalkingTo(spider, target);
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing +x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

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
	 * A spider that makes no progress toward a destination gives up the path after a number of attempts. It does not
	 * path to the same destination again for a while. A spider without speed stands for the test.
	 */
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderGivesUpStalledPath(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos goal = absolute(helper, 14, 0, 2);
		helper.assertTrue(spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0),
			Component.literal("The spider found no path"));
		Objects.requireNonNull(spider.getAttribute(Attributes.MOVEMENT_SPEED)).setBaseValue(0.0);
		// Three stalls of 40 ticks end the path at about tick 130. The ban lasts 200 ticks.
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(spider.getNavigation().isDone(), Component.literal("The spider still follows the stalled path"));
			helper.assertTrue(!spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0),
				Component.literal("The spider paths to the abandoned destination again"));
			helper.succeed();
		});
	}

	/**
	 * A spider in an alcove of 1 block width and 2 blocks height reaches the top of the wall. The only way out is up
	 * the back wall, along the ceiling of the alcove, around its lip and up the face of the wall.
	 */
	@GameTest(maxTicks = 600, structure = ARENA)
	public void spiderLeavesAlcoveUpTheWall(GameTestHelper helper) {
		isolate(helper, 0, 1, 10, 3);
		floor(helper, 0, 10, 1, 3, -1);
		for (int y = 0; y <= 5; y++) {
			floor(helper, 6, 10, 1, 3, y);
		}
		for (int x = 6; x <= 7; x++) {
			for (int y = 0; y <= 1; y++) {
				helper.setBlock(new BlockPos(x, y, 2), Blocks.AIR);
			}
		}
		Spider spider = idleSpider(helper, 7.5, 0, 2.5);
		@NonNull BlockPos goal = absolute(helper, 8, 6, 2);
		helper.runAfterDelay(10, () -> {
			spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		});
		helper.onEachTick(() -> {
			if (spider.tickCount > 15 && spider.position().distanceTo(Vec3.atCenterOf(goal)) < 1.5) {
				int jumps = ((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted();
				helper.assertTrue(jumps == 0, Component.literal("The spider jumped " + jumps + " times instead of climbing"));
				helper.succeed();
			}
		});
	}

	/** The largest drift of a spider that rests on a surface, over a window. It settles: the drift stays small. */
	private static void expectSettles(GameTestHelper helper, Spider spider, BooleanSupplier onSurface) {
		boolean[] armed = { false };
		Vec3[] anchor = { null };
		double[] drift = { 0.0 };
		int[] sideChanges = { 0 };
		Direction[] side = { null };
		int[] armedTick = { 0 };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			if (!armed[0]) {
				if (onSurface.getAsBoolean() && spider.onGround()) {
					armed[0] = true;
					armedTick[0] = spider.tickCount;
					spider.getNavigation().stop();
				}
				return;
			}
			int age = spider.tickCount - armedTick[0];
			if (age < 20) {
				return;
			}
			if (anchor[0] == null) {
				anchor[0] = spider.position();
				side[0] = state.groundSide;
			}
			drift[0] = Math.max(drift[0], anchor[0].distanceTo(spider.position()));
			if (state.groundSide != side[0]) {
				sideChanges[0]++;
				side[0] = state.groundSide;
			}
			if (age >= 120) {
				helper.assertTrue(drift[0] < 0.15 && sideChanges[0] == 0, Component.literal("The spider drifted " + drift[0]
					+ " blocks and changed side " + sideChanges[0] + " times"));
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderSettlesOnCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone() && !((Climber) spider).spiders$state().isOnCeiling()) {
				spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
			}
		});
		expectSettles(helper, spider, () -> ((Climber) spider).spiders$state().isOnCeiling());
	}

	/** A spider with all of its goals and no target on a ceiling. The data shows how far it walks and where it ends. */
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderWithGoalsSettlesOnCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(5.5, 0, 2.5));
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		boolean[] armed = { false };
		Vec3[] last = { null };
		double[] travelled = { 0.0 };
		int[] armedTick = { 0 };
		helper.onEachTick(() -> {
			if (!armed[0]) {
				if (spider.getNavigation().isDone() && !((Climber) spider).spiders$state().isOnCeiling()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (((Climber) spider).spiders$state().isOnCeiling() && spider.onGround()) {
					armed[0] = true;
					armedTick[0] = spider.tickCount;
					last[0] = spider.position();
				}
				return;
			}
			travelled[0] += last[0].distanceTo(spider.position());
			last[0] = spider.position();
			if (spider.tickCount - armedTick[0] == 300) {
				helper.assertTrue(travelled[0] < 6.0, Component.literal("The spider walked " + travelled[0]
					+ " blocks in 15 seconds"));
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderSettlesOnWall(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos perch = helper.absolutePos(new BlockPos(5, 2, 2));
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone() && !(((Climber) spider).spiders$state().groundSide.getAxis().isHorizontal())) {
				spider.getNavigation().moveTo(perch.getX() + 0.5, perch.getY(), perch.getZ() + 0.5, 1.0);
			}
		});
		expectSettles(helper, spider, () -> ((Climber) spider).spiders$state().groundSide.getAxis().isHorizontal()
			&& spider.position().distanceTo(Vec3.atBottomCenterOf(perch)) < 1.0);
	}

	/** A spider on one wall follows a path around an inside corner to the second wall at the same height. */
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderRoundsInsideCorner(GameTestHelper helper) {
		isolate(helper, 0, 1, 10, 6);
		floor(helper, 0, 10, 1, 6, -1);
		for (int y = -1; y <= 7; y++) {
			floor(helper, 11, 11, 1, 7, y);
			floor(helper, 0, 11, 7, 7, y);
		}
		Spider spider = idleSpider(helper, 10.5, 5, 2.5);
		BlockPos goal = absolute(helper, 3, 5, 6);
		helper.runAfterDelay(20, () -> {
			spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		});
		helper.onEachTick(() -> {
			if (spider.tickCount > 25 && spider.position().distanceTo(Vec3.atCenterOf(goal)) < 1.5) {
				helper.succeed();
			}
		});
	}
}
