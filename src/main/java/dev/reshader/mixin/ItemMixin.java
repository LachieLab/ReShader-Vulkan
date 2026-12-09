package dev.reshader.mixin;

import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Gives every item the held-light provider interface, so mods can override it on their own items
 * and cast any item to it, as they can with Iris.
 */
@Mixin(Item.class)
public abstract class ItemMixin implements IrisItemLightProvider {
}
