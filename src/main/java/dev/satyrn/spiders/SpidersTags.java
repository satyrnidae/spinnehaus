// Tags of the Spiders mod.
package dev.satyrn.spiders;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class SpidersTags {
	public static final TagKey<Block> NON_CLIMBABLE =
		TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("spiders", "non_climbable"));

	private SpidersTags() {
	}
}
