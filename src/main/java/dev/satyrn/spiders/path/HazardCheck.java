// Check for cells that a spider must not enter or land in. The path finder removes such cells from a path.
package dev.satyrn.spiders.path;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class HazardCheck {
	private HazardCheck() {
	}

	/**
	 * Returns true if the cell holds a block that hurts a mob in it: fire, a campfire, a berry bush, a cactus, powder
	 * snow or a wither rose. A stalagmite needs no entry, because it has collision and no sturdy top face, so no node
	 * is on it.
	 */
	public static boolean isHazard(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(Objects.requireNonNull(pos));
		return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.SWEET_BERRY_BUSH)
			|| state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.WITHER_ROSE);
	}
}
