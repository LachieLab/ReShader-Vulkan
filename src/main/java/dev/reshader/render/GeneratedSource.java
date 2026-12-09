package dev.reshader.render;

import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;

/** Hands a pair of generated, fully self-contained shaders to the pipeline compiler. */
final class GeneratedSource implements ShaderSource {
	static final Identifier ID = Identifier.fromNamespaceAndPath("reshader", "generated");

	private final String vertex;
	private final String fragment;

	GeneratedSource(String vertex, String fragment) {
		this.vertex = vertex;
		this.fragment = fragment;
	}

	@Override
	public String getShader(Identifier id, ShaderType type) {
		return type == ShaderType.VERTEX ? this.vertex : this.fragment;
	}

	@Override
	public CachedIncludeSource getInclude(Identifier id) {
		return null;
	}

	@Override
	public void close() {
	}
}
