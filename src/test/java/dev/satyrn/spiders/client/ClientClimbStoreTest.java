// Unit tests for the model rotation of a climber. They check that the rotation is continuous and that the blend
// between two ticks takes the short way.
package dev.satyrn.spiders.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.satyrn.spiders.climb.Orientation;
import dev.satyrn.spiders.path.JumpModel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class ClientClimbStoreTest {
	private static final float STEP = 3.0F;

	/** Returns the angle in degrees between two rotations, taking the short way. */
	private static double angle(Quaternionf a, Quaternionf b) {
		double dot = Math.min(1.0, Math.abs(a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w));
		return Math.toDegrees(2.0 * Math.acos(dot));
	}

	private static double headingAngle(Quaternionf a, Quaternionf b) {
		Vector3f ha = a.transform(new Vector3f(0, 0, 1));
		Vector3f hb = b.transform(new Vector3f(0, 0, 1));
		return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, ha.dot(hb)))));
	}

	/** Returns the surface normal after a turn by the angle around the horizontal axis at the given compass angle. */
	private static Vec3 normal(double compass, double turn) {
		double c = Math.toRadians(compass);
		double t = Math.toRadians(turn);
		// The turn tilts the up vector toward the horizontal direction at the compass angle.
		return new Vec3(Math.sin(c) * Math.sin(t), Math.cos(t), Math.cos(c) * Math.sin(t));
	}

	/** Returns the body yaw that the server sends for a climber that looks along a world direction. */
	private static float serverYaw(Vec3 normal, Vec3 heading) {
		return Orientation.fromNormal(normal).getLocalRotation(heading)[0];
	}

	/** The world direction of travel on a turn: it follows the arc, so it is always tangent to the surface. */
	private static Vec3 arcHeading(double compass, double turn) {
		double c = Math.toRadians(compass);
		double t = Math.toRadians(turn);
		return new Vec3(Math.sin(c) * Math.cos(t), -Math.sin(t), Math.cos(c) * Math.cos(t));
	}

	/** The world direction across the turn: it is horizontal and tangent to every surface of the turn. */
	private static Vec3 sideHeading(double compass) {
		double c = Math.toRadians(compass);
		return new Vec3(Math.cos(c), 0.0, -Math.sin(c));
	}

	private static void assertContinuous(boolean along) {
		for (int compass = 0; compass < 360; compass += 15) {
			Quaternionf previous = null;
			double worst = 0.0;
			double worstHeading = 0.0;
			for (double turn = 0.0; turn <= 180.0; turn += STEP) {
				Vec3 n = normal(compass, turn);
				Vec3 h = along ? arcHeading(compass, turn) : sideHeading(compass);
				Quaternionf q = ClientClimbStore.rotation(n, serverYaw(n, h));
				if (previous != null) {
					worst = Math.max(worst, angle(previous, q));
					worstHeading = Math.max(worstHeading, headingAngle(previous, q));
				}
				previous = q;
			}
			assertTrue(worst < 2.0 * STEP + 2.0 && worstHeading < 2.0 * STEP + 2.0, "compass " + compass + " along " + along
				+ ": rotation jumps " + worst + " degrees, heading jumps " + worstHeading + " degrees");
		}
	}

	@Test
	void turnFromFloorToCeilingIsContinuousAlongTheArc() {
		assertContinuous(true);
	}

	@Test
	void turnFromFloorToCeilingIsContinuousAcrossTheArc() {
		assertContinuous(false);
	}

	@Test
	void blendTakesTheShortWay() {
		for (int compass = 0; compass < 360; compass += 15) {
			for (float yaw : new float[] { 0.0F, 90.0F, 179.0F, -179.0F }) {
				for (double turn = 0.0; turn < 180.0; turn += STEP) {
					Quaternionf a = ClientClimbStore.rotation(normal(compass, turn), yaw);
					Quaternionf b = ClientClimbStore.rotation(normal(compass, turn + STEP), yaw);
					Quaternionf mid = new Quaternionf(a).slerp(b, 0.5F);
					double whole = angle(a, b);
					assertTrue(angle(a, mid) <= whole / 2.0 + 0.5 && angle(mid, b) <= whole / 2.0 + 0.5,
						"compass " + compass + " yaw " + yaw + " turn " + turn + ": whole " + whole + " first half "
							+ angle(a, mid) + " second half " + angle(mid, b));
				}
			}
		}
	}

	@Test
	void blendAcrossYawWrapTakesTheShortWay() {
		Vec3 up = new Vec3(0, 1, 0);
		for (double turn : new double[] { 0.0, 60.0, 90.0, 120.0, 180.0 }) {
			Vec3 normal = normal(30.0, turn);
			Quaternionf a = ClientClimbStore.rotation(normal, 179.0F);
			Quaternionf b = ClientClimbStore.rotation(normal, -179.0F);
			Quaternionf mid = new Quaternionf(a).slerp(b, 0.5F);
			assertTrue(angle(a, b) < 3.0, "turn " + turn + ": the yaw wrap is " + angle(a, b) + " degrees");
			assertTrue(angle(a, mid) < 2.0 && angle(mid, b) < 2.0, "turn " + turn + ": the blend leaves the short way");
		}
		assertTrue(up.y > 0.0);
	}

	@Test
	void unitQuaternions() {
		Quaternionf q = ClientClimbStore.rotation(normal(40.0, 100.0), 33.0F);
		assertTrue(Math.abs(q.lengthSquared() - 1.0F) < 1.0E-4F, "length " + q.lengthSquared());
	}

	@Test
	void jumpPoseTiltsFrontUp() {
		for (int compass = 0; compass < 360; compass += 30) {
			for (double turn : new double[] { 0.0, 60.0, 90.0, 150.0 }) {
				Vec3 n = normal(compass, turn);
				float yaw = serverYaw(n, arcHeading(compass, turn));
				// The model front is at -Z in model space.
				Vector3f flat = ClientClimbStore.rotation(n, yaw, 0.0F).transform(new Vector3f(0, 0, -1));
				Vector3f tilted = ClientClimbStore.rotation(n, yaw, 1.0F).transform(new Vector3f(0, 0, -1));
				Vector3f up = new Vector3f((float) n.x, (float) n.y, (float) n.z);
				double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, flat.dot(tilted)))));
				assertTrue(Math.abs(angle - JumpModel.JUMP_PITCH) < 0.5, "compass " + compass + " turn " + turn + ": the tilt is " + angle);
				assertTrue(tilted.dot(up) > flat.dot(up), "compass " + compass + " turn " + turn + ": the front does not go up");
			}
		}
	}

	@Test
	void jumpPoseIsContinuous() {
		for (int compass = 0; compass < 360; compass += 15) {
			Vec3 n = normal(compass, 40.0);
			float yaw = serverYaw(n, arcHeading(compass, 40.0));
			Quaternionf previous = null;
			for (int i = 0; i <= 10; i++) {
				Quaternionf q = ClientClimbStore.rotation(n, yaw, i / 10.0F);
				if (previous != null) {
					assertTrue(angle(previous, q) <= JumpModel.JUMP_PITCH / 10.0 + 1.0, "compass " + compass + " step " + i);
				}
				previous = q;
			}
		}
	}
}
