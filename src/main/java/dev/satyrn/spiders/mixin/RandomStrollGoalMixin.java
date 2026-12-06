// A climber that hangs on a wall or a ceiling does not stroll at random. It settles there.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RandomStrollGoal.class)
public abstract class RandomStrollGoalMixin {
	@Shadow
	@Final
	protected PathfinderMob mob;

	@Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
	private void spiders$settleOnWalls(CallbackInfoReturnable<Boolean> cir) {
		if (this.mob instanceof Climber climber && climber.spiders$state().groundSide != Direction.DOWN) {
			cir.setReturnValue(false);
		}
	}
}
