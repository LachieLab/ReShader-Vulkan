package dev.reshader.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
	@Accessor("viewArea")
	ViewArea reshader$viewArea();

	@Accessor("viewArea")
	void reshader$setViewArea(ViewArea viewArea);

	@Accessor("sectionRenderDispatcher")
	void reshader$setSectionRenderDispatcher(SectionRenderDispatcher dispatcher);
}
