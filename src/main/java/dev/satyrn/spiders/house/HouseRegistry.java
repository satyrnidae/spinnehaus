// Saved registry of the spider houses of a world. It maps the id of a spider to the cells of its house.
// A spider reads it to keep its house away from the house of another spider.
package dev.satyrn.spiders.house;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public class HouseRegistry extends SavedData {
	public record Entry(UUID owner, List<BlockPos> cells) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner),
			BlockPos.CODEC.listOf().fieldOf("cells").forGetter(Entry::cells)).apply(i, Entry::new));
	}

	public static final Codec<HouseRegistry> CODEC = RecordCodecBuilder.create(i -> i.group(
		Entry.CODEC.listOf().optionalFieldOf("houses", List.of()).forGetter(HouseRegistry::entries)).apply(i, HouseRegistry::new));
	public static final SavedDataType<HouseRegistry> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath("spiders", "house_registry"), HouseRegistry::new, CODEC,
		DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<UUID, List<BlockPos>> houses = new HashMap<>();

	public HouseRegistry() {
	}

	public HouseRegistry(List<Entry> entries) {
		for (Entry entry : entries) {
			this.houses.put(entry.owner(), List.copyOf(entry.cells()));
		}
	}

	public static HouseRegistry get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	public List<Entry> entries() {
		List<Entry> list = new ArrayList<>(this.houses.size());
		this.houses.forEach((owner, cells) -> list.add(new Entry(owner, cells)));
		return list;
	}

	/** Sets the cells of the house of the owner. An empty list removes the house. */
	public void set(UUID owner, List<BlockPos> cells) {
		List<BlockPos> previous = cells.isEmpty() ? this.houses.remove(owner) : this.houses.put(owner, List.copyOf(cells));
		if (previous != null && !previous.equals(cells) || previous == null && !cells.isEmpty()) {
			this.setDirty();
		}
	}

	/** Returns true if a house of another owner has a cell within the radius of the position. */
	public boolean claimedNear(BlockPos pos, UUID except, double radius) {
		double limit = radius * radius;
		for (Map.Entry<UUID, List<BlockPos>> house : this.houses.entrySet()) {
			if (house.getKey().equals(except)) {
				continue;
			}
			for (BlockPos cell : house.getValue()) {
				if (cell.distSqr(pos) <= limit) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Removes the houses that lost each web. An owner that died or despawned no longer prunes its house, so this call
	 * frees the claim when the webs are gone. A cell in an unloaded chunk counts as a web.
	 */
	public void prune(ServerLevel level) {
		Iterator<Map.Entry<UUID, List<BlockPos>>> it = this.houses.entrySet().iterator();
		while (it.hasNext()) {
			boolean any = false;
			for (BlockPos cell : it.next().getValue()) {
				if (!level.hasChunkAt(cell) || level.getBlockState(cell).is(Blocks.COBWEB)) {
					any = true;
					break;
				}
			}
			if (!any) {
				it.remove();
				this.setDirty();
			}
		}
	}
}
