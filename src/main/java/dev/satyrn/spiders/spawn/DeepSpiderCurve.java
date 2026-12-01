// Depth curves of the deep cave spider spawn rule. A curve scales the base spawn chance by the depth of the spawn.
// Based on the plugin Deep Cave Spiders (same author).
package dev.satyrn.spiders.spawn;

import java.util.Locale;

public enum DeepSpiderCurve {
	/** The same chance at each depth. */
	CONSTANT,
	/** The chance grows at a constant rate with depth. */
	LINEAR,
	/** The chance grows slowly at first, then faster. */
	HYPERBOLIC,
	/** The chance grows fast at first, then slower. */
	LOGARITHMIC;

	/** Returns the curve for a name, or CONSTANT if the name is not known. */
	public static DeepSpiderCurve parse(String name) {
		if (name != null) {
			try {
				return valueOf(name.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				// Use the default below.
			}
		}
		return CONSTANT;
	}

	/**
	 * Returns the chance that a spawn at a height becomes a cave spider. The chance is 0 above maxY. It is 0 below minY,
	 * unless allowBelowMin is true. Then it is the full base chance. The result is never more than the base chance.
	 */
	public static double chance(double base, double y, int minY, int maxY, DeepSpiderCurve curve, boolean allowBelowMin) {
		if (base <= 0.0 || y > maxY || y < minY && !allowBelowMin) {
			return 0.0;
		}
		double range = Math.max(1, maxY - minY);
		double depth = maxY - y;
		double scale = switch (curve) {
			case CONSTANT -> 1.0;
			case LINEAR -> depth / range;
			case HYPERBOLIC -> Math.pow(depth / range, 2.0);
			case LOGARITHMIC -> depth <= 1.0 || range <= 1.0 ? 0.0 : Math.log(depth) / Math.log(range);
		};
		return base * Math.max(0.0, Math.min(1.0, scale));
	}
}
