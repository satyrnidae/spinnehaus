// Leap goal for a climber. The mob leaps along the surface that it stands on.
// Ported from BetterLeapAtTargetGoal in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.web.SpiderWebs;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

public class BetterLeapAtTargetGoal<T extends Mob & Climber> extends Goal {
	/** The squared distance below which a spider bites and does not pounce. */
	private static final double MIN_POUNCE_DIST_SQ = 6.25;

	private final T leaper;
	private final float leapMotionY;
	private LivingEntity target;
	private Vec3 forward = Vec3.ZERO;
	private Vec3 upward = Vec3.ZERO;
	/** The launch velocity of a pounce, or null if the next leap is a surface leap. */
	private Vec3 pounce;
	/** True after the spider hit the target in the current leap. */
	private boolean struck;
	/** The tick before which the spider waits for its web to land. */
	private int holdUntil;

	public BetterLeapAtTargetGoal(T leaper, float leapMotionY) {
		this.leaper = leaper;
		this.leapMotionY = leapMotionY;
		this.setFlags(EnumSet.of(Flag.JUMP, Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (this.leaper.isVehicle()) {
			return false;
		}
		this.target = this.leaper.getTarget();
		this.pounce = null;
		if (this.target == null || !this.leaper.onGround()) {
			return false;
		}
		if (this.preparePounce()) {
			return true;
		}
		if (this.leaper.tickCount < this.holdUntil) {
			return false;
		}
		Orientation orientation = this.leaper.spiders$state().orientation;
		Vec3 up = orientation.getGlobal(this.leaper.getYRot(), -90.0F);
		Vec3 diff = this.target.position().subtract(this.leaper.position());
		Vec3 dot = up.scale(up.dot(diff));
		Vec3 projected = diff.subtract(dot);
		double distSq = projected.lengthSqr();
		if (distSq >= 4.0 && distSq <= 16.0 && dot.lengthSqr() <= 1.2F && this.leaper.getRandom().nextInt(5) == 0) {
			this.forward = projected.normalize();
			this.upward = up.normalize();
			return true;
		}
		return false;
	}

	/**
	 * Gets a pounce ready. Returns true if the spider may pounce now. This has side effects: a spider first throws a web
	 * at a target that is not webbed, then waits for it to land. The throw stays here, so the goal takes no flags for it.
	 */
	private boolean preparePounce() {
		SpidersConfig.Pounce options = SpidersConfig.pounce;
		if (!options.enabled || !this.target.isAlive() || this.leaper.distanceToSqr(this.target) > options.range * options.range
			|| this.leaper.distanceToSqr(this.target) < MIN_POUNCE_DIST_SQ
			|| !this.leaper.getSensing().hasLineOfSight(this.target) || this.leaper.tickCount < this.holdUntil) {
			return false;
		}
		if (!SpiderWebs.isWebbed(this.target) && SpiderWebs.tryThrow(this.leaper, this.target)) {
			this.holdUntil = this.leaper.tickCount + options.webWaitTicks;
			return false;
		}
		if (this.leaper.getRandom().nextInt(5) != 0) {
			return false;
		}
		Vec3 from = this.leaper.position().add(0.0, this.leaper.getBbHeight() * 0.5, 0.0);
		Vec3 to = this.target.position().add(0.0, this.target.getBbHeight() * 0.5, 0.0);
		Optional<Vec3> velocity = PounceMath.launchVelocity(from, to, options.maxSpeed);
		if (velocity.isEmpty() || !this.arcFree(from, to, velocity.get())) {
			return false;
		}
		this.pounce = velocity.get();
		return true;
	}

	/** Returns true if the body of the spider has room at each point of the flight, up to the point at the target. */
	private boolean arcFree(Vec3 from, Vec3 to, Vec3 velocity) {
		List<Vec3> points = PounceMath.trajectory(from, velocity, 80);
		for (Vec3 point : points) {
			if (point.distanceTo(to) < 0.75) {
				return true;
			}
			if (!this.leaper.level().noCollision(this.leaper, this.leaper.getBoundingBox().move(point.subtract(from)))) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		return !this.leaper.onGround();
	}

	/** The leap holds the move flag, so the melee goal is stopped. The spider bites once when it touches the target. */
	@Override
	public void tick() {
		if (!this.struck && this.target != null && this.target.isAlive()
			&& this.leaper.level() instanceof ServerLevel level
			&& this.leaper.getBoundingBox().inflate(0.3).intersects(this.target.getBoundingBox())) {
			this.struck = true;
			this.leaper.doHurtTarget(level, this.target);
		}
	}

	@Override
	public void start() {
		this.struck = false;
		Vec3 jump;
		if (this.pounce != null) {
			jump = this.pounce;
			this.pounce = null;
		} else {
			Vec3 motion = this.leaper.getDeltaMovement();
			jump = this.forward;
			if (jump.lengthSqr() > 1.0E-7) {
				jump = jump.normalize().scale(0.4).add(motion.scale(0.2));
			}
			jump = jump.add(this.upward.scale(this.leapMotionY));
			jump = new Vec3(jump.x * (1 - Math.abs(this.upward.x)), jump.y, jump.z * (1 - Math.abs(this.upward.z)));
		}
		this.leaper.setDeltaMovement(jump);
		Orientation orientation = this.leaper.spiders$state().orientation;
		float rx = (float) orientation.localZ.dot(jump);
		float ry = (float) orientation.localX.dot(jump);
		this.leaper.setYRot(270.0F - (float) Math.toDegrees(Mth.atan2(rx, ry)));
	}
}
