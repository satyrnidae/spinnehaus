// Goal of a spider that lost its house while it fled. It runs from its target until the distance is enough to throw a web.
// It throws webs from that distance. If it cannot get away, it turns to fight.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.path.SurfaceNavigation;
import net.minecraft.core.BlockPos;
import dev.satyrn.spiders.web.SpiderWebs;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

public class RetreatGoal extends Goal {
	/** A target this close, in blocks, means that the spider cannot get away. It fights. */
	private static final double CORNERED_DISTANCE = 3.0;
	/** The number of ticks without a path away after which the spider fights. */
	private static final int STUCK_TICKS = 30;
	private static final int REPATH_TICKS = 10;
	private static final double[] ANGLES = {0.0, 0.6, -0.6, 1.2, -1.2, 1.8, -1.8};
	private static final double[] REACHES = {12.0, 7.0};

	private final Spider spider;
	private int stuck;

	public RetreatGoal(Spider spider) {
		this.spider = spider;
		this.setFlags(EnumSet.of(Flag.MOVE));
	}

	private ClimbState state() {
		return ((Climber) this.spider).spiders$state();
	}

	@Override
	public boolean canUse() {
		if (!this.state().retreat) {
			return false;
		}
		LivingEntity target = this.spider.getTarget();
		if (target == null || !target.isAlive() || !this.spider.isAlive() || this.spider.isVehicle()) {
			this.state().retreat = false;
			return false;
		}
		return true;
	}

	@Override
	public void start() {
		this.stuck = 0;
	}

	@Override
	public boolean canContinueToUse() {
		return this.canUse();
	}

	@Override
	public void tick() {
		LivingEntity target = this.spider.getTarget();
		if (target == null) {
			return;
		}
		this.spider.getLookControl().setLookAt(target, 30.0F, 30.0F);
		double distance = this.spider.distanceTo(target);
		if (distance <= CORNERED_DISTANCE) {
			this.fight();
			return;
		}
		if (distance >= SpidersConfig.webThrow.farDistance) {
			// The distance is enough. The spider stands and throws webs.
			this.spider.getNavigation().stop();
			this.stuck = 0;
			SpiderWebs.tryThrow(this.spider, target);
			return;
		}
		if (this.spider.tickCount % REPATH_TICKS == 0 || this.spider.getNavigation().isDone()) {
			if (this.runAway(target)) {
				this.stuck = 0;
			} else if (++this.stuck * REPATH_TICKS >= STUCK_TICKS) {
				this.fight();
			}
		}
	}

	/** Moves toward the first point away from the target that the spider can reach. Returns false if there is none. */
	private boolean runAway(LivingEntity target) {
		if (!(this.spider.getNavigation() instanceof SurfaceNavigation<?> navigation)) {
			return false;
		}
		Vec3 away = this.spider.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = new Vec3(1.0, 0.0, 0.0);
		}
		away = away.normalize();
		double now = this.spider.distanceToSqr(target);
		for (double reach : REACHES) {
			for (double angle : ANGLES) {
				double cos = Math.cos(angle);
				double sin = Math.sin(angle);
				Vec3 dir = new Vec3(away.x * cos - away.z * sin, 0.0, away.x * sin + away.z * cos);
				Vec3 point = this.spider.position().add(dir.scale(reach));
				Path path = navigation.probePath(BlockPos.containing(point), 0);
				if (path != null && path.canReach() && target.distanceToSqr(Vec3.atBottomCenterOf(path.getEndNode().asBlockPos())) > now) {
					return navigation.moveToProbed(path, 1.3);
				}
			}
		}
		return false;
	}

	/** The spider gives up the retreat. The attack goals take over. */
	private void fight() {
		this.state().retreat = false;
		this.spider.getNavigation().stop();
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
	}
}
