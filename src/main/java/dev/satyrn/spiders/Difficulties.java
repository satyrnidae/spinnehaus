// Picks a value by the difficulty of the world.
package dev.satyrn.spiders;

import net.minecraft.world.Difficulty;

public final class Difficulties {
	private Difficulties() {
	}

	/** Returns the value for the difficulty. A peaceful world uses the easy value. */
	public static double pick(Difficulty difficulty, double easy, double normal, double hard) {
		return switch (difficulty) {
			case PEACEFUL, EASY -> easy;
			case NORMAL -> normal;
			case HARD -> hard;
		};
	}
}
