// Unit test for the saved list of thrown webs.
package dev.satyrn.spiders.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class WebDecayCodecTest {
	@Test
	void listSurvivesSaveAndLoad() {
		WebDecay saved = new WebDecay(List.of(new WebDecay.Entry(new BlockPos(1, 2, 3), 400L)));
		var json = WebDecay.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow();
		WebDecay loaded = WebDecay.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(saved.entries(), loaded.entries());
	}

	@Test
	void emptyDataLoadsAsEmptyList() {
		var json = new com.google.gson.JsonObject();
		assertEquals(0, WebDecay.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().size());
	}
}
