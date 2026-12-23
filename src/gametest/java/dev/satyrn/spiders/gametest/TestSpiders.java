// Helper for the client game tests. It makes a summoned spider a plain spider that only the test controls.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.SpidersMod;
import dev.satyrn.spiders.mixin.MobAccessor;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;

final class TestSpiders {
	private TestSpiders() {
	}

	/**
	 * Removes the goals of each spider in the area and discards its riders. A summoned spider can get a skeleton
	 * rider, which would control the path. The method also discards each other mob in the area, such as a natural
	 * spawn.
	 */
	static void strip(MinecraftServer server, @NonNull AABB area) {
		for (Mob mob : server.overworld().getEntitiesOfClass(Mob.class, area)) {
			if (!(mob instanceof Spider spider)) {
				if (mob.getVehicle() == null || !(mob.getVehicle() instanceof Spider)) {
					mob.discard();
				}
				continue;
			}
			for (Entity passenger : spider.getPassengers()) {
				passenger.discard();
			}
			spider.ejectPassengers();
			MobAccessor accessor = (MobAccessor) spider;
			accessor.spiders$goalSelector().removeAllGoals(goal -> true);
			accessor.spiders$targetSelector().removeAllGoals(goal -> true);
			resetScale(spider);
		}
	}

	/** Removes the random spawn scale, so that the path of the spider does not change between runs. */
	static void resetScale(Spider spider) {
		AttributeInstance scale = spider.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.removeModifier(Objects.requireNonNull(SpidersMod.id("random_scale")));
			spider.refreshDimensions();
		}
	}
}
