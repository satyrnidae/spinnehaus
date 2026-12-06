// Tests the debuff levels of a mob that stays in a house web.
package dev.satyrn.spiders.house;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HouseTrapLevelTest {
	@Test
	void weaknessRisesEveryTwoSecondsToThree() {
		assertEquals(1, HouseTrap.weaknessLevel(0));
		assertEquals(1, HouseTrap.weaknessLevel(39));
		assertEquals(2, HouseTrap.weaknessLevel(40));
		assertEquals(3, HouseTrap.weaknessLevel(80));
		assertEquals(3, HouseTrap.weaknessLevel(400));
	}

	@Test
	void fatigueRisesOneSecondLaterToThree() {
		assertEquals(1, HouseTrap.fatigueLevel(20));
		assertEquals(1, HouseTrap.fatigueLevel(59));
		assertEquals(2, HouseTrap.fatigueLevel(60));
		assertEquals(3, HouseTrap.fatigueLevel(100));
		assertEquals(3, HouseTrap.fatigueLevel(400));
	}
}
