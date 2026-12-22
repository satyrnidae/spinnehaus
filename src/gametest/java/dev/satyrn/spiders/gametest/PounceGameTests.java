// Game tests for the pounce of a spider.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.mixin.MobAccessor;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import dev.satyrn.spiders.control.BetterLeapAtTargetGoal;
import java.util.function.Consumer;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildOverhang;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;

public class PounceGameTests {
	/** The state of a pounce scene. The scene starts when the spider hangs on the ceiling of the overhang. */
	private static final class PounceRun {
		boolean armed;
		boolean done;
		int armedTick;
		double hangY;
		/** The ticks from the start of the scene to the leap, or -1 if the spider has not leapt. */
		int leapTick = -1;
		/** The value of nextWebTick when the leap began. It is 0 if the spider threw no web before the leap. */
		int webTickAtLeap;
	}

	/**
	 * Builds the overhang and moves a spider along it to the ceiling. The arm action runs once when the spider hangs
	 * there. The verdict runs the given number of ticks later.
	 */
	private static void pounceScene(GameTestHelper helper, Spider spider, Runnable arm, int window,
		Consumer<PounceRun> verdict) {
		PounceRun run = new PounceRun();
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			int tick = spider.tickCount;
			if (!run.armed) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (state.isOnCeiling() && spider.onGround() && spider.position().distanceTo(Vec3.atBottomCenterOf(hang)) < 1.5) {
					run.armed = true;
					run.armedTick = tick;
					run.hangY = spider.getY();
					spider.getNavigation().stop();
					arm.run();
				}
				return;
			}
			if (run.leapTick < 0 && spider.getY() < run.hangY - 0.5) {
				run.leapTick = tick - run.armedTick;
				run.webTickAtLeap = state.behavior.nextWebTick;
			}
			if (!run.done && tick - run.armedTick >= window) {
				run.done = true;
				verdict.accept(run);
			}
		});
	}

	/** Gives the spider a target pig on the floor of the overhang and the pounce goal. */
	private static void armPounce(GameTestHelper helper, Spider spider, double pigX) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(pigX, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(1,
			new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void ceilingSpiderPouncesOnTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		float health = spider.getHealth();
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0, Component.literal("The spider did not leave the ceiling"));
			// A spider may leap again after the landing, so only the health shows a safe fall.
			helper.assertTrue(spider.getHealth() == health, Component.literal("The spider took damage: " + spider.getHealth()));
			helper.succeed();
		});
	}

	/** A pounce over 9 blocks reaches the target. The air drag shortens a flight that a model without drag plans. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void ceilingSpiderPouncesAcrossNineBlocks(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		for (int y = 0; y <= 3; y++) {
			floor(helper, 19, 19, 1, 3, y);
		}
		floor(helper, 16, 19, 1, 3, 4);
		Spider spider = idleSpider(helper, 18.5, 0, 2.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(8.5, 0, 2.5));
		pig.setNoAi(true);
		BlockPos hang = helper.absolutePos(new BlockPos(17, 3, 2));
		boolean[] armed = { false };
		double[] closest = { Double.MAX_VALUE };
		helper.onEachTick(() -> {
			if (!armed[0]) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (((Climber) spider).spiders$state().isOnCeiling() && spider.onGround()
					&& spider.position().distanceTo(Vec3.atBottomCenterOf(hang)) < 1.5) {
					armed[0] = true;
					spider.getNavigation().stop();
					spider.setTarget(pig);
					((MobAccessor) spider).spiders$goalSelector().addGoal(1,
						new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
				}
				return;
			}
			closest[0] = Math.min(closest[0], spider.position().distanceTo(pig.position()));
		});
		helper.runAfterDelay(300, () -> {
			helper.assertTrue(closest[0] < 1.5, Component.literal("The closest approach is " + closest[0] + " blocks"));
			helper.succeed();
		});
	}

	/** A spider on the floor pounces from beyond the range of the surface leap, and throws a web before it leaps. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void groundSpiderPouncesOnTarget(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(12.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(1,
			new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
		double floorY = spider.getY();
		int[] webAtLeap = { -1 };
		boolean[] leapt = { false };
		helper.onEachTick(() -> {
			if (!leapt[0] && spider.getY() > floorY + 0.15) {
				// The flat flight to a target on the same level peaks a few tenths of a block above the floor.
				leapt[0] = true;
				webAtLeap[0] = ((Climber) spider).spiders$state().behavior.nextWebTick;
			}
		});
		helper.runAfterDelay(160, () -> {
			helper.assertTrue(leapt[0], Component.literal("The spider did not leave the floor"));
			helper.assertTrue(webAtLeap[0] > 0, Component.literal("The spider leapt without a web throw"));
			helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), Component.literal("The pounce did not hurt the target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceSkipsWebAtCloseTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		// A target within 5 blocks draws no web. The pig is 3 blocks away, so the spider leaps at once.
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("The spider threw a web at a close target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceSkipsWebIfTargetWebbed(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			helper.setBlock(new BlockPos(4, 0, 2), Blocks.COBWEB);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("The spider threw a web at a webbed target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceIgnoresFarTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> armPounce(helper, spider, 22.5), 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("The spider leapt at a far target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceNeedsLineOfSight(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			helper.setBlock(new BlockPos(4, 1, 2), Blocks.STONE);
			helper.setBlock(new BlockPos(4, 2, 2), Blocks.STONE);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("The spider leapt without a line of sight"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void caveSpiderPouncesWithoutWeb(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(5.5, 0, 2.5));
		((MobAccessor) spider).spiders$goalSelector().removeAllGoals(goal -> true);
		((MobAccessor) spider).spiders$targetSelector().removeAllGoals(goal -> true);
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("A cave spider threw a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void riddenSpiderDoesNotPounce(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(4.5, 3, 2.5));
			rider.setNoAi(true);
			rider.startRiding(spider);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("A spider with a rider leapt"));
			helper.succeed();
		});
	}
}
