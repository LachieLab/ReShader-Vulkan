package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render"))
	private void reshader$beginWorld(CallbackInfo ci, @Local(ordinal = 0) Matrix4f projectionMatrix) {
		ShaderRenderer.beginWorld((GameRenderer) (Object) this, projectionMatrix);
	}

	@Inject(method = "render3dHud", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand", shift = At.Shift.AFTER))
	private void reshader$finishWorld(CallbackInfo ci) {
		ShaderRenderer.finishWorld();
	}

	/** The hand is drawn into the world's depth buffer (squashed towards the camera) rather than over a cleared one. */
	@WrapWithCondition(
		method = "render3dHud",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearDepthTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V")
	)
	private boolean reshader$keepWorldDepth(CommandEncoder encoder, GpuTexture texture, double depth) {
		return !ShaderRenderer.isRenderingWorld();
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

	@ModifyReturnValue(method = "useImprovedTransparency", at = @At("RETURN"))
	private boolean reshader$noOit(boolean original) {
		return original && !ShaderRenderer.isEnabled();
	}
}
