package net.irisshaders.iris.api.v0.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

/** Implemented by items that give off light while held (the heldBlockLightValue uniforms). */
public interface IrisItemLightProvider {
	Vector3f DEFAULT_LIGHT_COLOR = new Vector3f(1.0f, 1.0f, 1.0f);

	default int getLightEmission(Player player, ItemStack stack) {
		if (!(stack.getItem() instanceof BlockItem item)) return 0;
		BlockState state = item.getBlock().defaultBlockState();
		BlockItemStateProperties properties = stack.getComponents().get(DataComponents.BLOCK_STATE);
		if (properties != null) state = properties.apply(state);
		return state.getLightEmission();
	}

	default Vector3f getLightColor(Player player, ItemStack stack) {
		return DEFAULT_LIGHT_COLOR;
	}
}
