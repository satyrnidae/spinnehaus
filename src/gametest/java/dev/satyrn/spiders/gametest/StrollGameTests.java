// Game tests for the surface stroll of a spider.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.control.SurfaceStrollGoal;
import dev.satyrn.spiders.mixin.MobAccessor;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.jspecify.annotations.NonNull;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;

public class StrollGameTests {
	/** The stroll goal picks points next to walls and ceilings, not only on the floor. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void strollPicksWallAndCeilingPoints(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8);
		boolean ceiling = false;
		boolean wall = false;
		for (int i = 0; i < 400; i++) {
			stroll.trigger();
			if (!stroll.canUse()) {
				continue;
			}
			BlockPos point = stroll.wanted();
			boolean up = !helper.getLevel().getBlockState(point.above()).getCollisionShape(helper.getLevel(), point.above()).isEmpty();
			boolean side = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = point.relative(Objects.requireNonNull(d));
				side |= !helper.getLevel().getBlockState(n).getCollisionShape(helper.getLevel(), n).isEmpty();
			}
			ceiling |= up;
			wall |= side;
		}
		helper.assertTrue(ceiling && wall, Component.literal("No ceiling point or no wall point: " + ceiling + " " + wall));
		helper.succeed();
	}

	/**
	 * A spider that strolls on a wall does not spin. Its total turn stays small compared with the way that it walks.
	 */
	@GameTest(maxTicks = 400, structure = ARENA)
	public void wallStrollDoesNotSpin(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 2.5, 1.0, 2.5);
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8);
		((MobAccessor) spider).spiders$goalSelector().addGoal(5, stroll);
		double[] turn = new double[1];
		double[] walked = new double[1];
		int[] running = new int[1];
		float[] lastYaw = {spider.getYRot()};
		Vec3[] last = {spider.position()};
		helper.onEachTick(() -> {
			if (helper.getTick() % 40 == 0) {
				stroll.trigger();
			}
			if (!spider.getNavigation().isDone()) {
				running[0]++;
			}
			turn[0] += Math.abs(Mth.wrapDegrees(spider.getYRot() - lastYaw[0]));
			walked[0] += last[0].distanceTo(spider.position());
			lastYaw[0] = spider.getYRot();
			last[0] = spider.position();
			if (helper.getTick() >= 380) {
				// A turn at a corner of a wall or ceiling counts as yaw. A walk turns the body by about 120 degrees
				// per block. A spin turns it by more than 1000 degrees per block.
				helper.assertTrue(walked[0] > 2.0, Component.literal("The spider walked only " + walked[0] + ", navigating " + running[0] + " ticks, at " + spider.position() + " side " + ((Climber) spider).spiders$state().groundSide));
				helper.assertTrue(turn[0] < 300.0 * walked[0], Component.literal("The spider turned " + turn[0] + " degrees for " + walked[0] + " blocks"));
				helper.succeed();
			}
		});
	}

	/** On an open floor, a stroll does not pick a point right beside the spider. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void floorStrollSkipsNearPoints(GameTestHelper helper) {
		forceFloorStrolls(helper, (strolls, nearest) -> helper.assertTrue(strolls > 0 && nearest >= 3.0,
			Component.literal(strolls + " strolls, the nearest point at " + nearest)));
	}

	/** Many random points of a closed room are not usable. Most stroll checks still find a point. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void floorStrollTriesMorePoints(GameTestHelper helper) {
		forceFloorStrolls(helper, (strolls, nearest) -> helper.assertTrue(strolls >= 200,
			Component.literal("Only " + strolls + " of 400 checks found a point")));
	}

	/** Each probe is a path search, so one stroll check probes only a few floor points. */
	@GameTest(maxTicks = 40, structure = ARENA)
	public void floorStrollLimitsPathProbes(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 8);
		floor(helper, 0, 20, 1, 8, -1);
		Spider spider = idleSpider(helper, 10.5, 0, 4.5);
		int[] probes = new int[1];
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8) {
			@Override
			protected Path probe(@NonNull BlockPos pos) {
				// Counts the floor points only. No point has a path, so the goal probes as often as it can.
				if (!SurfaceStrollGoal.isSurfaceCell(spider, pos)) {
					probes[0]++;
				}
				return null;
			}
		};
		helper.runAfterDelay(10, () -> {
			int most = 0;
			for (int i = 0; i < 100; i++) {
				probes[0] = 0;
				stroll.trigger();
				stroll.canUse();
				most = Math.max(most, probes[0]);
			}
			helper.assertTrue(most >= 1 && most <= 3, Component.literal("One check probed " + most + " floor points"));
			helper.succeed();
		});
	}

	/** Forces 400 stroll checks on an open floor. The check gets the count of strolls and the nearest point. */
	private static void forceFloorStrolls(GameTestHelper helper, BiConsumer<Integer, Double> check) {
		isolate(helper, 0, 1, 20, 8);
		floor(helper, 0, 20, 1, 8, -1);
		Spider spider = idleSpider(helper, 10.5, 0, 4.5);
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8);
		helper.runAfterDelay(10, () -> {
			int strolls = 0;
			double nearest = Double.MAX_VALUE;
			for (int i = 0; i < 400; i++) {
				stroll.trigger();
				if (stroll.canUse()) {
					strolls++;
					nearest = Math.min(nearest,
					Vec3.atBottomCenterOf(Objects.requireNonNull(stroll.wanted())).distanceTo(spider.position()));
				}
			}
			check.accept(strolls, nearest);
			helper.succeed();
		});
	}

	/** A spider uses the surface stroll goal in place of the vanilla stroll goal. */
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderUsesSurfaceStroll(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(8.5, 0, 2.5));
		boolean surface = false;
		boolean vanilla = false;
		for (WrappedGoal wrapped : ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
			surface |= wrapped.getGoal() instanceof SurfaceStrollGoal;
			vanilla |= wrapped.getGoal() instanceof RandomStrollGoal && !(wrapped.getGoal() instanceof SurfaceStrollGoal);
		}
		helper.assertTrue(surface && !vanilla, Component.literal("surface " + surface + ", vanilla " + vanilla));
		helper.succeed();
	}
}
