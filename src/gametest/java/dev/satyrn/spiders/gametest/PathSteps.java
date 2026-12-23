// Counts the kinds of steps in the paths that the path preview of the client stores.
package dev.satyrn.spiders.gametest;

import dev.satyrn.spiders.client.PathDebugRenderer;
import dev.satyrn.spiders.net.PathDebugPayload;
import dev.satyrn.spiders.path.SurfaceNode;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

final class PathSteps {
	private PathSteps() {
	}

	/** Returns the number of diagonal steps. A diagonal step changes two axes of the cell. */
	static int diagonal() {
		int count = 0;
		for (PathDebugPayload path : PathDebugRenderer.paths()) {
			for (int i = 1; i < path.nodes().size(); i++) {
				BlockPos a = path.nodes().get(i - 1).pos();
				BlockPos b = path.nodes().get(i).pos();
				int axes = (a.getX() != b.getX() ? 1 : 0) + (a.getY() != b.getY() ? 1 : 0) + (a.getZ() != b.getZ() ? 1 : 0);
				if (axes == 2) {
					count++;
				}
			}
		}
		return count;
	}

	/** Returns the number of jump steps. */
	static int jumps() {
		return count(step -> step.kind() == SurfaceNode.Kind.JUMP.ordinal());
	}

	/** Returns the number of jump steps that land on a wall face on the east side of a cell. */
	static int eastFaceJumps() {
		return count(step -> step.kind() == SurfaceNode.Kind.JUMP.ordinal() && step.side() == Direction.EAST.ordinal());
	}

	private static int count(Predicate<PathDebugPayload.Step> wanted) {
		return (int) PathDebugRenderer.paths().stream().flatMap(path -> path.nodes().stream()).filter(wanted).count();
	}
}
