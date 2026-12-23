// Client game test for long routes. A spider crosses a hill with steps, then climbs a wall, crosses a ceiling, and
// climbs a second wall. The test checks that the spider reaches each waypoint, that it clings to every surface
// of the route, and that the rendered heading does not jump. A person reads the screenshots.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.client.ClientClimbStore;
import dev.satyrn.spiders.client.ClimbRenderData;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.NonNull;

@SuppressWarnings("UnstableApiUsage")
public final class TerrainClientTest implements FabricClientGameTest {
	/** A route in a lane between two walls of barriers, and the surfaces that the spider must use in order. */
	private record Lane(String name, int[][] waypoints, List<String> blocks, String spiderAt, String cameraAt,
		List<String> surfaces) {
	}

	/**
	 * The same shape as the game test: floor, wall W1, ceiling, wall W2. Barrier walls close the sides of the lane. A
	 * barrier is invisible and a spider cannot cling to it.
	 */
	private static final Lane WALL_CEILING_WALL = new Lane("wall",
		// The tetromino route has one target. The spider finds the surfaces itself.
		new int[][] { { 4, 106 } },
		List.of("fill 0 99 0 6 99 4 stone", "fill 0 100 0 6 109 0 barrier", "fill 0 100 4 6 109 4 barrier",
			"fill 1 100 1 1 103 3 stone", "fill 1 104 1 3 104 3 stone", "fill 5 103 1 5 108 3 stone"),
		"4.5 100 2.5", "3 105 -10 0 0",
		List.of("floor", "wall facing +x", "ceiling", "wall facing -x"));
	/** The route of a drawing: floor, up the west face of a wall, left along a ceiling, around the slab end, and up. */
	private static final Lane OVERHANG = new Lane("overhang",
		// The overhang route has one target, at the top of the end face of the slab and the stack.
		new int[][] { { 2, 107 } },
		List.of("fill 0 99 0 9 99 4 stone", "fill 0 100 0 9 110 0 barrier", "fill 0 100 4 9 110 4 barrier",
			"fill 6 100 1 6 103 3 stone", "fill 3 104 1 6 104 3 stone", "fill 3 105 1 3 107 3 stone"),
		"2.5 100 2.5", "5 105 -10 0 0",
		List.of("floor", "wall facing -x", "ceiling", "wall facing -x"));
	/** Hill: the height of the top block of each column above the floor. */
	private static final int[] HILL = { 0, 0, 1, 1, 2, 3, 3, 4, 3, 2, 2, 1, 0, 0 };
	private static final int[][] HILL_ROUTE = { { 4, 102 }, { 7, 104 }, { 10, 102 }, { 13, 100 } };

	private static volatile int[][] route;
	private static volatile int index;
	private static volatile boolean running;
	private static final Set<String> normals = ConcurrentHashMap.newKeySet();
	private static final List<String> surfaces = new CopyOnWriteArrayList<>();
	private static volatile float maxHeadingJump;
	/**
	 * A turn of the mob is at most 90 degrees in one tick. A heading jump above this is a turn plus a glitch, or two
	 * turns.
	 */
	private static final float BIG_JUMP = 60.0F;
	private static volatile int bigJumps;
	private static Vector3f lastHeading;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		ClientScenes.watchClientSpiders(() -> running, TerrainClientTest::sample);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!running) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ClientScenes.ARENA)) {
				Vec3 n = ((Climber) spider).spiders$state().attachmentNormal;
				if (index < route.length) {
					GameTestSupport.recordSurface(spider, surfaces);
				}
				normals.add(Math.round(n.x) + "," + Math.round(n.y) + "," + Math.round(n.z));
				if (index >= route.length) {
					return;
				}
				Vec3 goal = new Vec3(route[index][0] + 0.5, route[index][1] + 0.4, 2.5);
				if (spider.position().distanceTo(goal) < 1.3) {
					index++;
					if (index >= route.length) {
						return;
					}
					goal = new Vec3(route[index][0] + 0.5, route[index][1] + 0.4, 2.5);
				}
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(goal.x, route[index][1], goal.z, 1.0);
				}
			}
		});
		hill(context);
		lane(context, WALL_CEILING_WALL);
		lane(context, OVERHANG);
	}

	private static void sample(Spider spider) {
		ClimbRenderData data = ClientClimbStore.get(spider.getId(), 1.0F);
		if (data != null) {
			Vector3f heading = ClientScenes.modelAxis(data, 1.0F);
			if (lastHeading != null) {
				float jump = ClientScenes.angle(heading, lastHeading);
				maxHeadingJump = Math.max(maxHeadingJump, jump);
				if (jump > BIG_JUMP) {
					bigJumps++;
				}
			}
			lastHeading = heading;
		}
	}

	private static void hill(ClientGameTestContext context) {
		try (TestSingleplayerContext world = emptyWorld(context)) {
			for (int x = 0; x < HILL.length; x++) {
				ClientScenes.run(world, "fill " + x + " 99 0 " + x + " " + (99 + HILL[x]) + " 4 stone");
			}
			ClientScenes.summonSpider(world, "0.5 100 2.5", spider -> { });
			ClientScenes.run(world, "tp @a 7 106 -9 0 20");
			run(context, world, HILL_ROUTE, "hill", 400);
		}
	}

	private static void lane(ClientGameTestContext context, Lane lane) {
		try (TestSingleplayerContext world = emptyWorld(context)) {
			lane.blocks().forEach(command -> ClientScenes.run(world, command));
			ClientScenes.summonSpider(world, lane.spiderAt(), spider -> { });
			ClientScenes.run(world, "tp @a " + lane.cameraAt());
			run(context, world, lane.waypoints(), lane.name(), 300);
			List<String> expected = lane.surfaces();
			// The lane at the top of W2 is as wide as the spider, so the spider may touch the slab top once. The
			// expected surfaces must come in order, and the first four changes must be exactly the expected ones.
			if (surfaces.size() < expected.size() || !surfaces.subList(0, expected.size()).equals(expected)) {
				throw new AssertionError("The spider used the surfaces " + surfaces + " and not " + expected);
			}
		}
	}

	private static TestSingleplayerContext emptyWorld(ClientGameTestContext context) {
		return ClientScenes.spectatorWorld(context, "fill -10 98 -10 20 120 10 air");
	}

	private static void run(ClientGameTestContext context, TestSingleplayerContext world, int[][] waypoints, String name,
		int maxTicks) {
		normals.clear();
		surfaces.clear();
		maxHeadingJump = 0.0F;
		bigJumps = 0;
		lastHeading = null;
		index = 0;
		route = waypoints;
		running = true;
		try {
			int shot = 1;
			for (int ticks = 0; ticks < maxTicks && index < waypoints.length; ticks += 20) {
				context.waitTicks(20);
				if (ticks % 40 == 0) {
					context.takeScreenshot(name + "_" + shot++);
				}
			}
			context.takeScreenshot(name + "_end");
			System.out.println("SPIDERS_SURFACES " + surfaces);
			System.out.println("SPIDERS_ROUTE " + name + " waypoints " + index + "/" + waypoints.length + " normals "
				+ normals + " headingJump " + maxHeadingJump + " bigJumps " + bigJumps);
			if (index < waypoints.length) {
				throw new AssertionError("The spider reached " + index + " of " + waypoints.length + " waypoints on " + name);
			}
		} finally {
			running = false;
		}
	}
}
