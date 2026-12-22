// Goal of a hurt spider that has a house. At about half health it runs to the house, whatever its target is.
// At the house it waits until it is healed and throws webs at its target. It fights a target that comes close, and it
// leaves early for a webbed target.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import dev.satyrn.spiders.web.SpiderWebs;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;

public class FleeToHouseGoal extends Goal {
	/** The melee reach of a spider is this many times its width. The vanilla melee attack uses the same factor. */
	private static final double REACH_WIDTHS = 2.0;
	private static final int REPATH_TICKS = 10;
	/** A hiding spider that is farther than this from the center of the house, in blocks, walks to the center. */
	private static final double HIDE_DISTANCE = 0.3;
	/** The time in ticks between two drips. */
	private static final int SWEAT_TICKS = 3;

	private final Spider spider;

	public FleeToHouseGoal(Spider spider) {
		this.spider = spider;
		this.setFlags(EnumSet.of(Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (!SpidersConfig.house.enabled || !this.spider.isAlive() || this.spider.isVehicle()
			|| ((Climber) this.spider).spiders$state().behavior.spawnerSpawned || SpiderHouse.nearest(this.spider) == null) {
			return false;
		}
		if (!SpiderHouse.isAtHome(this.spider)) {
			double part = ((Climber) this.spider).spiders$state().behavior.emboldened
				? SpidersConfig.house.emboldenedFleeHealth : SpidersConfig.house.fleeHealth;
			return this.spider.getHealth() <= this.spider.getMaxHealth() * part;
		}
		return this.holding();
	}

	/**
	 * Returns true if the spider at its house hides there. It hides until it is fully healed. It does not hide if the target
	 * is in melee distance of the center of the house. A webbed target is a smaller threat, so the spider leaves to fight
	 * it at a lower health.
	 */
	private boolean holding() {
		LivingEntity target = this.spider.getTarget();
		float health = this.spider.getHealth();
		float max = this.spider.getMaxHealth();
		if (target == null || health >= max || this.nearCenter(target)) {
			return false;
		}
		return !(target.hasEffect(MobEffects.WEAVING) && health >= max * SpidersConfig.house.webbedLeaveHealth);
	}

	/** Returns true if the target is within the melee reach of the spider from the center of the house. */
	private boolean nearCenter(LivingEntity target) {
		BlockPos center = SpiderHouse.center(this.spider);
		double reach = this.spider.getBbWidth() * REACH_WIDTHS;
		return center == null || target.getBoundingBox().distanceToSqr(Vec3.atCenterOf(center)) <= reach * reach;
	}

	@Override
	public void start() {
		((Climber) this.spider).spiders$state().behavior.fleeing = true;
		this.run();
	}

	@Override
	public boolean canContinueToUse() {
		return this.canUse();
	}

	@Override
	public void tick() {
		if (!SpiderHouse.isAtHome(this.spider)) {
			if (this.spider.tickCount % REPATH_TICKS == 0) {
				this.run();
			}
			this.sweat();
		} else {
			// The spider hides at the center of the house. It attacks a target that follows it with webs.
			BlockPos center = SpiderHouse.center(this.spider);
			if (center != null && this.spider.getNavigation().isDone()
				&& this.spider.position().distanceToSqr(Vec3.atCenterOf(center)) > HIDE_DISTANCE * HIDE_DISTANCE) {
				this.spider.getNavigation().moveTo(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, 1.0);
			}
			if (this.spider.getTarget() != null) {
				SpiderWebs.tryThrow(this.spider, this.spider.getTarget());
			}
		}
	}

	private void sweat() {
		if (this.spider.tickCount % SWEAT_TICKS == 0) {
			SpiderHouse.sweat(this.spider);
		}
	}

	private void run() {
		BlockPos cell = SpiderHouse.nearest(this.spider);
		if (cell != null && !SpiderHouse.isAtHome(this.spider)) {
			this.spider.getNavigation().moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, 1.2);
		}
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
		((Climber) this.spider).spiders$state().behavior.fleeing = false;
		if (SpiderHouse.isAtHome(this.spider) && this.spider.isAlive()) {
			// The spider stops at home: it leaves to fight. It is bolder until it is healed.
			((Climber) this.spider).spiders$state().behavior.emboldened = true;
		}
	}
}
