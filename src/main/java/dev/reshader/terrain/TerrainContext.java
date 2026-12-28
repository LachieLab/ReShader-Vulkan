package dev.reshader.terrain;

/** The block whose geometry a chunk meshing thread is currently emitting. */
public final class TerrainContext {
	private static final ThreadLocal<TerrainContext> CURRENT = ThreadLocal.withInitial(TerrainContext::new);

	/** Pack id of the block (see block.properties), or -1. */
	public short blockId = -1;
	/** 0 for ordinary blocks, 1 for fluids. */
	public short renderType;
	/** Light emitted by the block, 0 to 15. */
	public byte emission;
	/** Centre of the block in the coordinates of the mesh being built. */
	public float centerX;
	public float centerY;
	public float centerZ;
	/** Whether light from the sky falls on anything of the mesh being built, or there is water at it. */
	public boolean seesSky;

	/** Takes over which block it is; {@link #seesSky} belongs to the whole mesh and starts out unset. */
	public void takeBlock(TerrainContext other) {
		this.blockId = other.blockId;
		this.renderType = other.renderType;
		this.emission = other.emission;
		this.centerX = other.centerX;
		this.centerY = other.centerY;
		this.centerZ = other.centerZ;
		this.seesSky = false;
	}

	public static TerrainContext current() {
		return CURRENT.get();
	}
}
