// Path node of a climber. It adds the block side that the climber clings to and the kind of move.
package dev.satyrn.spiders.path;

import net.minecraft.core.Direction;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;

public class SurfaceNode extends Node {
	/** The kind of a node. A DROP node ends a fall. A SWIM node is a water cell. Both ignore the side.
	 * A JUMP node is the landing of a jump. Its side is the side that the climber clings to on the landing. */
	public enum Kind {
		WALK, DROP, SWIM, JUMP
	}

	/** The side of the neighbor block that the climber clings to. */
	public final Direction side;
	public final Kind kind;

	public SurfaceNode(int x, int y, int z, Direction side) {
		this(x, y, z, side, Kind.WALK);
	}

	public SurfaceNode(int x, int y, int z, Direction side, Kind kind) {
		super(x, y, z);
		this.side = side;
		this.kind = kind;
		this.type = PathType.WALKABLE;
	}
}
