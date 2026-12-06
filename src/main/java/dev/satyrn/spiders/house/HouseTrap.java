// The trap of a spider house. A mob with its eyes in a web of an active house is slowed, held by Weaving and suffocated.
// The longer a mob stays in the web, the weaker it gets: Weakness rises every two seconds up to level III, and Mining
// Fatigue rises on the seconds between, up to level III. A mob that dies of this damage counts as a kill of the house.
// The kills give the spider a buff.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.SpidersConfig;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

public final class HouseTrap {
	/** The ticks between two steps of one effect: two seconds. */
	static final int STEP_TICKS = 40;
	/** The duration of Weakness and Mining Fatigue in ticks: three seconds. */
	static final int DEBUFF_TICKS = 60;
	/** The highest level of Weakness and Mining Fatigue. */
	static final int MAX_DEBUFF_LEVEL = 3;
	/** The ticks that each mob has stayed in a web, by level. A mob that leaves the web loses its count. */
	private static final Map<ServerLevel, Map<UUID, Held>> TRAPPED = new WeakHashMap<>();

	/** A mob in a web: the ticks that it stayed, and the owner of the house that holds it. */
	private record Held(int ticks, UUID owner) {
	}

	private HouseTrap() {
	}

	/** Runs the trap of each active house of the level. The caller runs this in each tick. */
	public static void tick(ServerLevel level) {
		HouseRegistry registry = HouseRegistry.get(level);
		// Members of a shared house have the same cells. The trap runs once for each set of cells.
		Set<List<BlockPos>> done = new HashSet<>();
		Map<UUID, Held> previous = TRAPPED.getOrDefault(level, Map.of());
		Map<UUID, Held> current = new HashMap<>();
		for (HouseRegistry.Entry entry : registry.entries()) {
			if (entry.abandonedAt() >= 0 || entry.cells().isEmpty() || !done.add(entry.cells())) {
				continue;
			}
			tickHouse(level, registry, entry.owner(), entry.cells(), previous, current);
		}
		TRAPPED.put(level, current);
	}

	/**
	 * Called when a living entity dies. If a spider of a house kills a mob that the house holds in its web, the kill counts
	 * for the house, as if the web had killed it.
	 */
	public static void creditKill(ServerLevel level, LivingEntity victim, net.minecraft.world.entity.Entity killer) {
		if (!(killer instanceof Spider)) {
			return;
		}
		Held held = TRAPPED.getOrDefault(level, Map.of()).get(victim.getUUID());
		HouseRegistry registry = HouseRegistry.get(level);
		if (held != null && registry.sharesHouse(held.owner(), killer.getUUID())) {
			registry.recordKill(held.owner());
		}
	}

	/** Returns the level of Weakness after the ticks in the web: 1 at the start, then one more every two seconds. */
	static int weaknessLevel(int ticks) {
		return Math.min(MAX_DEBUFF_LEVEL, ticks / STEP_TICKS + 1);
	}

	/** Returns the level of Mining Fatigue after the ticks in the web: 1 at one second, then one more every two seconds. */
	static int fatigueLevel(int ticks) {
		return Math.min(MAX_DEBUFF_LEVEL, (ticks + STEP_TICKS / 2) / STEP_TICKS);
	}

	/** Applies the trap to the mobs in the webs of one house. The owner gets the kills. */
	private static void tickHouse(ServerLevel level, HouseRegistry registry, UUID owner, List<BlockPos> cells,
		Map<UUID, Held> previous, Map<UUID, Held> current) {
		BlockPos first = cells.get(0);
		if (!level.hasChunkAt(first)) {
			return;
		}
		Set<BlockPos> set = new HashSet<>(cells);
		AABB area = null;
		for (BlockPos cell : cells) {
			AABB box = new AABB(cell);
			area = area == null ? box : area.minmax(box);
		}
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area.inflate(2.0))) {
			if (!isTrapped(level, set, victim)) {
				continue;
			}
			Held before = previous.get(victim.getUUID());
			int ticks = before == null ? 0 : before.ticks();
			current.put(victim.getUUID(), new Held(ticks + 1, owner));
			trap(level, registry, owner, victim, ticks);
		}
	}

	/** Returns true if the eyes of the entity are in a web of the house, and the trap may hurt the entity. */
	private static boolean isTrapped(ServerLevel level, Set<BlockPos> cells, LivingEntity entity) {
		if (!entity.isAlive() || entity instanceof Spider) {
			return false;
		}
		if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		BlockPos eyes = BlockPos.containing(entity.getEyePosition());
		return cells.contains(eyes) && level.getBlockState(eyes).is(Blocks.COBWEB);
	}

	/** Slows, holds and suffocates the victim. A kill counts for the house. */
	private static void trap(ServerLevel level, HouseRegistry registry, UUID owner, LivingEntity victim, int stayed) {
		int ticks = SpidersConfig.house.trapEffectTicks;
		victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 1));
		victim.addEffect(new MobEffectInstance(MobEffects.WEAVING, ticks, 0));
		// Weakness steps at the start of each two seconds. Mining Fatigue steps one second later.
		if (stayed % STEP_TICKS == 0) {
			victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, DEBUFF_TICKS, weaknessLevel(stayed) - 1));
		} else if (stayed % STEP_TICKS == STEP_TICKS / 2) {
			victim.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, DEBUFF_TICKS, fatigueLevel(stayed) - 1));
		}
		victim.hurtServer(level, level.damageSources().inWall(), SpidersConfig.house.trapDamage);
		if (victim.isDeadOrDying()) {
			registry.recordKill(owner);
		}
	}
}
