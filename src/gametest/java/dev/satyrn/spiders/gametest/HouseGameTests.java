// Game tests for the house of a spider: building, registry, lifecycle, social houses and persistence.
package dev.satyrn.spiders.gametest;

import java.util.List;
import dev.satyrn.spiders.mixin.MobAccessor;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.house.HouseRegistry;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.WebDecay;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import static dev.satyrn.spiders.gametest.GameTestSupport.ARENA;
import static dev.satyrn.spiders.gametest.GameTestSupport.absolute;
import static dev.satyrn.spiders.gametest.GameTestSupport.buildHouseRoom;
import static dev.satyrn.spiders.gametest.GameTestSupport.caveSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.houseSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.idleSpider;
import static dev.satyrn.spiders.gametest.GameTestSupport.webTarget;

public class HouseGameTests {
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderInCornerBuildsHouseWeb(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		helper.runAfterDelay(30, () -> {
			List<BlockPos> house = SpiderHouse.cells(spider);
			helper.assertTrue(house.size() == 1, Component.literal("The house has " + house.size() + " cells"));
			helper.assertTrue(helper.getLevel().getBlockState(house.get(0)).is(Blocks.COBWEB), Component.literal("No web in the house cell"));
			helper.assertTrue(SpiderHouse.wallOf(helper.getLevel(), house.get(0)) != null, Component.literal("The first web is not in an upper corner"));
			boolean decays = WebDecay.get(helper.getLevel()).entries().stream().anyMatch(e -> e.pos().equals(house.get(0)));
			helper.assertTrue(!decays, Component.literal("A house web decays"));
			helper.succeed();
		});
	}

