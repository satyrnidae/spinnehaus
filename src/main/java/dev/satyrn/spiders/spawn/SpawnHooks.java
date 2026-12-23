// The spawn steps of a spider. The Mob hook and the CaveSpider hook both call them, because CaveSpider does not call
// super.
package dev.satyrn.spiders.spawn;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.SpidersMod;
import dev.satyrn.spiders.climb.ClimbPhysics;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.spider.Spider;
import org.jspecify.annotations.NonNull;

public final class SpawnHooks {
	private static final @NonNull Identifier RANDOM_SCALE_ID = SpidersMod.id("random_scale");

	private SpawnHooks() {
	}

	/** Marks a spawner spawn and gives a spider its random scale. */
	public static void apply(Mob mob, EntitySpawnReason reason) {
		if (mob instanceof Climber climber && EntitySpawnReason.isSpawner(Objects.requireNonNull(reason))) {
			climber.spiders$state().behavior.spawnerSpawned = true;
		}
		if (mob instanceof Spider spider) {
			if (reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.COMMAND) {
				// A player placed the spider. It may be near a wall. It must stick there, not fall.
				ClimbPhysics.snapToSurface(spider);
			}
			SpidersConfig.Scale range = SpidersConfig.scales.get(BuiltInRegistries.ENTITY_TYPE.getKey(spider.getType()).toString());
			AttributeInstance instance = spider.getAttribute(Attributes.SCALE);
			if (range != null && instance != null) {
				// A modifier keeps the base scale. The attribute saves the modifier with the spider.
				double scale = range.min + spider.getRandom().nextDouble() * (range.max - range.min);
				instance.addOrReplacePermanentModifier(new AttributeModifier(RANDOM_SCALE_ID, scale - 1.0,
					AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
		}
	}
}
