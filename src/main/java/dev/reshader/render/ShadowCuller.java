package dev.reshader.render;

import org.joml.Matrix4fc;

/**
 * Decides which boxes are worth drawing into the shadow map. All coordinates are relative to
 * the camera.
 *
 * <p>A box is drawn when it lies inside the volume the shadow map covers, within the pack's
 * distance limit, and - unless that is switched off - somewhere it can throw a shadow into the
 * picture. The last set is the camera's view pyramid swept towards the light: whatever lies
 * between something visible and the light. It is bounded by the sides of the pyramid that face
 * away from the light and by the planes that run through the pyramid's outline as the light sees
 * it.
 */
public final class ShadowCuller {
	/** Lets the view-dependent part be switched off, to compare what is drawn with and without it. */
	public static volatile boolean viewCulling = !"false".equals(System.getProperty("reshader.shadow.viewCulling"));

	public static final int OUTSIDE = 0;
	public static final int PARTIAL = 1;
	public static final int INSIDE = 2;

	/** Six planes of the shadow volume, at most three sides of the view pyramid and two outline planes. */
	private static final int MAX_PLANES = 12;

	/** Shadows are blurred and offset by packs; casters this far outside the exact set are kept. */
	private static final float VIEW_MARGIN = 3.0f;

	// Inside is where nx * x + ny * y + nz * z + d >= 0.
	private final float[] nx = new float[MAX_PLANES];
	private final float[] ny = new float[MAX_PLANES];
	private final float[] nz = new float[MAX_PLANES];
	private final float[] d = new float[MAX_PLANES];
	private int count;
	private int viewPlanes;

	private float limit = Float.POSITIVE_INFINITY;
	private float safeZone;

	// Scratch space for the four sides and edges of the view pyramid.
	private final float[] sideX = new float[4];
	private final float[] sideY = new float[4];
	private final float[] sideZ = new float[4];
	private final float[] edgeX = new float[4];
	private final float[] edgeY = new float[4];
	private final float[] edgeZ = new float[4];
	private final boolean[] keep = new boolean[4];

	/**
	 * Starts over with the volume of a shadow map.
	 *
	 * @param shadowViewProjection the shadow map's projection times its view matrix
	 * @param maxDistance          boxes further than this from the camera along any axis are left out
	 */
	public void reset(Matrix4fc shadowViewProjection, double maxDistance) {
		this.count = 0;
		this.viewPlanes = 0;
		this.safeZone = 0.0f;
		this.limit = maxDistance < 1.0e9 ? (float) maxDistance : Float.POSITIVE_INFINITY;

		Matrix4fc m = shadowViewProjection;
		this.add(m.m03() + m.m00(), m.m13() + m.m10(), m.m23() + m.m20(), m.m33() + m.m30());
		this.add(m.m03() - m.m00(), m.m13() - m.m10(), m.m23() - m.m20(), m.m33() - m.m30());
		this.add(m.m03() + m.m01(), m.m13() + m.m11(), m.m23() + m.m21(), m.m33() + m.m31());
		this.add(m.m03() - m.m01(), m.m13() - m.m11(), m.m23() - m.m21(), m.m33() - m.m31());
		this.add(m.m03() + m.m02(), m.m13() + m.m12(), m.m23() + m.m22(), m.m33() + m.m32());
		this.add(m.m03() - m.m02(), m.m13() - m.m12(), m.m23() - m.m22(), m.m33() - m.m32());
	}

	/**
	 * Boxes that touch the cube of this half size around the camera are drawn whatever the camera
	 * sees and whatever the shadow map covers. Packs that record the blocks around the player
	 * while drawing the shadow map ask for this.
	 */
	public void setSafeZone(float halfSize) {
		this.safeZone = Math.max(0.0f, halfSize);
	}

