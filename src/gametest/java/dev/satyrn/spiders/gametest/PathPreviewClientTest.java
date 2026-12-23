// Client game test for the path preview. A spider walks over a wall to a ceiling while the hitbox debug option is on.
// The test checks that the client receives the path. A person reads the screenshots for the drawn preview.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.PathDebugRenderer;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.jspecify.annotations.NonNull;

@SuppressWarnings("UnstableApiUsage")
public final class PathPreviewClientTest implements FabricClientGameTest {
	private static volatile boolean navigating;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		ClientScenes.navigateWhile(() -> navigating, 2.5, 106.0, 2.5);
		try (TestSingleplayerContext world = ClientScenes.spectatorWorld(context,
			"fill -10 98 -10 20 112 10 air",
			"fill -10 99 -10 20 99 10 stone",
			"fill 8 100 -10 8 106 10 stone",
			"fill -10 107 -10 8 107 10 stone")) {
			ClientScenes.summonSpider(world, "3.5 100 2.5", spider -> { });
			world.getServer().runCommand("tp @a 4.5 103.5 10 180 0");
			ClientScenes.showHitboxes(context);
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
