// Gives access to the private name data accessors and the step distance of an entity.
package dev.satyrn.spiders.mixin;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityAccessor {
	@Accessor("DATA_CUSTOM_NAME")
	static EntityDataAccessor<Optional<Component>> spiders$customName() {
		throw new AssertionError();
	}

	/** The distance at which the entity plays its next step sound. A change means that it played a step. */
	@Accessor("nextStep")
	float spiders$nextStep();

	@Accessor("DATA_CUSTOM_NAME_VISIBLE")
	static EntityDataAccessor<Boolean> spiders$customNameVisible() {
		throw new AssertionError();
	}
}
