// Hooks the tick, AI step, and save methods of a mob for climbers.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.net.ClimbSync;
import dev.satyrn.spiders.net.NameRewrite;
import dev.satyrn.spiders.net.PathDebugSync;
import dev.satyrn.spiders.spawn.SpawnHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.satyrn.spiders.climb.Orientation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;

@Mixin(Mob.class)
public abstract class MobMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void spiders$aiStep(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && !mob.level().isClientSide()) {
			ClimbPhysics.updateWalkingSide(mob, climber.spiders$state(), climber.spiders$rules());
		}
	}

	/** A spider with a house skips most despawn checks. */
	@Inject(method = "checkDespawn", at = @At("HEAD"), cancellable = true)
	private void spiders$slowDespawn(CallbackInfo ci) {
		if ((Object) this instanceof Spider spider && SpiderHouse.skipsDespawnCheck(spider, spider.getRandom())) {
			ci.cancel();
		}
	}

	@Inject(method = "finalizeSpawn", at = @At("HEAD"))
	private void spiders$spawnReason(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		SpawnGroupData groupData, CallbackInfoReturnable<SpawnGroupData> cir) {
		SpawnHooks.apply((Mob) (Object) this, reason);
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void spiders$tick(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob && mob instanceof Climber climber && mob.level() instanceof ServerLevel level) {
			ClimbState state = climber.spiders$state();
			ClimbSync.sync(mob, state);
			if (mob instanceof Spider spider) {
				((Climber) spider).spiders$brain().tick(level, spider);
				// A spider that loses its target, by a kill or by any other cause, walks on at once. Without this it
				// waits for the random stroll, up to some seconds.
				LivingEntity lost = state.lastTarget;
				// Only a dead target counts. A spider with a house far away goes home with the return goal instead.
				if (lost != null && spider.getTarget() == null && (!lost.isAlive() || lost.isRemoved())
					&& (SpiderHouse.nearest(spider) == null || SpiderHouse.isAtHome(spider))) {
					for (WrappedGoal wrapped
						: ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
						if (wrapped.getGoal() instanceof RandomStrollGoal stroll) {
							stroll.trigger();
						}
					}
				}
				SpiderHouse.noteTarget(spider, spider.getTarget());
				state.lastTarget = spider.getTarget();
				if (spider.tickCount % 20 == 0) {
					SpiderHouse.prune(level, spider);
					SpiderHouse.tickHome(spider);
					PathDebugSync.updateHouse(spider, SpiderHouse.cells(spider));
				}
			}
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
			if ((Object) this instanceof Spider spider) {
				SpiderHouse.save(spider, output);
			}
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
			s.orientation = Orientation.fromNormal(s.attachmentNormal);
			s.sentCeiling = s.isOnCeiling();
			if ((Object) this instanceof Spider spider) {
				SpiderHouse.load(spider, input);
			}
		}
	}
}
