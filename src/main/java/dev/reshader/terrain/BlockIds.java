package dev.reshader.terrain;

import dev.reshader.pack.IdMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;

import java.util.Map;
import java.util.Optional;

/** The active pack's numeric ids for block states, items and entity types. */
public final class BlockIds {
	private static final Reference2IntOpenHashMap<Object> EMPTY = create();

	private static volatile Reference2IntOpenHashMap<Object> blocks = EMPTY;
	private static volatile Reference2IntOpenHashMap<Object> items = EMPTY;
	private static volatile Reference2IntOpenHashMap<Object> entities = EMPTY;

	private BlockIds() {
	}

	private static Reference2IntOpenHashMap<Object> create() {
		Reference2IntOpenHashMap<Object> map = new Reference2IntOpenHashMap<>();
		map.defaultReturnValue(-1);
		return map;
	}

	public static void clear() {
		blocks = EMPTY;
		items = EMPTY;
		entities = EMPTY;
	}

	public static void load(IdMap blockMap, IdMap itemMap, IdMap entityMap) {
		Reference2IntOpenHashMap<Object> blockIds = create();
		for (IdMap.Matcher m : blockMap.matchers()) {
			Identifier id = Identifier.tryParse(m.namespace() + ":" + m.path());
			Optional<Block> block = id == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(id);
			if (block.isEmpty()) continue;
			for (BlockState state : block.get().getStateDefinition().getPossibleStates()) {
				// The first entry naming a state wins, as in the original pack format.
				if (!blockIds.containsKey(state) && matches(state, m.properties())) blockIds.put(state, m.id());
			}
		}

		Reference2IntOpenHashMap<Object> itemIds = create();
		for (IdMap.Matcher m : itemMap.matchers()) {
			Identifier id = Identifier.tryParse(m.namespace() + ":" + m.path());
			Optional<Item> item = id == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(id);
			if (item.isPresent() && !itemIds.containsKey(item.get())) itemIds.put(item.get(), m.id());
		}

		Reference2IntOpenHashMap<Object> entityIds = create();
		for (IdMap.Matcher m : entityMap.matchers()) {
			Identifier id = Identifier.tryParse(m.namespace() + ":" + m.path());
			Optional<EntityType<?>> type = id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
			if (type.isPresent() && !entityIds.containsKey(type.get())) entityIds.put(type.get(), m.id());
		}

		blocks = blockIds;
		items = itemIds;
		entities = entityIds;
	}

	private static boolean matches(BlockState state, Map<String, String> properties) {
		for (Map.Entry<String, String> e : properties.entrySet()) {
			Property<?> property = state.getBlock().getStateDefinition().getProperty(e.getKey());
			if (property == null || !valueName(state, property).equals(e.getValue())) return false;
		}
		return true;
	}

	private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
		return property.getName(state.getValue(property));
	}

	/** The ids of all block states, as chunk meshes were built with them: equal to a later one if no block's id has changed. */
	public static Object blocks() {
		return blocks;
	}

	/** The pack id of a block state, or -1. */
	public static int block(BlockState state) {
		return blocks.getInt(state);
	}

	/**
	 * The pack id of a fluid, or -1. Water of another mod that the pack does not name is the game's water to it, or its
	 * waves and reflections would stop where that mod's rivers and lakes begin; lava likewise.
	 */
	public static int fluid(FluidState state) {
		int id = block(state.createLegacyBlock());
		if (id != -1) return id;
		if (state.is(FluidTags.WATER)) return block(Blocks.WATER.defaultBlockState());
		return state.is(FluidTags.LAVA) ? block(Blocks.LAVA.defaultBlockState()) : -1;
	}

	public static int item(Item item) {
		return items.getInt(item);
	}

	public static int entity(EntityType<?> type) {
		return entities.getInt(type);
	}
}
