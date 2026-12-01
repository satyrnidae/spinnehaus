// Leap goal for a climber. The mob leaps along the surface that it stands on.
// Ported from BetterLeapAtTargetGoal in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.Orientation;
import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

public class BetterLeapAtTargetGoal<T extends Mob & Climber> extends Goal {
	private final T leaper;
	private final float leapMotionY;
	private LivingEntity target;
	private Vec3 forward = Vec3.ZERO;
	private Vec3 upward = Vec3.ZERO;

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
		if (this.target == null || !this.leaper.onGround()) {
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

	@Override
	public boolean canContinueToUse() {
		return !this.leaper.onGround();
	}

	@Override
	public void start() {
		Vec3 motion = this.leaper.getDeltaMovement();
		Vec3 jump = this.forward;
		if (jump.lengthSqr() > 1.0E-7) {
			jump = jump.normalize().scale(0.4).add(motion.scale(0.2));
		}
		jump = jump.add(this.upward.scale(this.leapMotionY));
		jump = new Vec3(jump.x * (1 - Math.abs(this.upward.x)), jump.y, jump.z * (1 - Math.abs(this.upward.z)));
		this.leaper.setDeltaMovement(jump);
		Orientation orientation = this.leaper.spiders$state().orientation;
		float rx = (float) orientation.localZ.dot(jump);
		float ry = (float) orientation.localX.dot(jump);
		this.leaper.setYRot(270.0F - (float) Math.toDegrees(Mth.atan2(rx, ry)));
	}
}