	/**
	 * Leaves out what cannot throw a shadow into the camera's view.
	 *
	 * @param viewProjection the camera's projection times its rotation; the depth convention does not matter
	 * @param lightX         the direction towards the light, in world space
	 * @return whether the view could be used; only a perspective view can
	 */
	public boolean limitToView(Matrix4fc viewProjection, float lightX, float lightY, float lightZ) {
		this.count -= this.viewPlanes;
		this.viewPlanes = 0;
		float lightLength = (float) Math.sqrt(lightX * lightX + lightY * lightY + lightZ * lightZ);
		if (!(lightLength > 1.0e-6f)) return false;
		lightX /= lightLength;
		lightY /= lightLength;
		lightZ /= lightLength;

		// The rows that produce a point's clip-space w, x and y.
		Matrix4fc m = viewProjection;
		float wx = m.m03(), wy = m.m13(), wz = m.m23(), ww = m.m33();
		float ax = m.m00(), ay = m.m10(), az = m.m20(), aw = m.m30();
		float bx = m.m01(), by = m.m11(), bz = m.m21(), bw = m.m31();

		// The eye is the one point all three rows send to zero. It is not quite the camera's
		// position: the game folds view bobbing into its projection. A view without such a point
		// is not a perspective one.
		float det = wx * (ay * bz - az * by) - wy * (ax * bz - az * bx) + wz * (ax * by - ay * bx);
		if (!(Math.abs(det) > 1.0e-6f)) return false;
		float eyeX = (-ww * (ay * bz - az * by) - wy * (az * bw - aw * bz) + wz * (ay * bw - aw * by)) / det;
		float eyeY = (wx * (az * bw - aw * bz) + ww * (ax * bz - az * bx) + wz * (aw * bx - ax * bw)) / det;
		float eyeZ = (wx * (aw * by - ay * bw) - wy * (aw * bx - ax * bw) - ww * (ax * by - ay * bx)) / det;
		if (!(Math.abs(eyeX) + Math.abs(eyeY) + Math.abs(eyeZ) < 1.0e4f)) return false;

		// The sides of the pyramid in turn: left, top, right, bottom.
		for (int side = 0; side < 4; side++) {
			boolean horizontal = (side & 1) == 0;
			float sign = side == 0 || side == 3 ? 1.0f : -1.0f;
			float x = wx + sign * (horizontal ? ax : bx);
			float y = wy + sign * (horizontal ? ay : by);
			float z = wz + sign * (horizontal ? az : bz);
			float length = (float) Math.sqrt(x * x + y * y + z * z);
			if (!(length > 1.0e-6f)) return false;
			this.sideX[side] = x / length;
			this.sideY[side] = y / length;
			this.sideZ[side] = z / length;
			// A side the light shines onto from outside bounds nothing: casters beyond it reach into the view.
			this.keep[side] = this.sideX[side] * lightX + this.sideY[side] * lightY + this.sideZ[side] * lightZ >= 0.0f;
		}

		// Where two sides meet, an edge runs from the eye into the distance; w grows that way.
		for (int edge = 0; edge < 4; edge++) {
			int next = (edge + 1) & 3;
			float x = this.sideY[edge] * this.sideZ[next] - this.sideZ[edge] * this.sideY[next];
			float y = this.sideZ[edge] * this.sideX[next] - this.sideX[edge] * this.sideZ[next];
			float z = this.sideX[edge] * this.sideY[next] - this.sideY[edge] * this.sideX[next];
			if (x * wx + y * wy + z * wz < 0.0f) {
				x = -x;
				y = -y;
				z = -z;
			}
			this.edgeX[edge] = x;
			this.edgeY[edge] = y;
			this.edgeZ[edge] = z;
		}

		int first = this.count;
		for (int side = 0; side < 4; side++) {
			if (this.keep[side]) this.addView(this.sideX[side], this.sideY[side], this.sideZ[side], eyeX, eyeY, eyeZ);

			int next = (side + 1) & 3;
			if (this.keep[side] == this.keep[next]) continue;
			// The edge between a side that stays and one that goes is part of the outline: the
			// plane through it and the light's direction closes the swept volume.
			float ex = this.edgeX[side];
			float ey = this.edgeY[side];
			float ez = this.edgeZ[side];
			float x = ey * lightZ - ez * lightY;
			float y = ez * lightX - ex * lightZ;
			float z = ex * lightY - ey * lightX;
			float length = (float) Math.sqrt(x * x + y * y + z * z);
			if (!(length > 1.0e-4f)) continue;
			// The pyramid lies on the inner side of it.
			float facing = 0.0f;
			for (int other = 0; other < 4; other++) {
				facing += x * this.edgeX[other] + y * this.edgeY[other] + z * this.edgeZ[other];
			}
			float scale = (facing < 0.0f ? -1.0f : 1.0f) / length;
			this.addView(x * scale, y * scale, z * scale, eyeX, eyeY, eyeZ);
		}
		this.viewPlanes = this.count - first;
		return true;
	}

