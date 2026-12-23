// Unit tests for the ballistic solver of the spider pounce.
package dev.satyrn.spiders.control;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PounceMathTest {
	private static final double MAX_SPEED = 1.2;

	private static double closest(Vec3 from, Vec3 velocity, Vec3 target) {
		double best = Double.MAX_VALUE;
		for (Vec3 point : PounceMath.trajectory(from, velocity, 80)) {
			best = Math.min(best, point.distanceTo(Objects.requireNonNull(target)));
		}
		return best;
	}

	@Test
	void reachesTargetBelow() {
		Vec3 from = new Vec3(0, 10, 0);
		Vec3 to = new Vec3(4, 0, 0);
		Optional<Vec3> velocity = PounceMath.launchVelocity(from, to, MAX_SPEED);
		assertTrue(velocity.isPresent());
		assertTrue(velocity.get().length() <= MAX_SPEED + 1.0E-9);
		assertTrue(closest(from, velocity.get(), to) < 0.5);
	}

	@Test
	void reachesTargetOnSameLevel() {
		Vec3 from = new Vec3(0, 0, 0);
		Vec3 to = new Vec3(6, 0, 0);
		Optional<Vec3> velocity = PounceMath.launchVelocity(from, to, MAX_SPEED);
		assertTrue(velocity.isPresent());
		assertTrue(closest(from, velocity.get(), to) < 0.5);
	}

	@Test
	void emptyWhenTooFar() {
		assertEquals(Optional.empty(), PounceMath.launchVelocity(new Vec3(0, 0, 0), new Vec3(40, 0, 0), MAX_SPEED));
	}

	@Test
	void trajectoryHasOnePointForEachTick() {
		List<Vec3> points = PounceMath.trajectory(new Vec3(0, 0, 0), new Vec3(1, 0, 0), 5);
		assertEquals(5, points.size());
		assertEquals(1.0, points.get(0).x, 1.0E-9);
	}
}
