// Rewrites the custom name data of a spider for a client that renders it upside down.
// A client flips an entity with the custom name "Dinnerbone". The server keeps the real name.
package dev.satyrn.spiders.net;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.mixin.EntityAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;

public final class NameRewrite {
	public static final String FLIP_NAME = "Dinnerbone";

	private NameRewrite() {
	}

	/** Returns the packet to send to a client. Returns the same packet if nothing changes. */
	@SuppressWarnings("unchecked")
	public static Packet<?> apply(Packet<?> packet, IntFunction<Entity> entities) {
		if (packet instanceof ClientboundSetEntityDataPacket data) {
			return applyData(data, entities);
		}
		if (packet instanceof ClientboundBundlePacket bundle) {
			List<Packet<? super ClientGamePacketListener>> out = new ArrayList<>();
			boolean changed = false;
			for (Packet<? super ClientGamePacketListener> sub : bundle.subPackets()) {
				Packet<? super ClientGamePacketListener> next =
					(Packet<? super ClientGamePacketListener>) apply(sub, entities);
				changed |= next != sub;
				out.add(next);
			}
			return changed ? new ClientboundBundlePacket(out) : packet;
		}
		return packet;
	}

	private static Packet<?> applyData(ClientboundSetEntityDataPacket packet, IntFunction<Entity> entities) {
		Entity entity = entities.apply(packet.id());
		if (!(entity instanceof Climber climber) || !climber.spiders$isOnCeiling()) {
			return packet;
		}
		List<DataValue<?>> items = new ArrayList<>(packet.packedItems().size());
		boolean changed = false;
		int nameId = EntityAccessor.spiders$customName().id();
		int visibleId = EntityAccessor.spiders$customNameVisible().id();
		for (DataValue<?> item : packet.packedItems()) {
			if (item.id() == nameId) {
				items.add(DataValue.create(Objects.requireNonNull(EntityAccessor.spiders$customName()),
					Optional.<Component>of(Component.literal(FLIP_NAME))));
				changed = true;
			} else if (item.id() == visibleId) {
				items.add(DataValue.create(Objects.requireNonNull(EntityAccessor.spiders$customNameVisible()), false));
				changed = true;
			} else {
				items.add(item);
			}
		}
		return changed ? new ClientboundSetEntityDataPacket(packet.id(), items) : packet;
	}

	/** Builds a packet with the real name data. The send path rewrites it if the spider is on a ceiling. */
	public static @NonNull ClientboundSetEntityDataPacket nameData(Entity entity) {
		List<DataValue<?>> items = new ArrayList<>();
		items.add(DataValue.create(Objects.requireNonNull(EntityAccessor.spiders$customName()),
			Optional.ofNullable(entity.getCustomName())));
		items.add(DataValue.create(Objects.requireNonNull(EntityAccessor.spiders$customNameVisible()),
			entity.isCustomNameVisible()));
		return new ClientboundSetEntityDataPacket(entity.getId(), items);
	}
}
