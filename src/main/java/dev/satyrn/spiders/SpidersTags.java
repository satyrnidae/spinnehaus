// Tags of the Spiders mod.
package dev.satyrn.spiders;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.NonNull;

public final class SpidersTags {
	public static final @NonNull TagKey<Block> NON_CLIMBABLE =
		TagKey.create(Registries.BLOCK, SpidersMod.id("non_climbable"));

	/** The entity types that share houses with each other. A data pack may change the tag. */
	public static final @NonNull TagKey<EntityType<?>> SOCIAL_SPIDERS =
		TagKey.create(Registries.ENTITY_TYPE, SpidersMod.id("social_spiders"));
	/** The entity types that a spider attacks. A data pack may change the tag. */
	public static final @NonNull TagKey<EntityType<?>> SPIDER_TARGETS =
		TagKey.create(Registries.ENTITY_TYPE, SpidersMod.id("spider_targets"));

	private SpidersTags() {
	}
}
