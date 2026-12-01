// Hooks the tick, AI step, and save methods of a mob for climbers.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.net.ClimbSync;
import dev.satyrn.spiders.net.NameRewrite;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void spiders$aiStep(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && !mob.level().isClientSide()) {
			ClimbPhysics.updateWalkingSide(mob, climber.spiders$state(), climber.spiders$rules());
		}
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void spiders$tick(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && mob.level() instanceof ServerLevel level) {
			ClimbState state = climber.spiders$state();
			ClimbSync.sync(mob, state);
			boolean ceiling = state.isOnCeiling();
			if (ceiling != state.sentCeiling) {
				state.sentCeiling = ceiling;
				level.getChunkSource().sendToTrackingPlayers(mob, NameRewrite.nameData(mob));
			}
		}
	}

	@Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
	private void spiders$save(ValueOutput output, CallbackInfo ci) {
		if ((Object) this instanceof Climber climber) {
			ClimbState s = climber.spiders$state();
			output.putDouble("SpidersAttachmentNormalX", s.attachmentNormal.x);
			output.putDouble("SpidersAttachmentNormalY", s.attachmentNormal.y);
			output.putDouble("SpidersAttachmentNormalZ", s.attachmentNormal.z);
			output.putInt("SpidersAttachedTicks", s.attachedTicks);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
	private void spiders$load(ValueInput input, CallbackInfo ci) {
		if ((Object) this instanceof Climber climber) {
			ClimbState s = climber.spiders$state();
			Vec3 normal = new Vec3(input.getDoubleOr("SpidersAttachmentNormalX", 0),
				input.getDoubleOr("SpidersAttachmentNormalY", 1), input.getDoubleOr("SpidersAttachmentNormalZ", 0));
			if (normal.lengthSqr() < 1.0E-6) {
				normal = ClimbState.UP;
			}
			s.attachmentNormal = normal.normalize();
			s.prevAttachmentNormal = s.attachmentNormal;
			s.lastAttachmentOrientationNormal = s.attachmentNormal;
			s.attachedTicks = input.getIntOr("SpidersAttachedTicks", ClimbState.MAX_ATTACHED_TICKS);
			s.orientation = dev.satyrn.spiders.climb.Orientation.fromNormal(s.attachmentNormal);
			s.sentCeiling = s.isOnCeiling();
		}
	}
}
