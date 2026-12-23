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

	/** Returns true if the name is the name of a curve. */
	public static boolean isKnown(String name) {
		for (DeepSpiderCurve curve : values()) {
			if (name != null && curve.name().equalsIgnoreCase(name.trim())) {
				return true;
			}
		}
		return false;
	}

	/** Returns the curve for a name, or LINEAR, the default, if the name is not known. */
	public static DeepSpiderCurve parse(String name) {
		return isKnown(name) ? valueOf(name.trim().toUpperCase(Locale.ROOT)) : LINEAR;
	}

	/**
	 * Returns the chance that a spawn at a height becomes a cave spider. The chance is 0 above maxY. It is 0 below
	 * minY, unless allowBelowMin is true. Then it is the full base chance. The result is never more than the base
	 * chance.
	 */
	public static double chance(double base, double y, int minY, int maxY, DeepSpiderCurve curve, boolean allowBelowMin) {
		if (base <= 0.0 || y > maxY || y < minY && !allowBelowMin) {
			return 0.0;
		}
		double scale = curve.scale(maxY - y, Math.max(1, maxY - minY));
		return base * Math.max(0.0, Math.min(1.0, scale));
	}

	/** Returns the part of the base chance at the depth below maxY, before the limit to 0 and 1. */
	private double scale(double depth, double range) {
		return switch (this) {
			case CONSTANT -> 1.0;
			case LINEAR -> depth / range;
			case HYPERBOLIC -> Math.pow(depth / range, 2.0);
			case LOGARITHMIC -> depth <= 1.0 || range <= 1.0 ? 0.0 : Math.log(depth) / Math.log(range);
		};
	}
}
