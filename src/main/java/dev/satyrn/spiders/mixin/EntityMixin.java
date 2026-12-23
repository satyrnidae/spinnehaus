// Hooks the move and on-position methods of an entity for climbers. A removed spider abandons its house here.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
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

	/** A spider that despawns is discarded. Its house has no owner then. A chunk unload keeps the house. */
	@Inject(method = "remove", at = @At("HEAD"))
	private void spiders$abandonOnDiscard(Entity.RemovalReason reason, CallbackInfo ci) {
		if (reason == Entity.RemovalReason.DISCARDED
			&& (Object) this instanceof Spider spider
			&& !spider.level().isClientSide()) {
			SpiderHouse.abandon(spider);
		}
	}

	@Shadow
	private float moveDist;

	/**
	 * Vanilla counts only the horizontal distance toward the next step sound, so a climber that moves up a wall is
	 * silent. Before the sound check, the vertical distance of a climber on a wall is added.
	 */
	@Inject(method = "applyMovementEmissionAndPlaySound", at = @At("HEAD"))
	private void spiders$wallSteps(Entity.MovementEmission emission, Vec3 clippedMovement, BlockPos effectPos,
		BlockState effectState, CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber
			&& !mob.isInWater() && (mob.onGround() || mob.horizontalCollision || mob.verticalCollision)
			&& climber.spiders$state().groundSide != Direction.DOWN) {
			// The contact is with a wall or a ceiling, so vanilla sets onGround false. The sound check needs it true.
			mob.setOnGround(true);
			if (climber.spiders$state().groundSide.getAxis() != Direction.Axis.Y) {
				this.moveDist += (float) (Math.abs(clippedMovement.y) * 0.6);
			}
		}
	}

	@Inject(method = "getOnPos(F)Lnet/minecraft/core/BlockPos;", at = @At("RETURN"), cancellable = true)
	private void spiders$onPos(float offset, CallbackInfoReturnable<BlockPos> cir) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && !mob.level().isClientSide()) {
			cir.setReturnValue(ClimbPhysics.adjustedOnPos(mob, climber.spiders$state()));
		}
	}
}
