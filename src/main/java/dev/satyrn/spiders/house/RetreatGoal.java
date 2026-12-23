// Goal of a spider that lost its house while it fled. It runs from its target until the distance is enough to throw a
// web.
// It throws webs from that distance. If it cannot get away, it turns to fight.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.web.SpiderWebs;
import java.util.EnumSet;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.pathfinder.Node;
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
	/** The tick count of the spider when it last had a way away. */
	private int lastWayAway;
	/** The tick count of the spider before which it does not search again. A failed search sets it. */
	private int nextSearch;

	public RetreatGoal(Spider spider) {
		this.spider = spider;
		this.setFlags(Objects.requireNonNull(EnumSet.of(Flag.MOVE)));
	}

	private ClimbState state() {
		return Climber.stateOf(this.spider);
	}

	@Override
	public boolean canUse() {
		if (!this.state().behavior.retreat) {
			return false;
		}
		LivingEntity target = this.spider.getTarget();
		if (target == null || !target.isAlive() || !this.spider.isAlive() || this.spider.isVehicle()) {
			this.state().behavior.retreat = false;
			return false;
		}
		return true;
	}

	@Override
	public void start() {
		this.lastWayAway = this.spider.tickCount;
		this.nextSearch = this.spider.tickCount;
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
			this.lastWayAway = this.spider.tickCount;
			SpiderWebs.tryThrow(this.spider, target);
			return;
		}
		// A spider that walks has a way. The stuck time starts when the path ends.
		if (!this.spider.getNavigation().isDone()) {
			this.lastWayAway = this.spider.tickCount;
		}
		// One search tests many paths, so a spider without a way waits before the next one.
		if (this.spider.tickCount >= this.nextSearch
			&& (this.spider.tickCount % REPATH_TICKS == 0 || this.spider.getNavigation().isDone())) {
			if (this.runAway(target)) {
				this.lastWayAway = this.spider.tickCount;
			} else {
				this.nextSearch = this.spider.tickCount + REPATH_TICKS;
				if (this.spider.tickCount - this.lastWayAway >= STUCK_TICKS) {
					this.fight();
				}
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
				Node end = path == null ? null : path.getEndNode();
				if (path != null && end != null && path.canReach()
					&& target.distanceToSqr(Vec3.atBottomCenterOf(end.asBlockPos())) > now) {
					return navigation.moveToProbed(path, 1.3);
				}
			}
		}
		return false;
	}

	/** The spider gives up the retreat. The attack goals take over. */
	private void fight() {
		this.state().behavior.retreat = false;
		this.spider.getNavigation().stop();
	}

	@Override
	public void stop() {
		this.spider.getNavigation().stop();
	}
}
