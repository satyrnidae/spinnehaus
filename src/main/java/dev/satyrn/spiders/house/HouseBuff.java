// The buff levels that a house earns from the mobs that its webs kill. This class has no game dependency.
package dev.satyrn.spiders.house;

public final class HouseBuff {
	/** The largest kill count that gives a benefit. Later kills give nothing. */
	public static final int MAX_KILLS = 6;

	private HouseBuff() {
	}

	/** Returns the kill count limited to 0 through 6. */
	public static int cap(int kills) {
		return Math.max(0, Math.min(MAX_KILLS, kills));
	}

	/** Returns the Strength level from 0 to 3. The first, third and fifth kill each add one level. */
	public static int strength(int kills, boolean social) {
		int k = cap(kills);
		int level = (k >= 1 ? 1 : 0) + (k >= 3 ? 1 : 0) + (k >= 5 ? 1 : 0);
		return social ? Math.min(1, level) : level;
	}

	/** Returns the Resistance level from 0 to 3. The second, fourth and sixth kill each add one level. */
	public static int resistance(int kills, boolean social) {
		int k = cap(kills);
		int level = (k >= 2 ? 1 : 0) + (k >= 4 ? 1 : 0) + (k >= 6 ? 1 : 0);
		return social ? Math.min(1, level) : level;
	}
}
