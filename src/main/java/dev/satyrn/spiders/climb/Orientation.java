// Orientation of a climber on a surface. It holds the surface normal and the local axes.
// Ported from Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.climb;

import java.util.Objects;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class Orientation {
	public final Vec3 normal;
	public final Vec3 localZ;
	public final Vec3 localY;
	public final Vec3 localX;
	public final float componentZ;
	public final float componentY;
	public final float componentX;
	public final float yaw;
	public final float pitch;

	public Orientation(Vec3 normal, Vec3 localZ, Vec3 localY, Vec3 localX, float componentZ, float componentY,
		float componentX, float yaw, float pitch) {
		this.normal = normal;
		this.localZ = localZ;
		this.localY = localY;
		this.localX = localX;
		this.componentZ = componentZ;
		this.componentY = componentY;
		this.componentX = componentX;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	/** Computes the orientation for a surface normal. */
	public static Orientation fromNormal(Vec3 attachmentNormal) {
		float componentZ = (float) attachmentNormal.z;
		float componentX = (float) attachmentNormal.x;
		float yaw = (float) Math.toDegrees(Math.atan2(componentX, componentZ));

		double yawRad = Math.toRadians(yaw);
		Vec3 axisZ = new Vec3(Math.sin(yawRad), 0, Math.cos(yawRad));
		Vec3 axisY = new Vec3(0, 1, 0);
		Vec3 axisX = new Vec3(Math.sin(yawRad - Math.PI / 2), 0, Math.cos(yawRad - Math.PI / 2));

		componentZ = (float) axisZ.dot(attachmentNormal);
		float componentY = (float) axisY.dot(attachmentNormal);
		componentX = (float) axisX.dot(attachmentNormal);

		float pitch = (float) Math.toDegrees(Math.atan2(Mth.sqrt(componentX * componentX + componentZ * componentZ), componentY));

		double flip = Math.toRadians(flip(componentZ, componentY, componentX, yaw));
		double[][] m = mul(mul(rotY(Math.toRadians(yaw)), rotX(Math.toRadians(pitch))), rotY(flip));
		return new Orientation(attachmentNormal, apply(m, 0, 0, -1), apply(m, 0, 1, 0), apply(m, 1, 0, 0),
			componentZ, componentY, componentX, yaw, pitch);
	}

	/** Returns the extra turn about the up axis in degrees. The client and the server must use the same value. */
	public static float flip(float componentZ, float componentY, float componentX, float yaw) {
		return Math.signum(0.5f - componentY - componentZ - componentX) * yaw;
	}

	public Vec3 getGlobal(float yaw, float pitch) {
		float cy = Mth.cos(yaw * 0.017453292F);
		float sy = Mth.sin(yaw * 0.017453292F);
		float cp = -Mth.cos(-pitch * 0.017453292F);
		float sp = Mth.sin(-pitch * 0.017453292F);
		return this.localX.scale(sy * cp).add(this.localY.scale(sp)).add(this.localZ.scale(cy * cp));
	}

	public Vec3 getLocal(Vec3 global) {
		Objects.requireNonNull(global);
		return new Vec3(this.localX.dot(global), this.localY.dot(global), this.localZ.dot(global));
	}

	/** Returns {yaw, pitch} of a global direction in the local frame. */
	public float[] getLocalRotation(Vec3 global) {
		Vec3 local = this.getLocal(global);
		float yaw = (float) Math.toDegrees(Math.atan2(local.x, local.z)) + 180.0f;
		float pitch = (float) -Math.toDegrees(Math.atan2(local.y, Mth.sqrt((float) (local.x * local.x + local.z * local.z))));
		return new float[] { yaw, pitch };
	}

	private static double[][] rotY(double a) {
		double c = Math.cos(a);
		double s = Math.sin(a);
		return new double[][] { { c, 0, s }, { 0, 1, 0 }, { -s, 0, c } };
	}

	private static double[][] rotX(double a) {
		double c = Math.cos(a);
		double s = Math.sin(a);
		return new double[][] { { 1, 0, 0 }, { 0, c, -s }, { 0, s, c } };
	}

	private static double[][] mul(double[][] a, double[][] b) {
		double[][] r = new double[3][3];
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				r[i][j] = a[i][0] * b[0][j] + a[i][1] * b[1][j] + a[i][2] * b[2][j];
			}
		}
		return r;
	}

	private static Vec3 apply(double[][] m, double x, double y, double z) {
		return new Vec3(m[0][0] * x + m[0][1] * y + m[0][2] * z, m[1][0] * x + m[1][1] * y + m[1][2] * z,
			m[2][0] * x + m[2][1] * y + m[2][2] * z);
	}
}
