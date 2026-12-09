package dev.reshader.mixin;

import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import dev.reshader.render.PipelineExt;
import dev.reshader.render.PipelineInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(FrontendRenderPipeline.class)
public class FrontendRenderPipelineMixin implements PipelineExt {
	@Unique
	private volatile PipelineInfo reshader$info;

	@Override
	public PipelineInfo reshader$info() {
		return this.reshader$info;
	}

	@Override
	public void reshader$setInfo(PipelineInfo info) {
		this.reshader$info = info;
	}
}
