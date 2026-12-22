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

	/** A negative value in the file must not replace a default. A negative height stays. */
	@Test
	void mergeReplacesNegativeValues() {
		var rule = SpidersConfig.deepCaveSpiders;
		var web = SpidersConfig.webThrow;
		var house = SpidersConfig.house;
		var pounce = SpidersConfig.pounce;
		try {
			SpidersConfig.merge("{\"deepCaveSpiders\": {\"minY\": -32, \"hardChance\": -1},"
				+ " \"webThrow\": {\"cooldownTicks\": -5}, \"house\": {\"maxCells\": -1, \"trapDamage\": -2},"
				+ " \"pounce\": {\"range\": -3}}");
			assertEquals(-32, SpidersConfig.deepCaveSpiders.minY);
			assertEquals(0.5, SpidersConfig.deepCaveSpiders.hardChance);
			assertEquals(100, SpidersConfig.webThrow.cooldownTicks);
			assertEquals(12, SpidersConfig.house.maxCells);
			assertEquals(1.0F, SpidersConfig.house.trapDamage);
			assertEquals(16.0, SpidersConfig.pounce.range);
		} finally {
			SpidersConfig.deepCaveSpiders = rule;
			SpidersConfig.webThrow = web;
			SpidersConfig.house = house;
			SpidersConfig.pounce = pounce;
			SpidersConfig.preventClimbingInRain = true;
		}
	}

	/** A null value in the file must not replace a default. A bad scale entry is removed. */
	@Test
	void mergeReplacesNullAndBadValues() {
		var rule = SpidersConfig.deepCaveSpiders;
		var scales = new java.util.LinkedHashMap<>(SpidersConfig.scales);
		try {
			SpidersConfig.merge("{\"deepCaveSpiders\": {\"dimensions\": null, \"biomes\": null, \"curve\": null},"
				+ " \"scales\": {\"minecraft:spider\": null, \"minecraft:cave_spider\": {\"min\": 2, \"max\": 1}}}");
			assertEquals(java.util.List.of("minecraft:overworld"), SpidersConfig.deepCaveSpiders.dimensions);
			assertEquals(java.util.List.of(), SpidersConfig.deepCaveSpiders.biomes);
			assertEquals("LINEAR", SpidersConfig.deepCaveSpiders.curve);
			assertEquals(1.25, SpidersConfig.scales.get("minecraft:spider").max);
			assertEquals(1.1, SpidersConfig.scales.get("minecraft:cave_spider").max);
		} finally {
			SpidersConfig.deepCaveSpiders = rule;
			SpidersConfig.scales = scales;
			SpidersConfig.preventClimbingInRain = true;
		}
	}
}
