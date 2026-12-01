// Duck interface on a climbing mob. It gives access to the climb state and the rules.
package dev.satyrn.spiders;

import dev.satyrn.spiders.climb.ClimbRules;
import dev.satyrn.spiders.climb.ClimbState;

public interface Climber {
	ClimbState spiders$state();

	default ClimbRules spiders$rules() {
		return ClimbRules.SPIDER;
	}

	/** True if the spider hangs on a ceiling. */
	default boolean spiders$isOnCeiling() {
		return this.spiders$state().isOnCeiling();
	}
}
