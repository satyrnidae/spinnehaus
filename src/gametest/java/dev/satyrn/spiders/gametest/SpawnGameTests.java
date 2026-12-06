// Game tests for spawning: deep cave spiders, random scale, spawn eggs and spawners.
package dev.satyrn.spiders.gametest;

import java.util.List;
import dev.satyrn.spiders.Climber;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.spawn.DeepSpiders;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.houseSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;

public class SpawnGameTests {
	/** Runs a deep cave spider check with a rule that spans the test height and always passes the roll. */
	private static Mob deepRule(GameTestHelper helper, Mob mob,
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
			rule.dimensions = List.of("minecraft:overworld");
			SpidersConfig.deepCaveSpiders = rule;
			return DeepSpiders.maybeReplace(helper.getLevel(), mob, RandomSource.create(1L));
		} finally {
			SpidersConfig.deepCaveSpiders = saved;
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void deepSpiderBecomesCaveSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, spider, true, 10);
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
		Mob result = deepRule(helper, spider, true, -5);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed above the rule"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void disabledRuleKeepsSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, spider, false, 10);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed with the rule off"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderStaysCaveSpider(GameTestHelper helper) {
		Mob cave = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, cave, true, 10);
		helper.assertTrue(result == cave && !cave.isRemoved(), Component.literal("The cave spider was replaced"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spawnerSpiderBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			EntitySpawnReason.SPAWNER, null);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spawner spider built a web"));
			helper.succeed();
		});
	}

	/**
	 * A spawn egg puts a mob in the center of the cell next to the clicked wall. A spider and a cave spider both stick to
	 * the wall from there.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spawnEggSpidersStickToWall(GameTestHelper helper) {
		buildHouseRoom(helper);
		for (int i = 0; i < 2; i++) {
			Mob mob = i == 0 ? helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 1.0, 1.5))
				: helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(2.5, 1.0, 2.5));
			Vec3 start = mob.position();
			((Mob) mob).finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(mob.blockPosition()),
				EntitySpawnReason.SPAWN_ITEM_USE, null);
			Vec3 snapped = mob.position().subtract(start);
			helper.runAfterDelay(40, () -> {
				helper.assertTrue(((Climber) mob).spiders$state().groundSide != Direction.DOWN,
					Component.literal(mob.getType() + " does not stick: side " + ((Climber) mob).spiders$state().groundSide
						+ ", y " + (mob.getY() - start.y) + ", scale " + mob.getAttributeValue(Attributes.SCALE)
						+ ", width " + mob.getBbWidth() + ", snap " + snapped));
			});
		}
		helper.runAfterDelay(45, helper::succeed);
	}

	/** A cave spider gets a random scale from 0.75 to 1.1. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderSpawnSetsRandomScale(GameTestHelper helper) {
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(8.5, 0, 2.5));
		double low = Double.MAX_VALUE;
		double high = -Double.MAX_VALUE;
		for (int i = 0; i < 100; i++) {
			spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
				EntitySpawnReason.NATURAL, null);
			double scale = spider.getAttributeValue(Attributes.SCALE);
			low = Math.min(low, scale);
			high = Math.max(high, scale);
		}
		helper.assertTrue(low >= 0.75 && high <= 1.1, Component.literal("The scale range is " + low + " to " + high));
		helper.assertTrue(high - low > 0.2, Component.literal("The scale did not vary: " + low + " to " + high));
		helper.succeed();
	}

	/** A spawn gives the spider a random scale from 0.75 to 1.25. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spawnSetsRandomScale(GameTestHelper helper) {
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		double low = Double.MAX_VALUE;
		double high = -Double.MAX_VALUE;
		for (int i = 0; i < 100; i++) {
			spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
				EntitySpawnReason.NATURAL, null);
			double scale = spider.getAttributeValue(Attributes.SCALE);
			low = Math.min(low, scale);
			high = Math.max(high, scale);
		}
		helper.assertTrue(low >= 0.75 && high <= 1.25, Component.literal("The scale range is " + low + " to " + high));
		helper.assertTrue(high - low > 0.3, Component.literal("The scale did not vary: " + low + " to " + high));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void naturalSpawnSpiderBuildsHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			EntitySpawnReason.NATURAL, null);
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
		TagValueOutput out = TagValueOutput
			.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(spider, out);
		Spider other = idleSpider(helper, 6.5, 0, 2.5);
		SpiderHouse.load(other, TagValueInput.create(ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(((Climber) other).spiders$state().spawnerSpawned, Component.literal("The spawner mark was lost"));
		helper.succeed();
	}
}
