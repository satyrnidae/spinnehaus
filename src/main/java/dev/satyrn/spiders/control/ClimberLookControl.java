// Look control of a climber. It computes the look angles in the local frame of the surface.
// Ported from ClimberLookController in Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.control;

import java.util.Optional;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.path.JumpModel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.phys.Vec3;

public class ClimberLookControl extends LookControl {
	private final Climber climber;

	public <T extends Mob & Climber> ClimberLookControl(T mob) {
		super(mob);
		this.climber = mob;
	}

	private float[] localRotation() {
		Vec3 dir = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getEyeY(), this.wantedZ - this.mob.getZ());
		return this.climber.spiders$state().orientation.getLocalRotation(dir);
	}

	@Override
	protected Optional<Float> getXRotD() {
		// In a jump the mob looks up by the jump pitch, whatever it looks at.
		float pose = this.climber.spiders$state().jumpPose;
		if (pose > 0.0F) {
			return Optional.of(-JumpModel.JUMP_PITCH * pose);
		}
		return Optional.of(this.localRotation()[1]);
	}

	@Override
	protected boolean resetXRotOnTick() {
		// The pitch of a jump must stay. The default look control resets the pitch of a mob that looks at nothing.
		return this.climber.spiders$state().jumpPose <= 0.0F && super.resetXRotOnTick();
	}

	@Override
	protected Optional<Float> getYRotD() {
		return Optional.of(this.localRotation()[0]);
	}
}
