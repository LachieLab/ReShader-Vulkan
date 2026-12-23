package dev.reshader.compat.sodium;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.reshader.terrain.TerrainContext;
import dev.reshader.terrain.TerrainFormat;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import org.lwjgl.system.MemoryUtil;

/**
 * Sodium's chunk vertex layout followed by the attributes shader packs expect. Sodium's own
 * encoder still writes its part of every vertex, so its shaders (and anything else that reads
 * the leading attributes) keep working on these meshes.
 */
public final class ExtendedChunkVertex implements ChunkVertexType {
	private static ExtendedChunkVertex cached;

	private final ChunkVertexType base;
	private final VertexFormat format;
	private final int baseStride;
	private final int stride;

	private ExtendedChunkVertex(ChunkVertexType base) {
		this.base = base;
		VertexFormat baseFormat = base.getVertexFormat();
		this.baseStride = baseFormat.getVertexSize();

		VertexFormat.Builder builder = VertexFormat.builder(0);
		for (VertexFormatElement element : baseFormat.getElements()) builder.addAttribute(element.name(), element.format());
		this.format = builder
			.addAttribute("Normal", GpuFormat.RGBA8_SNORM)
			.addAttribute(TerrainFormat.TANGENT, GpuFormat.RGBA8_SNORM)
			.addAttribute(TerrainFormat.MID_TEX_COORD, GpuFormat.RG16_UNORM)
			.addAttribute(TerrainFormat.ENTITY, GpuFormat.RG16_SINT)
			.addAttribute(TerrainFormat.MID_BLOCK, GpuFormat.RGBA8_SNORM)
			.build();
		this.stride = this.format.getVertexSize();
		if (this.stride != this.baseStride + 20 || (this.baseStride & 3) != 0) {
			throw new IllegalStateException("Unexpected chunk vertex layout: " + this.format);
		}
	}

	/** The extended counterpart of one of Sodium's vertex types. */
	public static synchronized ChunkVertexType of(ChunkVertexType base) {
		if (base instanceof ExtendedChunkVertex) return base;
		if (cached == null || cached.base != base) cached = new ExtendedChunkVertex(base);
		return cached;
	}

	@Override
	public VertexFormat getVertexFormat() {
		return this.format;
	}

	private static int unorm16(float v) {
		return Math.round(Math.max(0.0f, Math.min(1.0f, v)) * 65535.0f);
	}

	@Override
	public ChunkVertexEncoder getEncoder() {
		final ChunkVertexEncoder encoder = this.base.getEncoder();
		final int baseStride = this.baseStride;
		final int stride = this.stride;

		return (ptr, materialBits, vertices, section) -> {
			// Sodium's encoder packs the four vertices back to back; spread them out, last one first.
			encoder.write(ptr, materialBits, vertices, section);
			for (int i = 3; i >= 1; i--) {
				long from = ptr + (long) i * baseStride;
				long to = ptr + (long) i * stride;
				for (int offset = baseStride - 4; offset >= 0; offset -= 4) {
					MemoryUtil.memPutInt(to + offset, MemoryUtil.memGetInt(from + offset));
				}
			}

			ChunkVertexEncoder.Vertex v0 = vertices[0];
			ChunkVertexEncoder.Vertex v1 = vertices[1];
			ChunkVertexEncoder.Vertex v2 = vertices[2];
			ChunkVertexEncoder.Vertex v3 = vertices[3];

			int normal = TerrainFormat.packNormal(v2.x - v0.x, v2.y - v0.y, v2.z - v0.z, v3.x - v1.x, v3.y - v1.y, v3.z - v1.z);
			int tangent = TerrainFormat.packTangent(
				normal, v1.x - v0.x, v1.y - v0.y, v1.z - v0.z, v2.x - v0.x, v2.y - v0.y, v2.z - v0.z, v1.u - v0.u, v1.v - v0.v, v2.u - v0.u, v2.v - v0.v
			);
			int mid = unorm16((v0.u + v1.u + v2.u + v3.u) * 0.25f) | unorm16((v0.v + v1.v + v2.v + v3.v) * 0.25f) << 16;
			TerrainContext context = TerrainContext.current();
			int entity = TerrainFormat.packEntity(context);

			for (int i = 0; i < 4; i++) {
				ChunkVertexEncoder.Vertex vertex = vertices[i];
				long extra = ptr + (long) i * stride + baseStride;
				if ((vertex.light >>> 16) != 0) context.seesSky = true;
				MemoryUtil.memPutInt(extra, normal);
				MemoryUtil.memPutInt(extra + 4, tangent);
				MemoryUtil.memPutInt(extra + 8, mid);
				MemoryUtil.memPutInt(extra + 12, entity);
				MemoryUtil.memPutInt(extra + 16, TerrainFormat.packMidBlock(context, vertex.x, vertex.y, vertex.z));
			}
			return ptr + 4L * stride;
		};
	}
}
