// Game tests for the targets of a spider and its walk after a kill.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.house.SpiderHouse;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.floor;
import static dev.satyrn.spiders.gametest.GameTestSupport.isolate;

public class TargetGameTests {
	/**
	 * Spawns a spider with the vanilla goals and a mob without AI in view. Then it waits until the spider targets it.
	 */
	private static void expectTarget(GameTestHelper helper, Mob prey) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		prey.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(1.5, 0, 2.5));
		helper.onEachTick(() -> {
			if (spider.getTarget() == prey) {
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderTargetsBee(GameTestHelper helper) {
		expectTarget(helper, helper.spawn(EntityTypes.BEE, new Vec3(6.5, 1, 2.5)));
	}

	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderTargetsSilverfish(GameTestHelper helper) {
		expectTarget(helper, helper.spawn(EntityTypes.SILVERFISH, new Vec3(6.5, 1, 2.5)));
	}

	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderIgnoresBat(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		Mob bat = helper.spawn(EntityTypes.BAT, new Vec3(6.5, 1, 2.5));
		bat.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(1.5, 0, 2.5));
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(spider.getTarget() != bat, Component.literal("The spider targets a bat"));
			helper.succeed();
		});
	}

	/** A spider with a house kills its target. Then it goes home and does not stand at the place of the kill. */
	@GameTest(maxTicks = 700, structure = ARENA)
	public void spiderGoesHomeAfterKill(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		pig.setNoAi(true);
		pig.setHealth(1.0F);
		spider.setTarget(pig);
		boolean[] killed = { false };
		helper.onEachTick(() -> {
			if (!pig.isAlive()) {
				killed[0] = true;
			} else if (spider.getTarget() == null) {
				// By day a spider may give up its target. The test gives the target back until the kill.
				spider.setTarget(pig);
			}
			if (killed[0] && spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.succeed();
			}
		});
	}

	/** A spider without a house kills its target. Then it walks on at once and does not stand over the kill. */
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderWalksOnAfterKill(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 8);
		floor(helper, 0, 20, 1, 8, -1);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(8.5, 0, 4.5));
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(10.5, 0, 4.5));
		pig.setNoAi(true);
		pig.setHealth(1.0F);
		spider.setTarget(pig);
		Vec3[] spot = { null };
		int[] killTick = { -1 };
		helper.onEachTick(() -> {
			if (killTick[0] < 0) {
				if (!pig.isAlive()) {
					killTick[0] = spider.tickCount;
					spot[0] = spider.position();
				} else if (spider.getTarget() == null) {
					// By day a spider may give up its target. The test gives the target back until the kill.
					spider.setTarget(pig);
				}
				return;
			}
			if (spot[0].distanceTo(spider.position()) > 2.0 && spider.tickCount - killTick[0] <= 60) {
				helper.succeed();
			} else if (spider.tickCount - killTick[0] > 60) {
				helper.fail(Component.literal("The spider stood at the kill for 3 seconds"));
			}
		});
	}
}