	/** Whether the camera's view narrows down what is drawn. */
	public boolean limitedToView() {
		return this.viewPlanes > 0;
	}

	private void add(float x, float y, float z, float w) {
		float length = (float) Math.sqrt(x * x + y * y + z * z);
		if (!(length > 0.0f)) return;
		int index = this.count++;
		this.nx[index] = x / length;
		this.ny[index] = y / length;
		this.nz[index] = z / length;
		this.d[index] = w / length;
	}

	/** Adds a plane through the eye, moved outwards by the margin. */
	private void addView(float x, float y, float z, float eyeX, float eyeY, float eyeZ) {
		int index = this.count++;
		this.nx[index] = x;
		this.ny[index] = y;
		this.nz[index] = z;
		this.d[index] = VIEW_MARGIN - (x * eyeX + y * eyeY + z * eyeZ);
	}

	@Override
	public String toString() {
		StringBuilder text = new StringBuilder("ShadowCuller[limit " + this.limit + ", safe zone " + this.safeZone);
		for (int i = 0; i < this.count; i++) {
			text.append(i == this.count - this.viewPlanes ? "; view" : i == 0 ? "; volume" : "")
				.append(String.format(java.util.Locale.ROOT, " (%.2f %.2f %.2f | %.1f)", this.nx[i], this.ny[i], this.nz[i], this.d[i]));
		}
		return text.append(']').toString();
	}

	/** Whether any part of the box needs drawing. */
	public boolean test(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		return this.intersect(minX, minY, minZ, maxX, maxY, maxZ) != OUTSIDE;
	}

	/**
	 * @return {@link #OUTSIDE} when nothing in the box needs drawing, {@link #INSIDE} when any box
	 * within it does, {@link #PARTIAL} when smaller boxes within it have to be looked at one by one
	 */
	public int intersect(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		float limit = this.limit;
		if (minX > limit || maxX < -limit || minY > limit || maxY < -limit || minZ > limit || maxZ < -limit) return OUTSIDE;
		boolean inside = minX >= -limit && maxX <= limit && minY >= -limit && maxY <= limit && minZ >= -limit && maxZ <= limit;

		float safe = this.safeZone;
		boolean spared = false;
		if (safe > 0.0f && minX <= safe && maxX >= -safe && minY <= safe && maxY >= -safe && minZ <= safe && maxZ >= -safe) {
			if (inside && minX >= -safe && maxX <= safe && minY >= -safe && maxY <= safe && minZ >= -safe && maxZ <= safe) return INSIDE;
			spared = true;
		}

		for (int i = 0, n = this.count; i < n; i++) {
			float x = this.nx[i];
			float y = this.ny[i];
			float z = this.nz[i];
			float offset = this.d[i];
			// The corner furthest along the plane's normal decides whether any of the box is inside...
			float far = x * (x >= 0.0f ? maxX : minX) + y * (y >= 0.0f ? maxY : minY) + z * (z >= 0.0f ? maxZ : minZ) + offset;
			if (far < 0.0f) return spared ? PARTIAL : OUTSIDE;
			// ...and the opposite one whether all of it is.
			float near = x * (x >= 0.0f ? minX : maxX) + y * (y >= 0.0f ? minY : maxY) + z * (z >= 0.0f ? minZ : maxZ) + offset;
			if (near < 0.0f) inside = false;
		}
		return inside ? INSIDE : PARTIAL;
	}
}
