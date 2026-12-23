// Rotates the model of a climber to its surface. The server data comes from the optional payload.
package dev.satyrn.spiders.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.client.ClientClimbStore;
import dev.satyrn.spiders.client.ClimbRenderData;
import dev.satyrn.spiders.client.ClimbRenderStateHolder;
import java.util.Objects;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
		+ "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("RETURN"))
	private void spiders$extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		if (entity instanceof Climber) {
			((ClimbRenderStateHolder) state).spiders$setClimbData(ClientClimbStore.get(entity.getId(), partialTicks));
		}
	}

	@Inject(method = "setupRotations", at = @At("HEAD"))
	private void spiders$rotate(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale,
		CallbackInfo ci) {
		ClimbRenderData data = ((ClimbRenderStateHolder) state).spiders$getClimbData();
		if (data == null) {
			return;
		}
		poseStack.translate(data.offsetX(), data.offsetY(), data.offsetZ());
		// The rotation holds the body yaw. The vanilla code rotates by 180 - bodyRot next, so this undoes that.
		poseStack.rotate(Objects.requireNonNull(data.rotation()));
		poseStack.rotateDegrees(Axis.YP, bodyRot - 180.0F);
	}
}
