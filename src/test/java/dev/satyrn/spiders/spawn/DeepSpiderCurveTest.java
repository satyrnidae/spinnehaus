// Unit tests for the depth curves of the deep cave spider spawn rule.
package dev.satyrn.spiders.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DeepSpiderCurveTest {
	private static final int MIN_Y = -64;
	private static final int MAX_Y = -8;

	private static double chance(double base, double y, DeepSpiderCurve curve, boolean allowBelowMin) {
		return DeepSpiderCurve.chance(base, y, MIN_Y, MAX_Y, curve, allowBelowMin);
	}

	@Test
	void constantGivesBaseChanceInRange() {
		assertEquals(0.1, chance(0.1, -30, DeepSpiderCurve.CONSTANT, false), 1.0E-9);
		assertEquals(0.1, chance(0.1, MIN_Y, DeepSpiderCurve.CONSTANT, false), 1.0E-9);
		assertEquals(0.1, chance(0.1, MAX_Y, DeepSpiderCurve.CONSTANT, false), 1.0E-9);
	}

	@Test
	void noChanceAboveMaxY() {
		assertEquals(0.0, chance(0.5, MAX_Y + 1, DeepSpiderCurve.CONSTANT, false), 0.0);
		assertEquals(0.0, chance(0.5, 64, DeepSpiderCurve.LINEAR, true), 0.0);
	}

	@Test
	void noChanceBelowMinYUnlessAllowed() {
		assertEquals(0.0, chance(0.5, MIN_Y - 1, DeepSpiderCurve.LINEAR, false), 0.0);
		assertEquals(0.5, chance(0.5, MIN_Y - 10, DeepSpiderCurve.LINEAR, true), 1.0E-9);
	}

	@Test
	void linearRisesWithDepth() {
		double middle = (MIN_Y + MAX_Y) / 2.0;
		assertEquals(0.25, chance(0.5, middle, DeepSpiderCurve.LINEAR, false), 1.0E-9);
		assertEquals(0.5, chance(0.5, MIN_Y, DeepSpiderCurve.LINEAR, false), 1.0E-9);
		assertEquals(0.0, chance(0.5, MAX_Y, DeepSpiderCurve.LINEAR, false), 1.0E-9);
	}

	@Test
	void hyperbolicIsSlowerThanLinearAtFirst() {
		double middle = (MIN_Y + MAX_Y) / 2.0;
		assertEquals(0.125, chance(0.5, middle, DeepSpiderCurve.HYPERBOLIC, false), 1.0E-9);
		assertEquals(0.5, chance(0.5, MIN_Y, DeepSpiderCurve.HYPERBOLIC, false), 1.0E-9);
	}

	@Test
	void logarithmicIsFasterThanLinearAtFirst() {
		double shallow = MAX_Y - 10;
		assertTrue(chance(0.5, shallow, DeepSpiderCurve.LOGARITHMIC, false) > chance(0.5, shallow, DeepSpiderCurve.LINEAR, false));
		assertEquals(0.5, chance(0.5, MIN_Y, DeepSpiderCurve.LOGARITHMIC, false), 1.0E-9);
		assertEquals(0.0, chance(0.5, MAX_Y, DeepSpiderCurve.LOGARITHMIC, false), 1.0E-9);
	}

	@Test
	void zeroBaseChanceGivesZero() {
		assertEquals(0.0, chance(0.0, MIN_Y, DeepSpiderCurve.CONSTANT, false), 0.0);
	}

	@Test
	void parseIsCaseInsensitiveAndFallsBack() {
		assertEquals(DeepSpiderCurve.LINEAR, DeepSpiderCurve.parse("linear"));
		assertEquals(DeepSpiderCurve.CONSTANT, DeepSpiderCurve.parse("unknown"));
	}
}
