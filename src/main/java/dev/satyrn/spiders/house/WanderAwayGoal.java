// Goal of a spider that rests at its house and has no target. By chance it walks away from the house. The walk has up to
// three spikes. A spike is a path to a point that is farther from the house than the spider is. A random walk of short hops
// fills the time between two spikes. After the last spike the spider waits for a while and stops. Then the return goal
// brings it back to the house.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.path.SurfaceNavigation;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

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
	private final DoubleSupplier chance;
	private final BooleanSupplier exposed;
	private final int minDistance;
	private final int maxDistance;
	private final int lingerTicks;
	private final IntSupplier spikeCount;
	private final int walkTicks;
	private Path path;
	private int linger;
	/** The number of spikes that this wander has, and the number that the spider has started. */
	private int spikes;
	private int spikesStarted;
	private int walksStarted;
	/** True while the spider walks a spike. False while it walks at random between two spikes. */
	private boolean spiking;
	private int walkLeft;

	public WanderAwayGoal(Spider spider) {
		this(spider, () -> SpidersConfig.house.wanderChance, SpidersConfig.house.wanderMinDistance,
			SpidersConfig.house.wanderMaxDistance, SpidersConfig.house.wanderLingerTicks,
			() -> SpiderHouse.exposedToDaylight(spider),
			() -> 1 + spider.getRandom().nextInt(Math.max(1, SpidersConfig.house.wanderSpikes)),
			SpidersConfig.house.wanderWalkTicks);
	}

	/** The chance supplier gives the chance of a wander in each check. The linger is the longest wait, in ticks. */
	public WanderAwayGoal(Spider spider, DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks) {
		this(spider, chance, minDistance, maxDistance, lingerTicks, () -> false);
	}

	/** A wander of one spike, without a random walk. */
	public WanderAwayGoal(Spider spider, DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks,
		BooleanSupplier exposed) {
		this(spider, chance, minDistance, maxDistance, lingerTicks, exposed, () -> 1, 0);
	}

	/**
	 * The exposed supplier tells if the spider is in daylight. A spider in daylight does not wander. The spike supplier gives
	 * the number of spikes of a wander. The walk time is the longest random walk between two spikes, in ticks.
	 */
	public WanderAwayGoal(Spider spider, DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks,
		BooleanSupplier exposed, IntSupplier spikeCount, int walkTicks) {
		this.spikeCount = spikeCount;
		this.walkTicks = walkTicks;
		this.exposed = exposed;
		this.spider = spider;
		this.chance = chance;
		this.minDistance = minDistance;
		this.maxDistance = maxDistance;
		this.lingerTicks = lingerTicks;
		this.setFlags(EnumSet.of(Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (!IdleWebGoal.mayBuild(this.spider) || this.exposed.getAsBoolean() || !SpiderHouse.isAtHome(this.spider)
			|| this.spider.getHealth() < this.spider.getMaxHealth()
			|| this.spider.tickCount < ((Climber) this.spider).spiders$state().behavior.homeUntil
			|| this.spider.getRandom().nextDouble() >= this.chance.getAsDouble()) {
			return false;
		}
		this.path = this.findPath();
		return this.path != null;
	}

	/** Returns the number of spikes that the wander has started. */
	public int spikesStarted() {
		return this.spikesStarted;
	}

	/** Returns the number of random walks that the wander has started. */
	public int walksStarted() {
		return this.walksStarted;
	}

	/** Returns a path to a random point away from the house, or null. */
	private Path findPath() {
		return this.spikePath();
	}

	/**
	 * Returns a path to a point that is farther from the house than the spider is, or null. The first spike reaches the
	 * minimum distance at least. Each later spike reaches 2 blocks farther than the end of the one before.
	 */
	private Path spikePath() {
		BlockPos cell = SpiderHouse.nearest(this.spider);
		if (cell == null) {
			return null;
		}
		Vec3 center = Vec3.atCenterOf(cell);
		double base = Math.max(this.minDistance, this.spider.position().distanceTo(center) + (this.spikesStarted > 0 ? SPIKE_STEP : 0.0));
		for (int i = 0; i < TRIES; i++) {
			double angle = this.spider.getRandom().nextDouble() * Math.PI * 2.0;
			double reach = base + this.spider.getRandom().nextDouble() * Math.max(1, this.maxDistance - this.minDistance);
			double x = center.x + Math.cos(angle) * reach;
			double z = center.z + Math.sin(angle) * reach;
			Path path = this.probe(BlockPos.containing(x, this.spider.getY(), z));
			// A path that stops short of the point is good if it still leads far enough from the house.
			if (path != null && (path.canReach()
				|| center.distanceTo(Vec3.atCenterOf(path.getEndNode().asBlockPos())) >= base)) {
				return path;
			}
		}
		return null;
	}

	/** Starts a short hop to a random point near the spider. Returns false if no path was found. */
	private boolean hop() {
		Vec3 here = this.spider.position();
		for (int i = 0; i < HOP_TRIES; i++) {
			double angle = this.spider.getRandom().nextDouble() * Math.PI * 2.0;
			double reach = HOP_MIN + this.spider.getRandom().nextDouble() * (HOP_MAX - HOP_MIN);
			Path path = this.probe(BlockPos.containing(here.x + Math.cos(angle) * reach, here.y,
				here.z + Math.sin(angle) * reach));
			if (path != null && path.getNodeCount() > 1 && this.follow(path)) {
				return true;
			}
		}
		return false;
	}

	/** Tests a cell without a change to the steering of the spider. */
	private Path probe(BlockPos pos) {
		return this.spider.getNavigation() instanceof SurfaceNavigation<?> navigation ? navigation.probePath(pos, 0) : null;
	}

	/** Follows a path that the goal accepted. */
	private boolean follow(Path path) {
		return this.spider.getNavigation() instanceof SurfaceNavigation<?> navigation
			&& navigation.moveToProbed(path, SpidersConfig.house.wanderSpeed);
	}

	@Override
	public void start() {
		((Climber) this.spider).spiders$state().behavior.wandering = true;
		this.linger = -1;
		this.spikes = Math.max(1, this.spikeCount.getAsInt());
		this.spikesStarted = 1;
		this.walksStarted = 0;
		this.spiking = true;
		this.follow(this.path);
	}

	@Override
	public boolean canContinueToUse() {
		return this.spider.getTarget() == null && !this.spider.isVehicle() && (this.linger != 0)
			&& !this.exposed.getAsBoolean();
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
					this.linger = 1 + this.spider.getRandom().nextInt(Math.max(1, this.lingerTicks));
				} else {
					this.spiking = false;
					this.walksStarted++;
					this.walkLeft = this.walkTicks / 2 + this.spider.getRandom().nextInt(Math.max(1, this.walkTicks / 2 + 1));
				}
			}
			return;
		}
		if (--this.walkLeft <= 0) {
			Path next = this.spikePath();
			if (next != null && this.follow(next)) {
				this.spikesStarted++;
				this.spiking = true;
			} else {
				this.linger = 1 + this.spider.getRandom().nextInt(Math.max(1, this.lingerTicks));
			}
		} else if (this.spider.getNavigation().isDone()) {
			this.hop();
		}
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
		((Climber) this.spider).spiders$state().behavior.wandering = false;
	}
}
