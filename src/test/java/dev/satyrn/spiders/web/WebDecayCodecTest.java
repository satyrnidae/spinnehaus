// Unit test for the saved list of thrown webs.
package dev.satyrn.spiders.web;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WebDecayCodecTest {
	@Test
	void listSurvivesSaveAndLoad() {
		WebDecay saved = new WebDecay(List.<WebDecay.Entry>of(new WebDecay.Entry(new BlockPos(1, 2, 3), 400L)));
		var json = WebDecay.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow();
		WebDecay loaded = Objects.requireNonNull(WebDecay.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
		assertEquals(saved.entries(), loaded.entries());
	}

	@Test
	void emptyDataLoadsAsEmptyList() {
		var json = new com.google.gson.JsonObject();
		// The type argument stops the analyzer from reading the element type as non-null. JsonOps does not declare
		// that type.
		var result = WebDecay.CODEC.<JsonElement>parse(JsonOps.INSTANCE, json);
		assertEquals(0, Objects.requireNonNull(result.getOrThrow()).size());
	}
}
