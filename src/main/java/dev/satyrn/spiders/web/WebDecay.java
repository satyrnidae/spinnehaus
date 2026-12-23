// Saved list of thrown webs and the game time at which each one decays. House webs are not in this list.
package dev.satyrn.spiders.web;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.satyrn.spiders.SpidersMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.NonNull;

public class WebDecay extends SavedData {
	/** The time in ticks between two checks of the list. */
	private static final int CHECK_INTERVAL = 20;

	public record Entry(BlockPos pos, long expiry) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(e -> e.pos()),
			Codec.LONG.fieldOf("expiry").forGetter(e -> e.expiry()))
			.apply(i, (pos, expiry) -> new Entry(pos, Objects.requireNonNull(expiry))));
	}

	public static final @NonNull Codec<@NonNull WebDecay> CODEC =
		Objects.requireNonNull(RecordCodecBuilder.create(i -> i
			.group(Entry.CODEC.listOf().optionalFieldOf("webs", List.of()).forGetter(d -> d.entries()))
			.apply(i, WebDecay::new)));
	public static final @NonNull SavedDataType<@NonNull WebDecay> TYPE = new SavedDataType<>(
		SpidersMod.id("web_decay"), WebDecay::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<BlockPos, Long> webs = new HashMap<>();

	public WebDecay() {
	}

	public WebDecay(List<Entry> entries) {
		for (Entry entry : entries) {
			this.webs.put(entry.pos(), entry.expiry());
		}
	}

	public static WebDecay get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	public List<Entry> entries() {
		List<Entry> list = new ArrayList<>(this.webs.size());
		this.webs.forEach((pos, expiry) -> list.add(new Entry(pos, expiry)));
		return list;
	}

	/** Returns the number of webs that wait to decay. */
	public int size() {
		return this.webs.size();
	}

	public void add(BlockPos pos, long expiry) {
		this.webs.put(pos.immutable(), expiry);
		this.setDirty();
	}

	/** Removes the webs that are past their time, and the entries of webs that a player or a block removed. */
	@SuppressWarnings("deprecation")
	public void tick(ServerLevel level) {
		if (this.webs.isEmpty() || level.getGameTime() % CHECK_INTERVAL != 0) {
			return;
		}
		long now = level.getGameTime();
		Iterator<Map.Entry<BlockPos, Long>> it = this.webs.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<BlockPos, Long> entry = it.next();
			BlockPos pos = Objects.requireNonNull(entry.getKey());
			if (!level.hasChunkAt(pos)) {
				continue;
			}
			boolean web = level.getBlockState(pos).is(Blocks.COBWEB);
			if (!web) {
				it.remove();
				this.setDirty();
			} else if (entry.getValue() <= now) {
				level.destroyBlock(pos, false);
				it.remove();
				this.setDirty();
			}
		}
	}
}
