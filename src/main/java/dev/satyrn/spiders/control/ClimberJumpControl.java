// Jump control of a climber. A jump can have a direction along the surface normal.
// Ported from ClimberJumpController in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import dev.satyrn.spiders.Climber;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class ClimberJumpControl extends JumpControl {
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

	@Override
	public void tick() {
		this.mob.setJumping(this.jump);
		if (this.jump) {
			this.climber.spiders$state().jumpDirection = this.direction != null ? this.direction.normalize() : null;
		} else if (this.direction == null) {
			this.climber.spiders$state().jumpDirection = null;
		}
		this.jump = false;
	}
}
