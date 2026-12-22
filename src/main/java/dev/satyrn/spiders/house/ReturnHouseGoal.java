// Goal of a spider that has no target. It walks back to the nearest cobweb of its house and rests there.
// A spider at full health uses a goal with a low priority. A hurt spider uses a goal with a higher priority.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;

public class ReturnHouseGoal extends Goal {
	/** The health state in which the goal may run. ANY has no health condition. */
	public enum Health {
		ANY, HURT, FULL, DAY
	}

	private final Spider spider;
	private final Health health;
	private final BooleanSupplier exposed;
	private BlockPos cell;

	public ReturnHouseGoal(Spider spider) {
		this(spider, Health.ANY);
	}

	public ReturnHouseGoal(Spider spider, Health health) {
		this(spider, health, () -> SpiderHouse.exposedToDaylight(spider));
	}

	/** The supplier tells if the spider is in daylight. The DAY goal runs only then, with any health. */
	public ReturnHouseGoal(Spider spider, Health health, BooleanSupplier exposed) {
		this.spider = spider;
		this.health = health;
		this.exposed = exposed;
		this.setFlags(EnumSet.of(Flag.MOVE));
	}

	public Health health() {
		return this.health;
	}

	private boolean healthAllows() {
		boolean full = this.spider.getHealth() >= this.spider.getMaxHealth();
		return switch (this.health) {
			case ANY -> true;
			case HURT -> !full;
			case FULL -> full;
			case DAY -> true;
		};
	}

	@Override
	public boolean canUse() {
		boolean day = this.health == Health.DAY;
		if (!IdleWebGoal.mayBuild(this.spider) || (!day && ((Climber) this.spider).spiders$state().behavior.wandering)
			|| !this.healthAllows() || (day && !this.exposed.getAsBoolean())) {
			return false;
		}
		this.cell = SpiderHouse.nearest(this.spider);
		double distance = SpidersConfig.house.restDistance;
		return this.cell != null && this.cell.distToCenterSqr(this.spider.position()) > distance * distance;
	}

	@Override
	public void start() {
		this.spider.getNavigation().moveTo(this.cell.getX() + 0.5, this.cell.getY(), this.cell.getZ() + 0.5,
			SpidersConfig.house.returnSpeed);
	}

	@Override
	public boolean canContinueToUse() {
		return this.spider.getTarget() == null && !this.spider.isVehicle() && !this.spider.getNavigation().isDone();
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
		if (SpiderHouse.isAtHome(this.spider)) {
			// The spider rests at home for a random time before it wanders again.
			SpidersConfig.House options = SpidersConfig.house;
			int span = Math.max(0, options.restMaxTicks - options.restMinTicks);
			((Climber) this.spider).spiders$state().behavior.homeUntil = this.spider.tickCount + options.restMinTicks
				+ this.spider.getRandom().nextInt(span + 1);
		}
	}
}
