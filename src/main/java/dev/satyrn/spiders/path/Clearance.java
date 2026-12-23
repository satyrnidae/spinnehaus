// Space that a climber needs in a cell, measured in cells. The path finder uses it to refuse cells that are too small.
package dev.satyrn.spiders.path;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;

/**
 * @param width the cells that the body needs along each axis of the surface
 * @param height the cells that the body and its riders need away from the surface
 */
public record Clearance(int width, int height) {
	/** A margin so that a size of exactly 1.0 or 2.0 blocks does not need an extra cell. */
	private static final double EPSILON = 1.0E-4;

	public static final Clearance DEFAULT = new Clearance(1, 1);

	/**
	 * Returns the clearance of a mob. The height is the height of the mob plus the height of each rider on top of it.
	 * This is more than the real stack, so a rider never hits the roof.
	 */
	public static Clearance of(Mob mob) {
		return new Clearance(cells(mob.getBbWidth()), cells(mob.getBbHeight() + riderHeight(mob)));
	}

	private static double riderHeight(Entity entity) {
		double tallest = 0.0;
		for (Entity passenger : entity.getPassengers()) {
			tallest = Math.max(tallest, passenger.getBbHeight() + riderHeight(passenger));
		}
		return tallest;
	}

	private static int cells(double size) {
		return Math.max(1, (int) Math.ceil(size - EPSILON));
	}

	/**
	 * Returns true if the body fits in the cell when it clings to the side. The body needs free cells away from the
	 * surface. Along each axis of the surface it needs a free run of cells through the cell.
	 */
	public boolean fits(BlockGetter level, BlockPos pos, Direction side) {
		if (this.width <= 1 && this.height <= 1) {
			return true;
		}
		Direction away = side.getOpposite();
		for (int k = 1; k < this.height; k++) {
			if (!SurfacePathFinder.isFree(level, pos.relative(away, k))) {
				return false;
			}
		}
		if (this.width > 1) {
			for (Direction.Axis axis : Direction.Axis.values()) {
				if (axis != side.getAxis() && run(level, pos, Direction.get(Direction.AxisDirection.POSITIVE, axis)) < this.width) {
					return false;
				}
			}
		}
		return true;
	}

	/** Returns the number of free cells in a line through the cell, up to the width. */
	private int run(BlockGetter level, BlockPos pos, Direction positive) {
		int count = 1;
		for (Direction d : new Direction[] { positive, positive.getOpposite() }) {
			for (int i = 1; i < this.width && count < this.width; i++) {
				if (!SurfacePathFinder.isFree(level, pos.relative(Objects.requireNonNull(d), i))) {
					break;
				}
				count++;
			}
		}
		return count;
	}
}
