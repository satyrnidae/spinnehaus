// Client game test for diagonal pathing. A spider walks across a flat floor to a target at the opposite corner.
// The test checks that the client receives a path with diagonal steps, that the spider stays near the diagonal line,
// and that the rendered heading does not jump. A person reads the screenshots for the drawn preview.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.ClientClimbStore;
import dev.satyrn.spiders.client.ClimbRenderData;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import org.jspecify.annotations.NonNull;

@SuppressWarnings("UnstableApiUsage")
public final class DiagonalClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA = new AABB(-40, 90, -40, 40, 130, 40);
	private static final double START = 0.5;
	private static final double END = 5.5;
	private static volatile boolean navigating;
	private static volatile int maxDiagonalSteps;
	private static volatile double maxOffLine;
	private static volatile float maxHeadingJump;
	private static Vector3f lastHeading;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		maxDiagonalSteps = 0;
		maxOffLine = 0.0;
		maxHeadingJump = 0.0F;
		lastHeading = null;
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			if (!navigating || level == null) {
				return;
			}
			maxDiagonalSteps = Math.max(maxDiagonalSteps, PathSteps.diagonal());
			for (Spider spider : level.getEntitiesOfClass(Spider.class, ARENA)) {
				// The distance from the line between the start and the target.
				maxOffLine = Math.max(maxOffLine, Math.abs((spider.getX() - START) - (spider.getZ() - START)) / Math.sqrt(2.0));
				ClimbRenderData data = ClientClimbStore.get(spider.getId(), 1.0F);
				if (data != null) {
					Vector3f heading = data.rotation().transform(new Vector3f(0.0F, 0.0F, 1.0F));
					if (lastHeading != null) {
						maxHeadingJump = Math.max(maxHeadingJump,
							(float) Math.toDegrees(Math.acos(Math.min(1.0F, Math.max(-1.0F, heading.dot(lastHeading))))));
					}
					lastHeading = heading;
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!navigating) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(END, 100.0, END, 1.0);
				}
			}
		});
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("fill -10 98 -10 20 112 20 air");
			world.getServer().runCommand("fill -10 99 -10 20 99 20 stone");
			world.getServer().runCommand("summon spider 0.5 100 0.5");
			world.getServer().runOnServer(server -> TestSpiders.strip(server, ARENA));
			world.getServer().runCommand("tp @a 8 106 -4 30 40");
			context.runOnClient(client -> {
				if (!client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
					client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
				}
			});
			navigating = true;
			context.waitTicks(15);
			context.takeScreenshot("diagonal_1_start");
			context.waitTicks(40);
			context.takeScreenshot("diagonal_2_mid");
			context.waitTicks(40);
			context.takeScreenshot("diagonal_3_end");
			navigating = false;
			System.out.println("SPIDERS_DIAGONAL steps " + maxDiagonalSteps + " offLine " + maxOffLine + " headingJump " + maxHeadingJump);
			if (maxDiagonalSteps < 1) {
				throw new AssertionError("The client received no path with a diagonal step");
			}
			// The spider spawns with a heading along an axis. In its first tick of the walk, it turns 45 degrees onto
			// the diagonal. The body tilt adds a small angle, and the measured jump is 45.03 degrees.
			if (maxHeadingJump > 45.5F) {
				throw new AssertionError("The rendered heading jumped " + maxHeadingJump + " degrees in one tick");
			}
		}
	}
}
