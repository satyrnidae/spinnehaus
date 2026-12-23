// Client game test for the house of a spider, in 2 scenes, each in its own world. In the first scene a spider in a
// corner builds a house and the client sees the webs. In the second scene a spider chases a pig away from its house,
// the pig dies, and the spider walks back. A person reads the screenshots.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.IdleWebGoal;
import dev.satyrn.spiders.house.ReturnHouseGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.mixin.MobAccessor;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import org.jspecify.annotations.NonNull;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("UnstableApiUsage")
public final class HouseClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA =new AABB(-40, 90, -40, 40, 130, 40);
	/** The house cell of the return scene. */
	private static final BlockPos HOUSE_CELL = new BlockPos(1, 102, 1);
	private static volatile boolean chasing;
	private static volatile boolean pigKilled;
	private static volatile double distanceAtKill;
	private static volatile boolean watchingParticles;
	private static volatile boolean sweating;
	private static volatile int maxParticles;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (sweating) {
				for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
					// The spider faces the camera: yaw 180 looks toward -Z.
					spider.setYRot(180.0F);
					spider.setYHeadRot(180.0F);
					spider.setYBodyRot(180.0F);
					if (spider.tickCount % 3 == 0) {
						SpiderHouse.sweat(spider);
					}
				}
			}
			if (!chasing) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
				Pig pig = spider.getTarget() instanceof Pig target ? target : null;
				if (pig == null) {
					continue;
				}
				// The spider has no target goals. The test clears a dead target, as the target goals do.
				if (!pig.isAlive()) {
					spider.setTarget(null);
					continue;
				}
				double fromHouse = Math.sqrt(HOUSE_CELL.distToCenterSqr(spider.position()));
				if (fromHouse > 8.0 && !pigKilled) {
					// The spider is outside of its house. The target dies there.
					pigKilled = true;
					distanceAtKill = fromHouse;
					pig.kill(server.overworld());
					spider.setTarget(null);
					continue;
				}
				if (spider.getNavigation().isDone() && spider.distanceToSqr(pig) > 2.25) {
					spider.getNavigation().moveTo(pig, 1.0);
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (watchingParticles) {
				maxParticles = Math.max(maxParticles, particleCount(client));
			}
		});
		buildScene(context);
		returnScene(context);
		fleeScene(context);
		sweatScene(context);
	}

	/** A spider in a corner builds a house. The client sees the webs. */
	private void buildScene(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			prepare(world, "fill 0 99 0 8 99 2 stone", "fill 4 100 0 4 102 2 stone", "fill 0 103 0 8 103 2 stone");
			world.getServer().runCommand("summon spider 3.5 102 1.5");
			world.getServer().runOnServer(server -> {
				TestSpiders.strip(server, ARENA);
				Spider spider =
					Objects.requireNonNull(server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst());
				((MobAccessor) spider).spiders$goalSelector().addGoal(5, new IdleWebGoal(spider, () -> 0.25));
			});
			world.getServer().runCommand("tp @a 3.5 101 -5 0 5");
			showHitboxes(context);
			context.waitTicks(10);
			context.takeScreenshot("house_build_1_start");
			boolean built = waitFor(context, world, 300, server -> SpiderHouse.cells(spider(server)).size() >= 3);
			context.takeScreenshot("house_build_2_house");
			int[] size = new int[1];
			boolean[] allWebs = new boolean[1];
			boolean[] ovoid = new boolean[1];
			world.getServer().runOnServer(server -> {
				List<BlockPos> cells = SpiderHouse.cells(spider(server));
				size[0] = cells.size();
				allWebs[0] = cells.stream()
					.allMatch(pos -> server.overworld().getBlockState(Objects.requireNonNull(pos)).is(Blocks.COBWEB));
				// The first web is in the upper corner, and each web is in the ovoid of that corner.
				BlockPos corner = SpiderHouse.corner(server.overworld(), cells);
				ovoid[0] = corner != null && corner.equals(Objects.requireNonNull(cells.getFirst()))
					&& SpiderHouse.ovoid(server.overworld(), corner).containsAll(cells);
			});
			if (!built || size[0] > SpidersConfig.house.maxCells || !allWebs[0] || !ovoid[0]) {
				throw new AssertionError("Build: the house has " + size[0] + " cells, built " + built + ", all webs " + allWebs[0] + ", ovoid " + ovoid[0]);
			}
			boolean[] clientSees = new boolean[1];
			context.runOnClient(client -> {
				for (BlockPos pos : BlockPos.betweenClosed(0, 99, 0, 8, 103, 2)) {
					clientSees[0] |= Objects.requireNonNull(client.level).getBlockState(Objects.requireNonNull(pos))
						.is(Blocks.COBWEB);
				}
			});
			if (!clientSees[0]) {
				throw new AssertionError("Build: the client sees no web");
			}
			System.out.println("SPIDERS_HOUSE_BUILD cells " + size[0]);
		}
	}

	/** A spider chases a pig away from its house. The pig dies. The spider walks back to the house. */
	private void returnScene(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			prepare(world, "fill 0 99 0 18 99 2 stone", "fill 0 103 0 3 103 2 stone", "setblock 1 102 1 cobweb");
			world.getServer().runCommand("summon spider 1.5 100 1.5");
			world.getServer().runOnServer(server -> {
				TestSpiders.strip(server, ARENA);
				Spider spider =
					Objects.requireNonNull(server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst());
				((MobAccessor) spider).spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider));
				SpiderHouse.add(spider, HOUSE_CELL);
				Pig pig = Objects.requireNonNull(EntityTypes.PIG.create(server.overworld(), EntitySpawnReason.COMMAND));
				pig.setPos(16.5, 100, 1.5);
				pig.setNoAi(true);
				server.overworld().addFreshEntity(pig);
				spider.setTarget(pig);
			});
			world.getServer().runCommand("tp @a 9 101 -8 0 5");
			showHitboxes(context);
			pigKilled = false;
			distanceAtKill = 0.0;
			chasing = true;
			context.waitTicks(10);
			context.takeScreenshot("house_return_1_chase");
			boolean killed = waitFor(context, world, 400, server -> pigKilled);
			context.takeScreenshot("house_return_2_pig_dead");
			if (!killed) {
				throw new AssertionError("Return: the spider never left its house for the pig");
			}
			boolean returned = waitFor(context, world, 400, server -> {
				Spider spider = spider(server);
				return spider.getTarget() == null && HOUSE_CELL.distToCenterSqr(spider.position()) < 4.0 * 4.0;
			});
			chasing = false;
			context.takeScreenshot("house_return_3_home");
			double[] distance = new double[1];
			world.getServer().runOnServer(server -> distance[0] = Math.sqrt(HOUSE_CELL.distToCenterSqr(spider(server).position())));
			System.out.println("SPIDERS_HOUSE_RETURN killed at " + distanceAtKill + " now " + distance[0]);
			if (!returned) {
				throw new AssertionError("Return: the spider did not walk back, it is " + distance[0] + " blocks from the house");
			}
		}
	}

	/** A hurt spider runs home with a pig close behind it. The client sees water drips from its face. */
	private void fleeScene(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			prepare(world, "fill 0 99 0 18 99 2 stone", "fill 0 103 0 3 103 2 stone", "setblock 1 102 1 cobweb");
			world.getServer().runCommand("summon spider 14.5 100 1.5");
			world.getServer().runOnServer(server -> {
				TestSpiders.strip(server, ARENA);
				Spider spider = spider(server);
				((MobAccessor) spider).spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
				SpiderHouse.add(spider, HOUSE_CELL);
				spider.setHealth(spider.getMaxHealth() * 0.4F);
				Pig pig = Objects.requireNonNull(EntityTypes.PIG.create(server.overworld(), EntitySpawnReason.COMMAND));
				pig.setPos(17.5, 100, 1.5);
				pig.setNoAi(true);
				server.overworld().addFreshEntity(pig);
				spider.setTarget(pig);
			});
			world.getServer().runCommand("tp @a 9 101 -8 0 5");
			showHitboxes(context);
			maxParticles = 0;
			watchingParticles = true;
			context.waitTicks(10);
			context.takeScreenshot("house_flee_1_start");
			context.waitTicks(30);
			context.takeScreenshot("house_flee_2_running");
			boolean arrived = waitFor(context, world, 400, server -> SpiderHouse.isAtHome(spider(server)));
			watchingParticles = false;
			if (maxParticles < 1) {
				throw new AssertionError("Flee: the client saw no water drip particles");
			}
			if (!arrived) {
				throw new AssertionError("Flee: the hurt spider did not reach its house");
			}
			System.out.println("SPIDERS_HOUSE_FLEE max particles " + maxParticles);
		}
	}

	/**
	 * A spider with no target faces the camera. The sweat effect runs, and the test takes 5 screenshots of the drips.
	 * The effect is the one that a fleeing spider has.
	 */
	private void sweatScene(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			prepare(world, "fill 0 99 0 10 99 4 stone");
			world.getServer().runCommand("summon spider 5.5 100 2.5");
			world.getServer().runOnServer(server -> TestSpiders.strip(server, ARENA));
			// The camera is in front of the spider at the same height as its face and looks toward +Z. The spider
			// faces -Z.
			world.getServer().runCommand("tp @a 5.5 100.8 -1.5 0 5");
			showHitboxes(context);
			maxParticles = 0;
			watchingParticles = true;
			sweating = true;
			for (int shot = 1; shot <= 5; shot++) {
				context.waitTicks(8);
				context.takeScreenshot("house_sweat_" + shot);
			}
			sweating = false;
			watchingParticles = false;
			if (maxParticles < 1) {
				throw new AssertionError("Sweat: the client saw no water drip particles");
			}
		}
	}

	/** Returns the number of particles of the client. The text of the engine ends with "T" and the total. */
	private static int particleCount(Minecraft client) {
		String text = client.particleEngine.countParticles().trim();
		try {
			return Integer.parseInt(text.substring(text.lastIndexOf(' ') + 1));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static Spider spider(MinecraftServer server) {
		return server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst();
	}

	private static void prepare(TestSingleplayerContext world, String... fills) {
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("gamerule spawn_mobs false");
		world.getServer().runCommand("fill -2 80 -4 20 112 6 air");
		// A barrier floor under the scene keeps the search small and a spider cannot land on it.
		world.getServer().runCommand("fill -2 88 -4 20 88 6 barrier");
		for (String fill : fills) {
			world.getServer().runCommand(Objects.requireNonNull(fill));
		}
	}

	private static void showHitboxes(ClientGameTestContext context) {
		context.runOnClient(client -> {
			if (!client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
				client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
			}
		});
	}

	/** Polls the server every 10 ticks until the test passes or the time ends. */
	private static boolean waitFor(ClientGameTestContext context, TestSingleplayerContext world, int maxTicks,
		Predicate<MinecraftServer> test) {
		for (int ticks = 0; ticks < maxTicks; ticks += 10) {
			boolean[] ok = new boolean[1];
			world.getServer().runOnServer(server -> ok[0] = test.test(server));
			if (ok[0]) {
				return true;
			}
			context.waitTicks(10);
		}
		return false;
	}
}
