package dev.reshader.render;

/** Implemented (through a mixin) by the renderer's render pass objects. */
public interface PassExt {
	PassContext reshader$context();

	void reshader$setContext(PassContext context);
}