	/** Two spiders start in the same room. Both pass the first check, but only the first web may be built. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderBuildsNoHouseNearAnotherHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider first = houseSpider(helper, 2.5, 2.0, 2.5);
		Spider second = houseSpider(helper, 4.5, 2.0, 2.5);
		helper.runAfterDelay(40, () -> {
			int cells = SpiderHouse.cells(first).size() + SpiderHouse.cells(second).size();
			helper.assertTrue(cells == 1, Component.literal("The two spiders built " + cells + " house webs"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void registryClaimsHouseCellsAndForgetsThem(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		Spider other = idleSpider(helper, 8.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		SpiderHouse.add(owner, cell);
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		BlockPos near = cell.offset(3, 0, 0);
		BlockPos far = cell.offset(12, 0, 0);
		helper.assertTrue(registry.claimedNear(near, other.getUUID(), 8.0), Component.literal("The house is not claimed"));
		helper.assertTrue(!registry.claimedNear(near, owner.getUUID(), 8.0), Component.literal("A house claims against its owner"));
		helper.assertTrue(!registry.claimedNear(far, other.getUUID(), 8.0), Component.literal("The claim reaches too far"));
		SpiderHouse.destroyed(owner, null);
		helper.assertTrue(!registry.claimedNear(near, other.getUUID(), 8.0), Component.literal("A destroyed house is still claimed"));
		helper.succeed();
	}

	/** A dead owner abandons the house. The webs stay, and the registry forgets the owner. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void deadSpiderAbandonsHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		owner.kill(helper.getLevel());
		helper.assertTrue(!HouseRegistry.get(helper.getLevel()).claimedNear(cell, UUID.randomUUID(), 1.0),
			Component.literal("The house of a dead spider is still claimed"));
		helper.assertTrue(helper.getLevel().getBlockState(cell).is(Blocks.COBWEB), Component.literal("The web is gone"));
		helper.succeed();
	}

	/** A spider that despawns is discarded. Its house has no owner then, so the registry forgets it. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void discardedSpiderAbandonsHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		owner.discard();
		helper.assertTrue(!HouseRegistry.get(helper.getLevel()).claimedNear(cell, UUID.randomUUID(), 1.0),
			Component.literal("The house of a discarded spider is still claimed"));
		helper.succeed();
	}

	/** The social_spiders tag lists the cave spider and not the spider. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void socialSpidersTagListsCaveSpider(GameTestHelper helper) {
		helper.assertTrue(SpiderHouse.isSocial(caveSpider(helper, 8.5, 0, 2.5)), Component.literal("A cave spider is not social"));
		helper.assertTrue(!SpiderHouse.isSocial(idleSpider(helper, 6.5, 0, 2.5)), Component.literal("A spider is social"));
		helper.succeed();
	}

	/** A cave spider without a house joins the house of another cave spider. A spider does not. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpidersShareHome(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		Spider plain = idleSpider(helper, 6.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(first, cell);
		helper.assertTrue(!SpiderHouse.joinShared(helper.getLevel(), plain), Component.literal("A spider joined a cave spider house"));
		helper.assertTrue(SpiderHouse.crowded(helper.getLevel(), plain, cell), Component.literal("A cave spider house does not keep a spider away"));
		helper.assertTrue(SpiderHouse.joinShared(helper.getLevel(), second), Component.literal("The cave spider did not join"));
		helper.assertTrue(SpiderHouse.cells(second).equals(List.of(cell)), Component.literal("The house is " + SpiderHouse.cells(second)));
		helper.assertTrue(!SpiderHouse.crowded(helper.getLevel(), second, cell), Component.literal("A shared house crowds its member"));
		helper.succeed();
	}

	/** A cave spider joins a house that is in use before it claims an abandoned house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderPrefersSharedHouseOverAbandoned(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider joiner = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos shared = absolute(helper, 2, 2, 2);
		BlockPos old = absolute(helper, 5, 2, 2);
		helper.getLevel().setBlockAndUpdate(shared, Blocks.COBWEB.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(old, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(first, shared);
		UUID gone = UUID.randomUUID();
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		registry.set(gone, List.of(old));
		registry.abandon(gone, helper.getLevel().getGameTime());
		helper.assertTrue(SpiderHouse.joinOrClaim(helper.getLevel(), joiner), Component.literal("The cave spider found no house"));
		helper.assertTrue(SpiderHouse.cells(joiner).equals(List.of(shared)), Component.literal("The house is " + SpiderHouse.cells(joiner)));
		helper.succeed();
	}

	/** A web that one member adds goes to the house of each member. The members keep one house and one kill count. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void sharedHouseStaysSharedAfterNewWeb(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		BlockPos added = absolute(helper, 2, 1, 2);
		SpiderHouse.add(first, cell);
		helper.assertTrue(SpiderHouse.joinShared(helper.getLevel(), second), Component.literal("The cave spider did not join"));
		SpiderHouse.add(second, added);
		helper.assertTrue(SpiderHouse.cells(first).equals(List.of(cell, added)),
			Component.literal("The house of the first member is " + SpiderHouse.cells(first)));
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		helper.assertTrue(registry.sharesHouse(first.getUUID(), second.getUUID()), Component.literal("The house split"));
		registry.recordKill(first.getUUID());
		helper.assertTrue(registry.kills(second.getUUID()) == 1, Component.literal("The members have different kills"));
		helper.succeed();
	}

	/** A member that loads with old cells takes the cells of the shared house. It does not replace them. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void reloadedMemberTakesSharedHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		BlockPos added = absolute(helper, 2, 1, 2);
		SpiderHouse.add(first, cell);
		SpiderHouse.joinShared(helper.getLevel(), second);
		TagValueOutput out = TagValueOutput
			.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(second, out);
		SpiderHouse.add(first, added);
		SpiderHouse.load(second, TagValueInput.create(ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(SpiderHouse.cells(second).equals(List.of(cell, added)),
			Component.literal("The loaded house is " + SpiderHouse.cells(second)));
		helper.assertTrue(HouseRegistry.get(helper.getLevel()).sharesHouse(first.getUUID(), second.getUUID()),
			Component.literal("The house split"));
		helper.succeed();
	}

	/** A shared house stays active when one member dies. Its webs stay after the timeout. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void sharedHouseSurvivesOneMember(GameTestHelper helper) {
		buildHouseRoom(helper);
		CaveSpider first = caveSpider(helper, 2.5, 0, 2.5);
		CaveSpider second = caveSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(first, cell);
		SpiderHouse.joinShared(helper.getLevel(), second);
		first.kill(helper.getLevel());
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		helper.assertTrue(registry.claim(UUID.randomUUID(), cell, 8.0) == null, Component.literal("A shared house became claimable"));
		helper.assertTrue(registry.claimedNear(cell, UUID.randomUUID(), 1.0), Component.literal("The shared house lost its claim"));
		second.kill(helper.getLevel());
		helper.assertTrue(registry.claim(UUID.randomUUID(), cell, 8.0) != null, Component.literal("The house was not abandoned with the last member"));
		helper.succeed();
	}

	/** A house web needs two supports. A support is a solid side or a web of the house. A web in open air has none. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseWebNeedsTwoSupports(GameTestHelper helper) {
		buildHouseRoom(helper);
		BlockPos corner = absolute(helper, 2, 2, 2);
		List<BlockPos> house = List.of(corner);
		// Under the corner web and next to the wall: the wall and the web support it.
		helper.assertTrue(SpiderHouse.supports(helper.getLevel(), absolute(helper, 2, 1, 2), house) == 2,
			Component.literal("A cell at a wall and a web has " + SpiderHouse.supports(helper.getLevel(), absolute(helper, 2, 1, 2), house) + " supports"));
		// Next to the corner web in open air under the ceiling: the ceiling and the web support it.
		helper.assertTrue(SpiderHouse.supports(helper.getLevel(), absolute(helper, 1, 2, 2), house) == 2,
			Component.literal("A cell at the ceiling and a web does not have two supports"));
		// In open air next to no web and no wall.
		helper.assertTrue(SpiderHouse.supports(helper.getLevel(), absolute(helper, 1, 1, 2), house) == 0,
			Component.literal("A cell in open air has supports"));
		helper.assertTrue(SpiderHouse.supports(helper.getLevel(), absolute(helper, 1, 1, 2), List.of(absolute(helper, 1, 2, 2))) == 1,
			Component.literal("A cell that hangs under one web has more than one support"));
		helper.succeed();
	}

	/** A house of a dead spider is abandoned. A spider without a house claims it. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void homelessSpiderClaimsAbandonedHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		Spider heir = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, cell);
		helper.assertTrue(!SpiderHouse.claimAbandoned(helper.getLevel(), heir), Component.literal("A spider claimed an active house"));
		owner.kill(helper.getLevel());
		helper.assertTrue(SpiderHouse.claimAbandoned(helper.getLevel(), heir), Component.literal("The spider did not claim the abandoned house"));
		helper.assertTrue(SpiderHouse.cells(heir).equals(List.of(cell)), Component.literal("The house is " + SpiderHouse.cells(heir)));
		Spider third = idleSpider(helper, 6.5, 0, 2.5);
		helper.assertTrue(!SpiderHouse.claimAbandoned(helper.getLevel(), third), Component.literal("A claimed house was claimed twice"));
		helper.assertTrue(HouseRegistry.get(helper.getLevel()).claimedNear(cell, third.getUUID(), 1.0),
			Component.literal("The claimed house is not active"));
		helper.succeed();
	}

	/** A spider that has a house claims no other house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void housedSpiderClaimsNoAbandonedHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider owner = idleSpider(helper, 2.5, 0, 2.5);
		Spider housed = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos old = absolute(helper, 2, 2, 2);
		BlockPos mine = absolute(helper, 8, 2, 2);
		helper.getLevel().setBlockAndUpdate(old, Blocks.COBWEB.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(mine, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(owner, old);
		SpiderHouse.add(housed, mine);
		owner.kill(helper.getLevel());
		helper.assertTrue(!SpiderHouse.claimAbandoned(helper.getLevel(), housed), Component.literal("A housed spider claimed a house"));
		helper.succeed();
	}

	/** An abandoned house far from the spider is not claimed. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void farAbandonedHouseIsNotClaimed(GameTestHelper helper) {
		buildHouseRoom(helper);
		UUID gone = UUID.randomUUID();
		BlockPos cell = absolute(helper, 2, 2, 2);
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		registry.set(gone, List.of(cell));
		registry.abandon(gone, helper.getLevel().getGameTime());
		helper.assertTrue(registry.claim(UUID.randomUUID(), cell.offset(40, 0, 0), SpidersConfig.house.claimRadius) == null,
			Component.literal("A far house was claimed"));
		helper.assertTrue(registry.claim(UUID.randomUUID(), cell.offset(5, 0, 0), SpidersConfig.house.claimRadius) != null,
			Component.literal("A near house was not claimed"));
		helper.succeed();
	}

	/** A spider without a house that rests near an abandoned house claims it and builds no new web. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void restingSpiderClaimsInsteadOfBuilding(GameTestHelper helper) {
		buildHouseRoom(helper);
		UUID gone = UUID.randomUUID();
		BlockPos cell = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		registry.set(gone, List.of(cell));
		registry.abandon(gone, helper.getLevel().getGameTime());
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).equals(List.of(cell)), Component.literal("The house is " + SpiderHouse.cells(spider)));
			helper.succeed();
		});
	}

	/** An abandoned house is deleted 24000 ticks after the abandonment. The webs go with it. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void abandonedHouseIsDeletedAfterTimeout(GameTestHelper helper) {
		buildHouseRoom(helper);
		UUID old = UUID.randomUUID();
		UUID fresh = UUID.randomUUID();
		BlockPos oldCell = absolute(helper, 2, 2, 2);
		BlockPos freshCell = absolute(helper, 8, 2, 2);
		helper.getLevel().setBlockAndUpdate(oldCell, Blocks.COBWEB.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(freshCell, Blocks.COBWEB.defaultBlockState());
		HouseRegistry registry = HouseRegistry.get(helper.getLevel());
		registry.set(old, List.of(oldCell));
		registry.set(fresh, List.of(freshCell));
		long now = helper.getLevel().getGameTime();
		registry.abandon(old, now - 24000);
		registry.abandon(fresh, now - 23000);
		registry.expire(helper.getLevel());
		helper.assertTrue(helper.getLevel().getBlockState(oldCell).isAir(), Component.literal("The old web stays"));
		helper.assertTrue(registry.claim(UUID.randomUUID(), oldCell, 4.0) == null, Component.literal("The old house is still claimable"));
		helper.assertTrue(helper.getLevel().getBlockState(freshCell).is(Blocks.COBWEB), Component.literal("The new web is gone"));
		helper.assertTrue(registry.claim(UUID.randomUUID(), freshCell, 4.0) != null, Component.literal("The new house is gone"));
		helper.succeed();
	}

	/** The time of the abandonment survives a save. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void abandonedHouseSurvivesSaveAndLoad(GameTestHelper helper) {
		UUID owner = UUID.randomUUID();
		BlockPos cell = absolute(helper, 2, 2, 2);
		HouseRegistry saved = new HouseRegistry();
		saved.set(owner, List.of(cell));
		saved.abandon(owner, 123L);
		Tag tag = HouseRegistry.CODEC.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
		HouseRegistry loaded = HouseRegistry.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
		helper.assertTrue(!loaded.claimedNear(cell, UUID.randomUUID(), 1.0), Component.literal("The loaded house is active"));
		helper.assertTrue(loaded.claim(UUID.randomUUID(), cell, 1.0) != null, Component.literal("The loaded house is not claimable"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void registrySurvivesSaveAndLoad(GameTestHelper helper) {
		UUID owner = UUID.randomUUID();
		BlockPos cell = absolute(helper, 2, 2, 2);
		HouseRegistry saved = new HouseRegistry();
		saved.set(owner, List.of(cell));
		Tag tag = HouseRegistry.CODEC.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
		HouseRegistry loaded = HouseRegistry.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
		helper.assertTrue(loaded.claimedNear(cell, UUID.randomUUID(), 1.0), Component.literal("The loaded registry has no claim"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderOnOpenFloorBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 8.5, 0, 2.5);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The spider built a web away from a corner"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderWithRiderBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(2.5, 2.0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spider with a rider built a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderWithTargetBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.setTarget(webTarget(helper, 10.5));
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spider with a target built a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void houseGrowsAsOvoidFromCorner(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		BlockPos corner = absolute(helper, 2, 2, 2);
		helper.getLevel().setBlockAndUpdate(corner, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, corner);
		helper.runAfterDelay(30, () -> {
			List<BlockPos> house = SpiderHouse.cells(spider);
			List<BlockPos> ovoid = SpiderHouse.ovoid(helper.getLevel(), corner);
			helper.assertTrue(house.size() >= 2, Component.literal("The house has " + house.size() + " cells"));
			helper.assertTrue(ovoid.containsAll(house), Component.literal("A cell is outside of the ovoid: " + house));
			helper.assertTrue(house.stream().allMatch(p -> p.getY() >= corner.getY() - 2 && p.getX() <= corner.getX()),
				Component.literal("A cell is below the ovoid or behind the wall: " + house));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderInGroundCornerBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 0, 2.5);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The spider built a web in a corner on the ground"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void houseSizeIsLimited(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		for (int i = 0; i < SpidersConfig.house.maxCells + 5; i++) {
			SpiderHouse.add(spider, absolute(helper, 4 + i % 8, 0, 1 + i / 8));
		}
		helper.assertTrue(SpiderHouse.cells(spider).size() == SpidersConfig.house.maxCells,
			Component.literal("The house has " + SpiderHouse.cells(spider).size() + " cells"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void brokenHouseWebLeavesMemory(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		BlockPos kept = absolute(helper, 9, 0, 2);
		BlockPos broken = absolute(helper, 10, 0, 2);
		helper.getLevel().setBlockAndUpdate(kept, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, kept);
		SpiderHouse.add(spider, broken);
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(SpiderHouse.cells(spider).equals(List.of(kept)), Component.literal("The house is " + SpiderHouse.cells(spider)));
		helper.succeed();
	}

	/** A spider with a house skips most despawn checks. A spider without a house skips none. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseSlowsDespawn(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider homeless = idleSpider(helper, 4.5, 0, 2.5);
		Spider housed = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(housed, cell);
		RandomSource random = RandomSource.create(7L);
		int homelessSkips = 0;
		int housedSkips = 0;
		for (int i = 0; i < 400; i++) {
			homelessSkips += SpiderHouse.skipsDespawnCheck(homeless, random) ? 1 : 0;
			housedSkips += SpiderHouse.skipsDespawnCheck(housed, random) ? 1 : 0;
		}
		helper.assertTrue(homelessSkips == 0, Component.literal("A spider without a house skipped " + homelessSkips));
		helper.assertTrue(housedSkips > 240 && housedSkips < 360, Component.literal("A spider with a house skipped " + housedSkips + " of 400"));
		helper.succeed();
	}

	/** A spider with a house that targets a player for 20 ticks stays loaded. A shorter target does not count. */
	@SuppressWarnings({"unused", "deprecation"})
	@GameTest(maxTicks = 20, structure = ARENA)
	public void housedSpiderTargetingPlayerBecomesPersistent(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((MobAccessor) spider).spiders$setPersistence(false);
		SpiderHouse.add(spider, absolute(helper, 9, 0, 2));
		Player player = helper.makeMockServerPlayerInLevel();
		for (int i = 0; i < 19; i++) {
			SpiderHouse.noteTarget(spider, player);
		}
		helper.assertFalse(spider.isPersistenceRequired(), Component.literal("The spider was persistent after 19 ticks"));
		SpiderHouse.noteTarget(spider, player);
		helper.assertTrue(spider.isPersistenceRequired(), Component.literal("The spider was not persistent after 20 ticks"));
		helper.succeed();
	}

