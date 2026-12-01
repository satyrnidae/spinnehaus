// Hooks the move and on-position methods of an entity for climbers.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.entity.Entity.class)
public abstract class EntityMixin {
	@Inject(method = "move", at = @At("HEAD"))
	private void spiders$moveBefore(MoverType type, Vec3 delta, CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber) {
			ClimbPhysics.beforeMove(mob, climber.spiders$state());
		}
	}

	@Inject(method = "move", at = @At("RETURN"))
	private void spiders$moveAfter(MoverType type, Vec3 delta, CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber) {
			ClimbPhysics.afterMove(mob, climber.spiders$state(), delta);
		}
	}

	@Inject(method = "getOnPos(F)Lnet/minecraft/core/BlockPos;", at = @At("RETURN"), cancellable = true)
	private void spiders$onPos(float offset, CallbackInfoReturnable<BlockPos> cir) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && !mob.level().isClientSide()) {
			cir.setReturnValue(ClimbPhysics.adjustedOnPos(mob, climber.spiders$state()));
		}
	}
}
