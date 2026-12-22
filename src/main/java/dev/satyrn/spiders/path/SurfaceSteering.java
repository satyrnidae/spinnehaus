// What the navigation needs from a move control. The control package implements it.
package dev.satyrn.spiders.path;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

public interface SurfaceSteering {
	/** Sets the target and the block side that the path uses. */
	void setWantedPosition(double x, double y, double z, @Nullable BlockPos block, @Nullable Direction side,
		double speedModifier);

	/** Stops the move input. The mob keeps its motion, for example in the air during a jump. */
	void hold();
}