	/** A break in the target resets the count. */
	@SuppressWarnings({"unused", "deprecation"})
	@GameTest(maxTicks = 20, structure = ARENA)
	public void lostPlayerTargetResetsPersistenceCount(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((MobAccessor) spider).spiders$setPersistence(false);
		SpiderHouse.add(spider, absolute(helper, 9, 0, 2));
		Player player = helper.makeMockServerPlayerInLevel();
		for (int i = 0; i < 19; i++) {
			SpiderHouse.noteTarget(spider, player);
		}
		SpiderHouse.noteTarget(spider, null);
		SpiderHouse.noteTarget(spider, player);
		helper.assertFalse(spider.isPersistenceRequired(), Component.literal("The count did not reset"));
		helper.succeed();
	}

	/** A spider without a house stays despawnable, whatever it targets. */
	@SuppressWarnings({"unused", "deprecation"})
	@GameTest(maxTicks = 20, structure = ARENA)
	public void homelessSpiderStaysNonPersistent(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((MobAccessor) spider).spiders$setPersistence(false);
		Player player = helper.makeMockServerPlayerInLevel();
		for (int i = 0; i < 40; i++) {
			SpiderHouse.noteTarget(spider, player);
		}
		SpiderHouse.noteAttacker(spider, helper.getLevel().damageSources().playerAttack(player));
		helper.assertFalse(spider.isPersistenceRequired(), Component.literal("A spider without a house was persistent"));
		helper.succeed();
	}

