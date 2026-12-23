package dev.reshader.uniform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A std140 uniform block with a fixed member layout shared by every shader that declares it.
 *
 * <p>Every member is emitted under a private name, so it cannot collide with pack identifiers. The members a
 * shader declares itself are defined to stand for those. The block reads the same in both stages of a program
 * that way, member names included, which OpenGL insists on when it links them (Vulkan goes by the layout alone).
 */
public final class UniformBlock {
	public record Entry(String name, String type, int offset) {
	}

	private final String blockName;
	private final String hiddenPrefix;
	private final Map<String, Entry> byName = new LinkedHashMap<>();
	private final List<Entry> ordered = new ArrayList<>();
	private int size;

	public UniformBlock(String blockName, String hiddenPrefix) {
		this.blockName = blockName;
		this.hiddenPrefix = hiddenPrefix;
	}

	public UniformBlock add(String name, String type) {
		if (this.byName.containsKey(name)) return this;
		int offset = Std140.alignUp(this.size, Std140.align(type));
		Entry e = new Entry(name, type, offset);
		this.byName.put(name, e);
		this.ordered.add(e);
		this.size = offset + Std140.size(type);
		return this;
	}

	public String blockName() {
		return this.blockName;
	}

	public Entry get(String name) {
		return this.byName.get(name);
	}

	public boolean contains(String name) {
		return this.byName.containsKey(name);
	}

	public List<Entry> entries() {
		return this.ordered;
	}

	public boolean isEmpty() {
		return this.ordered.isEmpty();
	}

	/** Byte size of the block, rounded up to a multiple of 16. */
	public int byteSize() {
		return Math.max(16, Std140.alignUp(this.size, 16));
	}

	public int offsetOf(String name) {
		Entry e = this.byName.get(name);
		if (e == null) throw new IllegalArgumentException("Unknown uniform " + name + " in block " + this.blockName);
		return e.offset();
	}

	/** The name a member has in the block. */
	public String hiddenName(String name) {
		return this.hiddenPrefix + name;
	}

	/**
	 * Emits the GLSL declaration of the block.
	 *
	 * @param visible members this shader uses by their real name
	 */
	public String emit(Set<String> visible) {
		StringBuilder sb = new StringBuilder(this.ordered.size() * 32);
		sb.append("layout(std140) uniform ").append(this.blockName).append(" {\n");
		for (Entry e : this.ordered) {
			sb.append('\t').append(e.type()).append(' ');
			sb.append(this.hiddenName(e.name()));
			sb.append(";\n");
		}
		sb.append("};\n");
		for (Entry e : this.ordered) {
			if (visible.contains(e.name())) sb.append("#define ").append(e.name()).append(' ').append(this.hiddenName(e.name())).append('\n');
		}
		return sb.toString();
	}
}
