// Replaces the entity data packets of ceiling spiders before the server sends them to a client.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.net.ClimbSync;
import dev.satyrn.spiders.net.NameRewrite;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerImplMixin {
	@ModifyVariable(
		method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V",
		at = @At("HEAD"), argsOnly = true)
	private Packet<?> spiders$rewrite(Packet<?> packet) {
		if ((Object) this instanceof ServerGamePacketListenerImpl game && !ClimbSync.hasMod(game.getPlayer())) {
			return NameRewrite.apply(packet, id -> game.getPlayer().level().getEntity(id));
		}
		return packet;
	}
}