	/** A player attack on a spider with a house makes it persistent. Other damage does not. */
	@SuppressWarnings({"unused", "deprecation"})
	@GameTest(maxTicks = 20, structure = ARENA)
	public void housedSpiderHurtByPlayerBecomesPersistent(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((MobAccessor) spider).spiders$setPersistence(false);
		SpiderHouse.add(spider, absolute(helper, 9, 0, 2));
		SpiderHouse.noteAttacker(spider, helper.getLevel().damageSources().generic());
		helper.assertFalse(spider.isPersistenceRequired(), Component.literal("Generic damage made the spider persistent"));
		Player player = helper.makeMockServerPlayerInLevel();
		SpiderHouse.noteAttacker(spider, helper.getLevel().damageSources().playerAttack(player));
		helper.assertTrue(spider.isPersistenceRequired(), Component.literal("A player attack did not make the spider persistent"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseSurvivesSaveAndLoad(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		BlockPos cell = absolute(helper, 9, 0, 2);
		SpiderHouse.add(spider, cell);
		TagValueOutput out = TagValueOutput
			.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(spider, out);
		Spider other = idleSpider(helper, 6.5, 0, 2.5);
		SpiderHouse.load(other, TagValueInput.create(ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(SpiderHouse.cells(other).equals(List.of(cell)), Component.literal("The loaded house is " + SpiderHouse.cells(other)));
		helper.succeed();
	}
}
