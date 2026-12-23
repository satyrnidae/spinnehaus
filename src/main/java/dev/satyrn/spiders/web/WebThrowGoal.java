// Goal of a spider that throws a web at a far target. It has no flags, so it never stops the movement of the spider.
package dev.satyrn.spiders.web;

import dev.satyrn.spiders.SpidersConfig;
import java.util.function.DoubleSupplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

public class WebThrowGoal extends Goal {
	private final Mob mob;
	private final DoubleSupplier chance;

	public WebThrowGoal(Mob mob) {
		this(mob, () -> SpidersConfig.webThrow.farChance);
	}

	/** The chance supplier gives the chance of a throw in each check while the target is far. */
	public WebThrowGoal(Mob mob, DoubleSupplier chance) {
		this.mob = mob;
		this.chance = chance;
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.mob.getTarget();
		if (target == null || !target.isAlive()) {
			return false;
		}
		double far = SpidersConfig.webThrow.farDistance;
		if (this.mob.distanceToSqr(target) < far * far || this.mob.getRandom().nextDouble() >= this.chance.getAsDouble()) {
			return false;
		}
		return SpiderWebs.ready(this.mob, target);
	}

	@Override
	public void start() {
		SpiderWebs.tryThrow(this.mob, this.mob.getTarget());
	}

	@Override
	public boolean canContinueToUse() {
		return false;
	}
}
