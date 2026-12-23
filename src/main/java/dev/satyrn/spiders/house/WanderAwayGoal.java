// Goal of a spider that rests at its house and has no target. By chance it walks away from the house. The walk has
// one to wanderSpikes spikes, 3 by default. A spike is a path to a point that is farther from the house than the
// spider is. A random walk of short hops fills the time between two spikes. After the last spike the spider waits for
// a while and stops. Then the return goal brings it back to the house.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.path.SurfaceNavigation;
import java.util.EnumSet;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class WanderAwayGoal extends Goal {
	/** The number of random directions that the goal tries before it gives up. */
	private static final int TRIES = 8;
	/** A later spike reaches this many blocks farther from the house than the spider is. */
	private static final double SPIKE_STEP = 2.0;
	/** A random walk is a series of short hops. A hop is this long, in blocks. */
	private static final double HOP_MIN = 2.0;
	private static final double HOP_MAX = 5.0;
	private static final int HOP_TRIES = 4;

	private final Spider spider;
	private final Options options;
	private @Nullable Path path;
	private int linger;
	/** The number of spikes that this wander has, and the number that the spider has started. */
	private int spikes;
	private int spikesStarted;
	/** True while the spider walks a spike. False while it walks at random between two spikes. */
	private boolean spiking;
	private int walkLeft;

	/**
	 * The values of a wander. The goal reads each value when it needs it, so a config change has an effect at once.
	 *
	 * @param chance the chance of a wander in each check
	 * @param minDistance the shortest distance from the house, in blocks
	 * @param maxDistance the longest distance from the house, in blocks
	 * @param lingerTicks the longest wait at the end, in ticks
	 * @param exposed true if the spider is in daylight. A spider in daylight does not wander.
	 * @param spikes the number of spikes of a wander
	 * @param walkTicks the longest random walk between two spikes, in ticks
	 */
	public record Options(DoubleSupplier chance, IntSupplier minDistance, IntSupplier maxDistance, IntSupplier lingerTicks,
		BooleanSupplier exposed, IntSupplier spikes, IntSupplier walkTicks) {
		/** A wander of one spike with fixed distances, without daylight and without a random walk. */
		public static Options fixed(DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks) {
			return new Options(chance, () -> minDistance, () -> maxDistance, () -> lingerTicks, () -> false, () -> 1, () -> 0);
		}

		public Options withExposed(BooleanSupplier daylight) {
			return new Options(this.chance, this.minDistance, this.maxDistance, this.lingerTicks, daylight, this.spikes,
				this.walkTicks);
		}

		public Options withSpikes(IntSupplier count, int walk) {
			return new Options(this.chance, this.minDistance, this.maxDistance, this.lingerTicks, this.exposed, count,
				() -> walk);
		}

		private static Options of(Spider spider) {
			return new Options(() -> SpidersConfig.house.wanderChance, () -> SpidersConfig.house.wanderMinDistance,
				() -> SpidersConfig.house.wanderMaxDistance, () -> SpidersConfig.house.wanderLingerTicks,
				() -> SpiderHouse.exposedToDaylight(spider),
				() -> 1 + spider.getRandom().nextInt(Math.max(1, SpidersConfig.house.wanderSpikes)),
				() -> SpidersConfig.house.wanderWalkTicks);
		}
	}

	public WanderAwayGoal(Spider spider) {
		this(spider, Options.of(spider));
	}

	public WanderAwayGoal(Spider spider, Options options) {
		this.spider = spider;
		this.options = options;
		this.setFlags(Objects.requireNonNull(EnumSet.of(Flag.MOVE)));
	}

	@Override
	public boolean canUse() {
		if (!IdleWebGoal.isIdle(this.spider) || this.options.exposed().getAsBoolean() || !SpiderHouse.isAtHome(this.spider)
			|| this.spider.getHealth() < this.spider.getMaxHealth()
			|| this.spider.tickCount < Climber.stateOf(this.spider).behavior.homeUntil
			|| this.spider.getRandom().nextDouble() >= this.options.chance().getAsDouble()) {
			return false;
		}
		this.path = this.spikePath(0.0);
		return this.path != null;
	}

	/**
	 * Returns a path to a point that is farther from the house than the spider is, or null. The first spike reaches the
	 * minimum distance at least. Each later spike has a step, so it reaches farther than the end of the one before.
	 */
	private @Nullable Path spikePath(double step) {
		BlockPos cell = SpiderHouse.nearest(this.spider);
		if (cell == null) {
			return null;
		}
		Vec3 center = Vec3.atCenterOf(cell);
		double base = Math.max(this.options.minDistance().getAsInt(), this.spider.position().distanceTo(center) + step);
		for (int i = 0; i < TRIES; i++) {
			int span = this.options.maxDistance().getAsInt() - this.options.minDistance().getAsInt();
			Path path = this.probe(this.randomCell(center, base, Math.max(1, span)));
			// A path that stops short of the point is good if it still leads far enough from the house.
			if (path != null) {
				Node end = path.getEndNode();
				if (path.canReach() || end != null && center.distanceTo(Vec3.atCenterOf(end.asBlockPos())) >= base) {
					return path;
				}
			}
		}
		return null;
	}

	/**
	 * Returns a cell at the height of the spider, in a random direction, at the distance min to min + span from the
	 * point.
	 */
	private BlockPos randomCell(Vec3 from, double min, double span) {
		double angle = this.spider.getRandom().nextDouble() * Math.PI * 2.0;
		double reach = min + this.spider.getRandom().nextDouble() * span;
		return BlockPos.containing(from.x + Math.cos(angle) * reach, this.spider.getY(), from.z + Math.sin(angle) * reach);
	}

	/** Starts a short hop to a random point near the spider. Returns false if no path was found. */
	private boolean hop() {
		Vec3 here = this.spider.position();
		for (int i = 0; i < HOP_TRIES; i++) {
			Path path = this.probe(this.randomCell(here, HOP_MIN, HOP_MAX - HOP_MIN));
			if (path != null && path.getNodeCount() > 1 && this.follow(path)) {
				return true;
			}
		}
		return false;
	}

	/** Tests a cell without a change to the steering of the spider. */
	private @Nullable Path probe(BlockPos pos) {
		Objects.requireNonNull(pos);
		return this.spider.getNavigation() instanceof SurfaceNavigation<?> navigation ? navigation.probePath(pos, 0) : null;
	}

	/** Follows a path that the goal accepted. */
	private boolean follow(Path path) {
		return this.spider.getNavigation() instanceof SurfaceNavigation<?> navigation
			&& navigation.moveToProbed(path, SpidersConfig.house.wanderSpeed);
	}

	@Override
	public void start() {
		Climber.stateOf(this.spider).behavior.wandering = true;
		this.linger = -1;
		this.spikes = Math.max(1, this.options.spikes().getAsInt());
		this.spikesStarted = 1;
		this.spiking = true;
		this.follow(this.path);
	}

	@Override
	public boolean canContinueToUse() {
		return this.spider.getTarget() == null && !this.spider.isVehicle() && (this.linger != 0)
			&& !this.options.exposed().getAsBoolean();
	}

	@Override
	public void tick() {
		if (this.linger > 0) {
			this.linger--;
		} else if (this.linger < 0) {
			this.walk();
		}
	}

	/** Runs the spikes and the random walks between them. At the end the spider waits for a random time. */
	private void walk() {
		if (this.spiking) {
			if (this.spider.getNavigation().isDone()) {
				// The spider arrived, or it cannot go on.
				if (this.spikesStarted >= this.spikes) {
					this.linger = 1 + this.spider.getRandom().nextInt(Math.max(1, this.options.lingerTicks().getAsInt()));
				} else {
					this.spiking = false;
					int walkTicks = this.options.walkTicks().getAsInt();
					this.walkLeft = walkTicks / 2 + this.spider.getRandom().nextInt(Math.max(1, walkTicks / 2 + 1));
				}
			}
			return;
		}
		if (--this.walkLeft <= 0) {
			Path next = this.spikePath(SPIKE_STEP);
			if (next != null && this.follow(next)) {
				this.spikesStarted++;
				this.spiking = true;
			} else {
				this.linger = 1 + this.spider.getRandom().nextInt(Math.max(1, this.options.lingerTicks().getAsInt()));
			}
		} else if (this.spider.getNavigation().isDone()) {
			this.hop();
		}
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
		Climber.stateOf(this.spider).behavior.wandering = false;
	}
}
