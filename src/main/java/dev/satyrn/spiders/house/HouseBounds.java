// The box around the cells of a house. It has no game registries, so the payload and its JUnit test can use it.
package dev.satyrn.spiders.house;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

public final class HouseBounds {
	private HouseBounds() {
	}

	/** Returns the smallest box that contains every cell, or null if there is no cell. */
	public static @Nullable AABB of(List<BlockPos> cells) {
		AABB box = null;
		for (BlockPos cell : cells) {
			Objects.requireNonNull(cell);
			box = box == null ? new AABB(cell) : box.minmax(new AABB(cell));
		}
		return box;
	}
}
