// Hooks the travel, jump, and size methods of a living entity for climbers.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void spiders$travel(Vec3 input, CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && !mob.level().isClientSide()) {
			if (ClimbPhysics.travel(mob, climber.spiders$state(), climber.spiders$rules(), input)) {
				ci.cancel();
			}
		}
	}

	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void spiders$jump(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber
			&& ClimbPhysics.jump(mob, climber.spiders$state())) {
			ci.cancel();
		}
	}

	/** A climber moves up and down a wall. The leg animation must count the vertical movement. */
	@ModifyVariable(method = "calculateEntityAnimation", at = @At("HEAD"), argsOnly = true)
	private boolean spiders$animateVertical(boolean useY) {
		return useY || (Object) this instanceof Climber;
	}

	@Inject(method = "getDefaultDimensions", at = @At("RETURN"), cancellable = true)
	private void spiders$dimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
		Object self = this;
		if (self instanceof Spider && !(self instanceof CaveSpider)) {
			cir.setReturnValue(cir.getReturnValue().scale(0.95f / 1.4f, 0.85f / 0.9f));
		}
	}
}
