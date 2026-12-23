// Deep cave spider spawn rule. A natural spider spawn can become a cave spider. The chance grows with depth.
// Spawner spawns, jockeys and commands do not pass through this rule.
package dev.satyrn.spiders.spawn;

import dev.satyrn.spiders.Difficulties;
import dev.satyrn.spiders.SpidersConfig;
import java.util.Objects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

public final class DeepSpiders {
	private DeepSpiders() {
	}

	/** Returns the chance that a spider spawn at a height in a level becomes a cave spider. */
	public static double chance(ServerLevel level, double y, String biome) {
		return chance(SpidersConfig.deepCaveSpiders, level, y, biome);
	}

	private static double chance(SpidersConfig.DeepCaveSpiders options, ServerLevel level, double y, String biome) {
		if (!options.enabled || !options.dimensions.contains(level.dimension().identifier().toString())
			|| !options.biomes.isEmpty() && !options.biomes.contains(biome)) {
			return 0.0;
		}
		Difficulty difficulty = level.getDifficulty();
		double base = difficulty == Difficulty.PEACEFUL ? 0.0
			: Difficulties.pick(difficulty, options.easyChance, options.normalChance, options.hardChance);
		return DeepSpiderCurve.chance(base, y, options.minY, options.maxY, DeepSpiderCurve.parse(options.curve),
			options.allowBelowMinY);
	}

	/**
	 * Returns the mob for a natural spawn. If the mob is a spider and the roll passes, the result is a new cave spider
	 * at the same place with the same rotation. Otherwise the result is the mob.
	 */
	public static Mob maybeReplace(ServerLevel level, Mob mob, RandomSource random) {
		return maybeReplace(SpidersConfig.deepCaveSpiders, level, mob, random);
	}

	/** Same, with a given rule. */
	public static Mob maybeReplace(SpidersConfig.DeepCaveSpiders rule, ServerLevel level, Mob mob, RandomSource random) {
		if (mob.getType() != EntityTypes.SPIDER) {
			return mob;
		}
		String biome = Objects.requireNonNull(
			level.getBiome(mob.blockPosition()).unwrapKey().map(key -> key.identifier().toString()).orElse(""));
		double chance = chance(rule, level, mob.getY(), biome);
		if (chance <= 0.0 || random.nextDouble() >= chance) {
			return mob;
		}
		Mob replacement = EntityTypes.CAVE_SPIDER.create(level, EntitySpawnReason.NATURAL);
		if (replacement == null) {
			return mob;
		}
		replacement.snapTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot());
		mob.discard();
		return replacement;
	}
}
