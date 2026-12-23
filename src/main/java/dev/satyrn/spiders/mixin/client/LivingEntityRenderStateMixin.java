// Adds a climb render data field to the living entity render state.
package dev.satyrn.spiders.mixin.client;

import dev.satyrn.spiders.client.ClimbRenderData;
import dev.satyrn.spiders.client.ClimbRenderStateHolder;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements ClimbRenderStateHolder {
	@Unique
	private @Nullable ClimbRenderData spiders$climbData;

	@Override
	public @Nullable ClimbRenderData spiders$getClimbData() {
		return this.spiders$climbData;
	}

	@Override
	public void spiders$setClimbData(@Nullable ClimbRenderData data) {
		this.spiders$climbData = data;
	}
}
