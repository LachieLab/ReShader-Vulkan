package net.irisshaders.iris.api.v0;

import org.joml.Matrix4f;

@FunctionalInterface
public interface IrisShadowRenderCallback {
	void renderShadow(Matrix4f modelView, Matrix4f projection, double cameraX, double cameraY, double cameraZ, float partialTick);
}
