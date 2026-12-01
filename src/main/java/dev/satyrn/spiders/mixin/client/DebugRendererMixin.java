// Adds the path preview of the spiders to the debug renderer. The renderer sets up the gizmo collector.
package dev.satyrn.spiders.mixin.client;

import dev.satyrn.spiders.client.PathDebugRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugRenderer.class)
public abstract class DebugRendererMixin {
	@Inject(method = "emitGizmos", at = @At("TAIL"))
	private void spiders$emit(Frustum frustum, double camX, double camY, double camZ, float partialTicks,
		CallbackInfo ci) {
		PathDebugRenderer.emit();
	}
}
