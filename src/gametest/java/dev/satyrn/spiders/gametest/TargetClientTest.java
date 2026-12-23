// Client game test for the choice of target. A spider in the dark hunts a bee, and a survival player comes into view.
// The spider must switch to the player, its preferred food. The test uses the real player of the client.
package dev.satyrn.spiders.gametest;

import java.util.Objects;
import org.jspecify.annotations.NonNull;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("UnstableApiUsage")
public final class TargetClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA =new AABB(-10, 90, -10, 80, 130, 10);

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("time set midnight");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("fill -2 90 -6 70 110 6 air");
			world.getServer().runCommand("fill -2 99 -6 70 99 6 stone");
			world.getServer().runCommand("summon spider 0.5 100 1.5");
			world.getServer().runOnServer(server -> {
				for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
					spider.ejectPassengers();
					TestSpiders.resetScale(spider);
				}
				Bee bee = Objects.requireNonNull(EntityTypes.BEE.create(server.overworld(), EntitySpawnReason.COMMAND));
				bee.setPos(8.5, 100.0, 1.5);
				bee.setNoAi(true);
				bee.setNoGravity(true);
				server.overworld().addFreshEntity(bee);
			});
			// The player stands far away, out of the follow range of the spider.
			world.getServer().runCommand("tp @a 60 100 1.5");
			boolean[] bee = { false };
			for (int i = 0; i < 20 && !bee[0]; i++) {
				context.waitTicks(10);
				world.getServer().runOnServer(server -> bee[0] = Objects.requireNonNull(
					server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst()).getTarget() instanceof Bee);
			}
			if (!bee[0]) {
				throw new AssertionError("The spider did not target the bee");
			}
			world.getServer().runCommand("tp @a 5 100 1.5");
			boolean[] player = { false };
			for (int i = 0; i < 20 && !player[0]; i++) {
				context.waitTicks(10);
				world.getServer().runOnServer(server -> player[0] = Objects.requireNonNull(
					server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst()).getTarget()
						instanceof Player);
			}
			if (!player[0]) {
				throw new AssertionError("The spider kept the bee as its target and did not switch to the player");
			}
		}
	}
}
