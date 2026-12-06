// A cave spider does not call the finalizeSpawn method of its super class, so it needs its own spawn hook.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.spawn.SpawnHooks;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CaveSpider.class)
public abstract class CaveSpiderMixin {
	@Inject(method = "finalizeSpawn", at = @At("HEAD"))
	private void spiders$spawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		SpawnGroupData groupData, CallbackInfoReturnable<SpawnGroupData> cir) {
		SpawnHooks.apply((CaveSpider) (Object) this, reason);
	}
}
