// Shared helpers of the client game tests: world setup, hooks on each tick, and the rendered heading.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.ClimbRenderData;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import org.jspecify.annotations.NonNull;

@SuppressWarnings("UnstableApiUsage")
final class ClientScenes {
	/** The scan box of the scenes that stay near the origin. */
	static final @NonNull AABB ARENA = new AABB(-40, 90, -40, 40, 130, 40);

	private ClientScenes() {
	}

	static void run(TestSingleplayerContext world, String... commands) {
		for (String command : commands) {
			world.getServer().runCommand(Objects.requireNonNull(command));
		}
	}

	/** Creates a world and runs the commands in it. The caller closes the world. */
	static TestSingleplayerContext newWorld(ClientGameTestContext context, String... commands) {
		TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create();
		run(world, commands);
		return world;
	}

	/**
	 * Creates a world at noon with a spectator player and no natural spawns, then runs the commands. A spider does not
	 * target a spectator. The caller closes the world.
	 */
	static TestSingleplayerContext spectatorWorld(ClientGameTestContext context, String... commands) {
		TestSingleplayerContext world =
			newWorld(context, "gamemode spectator @a", "time set noon", "gamerule spawn_mobs false");
		run(world, commands);
		return world;
	}

	/** Returns the first spider in the arena. */
	static Spider spider(MinecraftServer server) {
		return Objects.requireNonNull(server.overworld().getEntitiesOfClass(Spider.class, ARENA).getFirst());
	}

	/** Summons a spider, removes its goals and riders, and then runs the setup on it. */
	static void summonSpider(TestSingleplayerContext world, String position, Consumer<Spider> setup) {
		run(world, "summon spider " + position);
		world.getServer().runOnServer(server -> {
			TestSpiders.strip(server, ARENA);
			setup.accept(spider(server));
		});
	}

	/** Adds a pig that does not move by itself and makes it the target of the spider. Call it on the server thread. */
	static Pig addPigTarget(Spider spider, double x, double y, double z) {
		ServerLevel level = (ServerLevel) spider.level();
		Pig pig = Objects.requireNonNull(EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND));
		pig.setPos(x, y, z);
		pig.setNoAi(true);
		level.addFreshEntity(pig);
		spider.setTarget(pig);
		return pig;
	}

	static void showHitboxes(ClientGameTestContext context) {
		context.runOnClient(client -> {
			if (!client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
				client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
			}
		});
	}

	/** On each server tick while the test navigates, sends each spider without a path to the point. */
	static void navigateWhile(BooleanSupplier navigating, double x, double y, double z) {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!navigating.getAsBoolean()) {
				return;
			}
			for (Spider spider : server.overworld().getEntitiesOfClass(Spider.class, ARENA)) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(x, y, z, 1.0);
				}
			}
		});
	}

	/** Runs the action on each client tick for each spider in the arena, while the test watches. */
	static void watchClientSpiders(BooleanSupplier watching, Consumer<Spider> action) {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			if (!watching.getAsBoolean() || level == null) {
				return;
			}
			for (Spider spider : level.getEntitiesOfClass(Spider.class, ARENA)) {
				action.accept(spider);
			}
		});
	}

	/** Returns the direction of a Z axis of the drawn model. The model front is at -Z. */
	static Vector3f modelAxis(ClimbRenderData data, float z) {
		return data.rotation().transform(new Vector3f(0.0F, 0.0F, z));
	}

	/** Returns the angle between two directions, in degrees. */
	static float angle(Vector3f a, Vector3f b) {
		return (float) Math.toDegrees(Math.acos(Math.min(1.0F, Math.max(-1.0F, a.dot(Objects.requireNonNull(b))))));
	}
}
