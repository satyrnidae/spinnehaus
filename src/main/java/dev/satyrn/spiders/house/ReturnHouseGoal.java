// Goal of a spider that has no target. It walks back to the nearest cobweb of its house and rests there.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;

public class ReturnHouseGoal extends Goal {
	private final Spider spider;
	private BlockPos cell;

	public ReturnHouseGoal(Spider spider) {
		this.spider = spider;
		this.setFlags(EnumSet.of(Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (!IdleWebGoal.mayBuild(this.spider) || ((Climber) this.spider).spiders$state().wandering) {
			return false;
		}
		this.cell = SpiderHouse.nearest(this.spider);
		double distance = SpidersConfig.house.restDistance;
		return this.cell != null && this.cell.distToCenterSqr(this.spider.position()) > distance * distance;
	}

	@Override
	public void start() {
		this.spider.getNavigation().moveTo(this.cell.getX() + 0.5, this.cell.getY(), this.cell.getZ() + 0.5, 1.0);
	}

	@Override
	public boolean canContinueToUse() {
		return this.spider.getTarget() == null && !this.spider.isVehicle() && !this.spider.getNavigation().isDone();
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
	}
}
