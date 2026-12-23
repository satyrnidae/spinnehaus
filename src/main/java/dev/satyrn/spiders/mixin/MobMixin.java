// Hooks the tick, AI step, and save methods of a mob for climbers.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.net.ClimbSync;
import dev.satyrn.spiders.net.NameRewrite;
import dev.satyrn.spiders.net.PathDebugSync;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.spawn.SpawnHooks;
import java.util.Objects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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
				spiders$spiderTick(level, spider, state);
			}
			spiders$sendPath(mob);
			boolean ceiling = state.isOnCeiling();
			if (ceiling != state.sent.ceiling) {
				state.sent.ceiling = ceiling;
				level.getChunkSource().sendToTrackingPlayers(mob, NameRewrite.nameData(mob));
			}
		}
	}

	@Unique
	private static void spiders$spiderTick(ServerLevel level, Spider spider, ClimbState state) {
		((Climber) spider).spiders$brain().tick(Objects.requireNonNull(level), spider);
		spiders$walkOnAfterKill(spider, state.behavior.lastTarget);
		SpiderHouse.noteTarget(spider, spider.getTarget());
		state.behavior.lastTarget = spider.getTarget();
		if (spider.tickCount % 20 == 0) {
			SpiderHouse.prune(level, spider);
			SpiderHouse.tickHome(spider);
			PathDebugSync.updateHouse(spider, SpiderHouse.cells(spider));
		}
	}

	/** A spider whose target died walks on at once. Without this it waits for the random stroll for some seconds. */
	@Unique
	private static void spiders$walkOnAfterKill(Spider spider, LivingEntity lost) {
		// A spider with a house far away goes home with the return goal instead.
		if (lost == null || spider.getTarget() != null || lost.isAlive() && !lost.isRemoved()
			|| SpiderHouse.nearest(spider) != null && !SpiderHouse.isAtHome(spider)) {
			return;
		}
		for (WrappedGoal wrapped : ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
			if (wrapped.getGoal() instanceof RandomStrollGoal stroll) {
				stroll.trigger();
			}
		}
	}

	/** Sends the path preview. A jump keeps the last one. */
	@Unique
	private static void spiders$sendPath(Mob mob) {
		if (mob.getNavigation() instanceof SurfaceNavigation<?> navigation && !navigation.isJumping()) {
			Vec3 target = navigation.steeringTarget();
			PathDebugSync.update(mob, target == null ? null : navigation.getPath(), target);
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
			s.sent.ceiling = s.isOnCeiling();
			if ((Object) this instanceof Spider spider) {
				SpiderHouse.load(spider, input);
			}
		}
	}
}
