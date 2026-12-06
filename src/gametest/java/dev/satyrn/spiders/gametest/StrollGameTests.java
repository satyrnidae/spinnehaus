// Game tests for the surface stroll of a spider.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.mixin.MobAccessor;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.spider.Spider;
import dev.satyrn.spiders.control.SurfaceStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.surface;

public class StrollGameTests {
	/** The stroll goal picks points next to walls and ceilings, not only on the floor. */
	@SuppressWarnings("unused")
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
				BlockPos n = point.relative(d);
				side |= !helper.getLevel().getBlockState(n).getCollisionShape(helper.getLevel(), n).isEmpty();
			}
			ceiling |= up;
			wall |= side;
		}
		helper.assertTrue(ceiling && wall, Component.literal("No ceiling point or no wall point: " + ceiling + " " + wall));
		helper.succeed();
	}

	/** A spider that strolls on a wall does not spin. Its total turn stays small compared with the way that it walks. */
	@SuppressWarnings("unused")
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
			walked[0] += spider.position().distanceTo(last[0]);
			lastYaw[0] = spider.getYRot();
			last[0] = spider.position();
			if (helper.getTick() >= 380) {
				// A turn at a corner of a wall or ceiling counts as yaw. A walk turns the body by about 120 degrees per block. A spin
				// turns it by more than 1000 degrees per block.
				helper.assertTrue(walked[0] > 2.0, Component.literal("The spider walked only " + walked[0] + ", navigating " + running[0] + " ticks, at " + spider.position() + " side " + ((Climber) spider).spiders$state().groundSide));
				helper.assertTrue(turn[0] < 300.0 * walked[0], Component.literal("The spider turned " + turn[0] + " degrees for " + walked[0] + " blocks"));
				helper.succeed();
			}
		});
	}

	/** A spider uses the surface stroll goal in place of the vanilla stroll goal. */
	@SuppressWarnings("unused")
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
