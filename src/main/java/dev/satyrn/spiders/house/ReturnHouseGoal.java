// Goal of a spider that has no target. It walks back to the nearest cobweb of its house and rests there.
// A spider at full health uses a goal with a low priority. A hurt spider uses a goal with a higher priority. A spider
// in daylight uses a goal with a priority above both.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.EnumSet;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import org.jspecify.annotations.Nullable;

public class ReturnHouseGoal extends Goal {
	/**
	 * The condition on which the goal runs. ANY has no condition. DAY runs in daylight. The others depend on the
	 * health.
	 */
	public enum Trigger {
		ANY, HURT, FULL, DAY
	}

	private final Spider spider;
	private final Trigger trigger;
	private final BooleanSupplier exposed;
	private @Nullable BlockPos cell;

	public ReturnHouseGoal(Spider spider) {
		this(spider, Trigger.ANY);
	}

	public ReturnHouseGoal(Spider spider, Trigger trigger) {
		this(spider, trigger, () -> SpiderHouse.exposedToDaylight(spider));
	}

	/** The supplier tells if the spider is in daylight. The DAY goal runs only then, with any health. */
	public ReturnHouseGoal(Spider spider, Trigger trigger, BooleanSupplier exposed) {
		this.spider = spider;
		this.trigger = trigger;
		this.exposed = exposed;
		this.setFlags(Objects.requireNonNull(EnumSet.of(Flag.MOVE)));
	}

	public Trigger trigger() {
		return this.trigger;
	}

	private boolean healthAllows() {
		boolean full = this.spider.getHealth() >= this.spider.getMaxHealth();
		return switch (this.trigger) {
			case ANY -> true;
			case HURT -> !full;
			case FULL -> full;
			case DAY -> true;
		};
	}

	@Override
	public boolean canUse() {
		boolean day = this.trigger == Trigger.DAY;
		if (!IdleWebGoal.isIdle(this.spider) || (!day && Climber.stateOf(this.spider).behavior.wandering)
			|| !this.healthAllows() || (day && !this.exposed.getAsBoolean())) {
			return false;
		}
		this.cell = SpiderHouse.nearest(this.spider);
		return this.cell != null && !SpiderHouse.isAtHome(this.spider);
	}

	@Override
	public void start() {
		SpiderHouse.walkTo(this.spider, this.cell, SpidersConfig.house.returnSpeed);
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
			Climber.stateOf(this.spider).behavior.homeUntil = this.spider.tickCount + options.restMinTicks
				+ this.spider.getRandom().nextInt(span + 1);
		}
	}
}
