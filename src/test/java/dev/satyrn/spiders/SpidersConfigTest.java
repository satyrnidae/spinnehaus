// Tests the merge of an old options file with the current defaults.
package dev.satyrn.spiders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class SpidersConfigTest {
	/** A file from an old version has few keys. The merged text has every group, and a stored value stays. */
	@Test
	void mergeAddsMissingGroupsAndKeepsStoredValues() {
		var scales = new java.util.LinkedHashMap<>(SpidersConfig.scales);
		try {
			String merged = SpidersConfig.merge(
				"{\"preventClimbingInRain\": false, \"scales\": {\"minecraft:spider\": {\"min\": 0.5}}}");
			JsonObject root = JsonParser.parseString(merged).getAsJsonObject();
			for (String key : new String[] {"preventClimbingInRain", "deepCaveSpiders", "webThrow", "house", "pounce", "scales"}) {
				assertTrue(root.has(key), "The merged file has no " + key);
			}
			assertEquals(false, root.get("preventClimbingInRain").getAsBoolean());
			JsonObject spider = root.getAsJsonObject("scales").getAsJsonObject("minecraft:spider");
			assertEquals(0.5, spider.get("min").getAsDouble());
			assertEquals(1.25, spider.get("max").getAsDouble());
			JsonObject cave = root.getAsJsonObject("scales").getAsJsonObject("minecraft:cave_spider");
			assertEquals(0.75, cave.get("min").getAsDouble());
			assertEquals(1.1, cave.get("max").getAsDouble());
		} finally {
			SpidersConfig.scales.clear();
			SpidersConfig.scales.putAll(scales);
			SpidersConfig.preventClimbingInRain = true;
		}
	}
}
