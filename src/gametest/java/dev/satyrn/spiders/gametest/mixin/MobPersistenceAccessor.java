// Lets the game tests clear the persistence of a mob. Vanilla can only set it. Only the tests use it.
package dev.satyrn.spiders.gametest.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Mob.class)
public interface MobPersistenceAccessor {
	@Accessor("persistenceRequired")
	void spiderstest$setPersistence(boolean required);
}
