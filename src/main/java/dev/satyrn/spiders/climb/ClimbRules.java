// Rules that decide where a climber may climb and how slippery a surface is.
package dev.satyrn.spiders.climb;

import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.SpidersTags;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public interface ClimbRules {
	/** The default rules for a spider. */
	ClimbRules SPIDER = new ClimbRules() {
	};

	default boolean canClimbOnBlock(BlockState state) {
		return !state.is(SpidersTags.NON_CLIMBABLE);
	}

	default boolean canAttachToSide(Mob mob, Direction side) {
		return true;
	}

	default boolean canClimbInWater() {
		return false;
	}

	default boolean canClimbInLava() {
		return false;
	}

	/** Returns the block friction (for example 0.6) of the block at the position. */
	default float blockFriction(Mob mob, BlockPos pos) {
		BlockState state = mob.level().getBlockState(Objects.requireNonNull(pos));
		float friction = state.getBlock().getFriction();
		if (state.is(SpidersTags.NON_CLIMBABLE)) {
			// Slippery blocks keep the old behavior: slipperiness blends toward 1
			float slip = friction * 0.91f;
			return (1 - (1 - slip) * 0.25f) / 0.91f;
		}
		return friction;
	}

	/** True if rain at the position takes the grip on the side. Floors and ceilings keep it. */
	static boolean rainStops(Level level, Direction side, BlockPos pos) {
		return SpidersConfig.preventClimbingInRain && side.getAxis() != Direction.Axis.Y
			&& level.isRainingAt(Objects.requireNonNull(pos));
	}
}
