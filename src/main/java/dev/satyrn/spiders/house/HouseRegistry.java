// Saved registry of the spider houses of a world. It maps the id of a spider to the cells of its house.
// A house is active, abandoned, or deleted. An active house has an owner and no other spider may claim it. The death or
// despawn of the owner abandons the house. A spider without a house may claim an abandoned house. The registry deletes an
// abandoned house, and its webs, when nobody claims it in time. Social spiders may share an active house. Each member has
// its own entry with the same cells. A new web of one member goes to each entry.
package dev.satyrn.spiders.house;

import com.mojang.serialization.Codec;
import dev.satyrn.spiders.SpidersConfig;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

public class HouseRegistry extends SavedData {
	/** The value of abandonedAt for an active house. */
	private static final long ACTIVE = -1L;

	/** The abandonedAt value is the game time of the abandonment, or -1 for an active house. */
	public record Entry(UUID owner, List<BlockPos> cells, long abandonedAt, boolean social, int kills) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner),
			BlockPos.CODEC.listOf().fieldOf("cells").forGetter(Entry::cells),
			Codec.LONG.optionalFieldOf("abandoned", ACTIVE).forGetter(Entry::abandonedAt),
			Codec.BOOL.optionalFieldOf("social", false).forGetter(Entry::social),
			Codec.INT.optionalFieldOf("kills", 0).forGetter(Entry::kills)).apply(i, Entry::new));

		/** An entry without kills. */
		public Entry(UUID owner, List<BlockPos> cells, long abandonedAt, boolean social) {
			this(owner, cells, abandonedAt, social, 0);
		}
	}

	public static final Codec<HouseRegistry> CODEC = RecordCodecBuilder.create(i -> i.group(
		Entry.CODEC.listOf().optionalFieldOf("houses", List.of()).forGetter(HouseRegistry::entries)).apply(i, HouseRegistry::new));
	public static final SavedDataType<HouseRegistry> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath("spiders", "house_registry"), HouseRegistry::new, CODEC,
		DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<UUID, Entry> houses = new HashMap<>();

	public HouseRegistry() {
	}

	public HouseRegistry(List<Entry> entries) {
		for (Entry entry : entries) {
			this.houses.put(entry.owner(), new Entry(entry.owner(), List.copyOf(entry.cells()), entry.abandonedAt(), entry.social(),
					entry.abandonedAt() == ACTIVE ? HouseBuff.cap(entry.kills()) : 0));
		}
	}

	public static HouseRegistry get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	public List<Entry> entries() {
		return new ArrayList<>(this.houses.values());
	}

	/** Returns the active houses whose first cell passes the test. */
	public List<Entry> activeHouses(Predicate<BlockPos> loaded) {
		List<Entry> result = new ArrayList<>();
		for (Entry entry : this.houses.values()) {
			if (entry.abandonedAt() < 0 && !entry.cells().isEmpty() && loaded.test(entry.cells().get(0))) {
				result.add(entry);
			}
		}
		return result;
	}

	/** Sets the cells of the active house of the owner. An empty list removes the house. */
	public void set(UUID owner, List<BlockPos> cells) {
		this.set(owner, cells, false);
	}

	/**
	 * Sets the cells of the active house of the owner. A social owner may share the house. A new list of cells also goes to
	 * the other members of a shared house, but an empty list removes the entry of the owner only. Returns the other members
	 * that got the new cells.
	 */
	public List<UUID> set(UUID owner, List<BlockPos> cells, boolean social) {
		Entry old = this.houses.get(owner);
		List<UUID> members = social && !cells.isEmpty() && old != null && old.abandonedAt() == ACTIVE
			&& !old.cells().equals(cells) ? this.moveMembers(owner, old.cells(), cells) : new ArrayList<>();
		// A change of the cells keeps the kills of an active house. An abandoned house has none.
		int kills = old != null && old.abandonedAt() == ACTIVE ? old.kills() : 0;
		Entry previous = cells.isEmpty() ? this.houses.remove(owner)
			: this.houses.put(owner, new Entry(owner, List.copyOf(cells), ACTIVE, social, kills));
		if (previous != null && (!previous.cells().equals(cells) || previous.abandonedAt() != ACTIVE
			|| previous.social() != social) || previous == null && !cells.isEmpty()) {
			this.setDirty();
		}
		return members;
	}

	/** Gives the new cells to the other members of a shared house. Returns those members. */
	private List<UUID> moveMembers(UUID owner, List<BlockPos> from, List<BlockPos> to) {
		List<UUID> members = new ArrayList<>();
		for (Entry entry : new ArrayList<>(this.houses.values())) {
			if (!entry.owner().equals(owner) && entry.abandonedAt() == ACTIVE && entry.social() && entry.cells().equals(from)) {
				this.houses.put(entry.owner(), new Entry(entry.owner(), List.copyOf(to), ACTIVE, true, entry.kills()));
				members.add(entry.owner());
				this.setDirty();
			}
		}
		return members;
	}

	/** Returns the cells of the active social house of the owner, or null if the owner has no such house. */
	public @Nullable List<BlockPos> socialCells(UUID owner) {
		Entry entry = this.houses.get(owner);
		return entry == null || entry.abandonedAt() != ACTIVE || !entry.social() ? null : entry.cells();
	}

	/** Returns the house that passes the filter with the cell nearest to the position, within the radius, or null. */
	private @Nullable Entry nearest(BlockPos pos, double radius, Predicate<Entry> filter) {
		double bestDistance = radius * radius;
		Entry best = null;
		for (Entry entry : this.houses.values()) {
			if (!filter.test(entry)) {
				continue;
			}
			for (BlockPos cell : entry.cells()) {
				double distance = cell.distSqr(pos);
				// The first house wins a tie. A cell at exactly the radius counts.
				if (distance < bestDistance || best == null && distance <= bestDistance) {
					best = entry;
					bestDistance = distance;
				}
			}
		}
		return best;
	}

	/**
	 * Lets a social owner join the nearest active social house of another owner with a cell within the radius of the
	 * position. The new member gets the cells of that house. Returns the cells, or null if no house is in range.
	 */
	public List<BlockPos> join(UUID joiner, BlockPos pos, double radius) {
		Entry best = this.nearest(pos, radius,
			entry -> entry.abandonedAt() == ACTIVE && entry.social() && !entry.owner().equals(joiner));
		if (best == null) {
			return null;
		}
		this.houses.put(joiner, new Entry(joiner, best.cells(), ACTIVE, true, best.kills()));
		this.setDirty();
		return best.cells();
	}

	/** Returns the number of mobs that the active house of the owner killed, or 0. */
	public int kills(UUID owner) {
		Entry entry = this.houses.get(owner);
		return entry == null || entry.abandonedAt() != ACTIVE ? 0 : entry.kills();
	}

	/** Returns true if both owners have an active house with the same cells. An owner shares a house with itself. */
	public boolean sharesHouse(UUID a, UUID b) {
		Entry first = this.houses.get(a);
		Entry second = this.houses.get(b);
		return first != null && second != null && first.abandonedAt() == ACTIVE && second.abandonedAt() == ACTIVE
			&& first.cells().equals(second.cells());
	}

	/** Adds a kill to the active house of the owner and to each member that shares it. The count stops at the cap. */
	public void recordKill(UUID owner) {
		this.setKills(owner, entry -> HouseBuff.cap(entry.kills() + 1));
	}

	/** Sets the kills of the house of the owner, and of the members that share it, to 0. */
	public void clearKills(UUID owner) {
		this.setKills(owner, entry -> 0);
	}

	private void setKills(UUID owner, java.util.function.ToIntFunction<Entry> next) {
		Entry base = this.houses.get(owner);
		if (base == null || base.abandonedAt() != ACTIVE) {
			return;
		}
		int kills = next.applyAsInt(base);
		for (Entry entry : new ArrayList<>(this.houses.values())) {
			if (entry.abandonedAt() == ACTIVE && entry.cells().equals(base.cells()) && entry.kills() != kills) {
				this.houses.put(entry.owner(), new Entry(entry.owner(), entry.cells(), ACTIVE, entry.social(), kills));
				this.setDirty();
			}
		}
	}

	/** Returns true if an active house of another owner has the cell. */
	private boolean sharedByOther(UUID owner, BlockPos cell) {
		return this.houses.values().stream().anyMatch(
			entry -> entry.abandonedAt() == ACTIVE && !entry.owner().equals(owner) && entry.cells().contains(cell));
	}

	/** Marks the house of the owner as abandoned at the game time. The first abandonment time stays. */
	public void abandon(UUID owner, long gameTime) {
		Entry entry = this.houses.get(owner);
		if (entry != null && entry.abandonedAt() == ACTIVE) {
			if (entry.cells().stream().anyMatch(cell -> this.sharedByOther(owner, cell))) {
				// Another member still uses the house. The member that left only drops out.
				this.houses.remove(owner);
			} else {
				// An abandoned house keeps no buff.
				this.houses.put(owner, new Entry(owner, entry.cells(), gameTime, entry.social(), 0));
			}
			this.setDirty();
		}
	}

	/**
	 * Gives the nearest abandoned house with a cell within the radius of the position to the new owner. The house becomes
	 * active. Returns the cells, or null if no abandoned house is in range.
	 */
	public List<BlockPos> claim(UUID newOwner, BlockPos pos, double radius) {
		Entry best = this.nearest(pos, radius, entry -> entry.abandonedAt() != ACTIVE);
		if (best == null) {
			return null;
		}
		this.houses.remove(best.owner());
		this.houses.put(newOwner, new Entry(newOwner, best.cells(), ACTIVE, best.social(), 0));
		this.setDirty();
		return best.cells();
	}

	/**
	 * Deletes the abandoned houses that nobody claimed in time. The webs of the house go with it. A house with a cell in an
	 * unloaded chunk stays until the chunk loads, so no web stays behind.
	 */
	public void expire(ServerLevel level) {
		Iterator<Entry> it = this.houses.values().iterator();
		while (it.hasNext()) {
			Entry entry = it.next();
			if (entry.abandonedAt() == ACTIVE || level.getGameTime() - entry.abandonedAt() < SpidersConfig.house.abandonedTicks
				|| entry.cells().stream().anyMatch(cell -> !level.hasChunkAt(cell))) {
				continue;
			}
			for (BlockPos cell : entry.cells()) {
				if (level.getBlockState(cell).is(Blocks.COBWEB) && !this.sharedByOther(entry.owner(), cell)) {
					level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
				}
			}
			it.remove();
			this.setDirty();
		}
	}

	/** Returns true if a house of another owner has a cell within the radius of the position. */
	public boolean claimedNear(BlockPos pos, UUID except, double radius) {
		return this.claimedNear(pos, except, radius, false);
	}

	/** Same as above. If ignoreSocial is true, a social house does not count, because a social spider may share it. */
	public boolean claimedNear(BlockPos pos, UUID except, double radius, boolean ignoreSocial) {
		double limit = radius * radius;
		for (Entry house : this.houses.values()) {
			// An abandoned house is free to claim. It does not keep a new house away.
			if (house.owner().equals(except) || house.abandonedAt() != ACTIVE || ignoreSocial && house.social()) {
				continue;
			}
			for (BlockPos cell : house.cells()) {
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
		Iterator<Entry> it = this.houses.values().iterator();
		while (it.hasNext()) {
			boolean any = false;
			for (BlockPos cell : it.next().cells()) {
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
