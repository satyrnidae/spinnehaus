// Duck interface on a climbing mob. It gives access to the climb state and the rules.
package dev.satyrn.spiders;

import dev.satyrn.spiders.climb.ClimbRules;
import dev.satyrn.spiders.climb.ClimbState;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.monster.spider.Spider;

public interface Climber {
	ClimbState spiders$state();

	/** The brain of the spider. It holds the memory of the house. */
	Brain<Spider> spiders$brain();

	void spiders$setBrain(Brain<Spider> brain);

	default ClimbRules spiders$rules() {
		return ClimbRules.SPIDER;
	}

	/** True if the spider hangs on a ceiling. */
	default boolean spiders$isOnCeiling() {
		return this.spiders$state().isOnCeiling();
	}
}
