// Tests the buff levels that a house earns from the mobs that its webs kill.
package dev.satyrn.spiders.house;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HouseBuffTest {
	/** The first, third and fifth kill raise Strength. The levels are 0 to 3. */
	@Test
	void strengthRisesOnOddKills() {
		int[] expected = {0, 1, 1, 2, 2, 3, 3, 3, 3};
		for (int kills = 0; kills < expected.length; kills++) {
			assertEquals(expected[kills], HouseBuff.strength(kills, false), "Strength at " + kills + " kills");
		}
	}

	/** The second, fourth and sixth kill raise Resistance. The levels are 0 to 3. */
	@Test
	void resistanceRisesOnEvenKills() {
		int[] expected = {0, 0, 1, 1, 2, 2, 3, 3, 3};
		for (int kills = 0; kills < expected.length; kills++) {
			assertEquals(expected[kills], HouseBuff.resistance(kills, false), "Resistance at " + kills + " kills");
		}
	}

	/** A social spider gets no level past the first. */
	@Test
	void socialLevelsStopAtOne() {
		for (int kills = 0; kills <= 8; kills++) {
			assertEquals(Math.min(1, HouseBuff.strength(kills, false)), HouseBuff.strength(kills, true));
			assertEquals(Math.min(1, HouseBuff.resistance(kills, false)), HouseBuff.resistance(kills, true));
		}
	}

	/** A kill past the sixth gives no benefit, so the count stops at 6. */
	@Test
	void killCountStopsAtSix() {
		assertEquals(6, HouseBuff.cap(9));
		assertEquals(4, HouseBuff.cap(4));
		assertEquals(0, HouseBuff.cap(-1));
	}
}
