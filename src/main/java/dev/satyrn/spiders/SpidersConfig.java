// Mod options. The file config/spiders.json holds them. The mod reads it once at start, on a server and on a client.
package dev.satyrn.spiders;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.satyrn.spiders.spawn.DeepSpiderCurve;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SpidersConfig {
	/** If true, a spider does not cling to walls where rain falls. */
	public static boolean preventClimbingInRain = true;

	/** The options of the deep cave spider spawn rule. */
	public static final class DeepCaveSpiders {
		/** If true, a natural spider spawn can become a cave spider. */
		public boolean enabled = true;
		/** The lowest Y at which the rule applies. */
		public int minY = -64;
		/** The highest Y at which the rule applies. */
		public int maxY = -8;
		/** If true, a spawn below minY uses the full chance. */
		public boolean allowBelowMinY = false;
		/** The curve name: CONSTANT, LINEAR, HYPERBOLIC or LOGARITHMIC. */
		public String curve = "LINEAR";
		/** The chance at the deepest point, for each difficulty. */
		public double easyChance = 0.05;
		public double normalChance = 0.1;
		public double hardChance = 0.5;
		/** The dimensions where the rule applies. */
		public List<String> dimensions = List.of("minecraft:overworld");
		/** The biomes where the rule applies. An empty list means all biomes. */
		public List<String> biomes = List.of();
	}

	/** The options of the deep cave spider spawn rule. */
	public static DeepCaveSpiders deepCaveSpiders = new DeepCaveSpiders();

	/** The options of the web throw. */
	public static final class WebThrow {
		/** If true, a spider may throw a web. */
		public boolean enabled = true;
		/** The largest distance of a throw, in blocks. */
		public double range = 16.0;
		/** A spider does not throw at a target that is closer than this, in blocks. */
		public double minRange = 5.0;
		/** A target at this distance or farther may draw a throw by chance, in blocks. */
		public double farDistance = 8.0;
		/** The chance of a throw in each check while the target is far. A check runs about every 2 ticks. */
		public double farChance = 0.01;
		/** The time in ticks between two throws of one spider. */
		public int cooldownTicks = 100;
		/** The time in ticks after which a thrown web decays. */
		public int decayTicks = 300;
		/** The duration in ticks of Weaving and Slowness, for each difficulty. */
		public int easyEffectTicks = 60;
		public int normalEffectTicks = 100;
		public int hardEffectTicks = 160;
	}

	/** The options of the web throw. */
	public static WebThrow webThrow = new WebThrow();

	/** The options of the idle webs and the house of a spider. */
	public static final class House {
		/** If true, a spider builds a house. */
		public boolean enabled = true;
		/** The chance of a web in each check of a resting spider. A check runs about every 2 ticks. */
		public double idleChance = 0.002;
		/** The largest number of cells in a house. */
		public int maxCells = 12;
		/** A spider that is farther than this from its house returns to it, in blocks. */
		public double restDistance = 4.0;
		/** A spider with a house runs home when its health is at or below this part of its maximum. */
		public double fleeHealth = 0.5;
		/** A spider that left its house runs home again only at or below this part of its maximum health. */
		public double emboldenedFleeHealth = 0.25;
		/**
		 * The duration of Strength I and Resistance I of a bold spider in ticks, by difficulty. The effect refreshes
		 * every second.
		 */
		public int easyBoldTicks = 100;
		public int normalBoldTicks = 200;
		public int hardBoldTicks = 400;
		/**
		 * The duration of the Regeneration effect of a spider at its house, in ticks. The effect refreshes every
		 * second.
		 */
		public int regenTicks = 60;
		/**
		 * The chance of a walk away from the house in each check of a resting spider. A check runs about every 2
		 * ticks.
		 */
		public double wanderChance = 0.001;
		/** The shortest and the longest distance of a walk from the house, in blocks. */
		public int wanderMinDistance = 8;
		public int wanderMaxDistance = 20;
		/** A spider builds no web within this distance of a house of another spider, in blocks. */
		public double exclusionRadius = 8.0;
		/** A spider with a house runs one in this many despawn checks. A higher value means a slower despawn. */
		public int despawnSlowdown = 4;
		/** A spider without a house claims an abandoned house with a cell within this distance, in blocks. */
		public double claimRadius = 16.0;
		/** An abandoned house that nobody claims is deleted this many ticks after the abandonment. */
		public int abandonedTicks = 24000;
		/** The shortest time in ticks that a spider rests at its house after a return. */
		public int restMinTicks = 200;
		/** The longest time in ticks that a spider rests at its house after a return. */
		public int restMaxTicks = 1200;
		/** The pace of a spider that walks away from its house, as a part of its movement speed. */
		public double wanderSpeed = 0.5;
		/** The pace of a spider that walks back to its house, as a part of its movement speed. */
		public double returnSpeed = 0.6;
		/** A walk away from the house has one to this many spikes. A random walk fills the time between two spikes. */
		public int wanderSpikes = 3;
		/** The longest random walk between two spikes, in ticks. */
		public int wanderWalkTicks = 120;
		/** The longest time that a spider waits at the end of a walk, in ticks. */
		public int wanderLingerTicks = 300;
		/**
		 * A spider at its house leaves early to fight a webbed target when its health is at or above this part of its
		 * maximum.
		 */
		public double webbedLeaveHealth = 0.75;
		/**
		 * The half sizes of the ovoid of the house, in cells: along the wall, out from the wall, and down from the
		 * ceiling.
		 */
		public int along = 3;
		public int out = 3;
		public int down = 2;
		/**
		 * The suffocation damage that the trap deals to a mob in a house web. The trap deals it in each tick, but the
		 * damage cooldown of vanilla lets about one hit in 10 ticks through. */
		public float trapDamage = 1.0F;
		/**
		 * The duration in ticks of Slowness II and Weaving on a mob in a house web. The trap refreshes it in each
		 * tick.
		 */
		public int trapEffectTicks = 40;
		/** The ticks of Strength and Resistance per mob that the house killed, after the spider is attacked. */
		public int buffTicksPerKill = 300;
		/** Same as above for a social spider. */
		public int socialBuffTicksPerKill = 100;
	}

	/** The options of the idle webs and the house of a spider. */
	public static House house = new House();

	/** The options of the pounce. */
	public static final class Pounce {
		/** If true, a spider may leap at its target from any surface. */
		public boolean enabled = true;
		/** The largest distance of a pounce, in blocks. */
		public double range = 16.0;
		/** The largest launch speed of a pounce, in blocks per tick. */
		public double maxSpeed = 1.2;
		/** The time in ticks that a spider waits for its web to land before it leaps. */
		public int webWaitTicks = 10;
	}

	/** The options of the pounce. */
	public static Pounce pounce = new Pounce();

	/** The random scale of an entity type at spawn. */
	public static final class Scale {
		/** The shortest scale, as a multiple of the normal size. */
		public double min = 0.75;
		/** The longest scale, as a multiple of the normal size. */
		public double max = 1.25;

		public Scale() {
		}

		public Scale(double min, double max) {
			this.min = min;
			this.max = max;
		}
	}

	/** The random scales at spawn, by entity type id. An entity type without an entry keeps its normal size. */
	public static Map<String, Scale> scales = defaultScales();

	private static Map<String, Scale> defaultScales() {
		Map<String, Scale> map = new LinkedHashMap<>();
		map.put("minecraft:spider", new Scale(0.75, 1.25));
		map.put("minecraft:cave_spider", new Scale(0.75, 1.1));
		return map;
	}

	private static final Logger LOGGER = LoggerFactory.getLogger("spiders");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private SpidersConfig() {
	}

	private static final class Data {
		boolean preventClimbingInRain = true;
		DeepCaveSpiders deepCaveSpiders = new DeepCaveSpiders();
		WebThrow webThrow = new WebThrow();
		House house = new House();
		Pounce pounce = new Pounce();
		Map<String, Scale> scales = defaultScales();
	}

	/**
	 * Reads the options text into the fields. A missing key keeps its default. Returns the text of all current options,
	 * so a file from an older version gets the new keys.
	 */
	static String merge(String json) {
		@Nullable Data data = json == null ? null : GSON.fromJson(json, Data.class);
		if (data != null) {
			preventClimbingInRain = data.preventClimbingInRain;
			if (data.deepCaveSpiders != null) {
				deepCaveSpiders = checked(data.deepCaveSpiders);
			}
			if (data.webThrow != null) {
				webThrow = checked(data.webThrow, new WebThrow());
			}
			if (data.house != null) {
				house = checked(data.house, new House());
			}
			if (data.pounce != null) {
				pounce = checked(data.pounce, new Pounce());
			}
			if (data.scales != null) {
				// An entry in the file replaces the default of its id. The defaults of the other ids stay.
				Map<String, Scale> merged = defaultScales();
				data.scales.forEach((id, scale) -> {
					if (scale != null && scale.min > 0 && scale.max >= scale.min) {
						merged.put(id, scale);
					} else {
						LOGGER.warn("spiders.json: bad scale for {}, ignored", id);
					}
				});
				scales = merged;
			}
		}
		Data all = new Data();
		all.preventClimbingInRain = preventClimbingInRain;
		all.deepCaveSpiders = deepCaveSpiders;
		all.webThrow = webThrow;
		all.house = house;
		all.pounce = pounce;
		all.scales = scales;
		return GSON.toJson(all);
	}

	/** A null value in the file replaces the default, so put the default back. */
	private static DeepCaveSpiders checked(DeepCaveSpiders rule) {
		DeepCaveSpiders defaults = new DeepCaveSpiders();
		if (rule.dimensions == null) {
			rule.dimensions = defaults.dimensions;
		}
		if (rule.biomes == null) {
			rule.biomes = defaults.biomes;
		}
		if (rule.curve == null) {
			rule.curve = defaults.curve;
		} else if (!DeepSpiderCurve.isKnown(rule.curve)) {
			LOGGER.warn("spiders.json: unknown curve {}, the default applies", rule.curve);
			rule.curve = defaults.curve;
		}
		rule.easyChance = checked("easyChance", rule.easyChance, defaults.easyChance);
		rule.normalChance = checked("normalChance", rule.normalChance, defaults.normalChance);
		rule.hardChance = checked("hardChance", rule.hardChance, defaults.hardChance);
		return rule;
	}

	private static double checked(String name, double value, double fallback) {
		if (value >= 0) {
			return value;
		}
		LOGGER.warn("spiders.json: {} is negative, the default applies", name);
		return fallback;
	}

	/** Puts the default back for each negative number of a section. No option of these sections may be negative. */
	private static <T extends @NonNull Object> T checked(T section, T defaults) {
		for (Field field : section.getClass().getFields()) {
			try {
				if (field.get(section) instanceof Number value && !(value.doubleValue() >= 0)) {
					LOGGER.warn("spiders.json: {} is negative, the default applies", field.getName());
					field.set(section, field.get(defaults));
				}
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
			}
		}
		return section;
	}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("spiders.json");
		String text;
		String merged;
		try {
			text = Files.exists(file) ? Files.readString(file) : null;
			merged = merge(text);
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Cannot read {}. The defaults apply.", file, e);
			return;
		}
		if (merged.equals(text)) {
			return;
		}
		try {
			Files.writeString(file, merged);
		} catch (IOException e) {
			LOGGER.warn("Cannot write {}. The options from the file stay in effect.", file, e);
		}
	}
}
