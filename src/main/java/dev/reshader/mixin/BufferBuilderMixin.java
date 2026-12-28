package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.reshader.terrain.HiddenNormals;
import dev.reshader.terrain.TerrainBuilderExt;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fills the extended terrain attributes of chunk meshes as their quads are completed. */
@Mixin(BufferBuilder.class)
public class BufferBuilderMixin implements TerrainBuilderExt {
	/** Bit of the Normal element in the builder's "still to fill" mask. */
	@Unique
	private static final int RESHADER_NORMAL_BIT = 1 << 6;

	@Shadow
	private long vertexPointer;
	@Shadow
	private int vertices;
	@Shadow
	@Final
	private int vertexSize;
	@Shadow
	private int elementsToFill;
	@Shadow
	@Final
	private VertexFormat format;

	@Unique
	private TerrainContext reshader$context;
	/**
	 * The block the quad being written belongs to. A quad is only known to be complete once the next vertex begins or
	 * the mesh is built, and by then the mesher may have gone on to another block.
	 */
	@Unique
	private TerrainContext reshader$quadContext;
	@Unique
	private boolean reshader$normalMissing;

	@Override
	public void reshader$setContext(TerrainContext context) {
		this.reshader$context = this.format == TerrainFormat.EXTENDED ? context : null;
		this.reshader$quadContext = this.reshader$context == null ? null : new TerrainContext();
	}

	@Inject(method = "beginVertex", at = @At("RETURN"))
	private void reshader$beginQuad(CallbackInfoReturnable<Long> cir) {
		if (this.reshader$context != null && (this.vertices & 3) == 1) this.reshader$quadContext.takeBlock(this.reshader$context);
	}

	@Inject(method = "endLastVertex", at = @At("HEAD"))
	private void reshader$finishVertex(CallbackInfo ci) {
		TerrainContext context = this.reshader$context;
		if (context == null || this.vertices == 0) return;

		// Fluids are meshed without normals; they are derived from the quad instead.
		if ((this.elementsToFill & RESHADER_NORMAL_BIT) != 0) {
			this.elementsToFill &= ~RESHADER_NORMAL_BIT;
			this.reshader$normalMissing = true;
		}

		if ((this.vertices & 3) == 0) {
			TerrainFormat.finishQuad(this.vertexPointer - 3L * this.vertexSize, this.reshader$quadContext, this.reshader$normalMissing);
			if (this.reshader$quadContext.seesSky) context.seesSky = true;
			this.reshader$normalMissing = false;
		}
	}

	/** Blocks drawn outside chunk meshes: done when the mesh is complete, whichever way its vertices were written. */
	@ModifyReturnValue(method = "storeMesh", at = @At("RETURN"))
	private MeshData reshader$hideNormals(MeshData mesh) {
		if (mesh != null && this.format == DefaultVertexFormat.BLOCK && TerrainFormat.isActive() && mesh.drawState().primitiveTopology() == PrimitiveTopology.QUADS) {
			HiddenNormals.hide(MemoryUtil.memAddress(mesh.vertexBuffer()), mesh.drawState().vertexCount(), this.vertexSize);
		}
		return mesh;
	}
}
