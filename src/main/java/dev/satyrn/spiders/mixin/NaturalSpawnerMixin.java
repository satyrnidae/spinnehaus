// Applies the deep cave spider rule to the mob that the natural spawner creates.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.spawn.DeepSpiders;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
	/** The spawner has placed the new mob. The rule may swap it for a cave spider at the same place. */
	@ModifyVariable(
		method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;"
			+ "Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;"
			+ "Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;"
			+ "Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;snapTo(DDDFF)V", shift = At.Shift.AFTER),
		ordinal = 0)
	private static Mob spiders$deepCaveSpider(Mob mob) {
		if (mob.level() instanceof ServerLevel level) {
			return DeepSpiders.maybeReplace(level, mob, level.getRandom());
		}
		return mob;
	}
}
