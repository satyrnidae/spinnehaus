// Finds the closest point on a smoothed union of collision boxes. It gives a stable attachment point and normal
// at edges and corners. Ported from Spiders 2.0 by TheCyberBrick (LGPL 2.1).
package dev.satyrn.spiders.climb;

import java.util.function.Consumer;

import it.unimi.dsi.fastutil.floats.FloatArrays;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class CollisionSmoothing {
	/** Receives one collision box. */
	@FunctionalInterface
	public interface BoxConsumer {
		void accept(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
	}

	/** Result of a search. */
	public record Point(Vec3 position, Vec3 normal) {
	}

	private CollisionSmoothing() {
	}

	private static float invSqrt(float x) {
		float xhalf = 0.5f * x;
		int i = Float.floatToIntBits(x);
		i = 0x5f3759df - (i >> 1);
		x = Float.intBitsToFloat(i);
		x *= (1.5f - xhalf * x * x);
		return x;
	}

	private static float sampleSdf(float[] erx, float[] ery, float[] erz, float[] ecx, float[] ecy, float[] ecz,
		int count, float px, float py, float pz, float pnx, float pny, float pnz, float x, float y, float z,
		float smoothingRange, float invSmoothingRange, float planeSmoothingRange, float invPlaneSmoothingRange) {
		float sdfDst = 0.0f;
		float planeDst = pnx * (x - px) + pny * (y - py) + pnz * (z - pz);
		for (int i = 0; i < count; i++) {
			float rsx = x - ecx[i];
			float rsy = y - ecy[i];
			float rsz = z - ecz[i];
			float prx = rsx * erx[i];
			float pry = rsy * ery[i];
			float prz = rsz * erz[i];
			float k1 = invSqrt(prx * prx + pry * pry + prz * prz);
			float ellipsoidDst = Mth.sqrt(rsx * rsx + rsy * rsy + rsz * rsz) * (1.0f - 1.0f * k1);
			float h = Mth.clamp(0.5f - 0.5f * (ellipsoidDst + planeDst) * invPlaneSmoothingRange, 0.0f, 1.0f);
			ellipsoidDst = ellipsoidDst + (-planeDst - ellipsoidDst) * h + planeSmoothingRange * h * (1.0f - h);
			if (i == 0) {
				sdfDst = ellipsoidDst;
			} else {
				h = Mth.clamp(0.5f + 0.5f * (ellipsoidDst - sdfDst) * invSmoothingRange, 0.0f, 1.0f);
				sdfDst = ellipsoidDst + (sdfDst - ellipsoidDst) * h - smoothingRange * h * (1.0f - h);
			}
		}
		float h = Mth.clamp(0.5f - 0.5f * (sdfDst + planeDst) * invPlaneSmoothingRange, 0.0f, 1.0f);
		sdfDst = sdfDst + (-planeDst - sdfDst) * h + planeSmoothingRange * h * (1.0f - h);
		return sdfDst;
	}

	private static final class Boxes implements BoxConsumer {
		private int capacity = 16;
		private int size = 0;
		private float[] erx = new float[this.capacity];
		private float[] ery = new float[this.capacity];
		private float[] erz = new float[this.capacity];
		private float[] ecx = new float[this.capacity];
		private float[] ecy = new float[this.capacity];
		private float[] ecz = new float[this.capacity];
		private final Vec3 p;
		private final float boxScale;

		private Boxes(Vec3 p, float boxScale) {
			this.p = p;
			this.boxScale = boxScale;
		}

		@Override
		public void accept(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
			if (this.size == this.capacity) {
				this.capacity = this.capacity + (this.capacity >> 1);
				this.erx = FloatArrays.forceCapacity(this.erx, this.capacity, this.size);
				this.ery = FloatArrays.forceCapacity(this.ery, this.capacity, this.size);
				this.erz = FloatArrays.forceCapacity(this.erz, this.capacity, this.size);
				this.ecx = FloatArrays.forceCapacity(this.ecx, this.capacity, this.size);
				this.ecy = FloatArrays.forceCapacity(this.ecy, this.capacity, this.size);
				this.ecz = FloatArrays.forceCapacity(this.ecz, this.capacity, this.size);
			}
			this.erx[this.size] = 1.0f / ((float) Math.max(maxX - minX, 0.2f) / 2 * this.boxScale);
			this.ery[this.size] = 1.0f / ((float) Math.max(maxY - minY, 0.2f) / 2 * this.boxScale);
			this.erz[this.size] = 1.0f / ((float) Math.max(maxZ - minZ, 0.2f) / 2 * this.boxScale);
			this.ecx[this.size] = (float) ((minX + maxX) / 2 - this.p.x);
			this.ecy[this.size] = (float) ((minY + maxY) / 2 - this.p.y);
			this.ecz[this.size] = (float) ((minZ + maxZ) / 2 - this.p.z);
			this.size++;
		}
	}

	/** Searches the closest point. The consumer supplies all candidate boxes. Returns null if none is close. */
	public static @Nullable Point findClosestPoint(Consumer<BoxConsumer> source, Vec3 pp, Vec3 pn,
		float smoothingRange, float planeSmoothingRange, float boxScale, float dx, int iters, float threshold, Vec3 p) {
		Boxes boxes = new Boxes(p, boxScale);
		source.accept(boxes);
		if (boxes.size == 0) {
			return null;
		}
		float halfThreshold = threshold * 0.5f;
		float plx = (float) (pp.x - p.x);
		float ply = (float) (pp.y - p.y);
		float plz = (float) (pp.z - p.z);
		float pnx = (float) pn.x;
		float pny = (float) pn.y;
		float pnz = (float) pn.z;
		float px = 0.0f;
		float py = 0.0f;
		float pz = 0.0f;
		float invSmoothingRange = 1.0f / smoothingRange;
		float invPlaneSmoothingRange = 1.0f / planeSmoothingRange;
		for (int j = 0; j < iters; j++) {
			float dst = sampleSdf(boxes.erx, boxes.ery, boxes.erz, boxes.ecx, boxes.ecy, boxes.ecz, boxes.size,
				plx, ply, plz, pnx, pny, pnz, px, py, pz, smoothingRange, invSmoothingRange, planeSmoothingRange,
				invPlaneSmoothingRange);
			float fx1 = sampleSdf(boxes.erx, boxes.ery, boxes.erz, boxes.ecx, boxes.ecy, boxes.ecz, boxes.size,
				plx, ply, plz, pnx, pny, pnz, px + dx, py, pz, smoothingRange, invSmoothingRange,
				planeSmoothingRange, invPlaneSmoothingRange);
			float fy1 = sampleSdf(boxes.erx, boxes.ery, boxes.erz, boxes.ecx, boxes.ecy, boxes.ecz, boxes.size,
				plx, ply, plz, pnx, pny, pnz, px, py + dx, pz, smoothingRange, invSmoothingRange,
				planeSmoothingRange, invPlaneSmoothingRange);
			float fz1 = sampleSdf(boxes.erx, boxes.ery, boxes.erz, boxes.ecx, boxes.ecy, boxes.ecz, boxes.size,
				plx, ply, plz, pnx, pny, pnz, px, py, pz + dx, smoothingRange, invSmoothingRange,
				planeSmoothingRange, invPlaneSmoothingRange);
			float gx = dst - fx1;
			float gy = dst - fy1;
			float gz = dst - fz1;
			float m = invSqrt(gx * gx + gy * gy + gz * gz);
			gx *= m;
			gy *= m;
			gz *= m;
			if (Float.isNaN(gx) || Float.isNaN(gy) || Float.isNaN(gz) || Float.isNaN(px) || Float.isNaN(py)
				|| Float.isNaN(pz)) {
				return null;
			}
			float absDst = Math.abs(dst);
			float step = absDst >= halfThreshold ? dst : Math.signum(dst) * halfThreshold;
			px += gx * step;
			py += gy * step;
			pz += gz * step;
			if (absDst < threshold) {
				return new Point(new Vec3(p.x + px, p.y + py, p.z + pz), new Vec3(-gx, -gy, -gz).normalize());
			}
		}
		return null;
	}
}
