// Duck interface on a living entity render state. It holds the climb render data.
package dev.satyrn.spiders.client;

import org.jspecify.annotations.Nullable;

public interface ClimbRenderStateHolder {
	@Nullable
	ClimbRenderData spiders$getClimbData();

	void spiders$setClimbData(@Nullable ClimbRenderData data);
}
