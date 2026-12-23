// The house of a spider: the cobwebs that it built. The cells are a memory of the brain of the spider, as for allays.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.Difficulties;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.SpidersMod;
import dev.satyrn.spiders.SpidersTags;
import dev.satyrn.spiders.climb.ClimbState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public final class SpiderHouse {
	/** The memory of the house cells. The brain saves it in the vanilla format. */
	public static final @NonNull MemoryModuleType<List<BlockPos>> HOUSE =
		new MemoryModuleType<>(Objects.requireNonNull(Optional.of(BlockPos.CODEC.listOf())));

	/** The distance from the center of the body to the face, in blocks. */
	private static final double FACE_DISTANCE = 0.45;
	/** The distance from a broken web in which a spider notices it, in blocks. */
	private static final double SEARCH_RADIUS = 32.0;

	/** The tag of the brain. Vanilla mobs with a brain, such as allays and villagers, use the same tag. */
	private static final String BRAIN_KEY = "Brain";
	/** The tag that an earlier version of the mod used. The load method still reads it. */
	private static final String OLD_BRAIN_KEY = "SpidersBrain";
	private static final String SPAWNER_KEY = "SpidersSpawner";

	/** The brain of a spider. It has the house memory and no sensors or behaviors. */
	@SuppressWarnings("deprecation")
	private static final Brain.Provider<Spider> PROVIDER = Brain.<Spider>provider(
		Objects.requireNonNull(List.of(HOUSE)), Objects.requireNonNull(List.of()),
		body -> Objects.requireNonNull(List.of()));

	private SpiderHouse() {
	}

	public static void register() {
		Registry.<MemoryModuleType<?>, MemoryModuleType<List<BlockPos>>>register(BuiltInRegistries.MEMORY_MODULE_TYPE,
			SpidersMod.id("house"), HOUSE);
	}

	public static Brain<Spider> newBrain(Spider spider, Brain.Packed packed) {
		return PROVIDER.makeBrain(spider, Objects.requireNonNull(packed));
	}

	private static Brain<Spider> brain(Spider spider) {
		return ((Climber) spider).spiders$brain();
	}

	/** Returns the cells of the house. */
	public static List<BlockPos> cells(Spider spider) {
		return brain(spider).getMemory(HOUSE).orElse(List.of());
	}

	private static void setCells(Spider spider, List<BlockPos> cells) {
		brain(spider).setMemory(HOUSE, List.copyOf(cells));
		syncRegistry(spider, cells);
	}

	/**
	 * Copies the cells of the house to the registry of the world. The loaded members of a shared house get the same
	 * cells. A member that is not loaded takes them from the registry when it loads.
	 */
	private static void syncRegistry(Spider spider, List<BlockPos> cells) {
		if (spider.level() instanceof ServerLevel level) {
			for (UUID member : HouseRegistry.get(level).set(spider.getUUID(), cells, isSocial(spider))) {
				if (level.getEntity(Objects.requireNonNull(member)) instanceof Spider other) {
					brain(other).setMemory(HOUSE, List.copyOf(cells));
				}
			}
		}
	}

	/**
	 * Called when a spider dies or despawns. The webs stay and the house has no owner. The registry marks it as
	 * abandoned, so a spider without a house may claim it. It is deleted after a time if nobody does.
	 */
	public static void abandon(Spider spider) {
		brain(spider).eraseMemory(HOUSE);
		if (spider.level() instanceof ServerLevel level) {
			HouseRegistry.get(level).abandon(spider.getUUID(), level.getGameTime());
		}
	}

	/** Returns true if the spider is of an entity type in the social_spiders tag. Such spiders share houses. */
	public static boolean isSocial(Spider spider) {
		return spider.is(SpidersTags.SOCIAL_SPIDERS);
	}

	/**
	 * Lets a social spider without a house join the active house of another social spider. Returns true if it joined.
	 */
	public static boolean joinShared(ServerLevel level, Spider spider) {
		if (!isSocial(spider) || !cells(spider).isEmpty()) {
			return false;
		}
		List<BlockPos> cells = HouseRegistry.get(level).join(spider.getUUID(), spider.blockPosition(),
			SpidersConfig.house.claimRadius);
		if (cells == null) {
			return false;
		}
		brain(spider).setMemory(HOUSE, List.copyOf(cells));
		return true;
	}

	/** A spider without a house takes a house. A social spider prefers a shared house to an abandoned one. */
	public static boolean joinOrClaim(ServerLevel level, Spider spider) {
		return joinShared(level, spider) || claimAbandoned(level, spider);
	}

	/**
	 * Gives the nearest abandoned house in range to a spider that has no house. Returns true if the spider claimed one.
	 * A spider that has a house claims nothing.
	 */
	public static boolean claimAbandoned(ServerLevel level, Spider spider) {
		if (!cells(spider).isEmpty()) {
			return false;
		}
		List<BlockPos> cells = HouseRegistry.get(level).claim(spider.getUUID(), spider.blockPosition(),
			SpidersConfig.house.claimRadius);
		if (cells == null) {
			return false;
		}
		setCells(spider, cells);
		return true;
	}

	/**
	 * Returns true if a house of another spider is near the cell. The spider must not build there. The caller prunes
	 * the registry first, so claims of houses that lost each web do not count.
	 */
	public static boolean crowded(ServerLevel level, Spider spider, BlockPos pos) {
		HouseRegistry registry = HouseRegistry.get(level);
		return registry.claimedNear(pos, spider.getUUID(), SpidersConfig.house.exclusionRadius, isSocial(spider));
	}

	/** Adds a cell to the house, unless the house is full or already has the cell. */
	public static void add(Spider spider, BlockPos pos) {
		List<BlockPos> cells = new ArrayList<>(cells(spider));
		if (cells.size() < SpidersConfig.house.maxCells && !cells.contains(pos)) {
			cells.add(pos.immutable());
			setCells(spider, cells);
		}
	}

	/** Removes the cells that are loaded and no longer hold a cobweb. */
	@SuppressWarnings("deprecation")
	public static void prune(ServerLevel level, Spider spider) {
		List<BlockPos> cells = cells(spider);
		List<BlockPos> kept = new ArrayList<>(cells.size());
		for (BlockPos pos : cells) {
			Objects.requireNonNull(pos);
			if (!level.hasChunkAt(pos) || level.getBlockState(pos).is(Blocks.COBWEB)) {
				kept.add(pos);
			}
		}
		if (kept.size() == cells.size()) {
			return;
		}
		if (kept.isEmpty()) {
			// destroyed clears the cells itself. It must see them first, to know if the spider is at home.
			destroyed(spider, spider.getTarget());
		} else {
			setCells(spider, kept);
		}
	}

	/**
	 * Handles a house that is destroyed. The spider forgets the house. A spider at its house or on its way to it reacts
	 * to the culprit. If it fled, it runs away. Otherwise it fights. The culprit may be null.
	 */
	public static void destroyed(Spider spider, LivingEntity culprit) {
		ClimbState state = Climber.stateOf(spider);
		boolean fled = state.behavior.fleeing;
		boolean react = fled || isAtHome(spider);
		setCells(spider, List.of());
		if (!react || !spider.isAlive()) {
			return;
		}
		boolean valid = culprit != null && culprit.isAlive()
			&& !isUntouchable(culprit);
		if (valid) {
			spider.setTarget(culprit);
		}
		state.behavior.retreat = fled;
	}

	/** Returns true for a player in creative or spectator mode. Spiders and webs leave such a player alone. */
	static boolean isUntouchable(LivingEntity entity) {
		return entity instanceof Player player && (player.isCreative() || player.isSpectator());
	}

	/**
	 * Returns the cell of the house that is the closest to the average of all cells, or null if the spider has no
	 * house.
	 */
	public static @Nullable BlockPos center(Spider spider) {
		List<BlockPos> cells = cells(spider);
		if (cells.isEmpty()) {
			return null;
		}
		double x = 0;
		double y = 0;
		double z = 0;
		for (BlockPos cell : cells) {
			x += cell.getX() + 0.5;
			y += cell.getY() + 0.5;
			z += cell.getZ() + 0.5;
		}
		Vec3 mean = new Vec3(x / cells.size(), y / cells.size(), z / cells.size());
		return cells.stream()
			.min(Comparator.comparingDouble(cell -> Vec3.atCenterOf(Objects.requireNonNull(cell)).distanceToSqr(mean)))
			.orElse(null);
	}

	/** The number of ticks in a row that a player target makes a spider with a house persistent. */
	public static final int PERSIST_TARGET_TICKS = 20;

	/**
	 * Counts the ticks that a spider has a player as its target. A spider with a house that reaches the limit stays
	 * loaded. A null or non-player target resets the count. The caller runs this every tick.
	 */
	public static void noteTarget(Spider spider, LivingEntity target) {
		ClimbState state = Climber.stateOf(spider);
		if (!(target instanceof Player)) {
			state.behavior.playerTargetTicks = 0;
			return;
		}
		state.behavior.playerTargetTicks++;
		if (state.behavior.playerTargetTicks >= PERSIST_TARGET_TICKS && !cells(spider).isEmpty()) {
			spider.setPersistenceRequired();
		}
	}

	/** Makes a spider with a house persistent if a player attacked it. Other damage has no effect. */
	public static void noteAttacker(Spider spider, DamageSource source) {
		if (source.getEntity() instanceof Player && !cells(spider).isEmpty()) {
			spider.setPersistenceRequired();
		}
	}

	/** Called after a player breaks a cobweb. The spiders that have the cobweb in their house lose the house. */
	public static void onWebBroken(ServerLevel level, Player player, BlockPos pos) {
		AABB area = new AABB(Objects.requireNonNull(pos)).inflate(SEARCH_RADIUS);
		for (Spider spider : level.getEntitiesOfClass(Spider.class, area)) {
			if (cells(spider).contains(pos)) {
				destroyed(spider, player);
			}
		}
	}

	/**
	 * Updates the effects of a spider. A spider at its house gets a short Regeneration effect. A bold spider gets
	 * Strength I and Resistance I. The caller runs this every 20 ticks, so the effects refresh.
	 */
	public static void tickHome(Spider spider) {
		if (!spider.isAlive()) {
			return;
		}
		ClimbState state = Climber.stateOf(spider);
		if (isAtHome(spider)) {
			if (spider.getHealth() >= spider.getMaxHealth()) {
				state.behavior.emboldened = false;
			}
			spider.addEffect(new MobEffectInstance(MobEffects.REGENERATION, SpidersConfig.house.regenTicks, 0, false, true));
			applyHouseBuff(spider);
		}
		if (state.behavior.emboldened) {
			int ticks = boldTicks(spider.level().getDifficulty());
			spider.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0));
			spider.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, ticks, 0));
		}
	}

	/**
	 * Gives a spider at its house the buff that the house earned. The levels follow the kills of the house, and the
	 * buff has no end until a hit ends it. A social spider gets level 1 at most.
	 */
	private static void applyHouseBuff(Spider spider) {
		if (!(spider.level() instanceof ServerLevel level)) {
			return;
		}
		int kills = HouseRegistry.get(level).kills(spider.getUUID());
		if (kills <= 0) {
			return;
		}
		boolean social = isSocial(spider);
		Climber.stateOf(spider).behavior.buffKills = kills;
		giveBuff(spider, MobEffects.STRENGTH, HouseBuff.strength(kills, social), MobEffectInstance.INFINITE_DURATION);
		giveBuff(spider, MobEffects.RESISTANCE, HouseBuff.resistance(kills, social), MobEffectInstance.INFINITE_DURATION);
	}

	/** Replaces the effect with one of the level and duration. A level of 0 gives no effect. */
	private static void giveBuff(Spider spider, Holder<MobEffect> effect,
		int level, int ticks) {
		if (level <= 0) {
			return;
		}
		Objects.requireNonNull(effect);
		MobEffectInstance current = spider.getEffect(effect);
		if (ticks == MobEffectInstance.INFINITE_DURATION && current != null && current.isInfiniteDuration()
			&& current.getAmplifier() == level - 1) {
			// The spider has this buff. A new one would only send the same data to the clients.
			return;
		}
		spider.removeEffect(effect);
		spider.addEffect(new MobEffectInstance(effect, ticks, level - 1));
	}

	/**
	 * Ends the infinite house buff of a spider that an entity hits. The buff then lasts for a time per mob that the
	 * house killed, and the house loses its kills. A hit without an attacker, such as fall damage, changes nothing.
	 */
	public static void consumeBuff(Spider spider, DamageSource source) {
		if (source.getEntity() == null || !(spider.level() instanceof ServerLevel level)) {
			return;
		}
		MobEffectInstance strength = spider.getEffect(MobEffects.STRENGTH);
		MobEffectInstance resistance = spider.getEffect(MobEffects.RESISTANCE);
		boolean strengthEnds = strength != null && strength.isInfiniteDuration();
		boolean resistanceEnds = resistance != null && resistance.isInfiniteDuration();
		if (!strengthEnds && !resistanceEnds) {
			return;
		}
		ClimbState state = Climber.stateOf(spider);
		HouseRegistry registry = HouseRegistry.get(level);
		int kills = Math.max(1, Math.max(state.behavior.buffKills, registry.kills(spider.getUUID())));
		int perKill = isSocial(spider) ? SpidersConfig.house.socialBuffTicksPerKill : SpidersConfig.house.buffTicksPerKill;
		int ticks = HouseBuff.cap(kills) * perKill;
		if (strengthEnds) {
			giveBuff(spider, MobEffects.STRENGTH, Objects.requireNonNull(strength).getAmplifier() + 1, ticks);
		}
		if (resistanceEnds) {
			giveBuff(spider, MobEffects.RESISTANCE, Objects.requireNonNull(resistance).getAmplifier() + 1, ticks);
		}
		registry.clearKills(spider.getUUID());
		state.behavior.buffKills = 0;
	}

	/** Returns the duration of Strength and Resistance of a bold spider in ticks for the difficulty. */
	public static int boldTicks(Difficulty difficulty) {
		SpidersConfig.House options = SpidersConfig.house;
		return (int) Difficulties.pick(difficulty, options.easyBoldTicks, options.normalBoldTicks, options.hardBoldTicks);
	}

	/** Drips water from the face of the spider, as if it sweats or cries. A fleeing spider does this. */
	public static void sweat(Spider spider) {
		if (!(spider.level() instanceof ServerLevel level)) {
			return;
		}
		// The face is in front of the center of the body, in the frame of the surface that the spider clings to.
		Vec3 front = Climber.stateOf(spider).orientation.getGlobal(spider.getYHeadRot(), spider.getXRot());
		Vec3 face = spider.getBoundingBox().getCenter().add(front.scale(FACE_DISTANCE));
		level.sendParticles(ParticleTypes.FALLING_WATER, face.x, face.y, face.z, 2, 0.12, 0.05, 0.12, 0.0);
	}

	/**
	 * Returns true if a despawn check must be skipped. A spider with a house runs only one in each despawn slowdown of
	 * the checks, so it despawns more slowly. A spider without a house never skips a check.
	 */
	public static boolean skipsDespawnCheck(Spider spider, RandomSource random) {
		int slowdown = SpidersConfig.house.despawnSlowdown;
		return slowdown > 1 && !cells(spider).isEmpty() && random.nextInt(slowdown) != 0;
	}

	/** Sends the spider to the middle of the floor of a house cell. */
	static void walkTo(Spider spider, BlockPos cell, double speed) {
		spider.getNavigation().moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, speed);
	}

	/** Returns true if the spider is at its house: a cell of the house is within the rest distance. */
	public static boolean isAtHome(Spider spider) {
		BlockPos near = nearest(spider);
		double distance = SpidersConfig.house.restDistance;
		return near != null && near.distToCenterSqr(spider.position()) <= distance * distance;
	}

	/** Returns true if the sun is up and the spider has open sky above it. */
	public static boolean exposedToDaylight(Spider spider) {
		return spider.level().isBrightOutside() && spider.level().canSeeSky(spider.blockPosition());
	}

	/** Returns the house cell that is nearest to the spider, or null. */
	public static @Nullable BlockPos nearest(Spider spider) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : cells(spider)) {
			double distance = pos.distToCenterSqr(spider.position());
			if (distance < bestDistance) {
				bestDistance = distance;
				best = pos;
			}
		}
		return best;
	}

	/** Returns true if the cell has a solid block next to it on the side. */
	private static boolean sturdy(BlockGetter level, BlockPos pos, Direction side) {
		Objects.requireNonNull(side);
		BlockPos next = pos.relative(side);
		return level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite());
	}

	/** Returns the direction of a wall next to an upper corner cell, or null if the cell is not an upper corner. */
	public static @Nullable Direction wallOf(BlockGetter level, BlockPos cell) {
		if (!sturdy(level, cell, Direction.UP)) {
			return null;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (sturdy(level, cell, d)) {
				return d;
			}
		}
		return null;
	}

	/**
	 * Returns the corner cell of the house: the first cell that is still an upper corner. A web in the air under the
	 * ceiling is not a corner. Returns null if the house has no corner.
	 */
	public static @Nullable BlockPos corner(BlockGetter level, List<BlockPos> cells) {
		for (BlockPos pos : cells) {
			if (wallOf(level, pos) != null) {
				return pos;
			}
		}
		return null;
	}

	/**
	 * Returns the size of a cell in the ovoid of the house: 1.0 or less is inside. The ovoid has its center in the
	 * corner cell. It reaches along the wall, out from the wall under the ceiling, and down the wall. Cells behind the
	 * wall or above the corner are outside.
	 */
	public static double ovoidNorm(Direction wall, BlockPos corner, BlockPos cell) {
		int dx = cell.getX() - corner.getX();
		int dz = cell.getZ() - corner.getZ();
		int along = wall.getAxis() == Direction.Axis.X ? dz : dx;
		int out = -(dx * wall.getStepX() + dz * wall.getStepZ());
		int down = corner.getY() - cell.getY();
		if (out < 0 || down < 0) {
			return Double.POSITIVE_INFINITY;
		}
		SpidersConfig.House size = SpidersConfig.house;
		double a = (double) along / (size.along + 0.5);
		double b = (double) out / (size.out + 0.5);
		double c = (double) down / (size.down + 0.5);
		return a * a + b * b + c * c;
	}

	/** Returns the cells of the ovoid for the corner, from the center outward. */
	public static List<BlockPos> ovoid(BlockGetter level, BlockPos corner) {
		Direction wall = wallOf(level, corner);
		List<BlockPos> cells = new ArrayList<>();
		if (wall == null) {
			return cells;
		}
		SpidersConfig.House size = SpidersConfig.house;
		int reach = Math.max(size.along, Math.max(size.out, size.down));
		for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-reach, -reach, -reach), corner.offset(reach, 0, reach))) {
			if (ovoidNorm(wall, corner, pos) <= 1.0) {
				cells.add(pos.immutable());
			}
		}
		cells.sort(Comparator.comparingDouble(pos -> ovoidNorm(wall, corner, pos)));
		return cells;
	}

	/**
	 * Returns the number of sides of a cell that are solid or hold a web of the house. A new web needs at least two.
	 */
	public static int supports(BlockGetter level, BlockPos pos, List<BlockPos> house) {
		int count = 0;
		for (Direction d : Direction.values()) {
			BlockPos side = pos.relative(d);
			if (level.getBlockState(side).isFaceSturdy(level, side, d.getOpposite()) || house.contains(side)) {
				count++;
			}
		}
		return count;
	}

	/** Returns true if the cell is inside a mineshaft. A spider of a mineshaft builds no house. */
	public static boolean inMineshaft(ServerLevel level, BlockPos pos) {
		return level.structureManager().getStructureWithPieceAt(Objects.requireNonNull(pos), StructureTags.MINESHAFT)
			.isValid();
	}

	public static void save(Spider spider, ValueOutput output) {
		Brain.Packed packed = brain(spider).pack();
		output.store(BRAIN_KEY, Brain.Packed.CODEC, packed);
		output.putBoolean(SPAWNER_KEY, Climber.stateOf(spider).behavior.spawnerSpawned);
	}

	public static void load(Spider spider, ValueInput input) {
		Brain.Packed packed = input.read(BRAIN_KEY, Brain.Packed.CODEC)
			.or(() -> input.read(OLD_BRAIN_KEY, Brain.Packed.CODEC)).orElse(Brain.Packed.EMPTY);
		((Climber) spider).spiders$setBrain(newBrain(spider, packed));
		Climber.stateOf(spider).behavior.spawnerSpawned = input.getBooleanOr(SPAWNER_KEY, false);
		// A world from an earlier version has no registry entry. The entity id is set before this method runs.
		if (spider.isAlive()) {
			// Another member may have changed a shared house while this spider was not loaded. The registry is newer
			// then.
			List<BlockPos> shared = spider.level() instanceof ServerLevel level && !cells(spider).isEmpty()
				? HouseRegistry.get(level).socialCells(spider.getUUID()) : null;
			if (shared != null) {
				brain(spider).setMemory(HOUSE, List.copyOf(shared));
			} else {
				syncRegistry(spider, cells(spider));
			}
		}
	}
}
