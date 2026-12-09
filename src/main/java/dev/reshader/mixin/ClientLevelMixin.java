package dev.reshader.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.reshader.render.ShaderRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.CardinalLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shader packs light block faces themselves, so the fixed per-face brightness the game bakes into
 * block colours is left out while one is active (unless the pack asks for it with oldLighting).
 * Every mesh builder, Sodium's included, reads the factors from here.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@Unique
	private static final CardinalLighting RESHADER_FLAT = new CardinalLighting(1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f);

	@ModifyReturnValue(method = "cardinalLighting", at = @At("RETURN"))
	private CardinalLighting reshader$flatShading(CardinalLighting original) {
		return ShaderRenderer.flatBlockShading() ? RESHADER_FLAT : original;
	}
}
