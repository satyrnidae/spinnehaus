// Gives the game tests the step distance of an entity. Only the tests use it.
package dev.satyrn.spiders.gametest.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityStepAccessor {
	/** The distance at which the entity plays its next step sound. A change means that it played a step. */
	@Accessor("nextStep")
	float spiderstest$nextStep();
}
