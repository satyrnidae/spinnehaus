// A snowball with a cobweb as its item is a thrown web. It places the web where it hits.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.web.SpiderWebs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Snowball.class)
public abstract class SnowballMixin {
	@Inject(method = "onHit", at = @At("HEAD"))
	private void spiders$web(HitResult hit, CallbackInfo ci) {
		Snowball self = (Snowball) (Object) this;
		if (self.level() instanceof ServerLevel level && self.getItem().is(Items.COBWEB)) {
			SpiderWebs.land(level, self.getOwner(), hit);
		}
	}
}
