// Client game test for jump pathing, in 4 scenes, each in its own world: a flat gap, the face of a ledge that is too
// far to land on, a target in a slot between two walls, and an outcrop that the spider jumps down onto. Each scene
// checks the path preview and the end position. The flat scene also checks that the rendered model tilts up. A person
// reads the screenshots for the green arc.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.ClientClimbStore;
import dev.satyrn.spiders.client.ClimbRenderData;
import dev.satyrn.spiders.path.JumpModel;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

@SuppressWarnings("UnstableApiUsage")
public final class JumpClientTest implements FabricClientGameTest {
	private static final @NonNull AABB ARENA =new AABB(-40, 90, -40, 40, 130, 40);
	private static volatile boolean watching;
	private static volatile int maxJumpSteps;
	private static volatile int maxFaceJumpSteps;
	private static volatile float maxRenderPitch;
	private static volatile int headingFlips;
	private static Vector3f lastHeading;
	private static volatile double lastY;
	private static volatile double lastHealth;

	@Override
	public void runTest(@NonNull ClientGameTestContext context) {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			if (!watching || level == null) {
				return;
			}
			maxJumpSteps = Math.max(maxJumpSteps, PathSteps.jumps());
			maxFaceJumpSteps = Math.max(maxFaceJumpSteps, PathSteps.eastFaceJumps());
			for (Spider spider : level.getEntitiesOfClass(Spider.class, ARENA)) {
				ClimbRenderData data = ClientClimbStore.get(spider.getId(), 1.0F);
				if (data != null) {
					// The model front is at -Z in model space. On a floor, nose up gives a positive Y in the heading.
					Vector3f heading = data.rotation().transform(new Vector3f(0.0F, 0.0F, -1.0F));
					if (lastHeading != null && Math.toDegrees(Math.acos(Math.max(-1.0F, Math.min(1.0F, heading.dot(lastHeading))))) > 30.0) {
						headingFlips++;
					}
					lastHeading = heading;
					maxRenderPitch = Math.max(maxRenderPitch, (float) Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, heading.y)))));
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!watching) {
				return;
			}
			// The spider has no goals. The test paths it to its target, as the chase goal does.
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
				LivingEntity target = spider.getTarget();
				if (target != null && spider.getNavigation().isDone() && spider.distanceToSqr(target) > 2.25) {
					// A spider that is next to its target does not path again, as the attack goal does.
					spider.getNavigation().moveTo(target, 1.0);
				}
			}
		});
		// Each scene runs in its own new world.
		double flatX = scene(context, "flat", 9.5, 100, "fill 7 99 0 10 99 2 stone");
		if (maxJumpSteps < 1) {
			throw new AssertionError("Flat gap: the client received no path with a jump step");
		}
		if (flatX < 6.5) {
			throw new AssertionError("Flat gap: the spider did not cross, x is " + flatX);
		}
		if (maxRenderPitch < JumpModel.JUMP_PITCH / 2.0F) {
			throw new AssertionError("Flat gap: the rendered model did not tilt up, pitch " + maxRenderPitch);
		}

		// The ledge top is 5 cells away, too far to land on. The gap is 4 columns, 1 wider than the flat gap. The face
		// is in reach. The spider climbs up.
		double ledgeX = scene(context, "ledge", 10.5, 100, "fill 8 91 0 11 99 2 stone");
		System.out.println("SPIDERS_JUMP_LEDGE face " + maxFaceJumpSteps + " x " + ledgeX + " y " + lastY);
		if (maxFaceJumpSteps < 1) {
			throw new AssertionError("Ledge: the client received no path with a jump to the face");
		}
		if (ledgeX < 8.3 || lastY < 99.8) {
			throw new AssertionError("Ledge: the spider is not on the ledge top, x " + ledgeX + " y " + lastY);
		}

		// The far platform has a wall below its edge, and an outcrop at the bottom of the wall that sticks out toward
		// the spider, 3 blocks below the spider floor. The face is too far. The outcrop is in reach. A spider takes no
		// fall damage, so it jumps onto the outcrop and leaves the platform.
		double outcropX = scene(context, "outcrop", 13.5, 100, "fill 12 99 0 15 99 2 stone", "fill 12 97 0 12 98 2 stone",
			"fill 7 96 0 12 96 2 stone", "fill 7 91 0 7 95 2 stone");
		System.out.println("SPIDERS_JUMP_OUTCROP jumps " + maxJumpSteps + " x " + outcropX + " health " + lastHealth);
		if (maxJumpSteps < 1) {
			throw new AssertionError("Outcrop: the client received no path with a jump");
		}
		if (headingFlips > 3) {
			throw new AssertionError("Outcrop: the spider spun at the end of its travel, " + headingFlips + " heading flips");
		}
		if (outcropX <= 4.5 || lastHealth < 16.0) {
			throw new AssertionError("Outcrop: the spider stayed on the platform or took damage, x " + outcropX + " health " + lastHealth);
		}

		// The target is in the 1 block slot between a wall at x 7 and a stub at x 5. The stub is in the arc, so the
		// path has no jump to the face. The spider is wider than the slot and may turn in place there. That is
		// accepted.
		double slotX = scene(context, "slot", 6.5, 97, "fill 7 91 0 7 103 2 stone", "fill 5 96 0 5 101 2 stone");
		System.out.println("SPIDERS_JUMP_SLOT face " + maxFaceJumpSteps + " x " + slotX + " flips " + headingFlips + " health " + lastHealth);
		if (maxFaceJumpSteps > 0) {
			throw new AssertionError("Slot: the client received a path with a jump to the face");
		}
		if (lastHealth < 16.0) {
			throw new AssertionError("Slot: the spider took damage, health " + lastHealth);
		}
		// The spin in the slot is accepted. The spider cannot tell which of 2 adjacent wall faces it climbs.

	}

	/**
	 * Runs one scene in a new world: the start platform at x 0..3, the extra blocks, and a spider with a pig as target.
	 * It lets the scene run, takes screenshots, and returns the final x of the spider. The final y and health are in
	 * the fields.
	 */
	private double scene(ClientGameTestContext context, String name, double pigX, double pigY, String... fills) {
		double[] result = new double[3];
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("fill -2 80 -4 18 112 6 air");
			// A barrier floor under the scene keeps the search small and a spider cannot land on it.
			world.getServer().runCommand("fill -2 88 -4 18 88 6 barrier");
			world.getServer().runCommand("fill 0 99 0 3 99 2 stone");
			for (String fill : fills) {
				world.getServer().runCommand(Objects.requireNonNull(fill));
			}
			world.getServer().runCommand("summon spider 0.5 100 1.5");
			world.getServer().runOnServer(server -> TestSpiders.strip(server, ARENA));
			world.getServer().runOnServer(server -> {
				Spider spider =
					Objects.requireNonNull(server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst());
				Pig pig = Objects.requireNonNull(EntityTypes.PIG.create(server.overworld(), EntitySpawnReason.COMMAND));
				pig.setPos(pigX, pigY, 1.5);
				pig.setNoAi(true);
				pig.setNoGravity(true);
				server.overworld().addFreshEntity(pig);
				spider.setTarget(pig);
			});
			world.getServer().runCommand("tp @a 5 106 -6 0 35");
			context.runOnClient(client -> {
				if (!client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
					client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
				}
			});
			maxJumpSteps = 0;
			maxFaceJumpSteps = 0;
			maxRenderPitch = 0.0F;
			headingFlips = 0;
			lastHeading = null;
			watching = true;
			context.waitTicks(10);
			context.takeScreenshot("jump_" + name + "_1_path");
			context.waitTicks(90);
			context.takeScreenshot("jump_" + name + "_2_after");
			watching = false;
			world.getServer().runOnServer(server -> {
				Spider spider =
					Objects.requireNonNull(server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst());
				result[0] = spider.getX();
				result[1] = spider.getY();
				result[2] = spider.getHealth();
			});
		}
		System.out.println("SPIDERS_JUMP_SCENE " + name + " headingFlips " + headingFlips + " x " + result[0] + " y " + result[1]);
		lastY = result[1];
		lastHealth = result[2];
		return result[0];
	}
}
