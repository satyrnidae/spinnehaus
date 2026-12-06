// Game tests for the trap of a house: effects on trapped mobs, kills and the buff of the spider.
package dev.satyrn.spiders.gametest;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.house.HouseRegistry;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.caveSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;

public class HouseTrapGameTests {
	/** The kills stop at 6, survive a change of the cells and a save, and vanish when the house is abandoned. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseKillsCapPersistAndVanishOnAbandon(GameTestHelper helper) {
		BlockPos cell = absolute(helper, 2, 2, 2);
		UUID owner = UUID.randomUUID();
		HouseRegistry registry = new HouseRegistry();
		registry.set(owner, List.of(cell));
		for (int i = 0; i < 9; i++) {
			registry.recordKill(owner);
		}
		helper.assertTrue(registry.kills(owner) == 6, Component.literal("The kills are " + registry.kills(owner)));
		registry.set(owner, List.of(cell, cell.above()));
		helper.assertTrue(registry.kills(owner) == 6, Component.literal("A change of cells cleared the kills"));
		Tag tag = HouseRegistry.CODEC.encodeStart(NbtOps.INSTANCE, registry).getOrThrow();
		HouseRegistry loaded = HouseRegistry.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
		helper.assertTrue(loaded.kills(owner) == 6, Component.literal("The save lost the kills"));
		registry.abandon(owner, 100L);
		helper.assertTrue(registry.kills(owner) == 0, Component.literal("An abandoned house keeps its kills"));
		UUID heir = UUID.randomUUID();
		registry.claim(heir, cell, 8.0);
		helper.assertTrue(registry.kills(heir) == 0, Component.literal("A claimed house has kills"));
		helper.succeed();
	}

	/** The members of a shared house share its kills. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void sharedHouseSharesKills(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(first, cell);
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		registry.recordKill(first.getUUID());
		SpiderHouse.joinShared(helper.getLevel(), second);
		helper.assertTrue(registry.kills(second.getUUID()) == 1, Component.literal("The new member has no kills"));
		registry.recordKill(second.getUUID());
		helper.assertTrue(registry.kills(first.getUUID()) == 2, Component.literal("The first member has " + registry.kills(first.getUUID()) + " kills"));
		helper.succeed();
	}

	/** A pig that stands with its eyes in a web of an active house at (x, 0, 2.5). The web is a cell of the house of the owner. */
	private static Pig trappedPig(GameTestHelper helper, Spider owner, double x) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(x, 0, 2.5));
		pig.setNoAi(true);
		BlockPos cell = BlockPos.containing(pig.getEyePosition());
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		return pig;
	}

	/** A mob with its eyes in a house web gets Slowness II and Weaving, and it takes damage. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 30, structure = ARENA)
	public void houseWebTrapsMob(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 8.5, 0, 2.5);
		Pig pig = trappedPig(helper, owner, 5.5);
		helper.runAfterDelay(5, () -> {
			MobEffectInstance slow = pig.getEffect(MobEffects.SLOWNESS);
			helper.assertTrue(slow != null && slow.getAmplifier() == 1, Component.literal("The pig has no Slowness II"));
			helper.assertTrue(pig.hasEffect(MobEffects.WEAVING), Component.literal("The pig has no Weaving"));
			helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), Component.literal("The pig took no damage"));
			helper.succeed();
		});
	}

	/** A mob that the trap kills counts for the house. A mob outside the web does not. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 30, structure = ARENA)
	public void houseWebKillCountsForHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 8.5, 0, 2.5);
		Pig free = helper.spawn(EntityTypes.PIG, new Vec3(11.5, 0, 2.5));
		free.setNoAi(true);
		free.setHealth(0.5F);
		Pig pig = trappedPig(helper, owner, 5.5);
		pig.setHealth(0.5F);
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(!pig.isAlive(), Component.literal("The trap did not kill the pig"));
			helper.assertTrue(free.isAlive(), Component.literal("A pig outside the web died"));
			int kills = HouseRegistry.get(helper.getLevel()).kills(owner.getUUID());
			helper.assertTrue(kills == 1, Component.literal("The house has " + kills + " kills"));
			helper.succeed();
		});
	}

	/** The trap spares a spider in the house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 30, structure = ARENA)
	public void houseWebSparesSpider(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 8.5, 0, 2.5);
		Spider guest = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos cell = BlockPos.containing(guest.getEyePosition());
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(guest.getHealth() >= guest.getMaxHealth(), Component.literal("The trap hurt a spider"));
			helper.succeed();
		});
	}

	/** A mob that stays in a house web gets Weakness that rises every two seconds, and Mining Fatigue on the seconds between. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 130, structure = ARENA)
	public void houseWebWeakensMobStepByStep(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 8.5, 0, 2.5);
		Pig pig = trappedPig(helper, owner, 5.5);
		// A large health keeps the pig alive for the whole test.
		pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000.0);
		pig.setHealth(1000.0F);
		helper.runAfterDelay(10, () -> {
			MobEffectInstance weak = pig.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(weak != null && weak.getAmplifier() == 0, Component.literal("Weakness at 0.5 s: " + weak));
			helper.assertTrue(!pig.hasEffect(MobEffects.MINING_FATIGUE), Component.literal("Mining Fatigue came before one second"));
		});
		helper.runAfterDelay(30, () -> {
			MobEffectInstance tired = pig.getEffect(MobEffects.MINING_FATIGUE);
			helper.assertTrue(tired != null && tired.getAmplifier() == 0, Component.literal("Mining Fatigue at 1.5 s: " + tired));
		});
		helper.runAfterDelay(50, () -> {
			MobEffectInstance weak = pig.getEffect(MobEffects.WEAKNESS);
			helper.assertTrue(weak != null && weak.getAmplifier() == 1, Component.literal("Weakness at 2.5 s: " + weak));
		});
		helper.runAfterDelay(110, () -> {
			MobEffectInstance weak = pig.getEffect(MobEffects.WEAKNESS);
			MobEffectInstance tired = pig.getEffect(MobEffects.MINING_FATIGUE);
			helper.assertTrue(weak != null && weak.getAmplifier() == 2, Component.literal("Weakness at 5.5 s: " + weak));
			helper.assertTrue(tired != null && tired.getAmplifier() == 2, Component.literal("Mining Fatigue at 5.5 s: " + tired));
			helper.assertTrue(weak.getDuration() <= 60 && tired.getDuration() <= 60, Component.literal("An effect lasts more than 3 s"));
			helper.succeed();
		});
	}

	/** A spider at its house gets the house buff with no end. A hit by an entity gives it a time per kill and clears the house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderTakesHouseBuffAtHomeUntilHit(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		for (int i = 0; i < 3; i++) {
			registry.recordKill(owner.getUUID());
		}
		SpiderHouse.tickHome(owner);
		MobEffectInstance strength = owner.getEffect(MobEffects.STRENGTH);
		MobEffectInstance resistance = owner.getEffect(MobEffects.RESISTANCE);
		helper.assertTrue(strength != null && strength.getAmplifier() == 1 && strength.isInfiniteDuration(),
			Component.literal("The spider has no infinite Strength II"));
		helper.assertTrue(resistance != null && resistance.getAmplifier() == 0 && resistance.isInfiniteDuration(),
			Component.literal("The spider has no infinite Resistance I"));
		helper.assertTrue(registry.kills(owner.getUUID()) == 3, Component.literal("The visit used the kills"));
		Pig attacker = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		owner.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(attacker), 1.0F);
		strength = owner.getEffect(MobEffects.STRENGTH);
		resistance = owner.getEffect(MobEffects.RESISTANCE);
		helper.assertTrue(strength != null && strength.getAmplifier() == 1 && strength.getDuration() == 900,
			Component.literal("Strength after the hit: " + strength));
		helper.assertTrue(resistance != null && resistance.getAmplifier() == 0 && resistance.getDuration() == 900,
			Component.literal("Resistance after the hit: " + resistance));
		helper.assertTrue(registry.kills(owner.getUUID()) == 0, Component.literal("The hit did not clear the house"));
		helper.succeed();
	}

	/** A hit without an attacker leaves the infinite buff. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void damageWithoutAttackerKeepsHouseBuff(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		HouseRegistry.get(helper.getLevel()).recordKill(owner.getUUID());
		SpiderHouse.tickHome(owner);
		owner.hurtServer(helper.getLevel(), helper.getLevel().damageSources().fall(), 1.0F);
		MobEffectInstance strength = owner.getEffect(MobEffects.STRENGTH);
		helper.assertTrue(strength != null && strength.isInfiniteDuration(), Component.literal("Fall damage ended the buff"));
		helper.assertTrue(HouseRegistry.get(helper.getLevel()).kills(owner.getUUID()) == 1, Component.literal("Fall damage cleared the house"));
		helper.succeed();
	}

	/** A social spider gets level 1 at most, and 5 seconds per kill after a hit. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void socialSpiderGetsWeakerHouseBuff(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider owner = caveSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		for (int i = 0; i < 4; i++) {
			registry.recordKill(owner.getUUID());
		}
		SpiderHouse.tickHome(owner);
		MobEffectInstance strength = owner.getEffect(MobEffects.STRENGTH);
		MobEffectInstance resistance = owner.getEffect(MobEffects.RESISTANCE);
		helper.assertTrue(strength != null && strength.getAmplifier() == 0 && resistance != null && resistance.getAmplifier() == 0,
			Component.literal("A social spider has more than level I"));
		Pig attacker = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		owner.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(attacker), 1.0F);
		strength = owner.getEffect(MobEffects.STRENGTH);
		helper.assertTrue(strength != null && strength.getDuration() == 400, Component.literal("Strength after the hit: " + strength));
		helper.succeed();
	}

	/** A spider away from its house gets no house buff. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAwayFromHomeGetsNoHouseBuff(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 11.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		HouseRegistry.get(helper.getLevel()).recordKill(owner.getUUID());
		SpiderHouse.tickHome(owner);
		helper.assertTrue(!owner.hasEffect(MobEffects.STRENGTH), Component.literal("A spider away from home has the buff"));
		helper.succeed();
	}

	/** A spider that kills a mob in the web of its house earns a kill for the house. A spider of another house does not. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 30, structure = ARENA)
	public void spiderKillInHouseWebCountsForHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 8.5, 0, 2.5);
		Spider stranger = idleSpider(helper, 11.5, 0, 2.5);
		Pig first = trappedPig(helper, owner, 5.5);
		Pig second = trappedPig(helper, owner, 5.5);
		for (Pig pig : new Pig[] {first, second}) {
			pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
			pig.setHealth(1000.0F);
		}
		helper.runAfterDelay(5, () -> {
			HouseRegistry registry = HouseRegistry.get(helper.getLevel());
			first.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(stranger), 5000.0F);
			helper.assertTrue(!first.isAlive() && registry.kills(owner.getUUID()) == 0,
				Component.literal("A spider of another house earned a kill"));
			second.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(owner), 5000.0F);
			helper.assertTrue(!second.isAlive() && registry.kills(owner.getUUID()) == 1,
				Component.literal("The house has " + registry.kills(owner.getUUID()) + " kills"));
			helper.succeed();
		});
	}
}
