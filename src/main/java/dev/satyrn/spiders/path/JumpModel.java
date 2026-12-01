// Model of the jump of a climber across a gap. The path finder uses it to find jump moves.
package dev.satyrn.spiders.path;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;

public final class JumpModel {
	/** Extra cost of a jump, in blocks of walking. A jump is a last resort. */
	public static final float JUMP_MALUS = 8.0F;
	/** The largest drop between the launch cell and the landing cell, in blocks. */
	public static final int MAX_DROP = 3;

	/** The angle in degrees by which a spider tilts its front up in a jump. */
	public static final float JUMP_PITCH = 25.0F;
	/** The time in ticks in which the tilt eases out after the landing. */
	public static final int POSE_EASE_TICKS = 5;

	/** Horizontal speed of a path jump at the launch, in blocks per tick. A plain jump reaches only 1.2 blocks. */
	public static final float LEAP_SPEED = 0.55F;
	/** Vertical speed of a path jump at the launch, in blocks per tick. It equals the jump power of a spider. */
	public static final float LEAP_VERTICAL = 0.42F;

	/** Measured by the game test jumpReachMatchesModel (4.1, 4.8, 5.0 and 5.4 blocks), less 0.5 for the landing and 1 for margin. */
	/** The reach of a jump at LEAP_SPEED for each drop, measured from the edge of the floor, in blocks. */
	private static final float[] REACH = { 4.1F, 4.8F, 5.0F, 5.4F };

	/**
	 * The largest drop to a floor landing without fall damage. The fall counts from the apex, {@value #APEX} blocks above
	 * the launch, and damage starts above 3 blocks. A wall landing has no limit, because a clinging mob does not fall.
	 */
	public static final int MAX_FLOOR_DROP = 1;

	private static final int[] MAX_GAP = { 2, 3, 3, 3 };

	/** The largest gap to a wall face. The leap aims at the face, so the reach for a wall is the reach of one drop less. */
	private static final int[] MAX_FACE_GAP = { 2, 3, 4, 4 };

	private JumpModel() {
	}

	/** Returns the largest gap, in empty blocks, that a jump crosses to a wall face that is the given drop below. */
	public static int maxFaceGap(int drop) {
		return MAX_FACE_GAP[Math.max(0, Math.min(MAX_DROP, drop))];
	}

	/** Returns the largest gap, in empty blocks, that a jump crosses to a landing that is the given drop below. */
	public static int maxGap(int drop) {
		return MAX_GAP[Math.max(0, Math.min(MAX_DROP, drop))];
	}

	/**
	 * Returns the horizontal launch speed for a landing at a horizontal distance from the launch point. The reach is in
	 * proportion to the speed. The launch point is 0.4 block before the edge, so that distance is added to the reach.
	 */
	public static float leapSpeed(double distance, int drop) {
		// The mob must arrive at the height of the landing, not below it, so the speed is for a landing 1 block higher.
		float reach = REACH[Math.max(0, Math.min(MAX_DROP, drop - 1))] + 0.4F;
		return Mth.clamp((float) (LEAP_SPEED * distance / reach), 0.15F, LEAP_SPEED);
	}

	/** The height of the apex of the arc above the launch cell, in blocks. */
	public static final float APEX = 1.25F;
	/** The height of the body of the climber, in blocks. */
	private static final float BODY_HEIGHT = 0.84F;

	/**
	 * Returns true if the cells on the arc from the launch cell to the landing cell are free. The arc is a parabola
	 * with its apex {@value #APEX} blocks above the launch. Each sample checks the cell at the feet and the cell at the
	 * head of the climber.
	 */
	public static boolean arcFree(BlockGetter level, BlockPos launch, BlockPos landing) {
		return firstBlocked(level, launch, landing) == null;
	}

	/** Returns the first cell on the arc that is not free, or null if the arc is free. */
	public static BlockPos firstBlocked(BlockGetter level, BlockPos launch, BlockPos landing) {
		int dx = landing.getX() - launch.getX();
		int dz = landing.getZ() - launch.getZ();
		int drop = launch.getY() - landing.getY();
		int steps = 4 * Math.max(Math.abs(dx), Math.abs(dz));
		for (int i = 0; i <= steps; i++) {
			float t = (float) i / steps;
			// The offsets are relative to the launch cell. A float cannot hold an absolute position far from the origin.
			int ox = Mth.floor(0.5F + dx * t);
			int oz = Mth.floor(0.5F + dz * t);
			float bottom = -drop * t + 4.0F * APEX * t * (1.0F - t);
			BlockPos feet = launch.offset(ox, Mth.floor(bottom), oz);
			BlockPos head = launch.offset(ox, Mth.floor(bottom + BODY_HEIGHT), oz);
			if (!SurfacePathFinder.isFree(level, feet)) {
				return feet;
			}
			if (!SurfacePathFinder.isFree(level, head)) {
				return head;
			}
		}
		return null;
	}
}
