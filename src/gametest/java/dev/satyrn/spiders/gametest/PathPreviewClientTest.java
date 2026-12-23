// Client game test for the path preview. A spider walks over a wall to a ceiling while the hitbox debug option is on.
// The test checks that the client receives the path. A person reads the screenshots for the drawn preview.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.PathDebugRenderer;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("UnstableApiUsage")
public final class PathPreviewClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA =new AABB(-40, 90, -40, 40, 130, 40);
	private static volatile boolean navigating;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!navigating) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(2.5, 106.0, 2.5, 1.0);
				}
			}
		});
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("fill -10 98 -10 20 112 10 air");
			world.getServer().runCommand("fill -10 99 -10 20 99 10 stone");
			world.getServer().runCommand("fill 8 100 -10 8 106 10 stone");
			world.getServer().runCommand("fill -10 107 -10 8 107 10 stone");
			world.getServer().runCommand("summon spider 3.5 100 2.5");
			world.getServer().runOnServer(server -> TestSpiders.strip(server, ARENA));
			world.getServer().runCommand("tp @a 4.5 103.5 10 180 0");
			context.runOnClient(client -> {
				if (!client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
					client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
				}
			});
			navigating = true;
			context.waitTicks(10);
			context.takeScreenshot("preview_1_floor");
			int paths = Objects.requireNonNull(context.computeOnClient(client -> PathDebugRenderer.paths().size()));
			if (paths < 1) {
				throw new AssertionError("The client received no path. The path count is " + paths);
			}
			context.waitTicks(60);
			context.takeScreenshot("preview_2_wall");
			context.waitTicks(40);
			context.takeScreenshot("preview_3_ceiling");
			navigating = false;
		}
	}
}
