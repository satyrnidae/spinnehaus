// Gives access to protected methods of a living entity.
package dev.satyrn.spiders.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface LivingEntityInvoker {
	@Invoker("getEffectiveGravity")
	double spiders$effectiveGravity();

	@Invoker("getFlyingSpeed")
	float spiders$flyingSpeed();

	@Invoker("getJumpPower")
	float spiders$jumpPower();

	@Accessor("jumping")
	boolean spiders$jumping();
}
