package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.reshader.render.HandDrawer;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin implements HandDrawer {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	@Final
	private GameRenderState gameRenderState;

	@Shadow
	@Final
	private RenderBuffers renderBuffers;

	@Shadow
	@Final
	private RenderTarget mainRenderTarget;

	@Shadow
	@Final
	private Projection hudProjection;

	@Shadow
	@Final
	private ProjectionMatrixBuffer hud3dProjectionMatrixBuffer;

	@Shadow
	private void renderItemInHand(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView) {
		throw new AssertionError();
	}

	/**
	 * The game prepares one batch of features at a time, and the level's is still in use when the hands are
	 * drawn in the middle of it; they get a dispatcher and a vertex buffer of their own.
	 */
	@Unique
	private FeatureRenderDispatcher reshader$handDispatcher;

	@Unique
	private StagedVertexBuffer reshader$handVertices;

	@Unique
	private boolean reshader$handVerticesUsed;

	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render"))
	private void reshader$beginWorld(CallbackInfo ci, @Local(ordinal = 0) Matrix4f projectionMatrix) {
		ShaderRenderer.beginWorld((GameRenderer) (Object) this, projectionMatrix);
	}

	@Inject(method = "render3dHud", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand"))
	private void reshader$beginLateHands(CallbackInfo ci) {
		ShaderRenderer.beginLateHands();
	}

	@Inject(method = "render3dHud", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand", shift = At.Shift.AFTER))
	private void reshader$finishWorld(CallbackInfo ci) {
		ShaderRenderer.finishWorld();
	}

	/**
	 * A mod that takes a picture of the world without the hands leaves out all of render3dHud, and the pack's last passes
	 * with it. They are run here, or what is drawn next (a menu) would still be taken for part of the world.
	 */
	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void reshader$finishWorldWithoutHands(CallbackInfo ci) {
		if (ShaderRenderer.isRenderingWorld()) ShaderRenderer.finishWorld();
	}

	/** The hand is drawn into the world's depth buffer (squashed towards the camera) rather than over a cleared one. */
	@WrapWithCondition(
		method = "render3dHud",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearDepthTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V")
	)
	private boolean reshader$keepWorldDepth(CommandEncoder encoder, GpuTexture texture, double depth) {
		// A depth buffer the game keeps for the hands alone holds nothing of the world, and is cleared as ever.
		return !ShaderRenderer.isRenderingWorld() || texture != this.mainRenderTarget.getDepthTexture();
	}

	@WrapOperation(
		method = "render3dHud",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lnet/minecraft/client/renderer/Projection;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
		)
	)
	private GpuBufferSlice reshader$handProjection(ProjectionMatrixBuffer buffer, Projection projection, Operation<GpuBufferSlice> original) {
		if (!ShaderRenderer.isRenderingWorld()) return original.call(buffer, projection);
		return buffer.getBuffer(ShaderRenderer.handProjection(projection.getMatrix(new Matrix4f())));
	}

	@Override
	public void reshader$drawHands() {
		if (this.reshader$handDispatcher == null) {
			this.reshader$handVertices = new StagedVertexBuffer(() -> "ReShader hands", 262144);
			this.reshader$handDispatcher = new FeatureRenderDispatcher(
				this.renderBuffers, this.minecraft.getModelManager(), this.minecraft.getAtlasManager(), this.minecraft.font, this.gameRenderState
			);
			((FeatureRenderDispatcherAccessor) this.reshader$handDispatcher).reshader$setStagedVertexBuffer(this.reshader$handVertices);
		}

		CameraRenderState cameraState = this.gameRenderState.levelRenderState.cameraRenderState;
		PlayerRenderState playerState = this.gameRenderState.levelRenderState.playerRenderState;

		// What the game sets up for the hands once the level is done: their own projection, and no camera rotation
		// below the one they bring themselves.
		GpuBufferSlice levelProjection = RenderSystem.getProjectionMatrixBuffer();
		ProjectionType levelProjectionType = RenderSystem.getProjectionType();
		this.hudProjection.setupPerspective(
			0.05F, cameraState.depthFar, cameraState.hudFov, this.gameRenderState.windowRenderState.width, this.gameRenderState.windowRenderState.height
		);
		Matrix4f projection = ShaderRenderer.handProjection(this.hudProjection.getMatrix(new Matrix4f()));
		RenderSystem.setProjectionMatrix(this.hud3dProjectionMatrixBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
		Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();
		modelViewStack.pushMatrix().identity();

		// Whatever is prepared for drawing from here on, by the game or by a mod that adds to the hands, goes
		// through the hands' own dispatcher.
		ShaderRenderer.setEarlyHandDispatcher(this.reshader$handDispatcher);
		this.reshader$handVerticesUsed = true;
		try {
			this.renderItemInHand(cameraState, playerState, this.mainRenderTarget.getDepthTextureView());
		} finally {
			ShaderRenderer.setEarlyHandDispatcher(null);
			modelViewStack.popMatrix();
			RenderSystem.setProjectionMatrix(levelProjection, levelProjectionType);
		}
	}

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderBuffers;endFrame()V"))
	private void reshader$endHandFrame(CallbackInfo ci) {
		if (this.reshader$handVerticesUsed) {
			this.reshader$handVerticesUsed = false;
			this.reshader$handVertices.endFrame();
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void reshader$closeHands(CallbackInfo ci) {
		if (this.reshader$handDispatcher != null) {
			this.reshader$handDispatcher.close();
			this.reshader$handVertices.close();
			this.reshader$handDispatcher = null;
			this.reshader$handVertices = null;
		}
	}

	@ModifyReturnValue(method = "useImprovedTransparency", at = @At("RETURN"))
	private boolean reshader$noOit(boolean original) {
		return original && !ShaderRenderer.isEnabled();
	}
}
