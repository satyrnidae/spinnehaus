// Game tests for the behavior at a house: flee, hide, return, wander and regeneration.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.control.SurfaceStrollGoal;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.HouseRegistry;
import dev.satyrn.spiders.house.RetreatGoal;
import dev.satyrn.spiders.house.ReturnHouseGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.house.WanderAwayGoal;
import dev.satyrn.spiders.mixin.MobAccessor;
import dev.satyrn.spiders.net.PathDebugSync;
import dev.satyrn.spiders.path.SurfaceNavigation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.NonNull;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.PlayerList;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildWebFloor;
import static dev.satyrn.spiders.gametest.GameTestSupport.hurtSpiderWithHouse;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.webTarget;

public class HouseBehaviorGameTests {
	/**
	 * The first spike of a wander has no step, also after an earlier wander. With distances of 1, only a spike without
	 * a step can end in a cell next to the house.
	 */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void laterWanderStartsWithoutSpikeStep(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 6.5, 0, 2.5);
		BlockPos cell = absolute(helper, 6, 0, 2);
		SpiderHouse.add(spider, cell);
		WanderAwayGoal goal = new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> 1.0, 1, 1, 20));
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(goal.canUse(), Component.literal("The spider does not wander"));
			goal.start();
			goal.stop();
			double nearest = Double.MAX_VALUE;
			for (int i = 0; i < 60; i++) {
				if (goal.canUse()) {
					goal.start();
					Path path = Objects.requireNonNull(spider.getNavigation().getPath());
					BlockPos end = Objects.requireNonNull(path.getEndNode()).asBlockPos();
					nearest = Math.min(nearest, Math.sqrt(end.distSqr(cell)));
					goal.stop();
				}
			}
			helper.assertTrue(nearest < 1.01, Component.literal("The nearest end of a first spike was " + nearest));
			helper.succeed();
		});
	}

	/** Only an operator gets the path preview. The preview shows the positions of houses. */
	@SuppressWarnings({ "removal" })
	@GameTest(maxTicks = 20, structure = ARENA)
	public void onlyOperatorGetsPathPreview(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		PlayerList players = helper.getLevel().getServer().getPlayerList();
		try {
			PathDebugSync.setEnabled(player, true);
			helper.assertTrue(!subscribers().contains(player.getUUID()), Component.literal("A normal player got the preview"));
			opAsGameMaster(players, player);
			PathDebugSync.setEnabled(player, true);
			helper.assertTrue(subscribers().contains(player.getUUID()), Component.literal("An operator got no preview"));
		} finally {
			PathDebugSync.remove(player);
			players.deop(player.nameAndId());
			players.remove(player);
		}
		helper.succeed();
	}

	/** A player that loses the operator rights gets no more preview data. */
	@SuppressWarnings("removal")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void deoppedPlayerLosesPathPreview(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		PlayerList players = helper.getLevel().getServer().getPlayerList();
		try {
			opAsGameMaster(players, player);
			PathDebugSync.setEnabled(player, true);
			helper.assertTrue(isViewer(player), Component.literal("An operator is no viewer"));
			players.deop(player.nameAndId());
			helper.assertTrue(!isViewer(player), Component.literal("A player without rights is still a viewer"));
		} finally {
			PathDebugSync.remove(player);
			players.deop(player.nameAndId());
			players.remove(player);
		}
		helper.succeed();
	}

	/** The default operator level of the test server has no permissions, so the level is explicit. */
	// The JDK has no null annotations, so the checker cannot see that an Optional is not null.
	@SuppressWarnings("null")
	private static void opAsGameMaster(PlayerList players, ServerPlayer player) {
		players.op(player.nameAndId(), Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
	}

	private static boolean isViewer(ServerPlayer player) {
		try {
			Method method = PathDebugSync.class.getDeclaredMethod("isViewer", ServerPlayer.class);
			method.setAccessible(true);
			return (boolean) method.invoke(null, player);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Set<?> subscribers() {
		try {
			Field field = PathDebugSync.class.getDeclaredField("SUBSCRIBERS");
			field.setAccessible(true);
			return (Set<?>) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** A spider that returned home stays for 10 to 60 seconds. It leaves only at full health. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void returnedSpiderStaysHome(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.FULL).stop();
		int wait = ((Climber) spider).spiders$state().behavior.homeUntil - spider.tickCount;
		helper.assertTrue(wait >= 200 && wait <= 1200, Component.literal("The wait is " + wait + " ticks"));
		WanderAwayGoal wandering = new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> 1.0, 4, 8, 20));
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("The spider leaves during the wait"));
		}
		((Climber) spider).spiders$state().behavior.homeUntil = 0;
		spider.setHealth(spider.getMaxHealth() - 1.0F);
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("A hurt spider leaves"));
		}
		spider.setHealth(spider.getMaxHealth());
		boolean started = false;
		for (int i = 0; i < 20 && !started; i++) {
			started = wandering.canUse();
		}
		helper.assertTrue(started, Component.literal("A healed spider does not leave after the wait"));
		helper.succeed();
	}

	/** A spider with a house in daylight goes home at once, also during a wander. It does not start a wander. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void daylightSendsSpiderHome(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		((Climber) spider).spiders$state().behavior.wandering = true;
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.DAY, () -> false).canUse(),
			Component.literal("The daylight goal runs at night"));
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.DAY, () -> true).canUse(),
			Component.literal("The daylight goal does not run during a wander in daylight"));
		((Climber) spider).spiders$state().behavior.wandering = false;
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		WanderAwayGoal wandering =
			new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> 1.0, 4, 8, 20).withExposed(() -> true));
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("The spider starts a wander in daylight"));
		}
		helper.succeed();
	}

	/** A spider at full health goes home with a low priority goal. A hurt spider uses a goal with a higher priority. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void returnHomeHasLowPriorityAtFullHealth(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth(spider.getMaxHealth() - 1.0F);
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.FULL).canUse(), Component.literal("The full health goal runs for a hurt spider"));
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.HURT).canUse(), Component.literal("The hurt goal does not run for a hurt spider"));
		spider.setHealth(spider.getMaxHealth());
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.FULL).canUse(), Component.literal("The full health goal does not run"));
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Trigger.HURT).canUse(), Component.literal("The hurt goal runs at full health"));
		Map<ReturnHouseGoal.Trigger, Integer> priorities = new HashMap<>();
		for (WrappedGoal wrapped : ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
			if (wrapped.getGoal() instanceof ReturnHouseGoal goal) {
				priorities.put(goal.trigger(), wrapped.getPriority());
			}
		}
		helper.assertTrue(priorities.get(ReturnHouseGoal.Trigger.FULL) != null && priorities.get(ReturnHouseGoal.Trigger.HURT) != null
			&& priorities.get(ReturnHouseGoal.Trigger.FULL) > 5 && priorities.get(ReturnHouseGoal.Trigger.HURT) <= 4,
			Component.literal("The priorities are " + priorities));
		helper.succeed();
	}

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

	/** The spider walks to and from its house at a slow pace. A pace above 0.6 of the movement speed looks hurried. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void houseWalksAreSlow(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		ReturnHouseGoal returning = new ReturnHouseGoal(spider);
		helper.assertTrue(returning.canUse(), Component.literal("The return goal did not start"));
		returning.start();
		double back = ((SurfaceNavigation<?>) spider.getNavigation()).speedModifier();
		returning.stop();
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		WanderAwayGoal wandering = new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> 1.0, 4, 8, 20));
		// The goal picks random directions, so a try may find no path.
		boolean started = false;
		for (int i = 0; i < 20 && !started; i++) {
			started = wandering.canUse();
		}
		helper.assertTrue(started, Component.literal("The wander goal did not start"));
		wandering.start();
		double away = ((SurfaceNavigation<?>) spider.getNavigation()).speedModifier();
		helper.assertTrue(back <= 0.6 && away <= 0.6, Component.literal("The return pace is " + back + ", the wander pace is " + away));
		helper.succeed();
	}

	@GameTest(maxTicks = 300, structure = ARENA)
	public void hurtSpiderFleesToHouse(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		// The attack goal pulls toward the pig, which is behind the spider. The flee goal must replace it.
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		MobAccessor access = (MobAccessor) spider;
		access.spiders$goalSelector().addGoal(4, new MeleeAttackGoal(spider, 1.0, true));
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

	@GameTest(maxTicks = 20, structure = ARENA)
	public void healthySpiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.9);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A healthy spider flees"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void emboldenedSpiderFleesAtLowerHealth(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A hurt spider does not flee"));
		((Climber) spider).spiders$state().behavior.emboldened = true;
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider flees at 40 percent"));
		spider.setHealth(spider.getMaxHealth() * 0.2F);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider does not flee at 20 percent"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderLeavingHouseBecomesEmboldened(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.stop();
		helper.assertTrue(((Climber) spider).spiders$state().behavior.emboldened,
			Component.literal("The spider is not bold after it left"));
		spider.setHealth(spider.getMaxHealth());
		SpiderHouse.tickHome(spider);
		helper.assertTrue(!((Climber) spider).spiders$state().behavior.emboldened,
			Component.literal("A healed spider is still bold"));
		helper.assertTrue(!spider.hasEffect(MobEffects.STRENGTH),
			Component.literal("A spider that is not bold has Strength"));
		spider.setHealth(spider.getMaxHealth() * 0.5F);
		((Climber) spider).spiders$state().behavior.emboldened = true;
		SpiderHouse.tickHome(spider);
		helper.assertTrue(spider.hasEffect(MobEffects.RESISTANCE),
			Component.literal("A bold spider has no Resistance"));
		MobEffectInstance strength = spider.getEffect(MobEffects.STRENGTH);
		helper.assertTrue(strength != null && strength.getAmplifier() == 0
			&& strength.getDuration() > 0, Component.literal("A bold spider has no Strength I"));
		helper.assertTrue(SpiderHouse.boldTicks(Difficulty.HARD)
			> SpiderHouse.boldTicks(Difficulty.EASY), Component.literal("Strength is not longer on hard"));
		helper.succeed();
	}

	private Spider spiderAtHouse(GameTestHelper helper, double healthPart) {
		Spider spider = hurtSpiderWithHouse(helper, healthPart);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		return spider;
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderRestsMakesItFight(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(8.5, 0, 2.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == culprit, Component.literal("The spider does not fight the culprit"));
		helper.assertTrue(!((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("A spider that did not flee runs away"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderFledMakesItRunAway(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 0.4);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.start();
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("A spider that fled does not run away"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenFarFromSpiderOnlyClearsMemory(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == null, Component.literal("A spider away from its house reacts"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderFindsHouseGoneAndRunsAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		new FleeToHouseGoal(spider).start();
		helper.getLevel().setBlockAndUpdate(absolute(helper, 12, 0, 2), Blocks.AIR.defaultBlockState());
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("The spider does not run away"));
		helper.succeed();
	}

	/** Closes the spider in barriers, so that it has no path to any other point. */
	private static void boxIn(GameTestHelper helper, Spider spider) {
		BlockPos center = spider.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 1, 1))) {
			if (!pos.equals(center)) {
				helper.getLevel().setBlockAndUpdate(pos, Blocks.BARRIER.defaultBlockState());
			}
		}
	}

	/** Returns the point that the move control steers to. */
	private static @NonNull Vec3 wanted(Spider spider) {
		return new Vec3(spider.getMoveControl().getWantedX(), spider.getMoveControl().getWantedY(),
			spider.getMoveControl().getWantedZ());
	}

	/** A point that the retreat rejects does not steer the spider. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void rejectedRetreatPointDoesNotSteer(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		Pig pig = webTarget(helper, 7.5);
		spider.setTarget(pig);
		((Climber) spider).spiders$state().behavior.retreat = true;
		boxIn(helper, spider);
		new RetreatGoal(spider).tick();
		spider.getNavigation().tick();
		helper.assertTrue(!spider.getMoveControl().hasWanted(),
			Component.literal("The spider steers to " + wanted(spider)));
		helper.succeed();
	}

	/** A spike point that the wander rejects does not steer the spider. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void rejectedSpikePointDoesNotSteer(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		SpiderHouse.add(spider, spider.blockPosition());
		boxIn(helper, spider);
		WanderAwayGoal goal = new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> 1.0, 6, 7, 20));
		helper.assertTrue(!goal.canUse(), Component.literal("A boxed spider wanders"));
		spider.getNavigation().tick();
		helper.assertTrue(!spider.getMoveControl().hasWanted(),
			Component.literal("The spider steers to " + wanted(spider)));
		helper.succeed();
	}

	/** A hop point that the random walk rejects does not replace the target of the spike. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void rejectedHopPointDoesNotSteer(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		SpiderHouse.add(spider, spider.blockPosition());
		WanderAwayGoal goal = new WanderAwayGoal(spider,
			WanderAwayGoal.Options.fixed(() -> 1.0, 4, 8, 20).withSpikes(() -> 2, 100));
		boolean started = false;
		for (int i = 0; i < 50 && !started; i++) {
			started = goal.canUse();
		}
		helper.assertTrue(started, Component.literal("The wander does not start"));
		goal.start();
		spider.getNavigation().stop();
		// The first tick ends the spike and starts the random walk.
		goal.tick();
		spider.getNavigation().tick();
		helper.assertTrue(spider.getMoveControl().hasWanted(), Component.literal("The spike has no target"));
		@NonNull Vec3 spike = wanted(spider);
		boxIn(helper, spider);
		goal.tick();
		spider.getNavigation().tick();
		helper.assertTrue(wanted(spider).equals(spike),
			Component.literal("The target moved from " + spike + " to " + wanted(spider)));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderFightsWhenCornered(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(3.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((Climber) spider).spiders$state().behavior.retreat = true;
		RetreatGoal goal = new RetreatGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The retreat does not start"));
		goal.tick();
		helper.assertTrue(!((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("A cornered spider keeps running"));
		helper.succeed();
	}

	/** After a failed search for a way away, the spider waits before it searches again. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void retreatWaitsAfterAFailedSearch(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		spider.setTarget(webTarget(helper, 13.5));
		// The spider must stand on the floor, or it finds no path at all.
		helper.runAfterDelay(10, () -> {
			((Climber) spider).spiders$state().behavior.retreat = true;
			BlockPos center = spider.blockPosition();
			boxIn(helper, spider);
			RetreatGoal goal = new RetreatGoal(spider);
			goal.start();
			goal.tick();
			helper.assertTrue(spider.getNavigation().isDone(), Component.literal("The boxed spider found a way"));
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 1, 1))) {
				helper.getLevel().setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
			}
			goal.tick();
			helper.assertTrue(spider.getNavigation().isDone(), Component.literal("The spider searched again at once"));
			RetreatGoal fresh = new RetreatGoal(spider);
			fresh.start();
			fresh.tick();
			helper.assertTrue(!spider.getNavigation().isDone(), Component.literal("The open floor has no way away"));
			helper.succeed();
		});
	}

	/** The time that a spider walks its way out does not count as a stuck time. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void retreatWalkTimeIsNotStuckTime(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		spider.setTarget(webTarget(helper, 13.5));
		// The spider must stand on the floor, or it finds no path at all.
		helper.runAfterDelay(10, () -> {
			((Climber) spider).spiders$state().behavior.retreat = true;
			// An odd tick count gets no periodic search, like each goal tick of half of the spiders.
			spider.tickCount = 1001;
			RetreatGoal goal = new RetreatGoal(spider);
			goal.start();
			goal.tick();
			helper.assertTrue(!spider.getNavigation().isDone(), Component.literal("The open floor has no way away"));
			// The spider still walks 40 ticks later. Then the path ends in a place without a way.
			spider.tickCount = 1041;
			goal.tick();
			spider.getNavigation().stop();
			boxIn(helper, spider);
			spider.tickCount = 1043;
			goal.tick();
			helper.assertTrue(((Climber) spider).spiders$state().behavior.retreat,
				Component.literal("The spider fights after one failed search"));
			helper.succeed();
		});
	}

	/** Failed attempts in one tick do not count as a stuck time. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatStuckTimeCountsTicks(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		Pig pig = webTarget(helper, 7.5);
		spider.setTarget(pig);
		((Climber) spider).spiders$state().behavior.retreat = true;
		boxIn(helper, spider);
		RetreatGoal goal = new RetreatGoal(spider);
		goal.start();
		for (int i = 0; i < 3; i++) {
			goal.tick();
		}
		helper.assertTrue(((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("The spider fights too early"));
		helper.succeed();
	}

	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderWandersAwayThenReturns(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		MobAccessor access = (MobAccessor) spider;
		// The room is 3 blocks wide, so a random direction often has no path. The chance stays 1 until the spider
		// wanders.
		boolean[] wandered = {false};
		access.spiders$goalSelector().addGoal(4, new WanderAwayGoal(spider, WanderAwayGoal.Options.fixed(() -> {
			wandered[0] |= ((Climber) spider).spiders$state().behavior.wandering;
			return wandered[0] ? 0.0 : 1.0;
		}, 6, 7, 20)));
		access.spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider));
		BlockPos cell = absolute(helper, 12, 0, 2);
		boolean[] away = {false};
		helper.onEachTick(() -> {
			wandered[0] |= ((Climber) spider).spiders$state().behavior.wandering;
			double distance = spider.position().distanceTo(Vec3.atCenterOf(cell));
			if (distance > 5.5) {
				away[0] = true;
			}
			if (away[0] && distance < 4.0) {
				helper.assertTrue(!((Climber) spider).spiders$state().behavior.wandering,
					Component.literal("The spider still wanders"));
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void wanderingSpiderIsNotCalledHome(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		helper.assertTrue(new ReturnHouseGoal(spider).canUse(), Component.literal("The spider is not called home"));
		((Climber) spider).spiders$state().behavior.wandering = true;
		helper.assertTrue(!new ReturnHouseGoal(spider).canUse(), Component.literal("A wandering spider is called home"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtOrTargetingSpiderDoesNotWander(GameTestHelper helper) {
		Spider hurt = spiderAtHouse(helper, 0.4);
		helper.assertTrue(!new WanderAwayGoal(hurt, WanderAwayGoal.Options.fixed(() -> 0.0, 6, 7, 20)).canUse(), Component.literal("A spider at 40 percent wanders"));
		Spider fit = spiderAtHouse(helper, 1.0);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		fit.setTarget(pig);
		helper.assertTrue(!new WanderAwayGoal(fit, WanderAwayGoal.Options.fixed(() -> 1.0, 6, 7, 20)).canUse(), Component.literal("A spider with a target wanders"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithoutHouseDoesNotFlee(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		spider.setHealth(spider.getMaxHealth() * 0.3F);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider without a house flees"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithRiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(2.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider with a rider flees"));
		helper.succeed();
	}

	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderAtHouseWaitsUnlessTargetIsClose(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The spider at its house does not wait for a far target"));
		pig.teleportTo(helper.absoluteVec(new Vec3(11.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(11.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(11.5, 0, 2.5)).z);
		helper.assertTrue(!goal.canUse(), Component.literal("The spider at its house does not fight a close target"));
		helper.succeed();
	}

	/** A house of three cells in a row. The center cell is the second one. */
	private static Spider hurtSpiderWithRowHouse(GameTestHelper helper, double spiderX) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		SpiderHouse.abandon(spider);
		for (int x = 9; x <= 11; x++) {
			BlockPos cell = absolute(helper, x, 0, 2);
			helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
			SpiderHouse.add(spider, cell);
		}
		Vec3 at = helper.absoluteVec(new Vec3(spiderX, 0, 2.5));
		spider.teleportTo(at.x, at.y, at.z);
		return spider;
	}

	/**
	 * A fleeing spider at its house hides. It fights only when the target is in melee distance of the center of the
	 * house.
	 */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hidingSpiderFightsOnlyNearHouseCenter(GameTestHelper helper) {
		Spider spider = hurtSpiderWithRowHouse(helper, 9.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The spider does not hide from a target 4 blocks from the center"));
		Vec3 near = helper.absoluteVec(new Vec3(8.5, 0, 2.5));
		pig.teleportTo(near.x, near.y, near.z);
		helper.assertTrue(!goal.canUse(), Component.literal("The spider hides from a target in melee distance of the center"));
		helper.succeed();
	}

	/** A hiding spider walks to the center of its house. */
	@GameTest(maxTicks = 80, structure = ARENA)
	public void hidingSpiderMovesToHouseCenter(GameTestHelper helper) {
		Spider spider = hurtSpiderWithRowHouse(helper, 7.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(4.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		Vec3 center = helper.absoluteVec(new Vec3(10.5, 0, 2.5));
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(center) < 1.0) {
				helper.succeed();
			}
		});
	}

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
			helper.assertTrue(spider.hasEffect(MobEffects.REGENERATION), Component.literal("No regeneration"));
			helper.assertTrue(spider.getHealth() > health, Component.literal("The spider did not heal"));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderAwayFromHouseDoesNotRegenerate(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(!spider.hasEffect(MobEffects.REGENERATION), Component.literal("Regeneration away from the house"));
			helper.succeed();
		});
	}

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

	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseLeavesEarlierForWebbedTarget(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		Pig pig = webTarget(helper, 4.5);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		pig.addEffect(new MobEffectInstance(MobEffects.WEAVING, 100, 0));
		helper.assertTrue(!goal.canUse(), Component.literal("The spider does not leave for a webbed target at 80% health"));
		spider.setHealth(spider.getMaxHealth() * 0.6F);
		helper.assertTrue(goal.canUse(), Component.literal("The spider leaves for a webbed target at 60% health"));
		helper.succeed();
	}

	/** A spider at home keeps the same buff effect while the level does not change. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBuffIsNotGivenAgain(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		BlockPos cell = absolute(helper, 12, 0, 2);
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		HouseRegistry.get(helper.getLevel()).recordKill(spider.getUUID());
		SpiderHouse.tickHome(spider);
		var first = spider.getEffect(MobEffects.STRENGTH);
		SpiderHouse.tickHome(spider);
		helper.assertTrue(first != null && spider.getEffect(MobEffects.STRENGTH) == first,
			Component.literal("The buff was given again"));
		helper.succeed();
	}

	/** A spider at home reacts when a prune finds that its last web is gone. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void prunedHouseGetsTheAtHomeReaction(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		BlockPos cell = absolute(helper, 12, 0, 2);
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		((Climber) spider).spiders$state().behavior.retreat = true;
		helper.getLevel().setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(!((Climber) spider).spiders$state().behavior.retreat,
			Component.literal("The spider did not react as a spider at home"));
		helper.succeed();
	}

	/** A block that a spider cannot climb does not make a surface cell. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void strollSkipsNonClimbableWalls(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		helper.setBlock(new BlockPos(6, 1, 2), Blocks.BARRIER);
		helper.assertTrue(!SurfaceStrollGoal.isSurfaceCell(spider, absolute(helper, 5, 1, 2)),
			Component.literal("A barrier counts as a wall"));
		helper.succeed();
	}
}
