// Jump control of a climber. A jump can have a direction along the surface normal.
// Ported from ClimberJumpController in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class ClimberJumpControl extends JumpControl {
	/** The air supply in ticks below which a spider stops diving. The full supply is 300 ticks. */
	private static final int MIN_DIVE_AIR = 100;

	private final Mob mob;
	private final Climber climber;
	protected @Nullable Vec3 direction;

	public <T extends Mob & Climber> ClimberJumpControl(T mob) {
		super(mob);
		this.mob = mob;
		this.climber = mob;
	}

	@Override
	public void jump() {
		this.jump(null);
	}

	public void jump(@Nullable Vec3 direction) {
		super.jump();
		this.direction = direction;
	}

	/** Returns true if the next node of the path of the mob is in a lower cell than the mob. */
	private boolean pathGoesDown() {
		Path path = this.mob.getNavigation().getPath();
		if (path == null || path.isDone()) {
			return false;
		}
		return path.getNextNode().y < BlockPos.containing(this.mob.getBoundingBox().getCenter()).getY();
	}

	@Override
	public void tick() {
		// The float goal pushes a swimmer up at every tick. A path under an overhang needs the mob to dive instead.
		// A spider with little air left floats up to breathe.
		if (this.jump && this.direction == null && this.mob.isInWater() && this.mob.getAirSupply() > MIN_DIVE_AIR
			&& this.pathGoesDown()) {
			this.jump = false;
			this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(0.0, -0.04, 0.0));
		}
		this.mob.setJumping(this.jump);
		if (this.jump) {
			this.climber.spiders$state().jumpDirection = this.direction != null ? this.direction.normalize() : null;
		} else if (this.direction == null) {
			this.climber.spiders$state().jumpDirection = null;
		}
		this.jump = false;
	}
}
