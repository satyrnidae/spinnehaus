// Hooks the travel, jump, fall, size and animation methods of a living entity for climbers. It also hooks death and
// damage for the houses of spiders.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.house.HouseTrap;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	/** A spider is 0.95 blocks wide and 0.85 blocks high, in place of the 1.4 and 0.9 blocks of vanilla. */
	@Unique
	private static final float SPIDERS$WIDTH_SCALE = 0.95f / 1.4f;
	@Unique
	private static final float SPIDERS$HEIGHT_SCALE = 0.85f / 0.9f;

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

	/** A climber takes no fall damage. */
	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void spiders$noFallDamage(double fallDistance, float damageModifier, DamageSource damageSource,
		CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Climber) {
			cir.setReturnValue(false);
		}
	}

	/** A spider of a house that kills a mob in the web of the house earns a kill for the house. */
	@Inject(method = "die", at = @At("HEAD"))
	private void spiders$creditHouseKill(DamageSource source, CallbackInfo ci) {
		if ((Object) this instanceof LivingEntity victim && victim.level() instanceof ServerLevel level) {
			HouseTrap.creditKill(level, victim, source.getEntity());
		}
	}

	/** A spider that dies abandons its house. The registry removes the webs later if nobody claims it. */
	@Inject(method = "die", at = @At("HEAD"))
	private void spiders$abandonHouse(DamageSource source, CallbackInfo ci) {
		if ((Object) this instanceof Spider spider && !spider.level().isClientSide()) {
			SpiderHouse.abandon(spider);
		}
	}

	/** A spider with a house that a player attacks stays loaded. */
	@Inject(method = "hurtServer", at = @At("HEAD"))
	private void spiders$persistOnPlayerHit(ServerLevel level, DamageSource source, float damage,
		CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Spider spider) {
			SpiderHouse.noteAttacker(spider, source);
			SpiderHouse.consumeBuff(spider, source);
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
			cir.setReturnValue(cir.getReturnValue().scale(SPIDERS$WIDTH_SCALE, SPIDERS$HEIGHT_SCALE));
		}
	}
}
