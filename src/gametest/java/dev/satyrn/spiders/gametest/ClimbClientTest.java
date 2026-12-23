// Client game test. It starts a client with the mod and lets a spider walk over a floor, up a wall, and onto a ceiling.
// A person reads the screenshots, because no assertion can see a drawn spider.
// The player is a spectator, so the spider does not target the player.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.ClientClimbStore;
import dev.satyrn.spiders.client.ClimbRenderData;
import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.net.ClimbSync;
import java.util.Objects;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

@SuppressWarnings("UnstableApiUsage")
public final class ClimbClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA = new AABB(-40, 90, -40, 40, 130, 40);
	private static volatile boolean strafing;
	private static volatile float wallLegSpeed;
	private static volatile int wallSamples;
	private static volatile float maxHeadingJump;
	private static Vector3f lastHeading;
	private static volatile float oldMaxHeadingJump;
	private static Vector3f lastOldHeading;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		strafing = true;
		wallLegSpeed = 0.0F;
		wallSamples = 0;
		maxHeadingJump = 0.0F;
		lastHeading = null;
		oldMaxHeadingJump = 0.0F;
		lastOldHeading = null;
		// Sample the client leg animation on each tick. Only a spider that clings to the wall counts.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			if (!strafing || level == null) {
				return;
			}
			for (Spider spider : level.getEntitiesOfClass(Spider.class, ARENA)) {
				// The rendered heading must not jump between two ticks. The flip of the orientation frame is the risk.
				ClimbRenderData data = ClientClimbStore.get(spider.getId(), 1.0F);
				if (data != null) {
					Vector3f heading = data.rotation().transform(new Vector3f(0.0F, 0.0F, 1.0F));
					if (lastHeading != null) {
						maxHeadingJump = Math.max(maxHeadingJump,
							(float) Math.toDegrees(Math.acos(Math.min(1.0F, Math.max(-1.0F, heading.dot(lastHeading))))));
					}
					lastHeading = heading;
					// The old pipeline: the frame of the sample with the smoothed yaw of the client entity.
					Orientation o = data.orientation();
					float flip = (float) Math.signum(0.5f - o.componentY - o.componentZ - o.componentX) * o.yaw;
					Vector3f oldHeading = new Quaternionf().rotateY((float) Math.toRadians(o.yaw))
						.rotateX((float) Math.toRadians(o.pitch)).rotateY((float) Math.toRadians(flip))
						.rotateY((float) Math.toRadians(180.0F - spider.yBodyRot)).transform(new Vector3f(0.0F, 0.0F, 1.0F));
					if (lastOldHeading != null) {
						oldMaxHeadingJump = Math.max(oldMaxHeadingJump,
							(float) Math.toDegrees(Math.acos(Math.min(1.0F, Math.max(-1.0F, oldHeading.dot(lastOldHeading))))));
					}
					lastOldHeading = oldHeading;
				}
				if (spider.getX() > 7.0 && spider.getY() > 101.0 && spider.getY() < 105.5) {
					wallSamples++;
					wallLegSpeed = Math.max(wallLegSpeed, spider.walkAnimation.speed());
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!strafing) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class,
				new AABB(-40, 90, -40, 40, 130, 40))) {
				((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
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
			world.getServer().runOnServer(server -> {
				TestSpiders.strip(server, ARENA);
				for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
					spider.setYRot(-90.0F);
					spider.yBodyRot = -90.0F;
					spider.yHeadRot = -90.0F;
				}
			});
			world.getServer().runCommand("tp @a 4.5 103.5 10 180 0");
			context.waitTicks(10);
			context.takeScreenshot("climb_1_floor");
			context.waitTicks(30);
			context.takeScreenshot("climb_2_wall_base");
			context.waitTicks(20);
			context.takeScreenshot("climb_3_wall_low");
			context.waitTicks(20);
			context.takeScreenshot("climb_4_wall_mid");
			// The client computes its own leg animation. It must count the vertical movement on a wall.
			System.out.println("SPIDERS_LEG_SPEED " + wallLegSpeed + " samples " + wallSamples);
			if (wallSamples < 5 || wallLegSpeed < 0.1F) {
				throw new AssertionError("The client leg animation speed on the wall is " + wallLegSpeed
					+ " after " + wallSamples + " samples");
			}
			context.waitTicks(25);
			context.takeScreenshot("climb_5_wall_top");
			context.waitTicks(15);
			context.takeScreenshot("climb_6_corner");
			context.waitTicks(25);
			context.takeScreenshot("climb_7_ceiling");
			System.out.println("SPIDERS_HEADING max jump per tick " + maxHeadingJump + " old pipeline " + oldMaxHeadingJump);
			if (maxHeadingJump > 45.0F) {
				throw new AssertionError("The rendered heading jumped " + maxHeadingJump + " degrees in one tick");
			}
			// A client with the mod must not get the flip name. The server rewrites the name only for other clients.
			@Nullable String clientName = context.computeOnClient(client -> {
				for (Spider spider : Objects.requireNonNull(client.level).getEntitiesOfClass(Spider.class, ARENA)) {
					return String.valueOf(spider.getCustomName()) + " visible=" + spider.isCustomNameVisible();
				}
				return "no spider";
			});
			boolean[] serverSeesMod = { false };
			world.getServer().runOnServer(server -> {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					serverSeesMod[0] = ClimbSync.hasMod(player);
				}
			});
			System.out.println("SPIDERS_NAME clientName=" + clientName + " serverHasMod=" + serverSeesMod[0]);
			if (clientName == null || clientName.contains("Dinnerbone") || !serverSeesMod[0]) {
				throw new AssertionError("A modded client got the flip name. Name: " + clientName
					+ ". The server sees the mod: " + serverSeesMod[0]);
			}
		} finally {
			strafing = false;
		}
	}
}
