// Ballistic solver for the pounce of a spider. The model has gravity and no drag.
package dev.satyrn.spiders.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.world.phys.Vec3;

public final class PounceMath {
	/** The gravity of a mob, in blocks per tick squared. */
	public static final double GRAVITY = 0.08;
	/** The longest flight that the solver considers, in ticks. */
	static final int MAX_TICKS = 80;

	private PounceMath() {
	}

	/**
	 * Returns the launch velocity that brings a mob from one point to another. It is empty if the speed would exceed
	 * the limit. A tick adds the velocity to the position, then lowers the vertical velocity by the gravity. The
	 * solver takes the shortest flight whose launch speed is within the limit.
	 */
	public static Optional<Vec3> launchVelocity(Vec3 from, Vec3 to, double maxSpeed) {
		double dx = to.x - from.x;
		double dy = to.y - from.y;
		double dz = to.z - from.z;
		for (int ticks = 1; ticks <= MAX_TICKS; ticks++) {
			double vy = dy / ticks + GRAVITY * (ticks - 1) / 2.0;
			Vec3 velocity = new Vec3(dx / ticks, vy, dz / ticks);
			if (velocity.length() <= maxSpeed) {
				return Optional.of(velocity);
			}
		}
		return Optional.empty();
	}

	/** Returns the position after each of the ticks, for a launch from the point with the velocity. */
	public static List<Vec3> trajectory(Vec3 from, Vec3 velocity, int ticks) {
		List<Vec3> points = new ArrayList<>(ticks);
		Vec3 position = from;
		Vec3 motion = Objects.requireNonNull(velocity);
		for (int i = 0; i < ticks; i++) {
			position = position.add(motion);
			motion = motion.add(0.0, -GRAVITY, 0.0);
			points.add(position);
		}
		return points;
	}
}
