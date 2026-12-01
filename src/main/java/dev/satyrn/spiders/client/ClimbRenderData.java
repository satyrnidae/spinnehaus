// Render data of one climber. The render state of an entity carries it from the extract step to the draw step.
// The rotation holds the surface orientation and the body yaw in one rotation. It is continuous in world space.
package dev.satyrn.spiders.client;

import dev.satyrn.spiders.climb.Orientation;
import org.joml.Quaternionf;

public record ClimbRenderData(Orientation orientation, Quaternionf rotation, float offsetX, float offsetY,
	float offsetZ) {
}
