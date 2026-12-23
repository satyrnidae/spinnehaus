// Duck interface on a climbing mob. It gives access to the climb state and the rules.
package dev.satyrn.spiders;

import dev.satyrn.spiders.climb.ClimbRules;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.web.SpiderWebs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.monster.spider.Spider;

public interface Climber {
	ClimbState spiders$state();

	/** The brain of the spider. It holds the memory of the house. */
	Brain<Spider> spiders$brain();

	/** Returns the climb state of an entity that is a climber. */
	static ClimbState stateOf(Entity climber) {
		return ((Climber) climber).spiders$state();
	}

	void spiders$setBrain(Brain<Spider> brain);

	default ClimbRules spiders$rules() {
		return ClimbRules.SPIDER;
	}

	/** The navigation cannot get closer to the target. The mob throws a web at it, then gives it up. */
	default void spiders$giveUp(Mob self, Entity target) {
		if (target instanceof LivingEntity living) {
			SpiderWebs.tryThrow(self, living);
		}
		self.setTarget(null);
	}

	/** True if the spider hangs on a ceiling. */
	default boolean spiders$isOnCeiling() {
		return this.spiders$state().isOnCeiling();
	}
}
