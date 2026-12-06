// Goal of a spider that rests at its house and has no target. By chance it walks away from the house, waits there for a
// while, and stops. Then the return goal brings it back to the house.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

public class WanderAwayGoal extends Goal {
	/** The number of random directions that the goal tries before it gives up. */
	private static final int TRIES = 8;

	private final Spider spider;
	private final DoubleSupplier chance;
	private final BooleanSupplier exposed;
	private final int minDistance;
	private final int maxDistance;
	private final int lingerTicks;
	private Path path;
	private int linger;

	public WanderAwayGoal(Spider spider) {
		this(spider, () -> SpidersConfig.house.wanderChance, SpidersConfig.house.wanderMinDistance,
			SpidersConfig.house.wanderMaxDistance, SpidersConfig.house.wanderLingerTicks,
			() -> SpiderHouse.exposedToDaylight(spider));
	}

	/** The chance supplier gives the chance of a wander in each check. The linger is the longest wait, in ticks. */
	public WanderAwayGoal(Spider spider, DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks) {
		this(spider, chance, minDistance, maxDistance, lingerTicks, () -> false);
	}

	/** The supplier tells if the spider is in daylight. A spider in daylight does not wander. */
	public WanderAwayGoal(Spider spider, DoubleSupplier chance, int minDistance, int maxDistance, int lingerTicks,
		BooleanSupplier exposed) {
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
			|| this.spider.tickCount < ((Climber) this.spider).spiders$state().homeUntil
			|| this.spider.getRandom().nextDouble() >= this.chance.getAsDouble()) {
			return false;
		}
		this.path = this.findPath();
		return this.path != null;
	}

	/** Returns a path to a random point away from the house, or null. */
	private Path findPath() {
		BlockPos cell = SpiderHouse.nearest(this.spider);
		if (cell == null) {
			return null;
		}
		Vec3 center = Vec3.atCenterOf(cell);
		for (int i = 0; i < TRIES; i++) {
			double angle = this.spider.getRandom().nextDouble() * Math.PI * 2.0;
			double reach = this.minDistance + this.spider.getRandom().nextDouble() * (this.maxDistance - this.minDistance);
			double x = center.x + Math.cos(angle) * reach;
			double z = center.z + Math.sin(angle) * reach;
			Path path = this.spider.getNavigation().createPath(x, this.spider.getY(), z, 0);
			// A path that stops short of the point is good if it still leads far enough from the house.
			if (path != null && (path.canReach()
				|| center.distanceTo(Vec3.atCenterOf(path.getEndNode().asBlockPos())) >= this.minDistance)) {
				return path;
			}
		}
		return null;
	}

	@Override
	public void start() {
		((Climber) this.spider).spiders$state().wandering = true;
		this.linger = -1;
		this.spider.getNavigation().moveTo(this.path, SpidersConfig.house.wanderSpeed);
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
		} else if (this.linger < 0 && this.spider.getNavigation().isDone()) {
			// The spider arrived, or it cannot go on. It waits for a random time.
			this.linger = 1 + this.spider.getRandom().nextInt(Math.max(1, this.lingerTicks));
		}
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
		((Climber) this.spider).spiders$state().wandering = false;
	}
}
