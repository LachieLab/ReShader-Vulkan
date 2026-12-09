package dev.reshader.render;

/** Implemented (through a mixin) by the renderer's compiled pipeline objects. */
public interface PipelineExt {
	PipelineInfo reshader$info();

	void reshader$setInfo(PipelineInfo info);
}
