// Game tests for the web throw of a spider and the cobwebs that it places.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.mixin.MobAccessor;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.RetreatGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.SpiderWebs;
import dev.satyrn.spiders.web.WebDecay;
import dev.satyrn.spiders.web.WebThrowGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildFiveBlockGap;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildWebFloor;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.hurtSpiderWithHouse;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.webTarget;

public class WebThrowGameTests {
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

	private static BlockHitResult floorHit(GameTestHelper helper, int x, int z) {
		BlockPos floorPos = helper.absolutePos(new BlockPos(x, -1, z));
		return new BlockHitResult(Vec3.atCenterOf(floorPos).add(0, 0.5, 0),
			Direction.UP, floorPos, false);
	}

	/** A spider throws no web at a target within 5 blocks. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderThrowsNoWebAtCloseTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 5.5)), Component.literal("Thrown at 4 blocks"));
		helper.assertTrue(SpiderWebs.tryThrow(spider, webTarget(helper, 7.5)), Component.literal("No throw at 6 blocks"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80, structure = ARENA)
	public void spiderThrowsWebAtTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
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
		Pig pig = webTarget(helper, 8.5);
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

	/** A web that hits a block is not a hit on the victim. It must not put a web in the cell of a mob. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void blockedWebDoesNotEntrapVictim(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, floorHit(helper, 8, 2));
		helper.assertTrue(!helper.getBlockState(new BlockPos(8, 0, 2)).is(Blocks.COBWEB),
			Component.literal("A web is in the cell of the victim"));
		helper.assertTrue(!pig.hasEffect(MobEffects.WEAVING), Component.literal("The victim has weaving"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webOnEntityGivesWeavingAndSlowness(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, new EntityHitResult(pig));
		helper.assertTrue(pig.hasEffect(MobEffects.WEAVING), Component.literal("No weaving"));
		helper.assertTrue(pig.hasEffect(MobEffects.SLOWNESS), Component.literal("No slowness"));
		helper.succeed();
	}

	/** A web on an entity puts two cobwebs on the ground around it, like the weaving effect at a death. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webOnEntityPlacesTwoCobwebsOnTheGround(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, new EntityHitResult(pig));
		int count = 0;
		for (int x = 7; x <= 9; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = 1; z <= 3; z++) {
					if (hasWeb(helper, x, y, z, x, y, z)) {
						count++;
						helper.assertTrue(y == 0, Component.literal("A web is not on the ground: y " + y));
					}
				}
			}
		}
		helper.assertTrue(count == 2, Component.literal("The attack placed " + count + " cobwebs"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void webEffectLastsLongerOnHigherDifficulty(GameTestHelper helper) {
		int easy = SpiderWebs.effectTicks(Difficulty.EASY);
		int normal = SpiderWebs.effectTicks(Difficulty.NORMAL);
		int hard = SpiderWebs.effectTicks(Difficulty.HARD);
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
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(1.5, 0, 2.5));
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A cave spider threw a web"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderWithRiderNeverThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A spider with a rider threw a web"));
		helper.succeed();
	}

	private static boolean snowballNear(Spider spider) {
		return !spider.level().getEntitiesOfClass(Snowball.class,
			spider.getBoundingBox().inflate(30.0)).isEmpty();
	}

	/** The spider cannot path to a mannequin across the gap. It throws a web before it drops the target. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderThrowsWebAtUnreachableTarget(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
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

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseMayThrowWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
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
		Pig pig = webTarget(helper, 12.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("A spider away from its house did not throw"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderThrowsWebFromFarAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 0, 2.5));
		spider.teleportTo(start.x, start.y, start.z);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(12.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		spider.tickCount = 1000;
		((Climber) spider).spiders$state().behavior.retreat = true;
		new RetreatGoal(spider).tick();
		helper.assertTrue(((Climber) spider).spiders$state().behavior.nextWebTick > 1000,
			Component.literal("The spider threw no web"));
		helper.assertTrue(((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("The spider stopped the retreat"));
		helper.succeed();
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
}
