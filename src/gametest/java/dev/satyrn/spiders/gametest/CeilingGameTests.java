// Game tests for the climber port. They run a live spider and check the movement and the name rewrite.
package dev.satyrn.spiders.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.mixin.MobAccessor;
import dev.satyrn.spiders.path.JumpModel;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.path.SurfaceNode;
import net.minecraft.world.level.pathfinder.Path;
import dev.satyrn.spiders.net.NameRewrite;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.spawn.DeepSpiders;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.HouseRegistry;
import dev.satyrn.spiders.house.RetreatGoal;
import dev.satyrn.spiders.house.IdleWebGoal;
import dev.satyrn.spiders.house.ReturnHouseGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.SpiderWebs;
import dev.satyrn.spiders.web.WebDecay;
import dev.satyrn.spiders.web.WebThrowGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.spider.Spider;
import dev.satyrn.spiders.control.SurfaceStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import dev.satyrn.spiders.control.BetterLeapAtTargetGoal;
import dev.satyrn.spiders.house.WanderAwayGoal;
import dev.satyrn.spiders.mixin.EntityAccessor;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

public class CeilingGameTests {
	/** A 24 x 20 x 24 empty structure for the tests that need more room than the default 8 x 8 x 8. */
	private static final String ARENA = "spiders_test:arena";

	private static String clientName(Packet<?> packet) {
		if (!(packet instanceof ClientboundSetEntityDataPacket data)) {
			return null;
		}
		for (DataValue<?> item : data.packedItems()) {
			if (item.value() instanceof Optional<?> optional && optional.isPresent()
				&& optional.get() instanceof Component component) {
				return component.getString();
			}
		}
		return null;
	}

	private static Spider idleSpider(GameTestHelper helper, double x, double y, double z) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(x, y, z));
		MobAccessor mob = (MobAccessor) spider;
		mob.spiders$goalSelector().removeAllGoals(goal -> true);
		mob.spiders$targetSelector().removeAllGoals(goal -> true);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void ceilingSpiderGetsFlipName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		((Climber) spider).spiders$state().attachmentNormal = new Vec3(0, -1, 0);
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue(NameRewrite.FLIP_NAME.equals(clientName(out)),
			Component.literal("The client name is " + clientName(out)));
		helper.assertTrue("Alice".equals(spider.getCustomName().getString()),
			Component.literal("The server lost the real name"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void floorSpiderKeepsRealName(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		spider.setCustomName(Component.literal("Alice"));
		Packet<?> out = NameRewrite.apply(NameRewrite.nameData(spider), id -> helper.getLevel().getEntity(id));
		helper.assertTrue("Alice".equals(clientName(out)), Component.literal("The client name is " + clientName(out)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void spiderHasReducedHitbox(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new BlockPos(3, 1, 3));
		double width = spider.getBoundingBox().getXsize();
		double height = spider.getBoundingBox().getYsize();
		helper.assertTrue(Math.abs(width - 0.95) < 0.01 && Math.abs(height - 0.85) < 0.01,
			Component.literal("The hitbox is " + width + " x " + height));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderTakesNoFallDamage(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		// The spider falls 8 blocks. A mob without the rule takes 5 points of damage.
		Spider spider = idleSpider(helper, 1.5, 7, 2.5);
		float health = spider.getHealth();
		helper.runAfterDelay(80, () -> {
			helper.assertTrue(spider.onGround(), Component.literal("The spider did not land"));
			helper.assertTrue(spider.getHealth() == health, Component.literal("The spider took fall damage: " + spider.getHealth()));
			helper.succeed();
		});
	}

	/** Spawns a spider with the vanilla goals and a mob without AI in view. Then it waits until the spider targets it. */
	private static void expectTarget(GameTestHelper helper, Mob prey) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		prey.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(1.5, 0, 2.5));
		helper.onEachTick(() -> {
			if (spider.getTarget() == prey) {
				helper.succeed();
			}
		});
	}

	/** A spider that climbs a wall of 8 blocks must play step sounds. Vanilla counts only the horizontal distance. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 120, structure = ARENA)
	public void spiderStepsOnWall(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		for (int y = 0; y <= 8; y++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		spider.setYRot(-90.0F);
		float[] last = { ((EntityAccessor) spider).spiders$nextStep() };
		int[] wallSteps = { 0 };
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			float next = ((EntityAccessor) spider).spiders$nextStep();
			if (next != last[0] && Math.abs(((Climber) spider).spiders$state().attachmentNormal.y) < 0.3) {
				wallSteps[0]++;
			}
			last[0] = next;
		});
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(wallSteps[0] >= 3, Component.literal("The spider played " + wallSteps[0] + " steps on the wall; next "
				+ last[0] + " pos " + spider.position() + " ground " + spider.onGround() + " side "
				+ ((Climber) spider).spiders$state().groundSide + " normal " + ((Climber) spider).spiders$state().attachmentNormal));
			helper.succeed();
		});
	}

	/** A spider that walks on a ceiling must play step sounds. Vanilla needs onGround, which is false against a ceiling. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 220, structure = ARENA)
	public void spiderStepsOnCeiling(GameTestHelper helper) {
		isolate(helper, 0, 1, 14, 3);
		floor(helper, 0, 14, 1, 3, -1);
		for (int y = 0; y <= 4; y++) {
			floor(helper, 6, 6, 1, 3, y);
		}
		floor(helper, 0, 14, 1, 3, 5);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		spider.setYRot(-90.0F);
		float[] last = { ((EntityAccessor) spider).spiders$nextStep() };
		int[] ceilingSteps = { 0 };
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			float next = ((EntityAccessor) spider).spiders$nextStep();
			if (next != last[0] && ((Climber) spider).spiders$state().attachmentNormal.y < -0.95) {
				ceilingSteps[0]++;
			}
			last[0] = next;
		});
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(ceilingSteps[0] >= 3, Component.literal("The spider played " + ceilingSteps[0] + " steps on the ceiling; normal "
				+ ((Climber) spider).spiders$state().attachmentNormal + " pos " + spider.position()));
			helper.succeed();
		});
	}

	/**
	 * A pool of 3 blocks depth with a stone overhang at the top of the water. The spider starts under the overhang, the
	 * target stands on the shore.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderLeavesWaterFromUnderOverhang(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		for (int x = 2; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				for (int y = 0; y <= 2; y++) {
					helper.setBlock(new BlockPos(x, y, z), x <= 6 && y == 2 ? Blocks.STONE : Blocks.WATER);
				}
			}
		}
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(0.5, 0, 2.5));
		pig.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(5.5, 0.5, 2.5));
		spider.setTarget(pig);
		helper.runAfterDelay(300, () -> {
			helper.assertTrue(spider.getX() < helper.absoluteVec(new Vec3(2.0, 0, 0)).x,
				Component.literal("The spider is at " + spider.position() + " and in water " + spider.isInWater()));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderTargetsBee(GameTestHelper helper) {
		expectTarget(helper, helper.spawn(EntityTypes.BEE, new Vec3(6.5, 1, 2.5)));
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderTargetsSilverfish(GameTestHelper helper) {
		expectTarget(helper, helper.spawn(EntityTypes.SILVERFISH, new Vec3(6.5, 1, 2.5)));
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderIgnoresBat(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		Mob bat = helper.spawn(EntityTypes.BAT, new Vec3(6.5, 1, 2.5));
		bat.setNoAi(true);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(1.5, 0, 2.5));
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(spider.getTarget() != bat, Component.literal("The spider targets a bat"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60)
	public void spiderStaysOnFloor(GameTestHelper helper) {
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 3.5, 1, 3.5);
		helper.runAfterDelay(30, () -> {
			ClimbState state = ((Climber) spider).spiders$state();
			double floorTop = helper.absolutePos(new BlockPos(3, 1, 3)).getY();
			helper.assertTrue(Math.abs(spider.getY() - floorTop) < 0.1,
				Component.literal("The spider y is " + spider.getY() + ", the floor top is " + floorTop));
			helper.assertTrue(state.attachmentNormal.y > 0.9,
				Component.literal("The normal is " + state.attachmentNormal));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 140, structure = ARENA)
	public void spiderClimbsWall(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int y = 1; y <= 9; y++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 10, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 4.5);
		double startY = spider.getY();
		double[] maxY = { startY };
		boolean[] sawWall = { false };
		boolean[] sawCeiling = { false };
		float[] maxWallAnimation = { 0.0F };
		spider.setYRot(-90.0F);
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			ClimbState state = ((Climber) spider).spiders$state();
			maxY[0] = Math.max(maxY[0], spider.getY());
			sawWall[0] |= state.attachmentNormal.x < -0.95;
			sawCeiling[0] |= state.isOnCeiling();
			if (state.attachmentNormal.x < -0.95 && spider.getDeltaMovement().y > 0.01) {
				maxWallAnimation[0] = Math.max(maxWallAnimation[0], spider.walkAnimation.speed());
			}
		});
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(maxY[0] > startY + 6.0, Component.literal("The highest y is " + maxY[0] + ", it started at " + startY));
			helper.assertTrue(sawWall[0], Component.literal("The spider never had a wall normal"));
			helper.assertTrue(sawCeiling[0], Component.literal("The spider never hung on a ceiling"));
			helper.assertTrue(maxWallAnimation[0] > 0.1F,
				Component.literal("The leg animation speed on the wall is " + maxWallAnimation[0]));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 200)
	public void spiderStopsAnimatingWhenStoppedOnWall(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int y = 1; y <= 20; y++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 4.5);
		spider.setYRot(-90.0F);
		boolean[] stopped = { false };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			if (!stopped[0] && state.attachmentNormal.x < -0.95 && spider.getY() > helper.absolutePos(new BlockPos(0, 4, 0)).getY()) {
				stopped[0] = true;
				helper.runAfterDelay(40, () -> {
					helper.assertTrue(state.attachmentNormal.x < -0.95, Component.literal("The spider left the wall"));
					helper.assertTrue(spider.walkAnimation.speed() < 0.05F,
						Component.literal("The leg animation speed is " + spider.walkAnimation.speed() + " after the stop"));
					helper.succeed();
				});
			}
			if (!stopped[0]) {
				((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			}
		});
	}

	/**
	 * The overhang route, as cells that the spider occupies (x right, y up): floor from x=2 to x=5, wall W up from
	 * y=0 to y=3 (the spider is on its west face), ceiling from x=5 to x=3 under a slab, then the spider turns around the
	 * end of the slab and climbs the west face of the slab end and of a stack on the slab, from y=4 to y=7.
	 * The gap from the floor to the slab end is 3 blocks, more than a spider can jump.
	 */
	static void buildOverhang(GameTestHelper helper) {
		for (int x = 0; x <= 9; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
			for (int y = 0; y <= 10; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, 4), Blocks.BARRIER);
			}
		}
		for (int z = 1; z <= 3; z++) {
			for (int y = 0; y <= 3; y++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
			for (int x = 3; x <= 6; x++) {
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
			for (int y = 5; y <= 7; y++) {
				helper.setBlock(new BlockPos(3, y, z), Blocks.STONE);
			}
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsWallCeilingAndEndFace(GameTestHelper helper) {
		// Floor, up the west face of W, left along the ceiling, around the end of the slab (a convex turn), and up.
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(2, 7, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			String surface = surface(((Climber) spider).spiders$state().attachmentNormal);
			if (surface != null && (surfaces.isEmpty() || !surfaces.get(surfaces.size() - 1).equals(surface))) {
				surfaces.add(surface);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
			}
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing -x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

	/**
	 * The spider climbs a wall, crosses the underside of a ceiling, goes up the end face of the slab, and then goes across
	 * a concave corner onto a perpendicular wall. It must not stop at the corner.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderRoundsConcaveCornerAfterCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		for (int x = 0; x <= 3; x++) {
			for (int y = 5; y <= 8; y++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(1, 7, 3));
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
			}
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				helper.succeed();
			}
		});
	}

	private static Path pathTo(GameTestHelper helper, Spider spider, BlockPos target) {
		return spider.getNavigation().createPath(helper.absolutePos(target), 0);
	}

	private static boolean hasKind(Path path, SurfaceNode.Kind kind) {
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode node && node.kind == kind) {
				return true;
			}
		}
		return false;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathUsesDiagonals(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(6, 1, 6));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		// A path without diagonals needs 10 steps. A diagonal path needs 5.
		helper.assertTrue(path.getNodeCount() <= 8, Component.literal("The path has " + path.getNodeCount() + " nodes"));
		helper.succeed();
	}

	private static String describe(GameTestHelper helper, Path path) {
		if (path == null) {
			return "null";
		}
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		StringBuilder text = new StringBuilder(path.getNodeCount() + " nodes:");
		for (int i = 0; i < path.getNodeCount(); i++) {
			Node node = path.getNode(i);
			text.append(" (").append(node.x - origin.getX()).append(',').append(node.y - origin.getY()).append(',')
				.append(node.z - origin.getZ());
			if (node instanceof SurfaceNode surface) {
				text.append(' ').append(surface.side).append(' ').append(surface.kind);
			}
			text.append(')');
		}
		return text.toString();
	}

	/** Returns the first diagonal step that cuts a corner, or null. A diagonal step needs both side cells free. */
	private static String findCornerCut(GameTestHelper helper, Path path) {
		for (int i = 1; i < path.getNodeCount(); i++) {
			Node a = path.getNode(i - 1);
			Node b = path.getNode(i);
			int dx = b.x - a.x;
			int dy = b.y - a.y;
			int dz = b.z - a.z;
			int moved = (dx != 0 ? 1 : 0) + (dy != 0 ? 1 : 0) + (dz != 0 ? 1 : 0);
			if (moved != 2 || Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1) {
				continue;
			}
			BlockPos from = new BlockPos(a.x, a.y, a.z);
			// The two cells that share a face with the start cell and with the end cell.
			List<BlockPos> sides = new ArrayList<>();
			if (dx != 0) {
				sides.add(from.offset(dx, 0, 0));
			}
			if (dy != 0) {
				sides.add(from.offset(0, dy, 0));
			}
			if (dz != 0) {
				sides.add(from.offset(0, 0, dz));
			}
			for (BlockPos side : sides) {
				if (!helper.getLevel().getBlockState(side).getCollisionShape(helper.getLevel(), side).isEmpty()) {
					return "Step " + i + " from " + from + " to " + b.asBlockPos() + " cuts the corner at " + side;
				}
			}
		}
		return null;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 200)
	public void spiderWalksDiagonallyToTarget(GameTestHelper helper) {
		for (int x = 0; x <= 9; x++) {
			for (int z = 0; z <= 9; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 1, 1.5);
		BlockPos target = new BlockPos(7, 1, 7);
		BlockPos absTarget = helper.absolutePos(target);
		double startX = spider.getX();
		double startZ = spider.getZ();
		double[] maxOffLine = { 0.0 };
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(absTarget.getX() + 0.5, absTarget.getY(), absTarget.getZ() + 0.5, 1.0);
			}
			// Distance from the straight diagonal line. A diagonal path stays near it. A path with right angles does not.
			double offLine = Math.abs((spider.getX() - startX) - (spider.getZ() - startZ)) / Math.sqrt(2.0);
			maxOffLine[0] = Math.max(maxOffLine[0], offLine);
			if (Math.abs(spider.getX() - (absTarget.getX() + 0.5)) < 0.8 && Math.abs(spider.getZ() - (absTarget.getZ() + 0.5)) < 0.8) {
				helper.assertTrue(maxOffLine[0] < 1.3, Component.literal("The spider left the diagonal by " + maxOffLine[0]));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDoesNotCutCorners(GameTestHelper helper) {
		// The arena is a strip along the z axis. Neighbor tests use the space beside it.
		for (int x = 1; x <= 6; x++) {
			for (int z = 0; z <= 12; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		// Pairs of pillars at a diagonal. A diagonal step between a pair cuts a corner.
		int[][] pillars = { { 2, 4 }, { 3, 5 }, { 4, 7 }, { 5, 8 }, { 2, 9 }, { 3, 10 }, { 5, 3 }, { 4, 2 } };
		for (int[] p : pillars) {
			for (int y = 1; y <= 4; y++) {
				helper.setBlock(new BlockPos(p[0], y, p[1]), Blocks.GLASS);
			}
		}
		// The path length limit of a position path is 8 blocks, so the spider starts in the middle.
		Spider spider = idleSpider(helper, 3.5, 1, 6.5);
		for (BlockPos target : new BlockPos[] { new BlockPos(6, 1, 10), new BlockPos(1, 1, 10), new BlockPos(6, 1, 2),
			new BlockPos(1, 1, 2) }) {
			Path path = pathTo(helper, spider, target);
			helper.assertTrue(path != null && path.canReach(), Component.literal("No path to " + target + ": "
				+ (path == null ? "null" : describe(helper, path))));
			String cut = findCornerCut(helper, path);
			helper.assertTrue(cut == null, Component.literal(String.valueOf(cut)));
		}
		helper.succeed();
	}

	/** Moves the spider through the waypoints in order and returns the normals that it clung to on the way. */
	private static void followWaypoints(GameTestHelper helper, Spider spider, BlockPos[] waypoints,
		Set<String> normals, Runnable onDone) {
		int[] index = { 0 };
		helper.onEachTick(() -> {
			Vec3 n = ((Climber) spider).spiders$state().attachmentNormal;
			normals.add(Math.round(n.x) + "," + Math.round(n.y) + "," + Math.round(n.z));
			if (index[0] >= waypoints.length) {
				return;
			}
			BlockPos wp = helper.absolutePos(waypoints[index[0]]);
			Vec3 center = Vec3.atBottomCenterOf(wp);
			if (spider.position().distanceTo(center.add(0, 0.4, 0)) < 1.3 && spider.getBoundingBox().inflate(0.6).contains(center.add(0, 0.4, 0))) {
				index[0]++;
				if (index[0] >= waypoints.length) {
					onDone.run();
					return;
				}
				wp = helper.absolutePos(waypoints[index[0]]);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5, 1.0);
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 600, structure = ARENA)
	public void spiderCrossesHillside(GameTestHelper helper) {
		// A hill with steps up and down, 5 blocks wide. The profile is the height of the top block of each column.
		int[] profile = { 0, 0, 1, 1, 2, 3, 3, 4, 3, 2, 2, 1, 0, 0 };
		for (int x = 0; x < profile.length; x++) {
			for (int z = 0; z <= 4; z++) {
				for (int y = 0; y <= profile[x]; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		Spider spider = idleSpider(helper, 0.5, 1, 2.5);
		Set<String> normals = new HashSet<>();
		BlockPos[] waypoints = { new BlockPos(4, 3, 2), new BlockPos(7, 5, 2), new BlockPos(10, 3, 2), new BlockPos(13, 1, 2) };
		followWaypoints(helper, spider, waypoints, normals, () -> {
			double height = spider.getY() - helper.absolutePos(BlockPos.ZERO).getY();
			// The hill top is 5 blocks high. The last waypoint is on the low ground, so the spider may still be falling.
			helper.assertTrue(height < 3.0, Component.literal("The spider ended high at " + height));
			helper.succeed();
		});
	}

	/** Returns the surface that a normal belongs to, or null if the normal is between two surfaces. */
	private static String surface(Vec3 normal) {
		if (normal.y > 0.85) {
			return "floor";
		} else if (normal.y < -0.85) {
			return "ceiling";
		} else if (normal.x > 0.85) {
			return "wall facing +x";
		} else if (normal.x < -0.85) {
			return "wall facing -x";
		}
		return null;
	}

	/**
	 * The route of the tetromino test, as cells that the spider occupies (x right, y up):
	 * floor from x=4 to x=2, wall W1 up from y=0 to y=3, ceiling from x=2 to x=4, wall W2 up from y=3 to y=6.
	 * W2 has no blocks below y=3.
	 */
	static void buildTetromino(GameTestHelper helper) {
		for (int x = 0; x <= 6; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
			// Barrier walls along the lane. A spider cannot cling to a barrier, so it cannot leave by the barrier of the structure.
			for (int y = 0; y <= 9; y++) {
				helper.setBlock(new BlockPos(x, y, 0), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, 4), Blocks.BARRIER);
			}
		}
		for (int z = 1; z <= 3; z++) {
			for (int y = 0; y <= 3; y++) {
				helper.setBlock(new BlockPos(1, y, z), Blocks.STONE);
			}
			for (int x = 1; x <= 3; x++) {
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
			// W2 starts at the ceiling height. The gap below it is 3 blocks, more than a spider can jump.
			for (int y = 3; y <= 8; y++) {
				helper.setBlock(new BlockPos(5, y, z), Blocks.STONE);
			}
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void spiderClimbsFloorWallCeilingWall(GameTestHelper helper) {
		// The spider starts on the floor, walks across it, climbs W1, crosses the ceiling, and climbs W2. It paths to
		// the final target only. The surfaces must come in this order, and none may repeat.
		buildTetromino(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos target = helper.absolutePos(new BlockPos(4, 6, 2));
		List<String> surfaces = new ArrayList<>();
		helper.onEachTick(() -> {
			String surface = surface(((Climber) spider).spiders$state().attachmentNormal);
			if (surface != null && (surfaces.isEmpty() || !surfaces.get(surfaces.size() - 1).equals(surface))) {
				surfaces.add(surface);
			}
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
			}
			if (spider.position().distanceTo(Vec3.atBottomCenterOf(target)) < 1.2) {
				List<String> expected = List.of("floor", "wall facing +x", "ceiling", "wall facing -x");
				helper.assertTrue(surfaces.equals(expected), Component.literal("The spider used the surfaces " + surfaces));
				helper.succeed();
			}
		});
	}

	/**
	 * Replaces the blocks of a box with air. The gametest world has a solid floor below the structure, so a test with a
	 * gap or a drop must clear it. The corners are relative to the structure origin.
	 */
	private static void clearBox(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
	}

	/**
	 * Clears a pit and closes it with a ring of barriers, so that a spider cannot walk out onto the world floor. The corners
	 * are relative to the structure origin. The pit is 8 blocks deep. Its floor is barriers, which a spider cannot land on,
	 * so the spider cannot drop into the pit. The ring is 1 block outside the box.
	 */
	private static void isolate(GameTestHelper helper, int x0, int z0, int x1, int z1) {
		clearBox(helper, x0, -8, z0, x1, 8, z1);
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x, -9, z), Blocks.BARRIER);
			}
		}
		for (int y = -9; y <= 8; y++) {
			for (int x = x0 - 1; x <= x1 + 1; x++) {
				helper.setBlock(new BlockPos(x, y, z0 - 1), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x, y, z1 + 1), Blocks.BARRIER);
			}
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x0 - 1, y, z), Blocks.BARRIER);
				helper.setBlock(new BlockPos(x1 + 1, y, z), Blocks.BARRIER);
			}
		}
	}

	private static void floor(GameTestHelper helper, int x0, int x1, int z0, int z1, int y) {
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
			}
		}
	}

	/** Gives the spider an attack target away from the pit, so that the path finder may use jump moves. */
	private static void chase(GameTestHelper helper, Spider spider) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(16.5, 0, 16.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsFlatGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the far floor: " + describe(helper, path)));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.JUMP), Component.literal("The path has no jump: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsToWallFace(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		// The wall is 3 empty columns away and goes below the floor level. The target is on the wall, 2 blocks down.
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, -2, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the wall: " + describe(helper, path)));
		boolean wallJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			wallJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == Direction.EAST;
		}
		helper.assertTrue(wallJump, Component.literal("The path has no jump to the wall face: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathPrefersWalking(GameTestHelper helper) {
		isolate(helper, 0, 0, 9, 4);
		floor(helper, 0, 3, 0, 4, -1);
		floor(helper, 6, 9, 0, 4, -1);
		// A bridge joins the two floors straight. The walk is shorter than a jump with its cost.
		floor(helper, 4, 5, 0, 4, -1);
		Spider spider = idleSpider(helper, 3.5, 0, 1.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, 0, 1));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the far floor"));
		helper.assertTrue(!hasKind(path, SurfaceNode.Kind.JUMP), Component.literal("The path jumps: " + describe(helper, path)));
		helper.succeed();
	}

	/** A bridge far to the side makes the crawl longer than a jump with its cost. The spider jumps. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsWhenCrawlIsLonger(GameTestHelper helper) {
		isolate(helper, 0, 0, 9, 4);
		floor(helper, 0, 3, 0, 4, -1);
		floor(helper, 6, 9, 0, 4, -1);
		floor(helper, 4, 5, 4, 4, -1);
		Spider spider = idleSpider(helper, 3.5, 0, 1.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, 0, 1));
		helper.assertTrue(path != null && path.canReach() && hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path does not jump: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOverWideGap(GameTestHelper helper) {
		int gap = JumpModel.maxGap(0) + 2;
		isolate(helper, 0, 1, 12, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 4 + gap, 12, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(12, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps over a gap of " + gap + ": " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpUnderLowCeiling(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		// A slab over the gap, 1 block above the floor. The arc of a jump would hit it.
		floor(helper, 4, 5, 1, 3, 1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps under the slab: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpWithoutTarget(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps without a target: " + describe(helper, path)));
		helper.succeed();
	}

	/** Sends the spider to a point again and again until the test ends. The spider has an attack target. */
	private static void chaseTo(GameTestHelper helper, Spider spider, BlockPos goal) {
		BlockPos abs = helper.absolutePos(goal);
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5, 1.0);
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderJumpsFlatGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 1.5, Component.literal("The spider fell into the gap"));
			if (spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2 && spider.onGround()) {
				helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1,
					Component.literal("The spider crossed without a path jump"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void jumpSetsPoseAndPitch(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		float[] maxPose = { 0.0F };
		float[] minPitch = { 0.0F };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			maxPose[0] = Math.max(maxPose[0], state.jumpPose);
			minPitch[0] = Math.min(minPitch[0], spider.getXRot());
			// After the landing the pose returns to 0. The look at the target may leave a small pitch.
			if (maxPose[0] >= 0.99F && spider.onGround() && state.jumpPose == 0.0F) {
				helper.assertTrue(minPitch[0] <= -JumpModel.JUMP_PITCH + 1.0F, Component.literal("The pitch in the jump was " + minPitch[0]));
				helper.assertTrue(Math.abs(spider.getXRot()) < 5.0F, Component.literal("The pitch after the jump is " + spider.getXRot()));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderJumpsToWallAndClimbs(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(6, 1, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 4.0, Component.literal("The spider fell into the pit"));
			// The spider is on the wall column, at the height of the target. It can only get there by the jump.
			if (spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2 && spider.getY() > floorY + 0.5) {
				helper.succeed();
			}
		});
	}

	/** A ledge that is too far to land on, but its vertical face is in reach. The spider lands on the face and climbs. */
	private static void buildFarLedge(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= -1; y++) {
			floor(helper, 8, 9, 1, 3, y);
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsToFaceOfFarLedge(GameTestHelper helper) {
		buildFarLedge(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(9, 0, 2));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the ledge: " + describe(helper, path)));
		boolean faceJump = false;
		boolean floorJump = false;
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP) {
				faceJump |= n.side == Direction.EAST;
				floorJump |= n.side == Direction.DOWN;
			}
		}
		helper.assertTrue(faceJump && !floorJump, Component.literal("The path does not jump to the face: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderJumpsToFaceOfFarLedgeAndClimbs(GameTestHelper helper) {
		buildFarLedge(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(9, 0, 2));
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getY() > floorY - 4.0, Component.literal("The spider fell into the pit"));
			if (spider.getX() > helper.absolutePos(new BlockPos(8, 0, 0)).getX() + 0.5 && spider.getY() > floorY - 0.3) {
				helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1,
					Component.literal("The spider crossed without a path jump"));
				helper.succeed();
			}
		});
	}

	/** A wall with a stub 2 blocks before it. The target is in the 1 block slot between them. The stub is in the arc. */
	private static void buildBetweenWalls(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		for (int y = -8; y <= 3; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
		for (int y = -3; y <= 1; y++) {
			floor(helper, 5, 5, 1, 3, y);
		}
	}

	/** The arc to the face would meet the stub, so the path has no jump to the face. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpToFaceBetweenWalls(GameTestHelper helper) {
		buildBetweenWalls(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(6, -3, 2));
		boolean faceJump = false;
		for (int i = 0; path != null && i < path.getNodeCount(); i++) {
			faceJump |= path.getNode(i) instanceof SurfaceNode n && n.kind == SurfaceNode.Kind.JUMP
				&& n.side == Direction.EAST;
		}
		helper.assertTrue(!faceJump, Component.literal("The path jumps to the face through the stub: " + describe(helper, path)));
		helper.succeed();
	}

	/** The spider with a target in the slot never takes damage. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderStaysSafeBetweenWalls(GameTestHelper helper) {
		buildBetweenWalls(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(6, -3, 2));
		float health = spider.getHealth();
		helper.onEachTick(() -> helper.assertTrue(spider.getHealth() >= health, Component.literal("The spider took damage")));
		helper.runAfterDelay(250, helper::succeed);
	}

	/**
	 * The far platform has a wall below its edge, and an outcrop at the bottom of the wall that sticks out toward the
	 * spider, 3 blocks below the floor of the spider. The face of the wall is too far to reach. The outcrop is in reach.
	 * A spider takes no fall damage, so it may jump onto the outcrop.
	 */
	private static void buildOutcropBelow(GameTestHelper helper) {
		isolate(helper, 0, 1, 15, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 12, 15, 1, 3, -1);
		for (int y = -4; y <= -2; y++) {
			floor(helper, 12, 12, 1, 3, y);
		}
		floor(helper, 7, 12, 1, 3, -4);
		for (int y = -8; y <= -5; y++) {
			floor(helper, 7, 7, 1, 3, y);
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJumpsOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(13, 0, 2));
		helper.assertTrue(path != null && hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path does not jump onto the outcrop: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderLaunchesOntoOutcropBelow(GameTestHelper helper) {
		buildOutcropBelow(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(13, 0, 2));
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			helper.assertTrue(spider.getHealth() >= health, Component.literal("The spider took damage"));
			if (((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() >= 1) {
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDropsFromHighLedge(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, 5);
		floor(helper, 4, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 6, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(7, 0, 2));
		helper.assertTrue(path != null && path.canReach() && hasKind(path, SurfaceNode.Kind.DROP),
			Component.literal("The path has no drop from the high ledge: " + describe(helper, path)));
		helper.succeed();
	}

	/** Two level platforms, 5 empty columns apart, and no ledge face. The far platform has a mannequin. */
	private static void buildFiveBlockGap(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 9, 13, 1, 3, -1);
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOverFiveBlockGap(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(11, 0, 2));
		helper.assertTrue(path == null || !hasKind(path, SurfaceNode.Kind.JUMP),
			Component.literal("The path jumps over 5 blocks: " + describe(helper, path)));
		helper.succeed();
	}

	/** The spider tracks a mannequin on the far platform. It does not jump, and it drops the target. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderDropsUnreachableTargetAcrossGap(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
		spider.setTarget(mannequin);
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		float health = spider.getHealth();
		helper.onEachTick(() -> {
			// The attack goal of a spider paths to its target again and again, while it has one.
			if (spider.getTarget() != null && spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(spider.getTarget(), 1.0);
			}
			helper.assertTrue(((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted() == 0, Component.literal("The spider jumped"));
			// The spider may cling to the end face of the platform, but it must not fall into the pit.
			helper.assertTrue(spider.getY() > floorY - 2.5 && spider.getHealth() >= health, Component.literal("The spider fell"));
			if (spider.getTarget() == null) {
				helper.succeed();
			}
		});
	}

	/** Runs a deep cave spider check with a rule that spans the test height and always passes the roll. */
	private static Mob deepRule(GameTestHelper helper, Mob mob,
		boolean enabled, int maxYOffset) {
		SpidersConfig.DeepCaveSpiders saved = SpidersConfig.deepCaveSpiders;
		try {
			SpidersConfig.DeepCaveSpiders rule = new SpidersConfig.DeepCaveSpiders();
			int y = helper.absolutePos(BlockPos.ZERO).getY();
			rule.enabled = enabled;
			rule.curve = "CONSTANT";
			rule.minY = y - 100;
			rule.maxY = y + maxYOffset;
			rule.easyChance = 1.0;
			rule.normalChance = 1.0;
			rule.hardChance = 1.0;
			rule.dimensions = List.of("minecraft:overworld");
			SpidersConfig.deepCaveSpiders = rule;
			return DeepSpiders.maybeReplace(helper.getLevel(), mob, RandomSource.create(1L));
		} finally {
			SpidersConfig.deepCaveSpiders = saved;
		}
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void deepSpiderBecomesCaveSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, spider, true, 10);
		helper.assertTrue(result.getType() == EntityTypes.CAVE_SPIDER, Component.literal("The spider did not change"));
		helper.assertTrue(spider.isRemoved(), Component.literal("The old spider is still there"));
		helper.assertTrue(result.position().distanceTo(new Vec3(helper.absolutePos(new BlockPos(2, 0, 2)).getX() + 0.5,
			helper.absolutePos(BlockPos.ZERO).getY(), helper.absolutePos(new BlockPos(2, 0, 2)).getZ() + 0.5)) < 0.01,
			Component.literal("The cave spider is not at the same place"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void shallowSpiderStaysSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		// The rule ends 5 blocks below the spider.
		Mob result = deepRule(helper, spider, true, -5);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed above the rule"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void disabledRuleKeepsSpider(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, spider, false, 10);
		helper.assertTrue(result == spider && !spider.isRemoved(), Component.literal("The spider changed with the rule off"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderStaysCaveSpider(GameTestHelper helper) {
		Mob cave = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(2.5, 0, 2.5));
		Mob result = deepRule(helper, cave, true, 10);
		helper.assertTrue(result == cave && !cave.isRemoved(), Component.literal("The cave spider was replaced"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 800, structure = ARENA)
	public void spiderRecoversFromMissedJump(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		// A is a block of stone. A spider that falls into the gap can climb its east face and jump again.
		for (int y = -4; y <= -1; y++) {
			floor(helper, 0, 3, 1, 3, y);
		}
		floor(helper, 4, 9, 1, 3, -5);
		floor(helper, 6, 9, 1, 3, -1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		chaseTo(helper, spider, new BlockPos(8, 0, 2));
		SurfaceNavigation<?> navigation = (SurfaceNavigation<?>) spider.getNavigation();
		boolean[] sabotaged = { false };
		helper.onEachTick(() -> {
			// The first jump loses its speed in the air, so the spider misses the landing.
			if (!sabotaged[0] && navigation.jumpsStarted() == 1 && !spider.onGround() && spider.getDeltaMovement().x > 0.2) {
				spider.setDeltaMovement(0.03, spider.getDeltaMovement().y, spider.getDeltaMovement().z);
				sabotaged[0] = true;
			}
			if (sabotaged[0] && navigation.jumpsStarted() >= 2 && spider.getX() > helper.absolutePos(new BlockPos(6, 0, 0)).getX() + 0.2
				&& spider.onGround()) {
				helper.assertTrue(navigation.jumpsStarted() <= 3, Component.literal("The spider jumped " + navigation.jumpsStarted() + " times"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 120, structure = ARENA)
	public void jumpReachMatchesModel(GameTestHelper helper) {
		// A floor along the x axis, with nothing after the edge. The spider runs, jumps at the edge, and the test
		// records how far it flew when it had fallen 0 to 3 blocks below the floor. The void is cleared below the edge.
		clearBox(helper, 8, -9, 0, 23, -1, 4);
		for (int x = 0; x <= 7; x++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		spider.setYRot(-90.0F);
		double edge = helper.absolutePos(new BlockPos(8, 0, 0)).getX();
		double floorY = helper.absolutePos(BlockPos.ZERO).getY();
		double[] reach = { -1, -1, -1, -1 };
		boolean[] jumped = { false };
		helper.onEachTick(() -> {
			if (!jumped[0]) {
				((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
			}
			if (!jumped[0] && spider.getX() >= edge - 0.4 && spider.onGround()) {
				// The launch of a path jump. The mob has no input in the air.
				spider.setDeltaMovement(JumpModel.LEAP_SPEED, JumpModel.LEAP_VERTICAL, 0.0);
				jumped[0] = true;
			}
			if (jumped[0]) {
				for (int drop = 0; drop <= 3; drop++) {
					// The spider has fallen below the floor level by the drop. The first time it passes the level counts.
					if (reach[drop] < 0 && spider.getY() <= floorY - drop && spider.getX() > edge - 0.5) {
						reach[drop] = spider.getX() - edge;
					}
				}
			}
			if (reach[3] >= 0) {
								for (int drop = 0; drop <= 3; drop++) {
					helper.assertTrue(JumpModel.maxGap(drop) <= Math.floor(reach[drop] - 1.5),
						Component.literal("Drop " + drop + ": the model gap " + JumpModel.maxGap(drop) + " is more than the reach "
							+ reach[drop]));
				}
				helper.assertTrue(JumpModel.maxGap(0) >= 2, Component.literal("The gap for drop 0 is below 2"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathDropsOffLedge(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 3; x++) {
			for (int y = 1; y <= 3; y++) {
				for (int z = 0; z <= 6; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		Spider spider = idleSpider(helper, 1.5, 4, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(6, 1, 1));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.DROP), Component.literal("The path has no drop"));
		helper.succeed();
	}

	/** Returns true if a node of the path is a node of the given kind at the given column, relative to the structure. */
	private static boolean hasKindAt(GameTestHelper helper, Path path, SurfaceNode.Kind kind, int x, int z) {
		if (path == null) {
			return false;
		}
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		for (int i = 0; i < path.getNodeCount(); i++) {
			if (path.getNode(i) instanceof SurfaceNode node && node.kind == kind && node.x - origin.getX() == x
				&& node.z - origin.getZ() == z) {
				return true;
			}
		}
		return false;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathAvoidsFireCell(GameTestHelper helper) {
		isolate(helper, 0, 2, 9, 2);
		floor(helper, 0, 9, 2, 2, -1);
		helper.setBlock(new BlockPos(5, 0, 2), Blocks.FIRE);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.WALK, 5, 2),
			Component.literal("The path enters the fire cell: " + describe(helper, path)));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoDropOntoBerryBush(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 4, 9, 1, 3, -3);
		for (int z = 1; z <= 3; z++) {
			// A berry bush needs dirt below it, or it breaks at once.
			helper.setBlock(new BlockPos(4, -3, z), Blocks.DIRT);
			helper.setBlock(new BlockPos(4, -2, z), Blocks.SWEET_BERRY_BUSH);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Path path = pathTo(helper, spider, new BlockPos(7, -2, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.DROP, 4, z),
				Component.literal("The path drops onto the berry bush: " + describe(helper, path)));
		}
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOntoFire(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		for (int z = 1; z <= 3; z++) {
			helper.setBlock(new BlockPos(6, 0, z), Blocks.FIRE);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.JUMP, 6, z),
				Component.literal("The path jumps onto the fire: " + describe(helper, path)));
		}
		helper.succeed();
	}

	/** A stalagmite is not free and has no sturdy top face, so no node can land on it. This test keeps that so. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathNoJumpOntoStalagmite(GameTestHelper helper) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 3, 1, 3, -1);
		floor(helper, 6, 9, 1, 3, -1);
		BlockState tip = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(
			PointedDripstoneBlock.TIP_DIRECTION, Direction.UP);
		for (int z = 1; z <= 3; z++) {
			helper.setBlock(new BlockPos(6, 0, z), tip);
		}
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		chase(helper, spider);
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		for (int z = 1; z <= 3; z++) {
			helper.assertTrue(!hasKindAt(helper, path, SurfaceNode.Kind.JUMP, 6, z),
				Component.literal("The path jumps onto the stalagmite: " + describe(helper, path)));
		}
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathSwimsAcrossWater(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 8; x++) {
			for (int z = 3; z <= 5; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
			}
		}
		Spider spider = idleSpider(helper, 4.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(4, 1, 7));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.assertTrue(hasKind(path, SurfaceNode.Kind.SWIM), Component.literal("The path has no swim node"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void pathPassesOpenGate(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		// A glass wall with one open fence gate. A spider cannot cling to glass, so the gate is the only way.
		for (int x = 0; x <= 8; x++) {
			for (int y = 1; y <= 30; y++) {
				if (x != 4) {
					helper.setBlock(new BlockPos(x, y, 4), Blocks.GLASS);
				}
			}
		}
		helper.setBlock(new BlockPos(4, 1, 4), Blocks.OAK_FENCE_GATE.defaultBlockState()
			.setValue(FenceGateBlock.OPEN, true));
		Spider spider = idleSpider(helper, 4.5, 1, 1.5);
		Path path = pathTo(helper, spider, new BlockPos(4, 1, 7));
		helper.assertTrue(path != null && path.canReach(), Component.literal("The path does not reach the target"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80)
	public void spiderWalksOnFloor(GameTestHelper helper) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 12; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Spider spider = idleSpider(helper, 2.5, 1, 6.5);
		double startX = spider.getX();
		spider.setYRot(-90.0F);
		helper.onEachTick(() -> {
			((MoveControl<?>) spider.getMoveControl()).strafe(1.0F, 0.0F);
		});
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(Math.abs(spider.getX() - startX) > 2.0,
				Component.literal("The spider moved " + Math.abs(spider.getX() - startX) + " blocks"));
			helper.succeed();
		});
	}

	/**
	 * A closed box with a stone block in the middle. A corridor through the block is the only way to the far side.
	 * The corridor is the given number of cells wide and high.
	 */
	private static void buildCorridor(GameTestHelper helper, int width, int height) {
		isolate(helper, 0, 1, 9, 3);
		floor(helper, 0, 9, 1, 3, -1);
		floor(helper, 0, 9, 1, 3, 9);
		for (int y = 0; y <= 8; y++) {
			floor(helper, 3, 6, 1, 3, y);
		}
		for (int y = 0; y < height; y++) {
			clearBox(helper, 3, y, 2, 6, y, 1 + width);
		}
	}

	private static boolean reachesFarSide(GameTestHelper helper, Spider spider) {
		spider.refreshDimensions();
		Path path = pathTo(helper, spider, new BlockPos(8, 0, 2));
		return path != null && path.canReach();
	}

	private static Spider scaledSpider(GameTestHelper helper, double scale) {
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		spider.getAttribute(Attributes.SCALE).setBaseValue(scale);
		spider.refreshDimensions();
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathDefaultSpiderFitsSlot(GameTestHelper helper) {
		buildCorridor(helper, 1, 1);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("The default spider does not fit a slot of 1 x 1"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderRefusesSlot(GameTestHelper helper) {
		buildCorridor(helper, 1, 3);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 fits a slot that is 1 wide"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderUsesWideCorridor(GameTestHelper helper) {
		buildCorridor(helper, 2, 3);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 does not fit a corridor that is 2 wide"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathLargeSpiderRefusesLowCorridor(GameTestHelper helper) {
		buildCorridor(helper, 2, 1);
		Spider spider = scaledSpider(helper, 1.2);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider of scale 1.2 fits a corridor that is 1 high"));
		helper.succeed();
	}

	private static Spider jockeySpider(GameTestHelper helper) {
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJockeyRefusesLowOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 2);
		Spider spider = jockeySpider(helper);
		helper.assertTrue(!reachesFarSide(helper, spider), Component.literal("A spider with a skeleton fits an opening that is 2 high"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathJockeyUsesTallOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 3);
		Spider spider = jockeySpider(helper);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("A spider with a skeleton does not fit an opening that is 3 high"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void pathUnmountedSpiderUsesLowOpening(GameTestHelper helper) {
		buildCorridor(helper, 1, 2);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(reachesFarSide(helper, spider), Component.literal("The spider without a rider does not fit an opening that is 2 high"));
		helper.succeed();
	}

	/** A flat floor 14 blocks long inside a closed box. */
	private static void buildWebFloor(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
	}

	private static boolean hasWeb(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBWEB)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static Pig webTarget(GameTestHelper helper, double x) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(x, 0, 2.5));
		pig.setNoAi(true);
		return pig;
	}

	private static BlockHitResult floorHit(GameTestHelper helper, int x, int z) {
		BlockPos floorPos = helper.absolutePos(new BlockPos(x, -1, z));
		return new BlockHitResult(Vec3.atCenterOf(floorPos).add(0, 0.5, 0),
			Direction.UP, floorPos, false);
	}

	/** A spider throws no web at a target within 5 blocks. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderThrowsNoWebAtCloseTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 5.5)), Component.literal("Thrown at 4 blocks"));
		helper.assertTrue(SpiderWebs.tryThrow(spider, webTarget(helper, 7.5)), Component.literal("No throw at 6 blocks"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80, structure = ARENA)
	public void spiderThrowsWebAtTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		spider.setTarget(pig);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("The spider did not throw"));
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(hasWeb(helper, 5, 0, 1, 13, 2, 3), Component.literal("No web near the target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderWebThrowHasCooldown(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("The first throw failed"));
		helper.assertTrue(!SpiderWebs.tryThrow(spider, pig), Component.literal("The second throw had no cooldown"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webLandsInCellAboveFloor(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		SpiderWebs.land(helper.getLevel(), spider, floorHit(helper, 8, 2));
		helper.assertTrue(helper.getBlockState(new BlockPos(8, 0, 2)).is(Blocks.COBWEB), Component.literal("No web above the floor"));
		helper.succeed();
	}

	/** A web that hits a block is not a hit on the victim. It must not put a web in the cell of a mob. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void blockedWebDoesNotEntrapVictim(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, floorHit(helper, 8, 2));
		helper.assertTrue(!helper.getBlockState(new BlockPos(8, 0, 2)).is(Blocks.COBWEB),
			Component.literal("A web is in the cell of the victim"));
		helper.assertTrue(!pig.hasEffect(MobEffects.WEAVING), Component.literal("The victim has weaving"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webOnEntityGivesWeavingAndSlowness(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, new EntityHitResult(pig));
		helper.assertTrue(pig.hasEffect(MobEffects.WEAVING), Component.literal("No weaving"));
		helper.assertTrue(pig.hasEffect(MobEffects.SLOWNESS), Component.literal("No slowness"));
		helper.succeed();
	}

	/** A web on an entity puts two cobwebs on the ground around it, like the weaving effect at a death. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void webOnEntityPlacesTwoCobwebsOnTheGround(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		SpiderWebs.land(helper.getLevel(), spider, new EntityHitResult(pig));
		int count = 0;
		for (int x = 7; x <= 9; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = 1; z <= 3; z++) {
					if (hasWeb(helper, x, y, z, x, y, z)) {
						count++;
						helper.assertTrue(y == 0, Component.literal("A web is not on the ground: y " + y));
					}
				}
			}
		}
		helper.assertTrue(count == 2, Component.literal("The attack placed " + count + " cobwebs"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20)
	public void webEffectLastsLongerOnHigherDifficulty(GameTestHelper helper) {
		int easy = SpiderWebs.effectTicks(Difficulty.EASY);
		int normal = SpiderWebs.effectTicks(Difficulty.NORMAL);
		int hard = SpiderWebs.effectTicks(Difficulty.HARD);
		helper.assertTrue(easy > 0 && easy < normal && normal < hard, Component.literal("Durations " + easy + ", " + normal + ", " + hard));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void thrownWebDecays(GameTestHelper helper) {
		buildWebFloor(helper);
		BlockPos web = helper.absolutePos(new BlockPos(8, 0, 2));
		helper.setBlock(new BlockPos(8, 0, 2), Blocks.COBWEB);
		WebDecay.get(helper.getLevel()).add(web, helper.getLevel().getGameTime() + 10);
		helper.assertTrue(hasWeb(helper, 8, 0, 2, 8, 0, 2), Component.literal("No web placed"));
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(!hasWeb(helper, 8, 0, 2, 8, 0, 2), Component.literal("The web did not decay"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderNeverThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(1.5, 0, 2.5));
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A cave spider threw a web"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderWithRiderNeverThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(1.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!SpiderWebs.tryThrow(spider, webTarget(helper, 8.5)), Component.literal("A spider with a rider threw a web"));
		helper.succeed();
	}

	private static boolean snowballNear(Spider spider) {
		return !spider.level().getEntitiesOfClass(Snowball.class,
			spider.getBoundingBox().inflate(30.0)).isEmpty();
	}

	/** The spider cannot path to a mannequin across the gap. It throws a web before it drops the target. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderThrowsWebAtUnreachableTarget(GameTestHelper helper) {
		buildFiveBlockGap(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		LivingEntity mannequin = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(11.5, 0, 2.5));
		spider.setTarget(mannequin);
		boolean[] thrown = new boolean[1];
		helper.onEachTick(() -> {
			thrown[0] |= snowballNear(spider);
			if (spider.getTarget() != null && spider.getNavigation().isDone()) {
				spider.getNavigation().moveTo(spider.getTarget(), 1.0);
			}
			if (spider.getTarget() == null) {
				helper.assertTrue(thrown[0] || snowballNear(spider), Component.literal("The spider dropped the target and threw no web"));
				helper.succeed();
			}
		});
	}

	/** A far target that the spider can reach. The goal throws with the chance of each tick. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderThrowsWebAtFarTarget(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		((MobAccessor) spider).spiders$goalSelector().addGoal(3, new WebThrowGoal(spider, () -> 1.0));
		spider.setTarget(webTarget(helper, 12.5));
		helper.onEachTick(() -> {
			if (snowballNear(spider)) {
				helper.succeed();
			}
		});
	}

	/** A floor 14 blocks long, 3 cells high. A wall of stone stands at x = 3, so the cell (2, 2, 2) is an upper corner. */
	private static void buildHouseRoom(GameTestHelper helper) {
		isolate(helper, 0, 1, 13, 3);
		floor(helper, 0, 13, 1, 3, -1);
		for (int y = 0; y <= 2; y++) {
			floor(helper, 3, 3, 1, 3, y);
		}
		floor(helper, 0, 13, 1, 3, 3);
	}

	private static Spider houseSpider(GameTestHelper helper, double x, double y, double z) {
		Spider spider = idleSpider(helper, x, y, z);
		boolean[] used = new boolean[1];
		((MobAccessor) spider).spiders$goalSelector().addGoal(4, new IdleWebGoal(spider, () -> {
			// The first check passes. Later checks do not, so the house grows by one cell.
			boolean first = !used[0];
			used[0] = true;
			return first ? 1.0 : 0.0;
		}));
		return spider;
	}

	private static BlockPos absolute(GameTestHelper helper, int x, int y, int z) {
		return helper.absolutePos(new BlockPos(x, y, z));
	}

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

	/**
	 * A spider that makes no progress toward a destination gives up the path after a number of attempts. It does not
	 * path to the same destination again for a while. A spider without speed stands for the test.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderGivesUpStalledPath(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos goal = absolute(helper, 14, 0, 2);
		helper.assertTrue(spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0),
			Component.literal("The spider found no path"));
		spider.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		// Three stalls of 40 ticks end the path at about tick 130. The ban lasts 200 ticks.
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(spider.getNavigation().isDone(), Component.literal("The spider still follows the stalled path"));
			helper.assertTrue(!spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0),
				Component.literal("The spider paths to the abandoned destination again"));
			helper.succeed();
		});
	}

	/**
	 * A spider in an alcove of 1 block width and 2 blocks height reaches the top of the wall. The only way out is up the
	 * back wall, along the ceiling of the alcove, around its lip and up the face of the wall.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 600, structure = ARENA)
	public void spiderLeavesAlcoveUpTheWall(GameTestHelper helper) {
		isolate(helper, 0, 1, 10, 3);
		floor(helper, 0, 10, 1, 3, -1);
		for (int y = 0; y <= 5; y++) {
			floor(helper, 6, 10, 1, 3, y);
		}
		for (int x = 6; x <= 7; x++) {
			for (int y = 0; y <= 1; y++) {
				helper.setBlock(new BlockPos(x, y, 2), Blocks.AIR);
			}
		}
		Spider spider = idleSpider(helper, 7.5, 0, 2.5);
		BlockPos goal = absolute(helper, 8, 6, 2);
		helper.runAfterDelay(10, () -> {
			spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		});
		helper.onEachTick(() -> {
			if (spider.tickCount > 15 && spider.position().distanceTo(Vec3.atCenterOf(goal)) < 1.5) {
				int jumps = ((SurfaceNavigation<?>) spider.getNavigation()).jumpsStarted();
				helper.assertTrue(jumps == 0, Component.literal("The spider jumped " + jumps + " times instead of climbing"));
				helper.succeed();
			}
		});
	}

	/** The largest drift of a spider that rests on a surface, over a window. It settles: the drift stays small. */
	private static void expectSettles(GameTestHelper helper, Spider spider, BooleanSupplier onSurface) {
		boolean[] armed = { false };
		Vec3[] anchor = { null };
		double[] drift = { 0.0 };
		int[] sideChanges = { 0 };
		Direction[] side = { null };
		int[] armedTick = { 0 };
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			if (!armed[0]) {
				if (onSurface.getAsBoolean() && spider.onGround()) {
					armed[0] = true;
					armedTick[0] = spider.tickCount;
					spider.getNavigation().stop();
				}
				return;
			}
			int age = spider.tickCount - armedTick[0];
			if (age < 20) {
				return;
			}
			if (anchor[0] == null) {
				anchor[0] = spider.position();
				side[0] = state.groundSide;
			}
			drift[0] = Math.max(drift[0], spider.position().distanceTo(anchor[0]));
			if (state.groundSide != side[0]) {
				sideChanges[0]++;
				side[0] = state.groundSide;
			}
			if (age >= 120) {
				helper.assertTrue(drift[0] < 0.15 && sideChanges[0] == 0, Component.literal("The spider drifted " + drift[0]
					+ " blocks and changed side " + sideChanges[0] + " times"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderSettlesOnCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone() && !((Climber) spider).spiders$state().isOnCeiling()) {
				spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
			}
		});
		expectSettles(helper, spider, () -> ((Climber) spider).spiders$state().isOnCeiling());
	}

	/** A spider with a house kills its target. Then it goes home and does not stand at the place of the kill. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 700, structure = ARENA)
	public void spiderGoesHomeAfterKill(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		pig.setNoAi(true);
		pig.setHealth(1.0F);
		spider.setTarget(pig);
		boolean[] killed = { false };
		helper.onEachTick(() -> {
			if (!pig.isAlive()) {
				killed[0] = true;
			}
			if (killed[0] && spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.succeed();
			}
		});
	}

	/** A spider without a house kills its target. Then it walks on at once and does not stand over the kill. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderWalksOnAfterKill(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 8);
		floor(helper, 0, 20, 1, 8, -1);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(8.5, 0, 4.5));
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(10.5, 0, 4.5));
		pig.setNoAi(true);
		pig.setHealth(1.0F);
		spider.setTarget(pig);
		Vec3[] spot = { null };
		int[] killTick = { -1 };
		helper.onEachTick(() -> {
			if (killTick[0] < 0) {
				if (!pig.isAlive()) {
					killTick[0] = spider.tickCount;
					spot[0] = spider.position();
				}
				return;
			}
			if (spider.position().distanceTo(spot[0]) > 2.0 && spider.tickCount - killTick[0] <= 60) {
				helper.succeed();
			} else if (spider.tickCount - killTick[0] > 60) {
				helper.fail(Component.literal("The spider stood at the kill for 3 seconds"));
			}
		});
	}

	/** A spider with all of its goals and no target on a ceiling. The data shows how far it walks and where it ends. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderWithGoalsSettlesOnCeiling(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(5.5, 0, 2.5));
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		boolean[] armed = { false };
		Vec3[] last = { null };
		double[] travelled = { 0.0 };
		int[] armedTick = { 0 };
		helper.onEachTick(() -> {
			if (!armed[0]) {
				if (spider.getNavigation().isDone() && !((Climber) spider).spiders$state().isOnCeiling()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (((Climber) spider).spiders$state().isOnCeiling() && spider.onGround()) {
					armed[0] = true;
					armedTick[0] = spider.tickCount;
					last[0] = spider.position();
				}
				return;
			}
			travelled[0] += spider.position().distanceTo(last[0]);
			last[0] = spider.position();
			if (spider.tickCount - armedTick[0] == 300) {
				helper.assertTrue(travelled[0] < 6.0, Component.literal("The spider walked " + travelled[0]
					+ " blocks in 15 seconds"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderSettlesOnWall(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		BlockPos perch = helper.absolutePos(new BlockPos(5, 2, 2));
		helper.onEachTick(() -> {
			if (spider.getNavigation().isDone() && !(((Climber) spider).spiders$state().groundSide.getAxis().isHorizontal())) {
				spider.getNavigation().moveTo(perch.getX() + 0.5, perch.getY(), perch.getZ() + 0.5, 1.0);
			}
		});
		expectSettles(helper, spider, () -> ((Climber) spider).spiders$state().groundSide.getAxis().isHorizontal()
			&& spider.position().distanceTo(Vec3.atBottomCenterOf(perch)) < 1.0);
	}

	/** A spider on one wall follows a path around an inside corner to the second wall at the same height. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 500, structure = ARENA)
	public void spiderRoundsInsideCorner(GameTestHelper helper) {
		isolate(helper, 0, 1, 10, 6);
		floor(helper, 0, 10, 1, 6, -1);
		for (int y = -1; y <= 7; y++) {
			floor(helper, 11, 11, 1, 7, y);
			floor(helper, 0, 11, 7, 7, y);
		}
		Spider spider = idleSpider(helper, 10.5, 5, 2.5);
		BlockPos goal = absolute(helper, 3, 5, 6);
		helper.runAfterDelay(20, () -> {
			spider.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
		});
		helper.onEachTick(() -> {
			if (spider.tickCount > 25 && spider.position().distanceTo(Vec3.atCenterOf(goal)) < 1.5) {
				helper.succeed();
			}
		});
	}

	/** A spider that returned home stays for 10 to 60 seconds. It leaves only at full health. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 40, structure = ARENA)
	public void returnedSpiderStaysHome(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		new ReturnHouseGoal(spider, ReturnHouseGoal.Health.FULL).stop();
		int wait = ((Climber) spider).spiders$state().homeUntil - spider.tickCount;
		helper.assertTrue(wait >= 200 && wait <= 1200, Component.literal("The wait is " + wait + " ticks"));
		WanderAwayGoal wandering = new WanderAwayGoal(spider, () -> 1.0, 4, 8, 20);
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("The spider leaves during the wait"));
		}
		((Climber) spider).spiders$state().homeUntil = 0;
		spider.setHealth(spider.getMaxHealth() - 1.0F);
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("A hurt spider leaves"));
		}
		spider.setHealth(spider.getMaxHealth());
		boolean started = false;
		for (int i = 0; i < 20 && !started; i++) {
			started = wandering.canUse();
		}
		helper.assertTrue(started, Component.literal("A healed spider does not leave after the wait"));
		helper.succeed();
	}

	/** A spider with a house in daylight goes home at once, also during a wander. It does not start a wander. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void daylightSendsSpiderHome(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		((Climber) spider).spiders$state().wandering = true;
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Health.DAY, () -> false).canUse(),
			Component.literal("The daylight goal runs at night"));
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Health.DAY, () -> true).canUse(),
			Component.literal("The daylight goal does not run during a wander in daylight"));
		((Climber) spider).spiders$state().wandering = false;
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		WanderAwayGoal wandering =
			new WanderAwayGoal(spider, () -> 1.0, 4, 8, 20, () -> true);
		for (int i = 0; i < 20; i++) {
			helper.assertTrue(!wandering.canUse(), Component.literal("The spider starts a wander in daylight"));
		}
		helper.succeed();
	}

	/** A spider at full health goes home with a low priority goal. A hurt spider uses a goal with a higher priority. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void returnHomeHasLowPriorityAtFullHealth(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 0, 2.5));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth(spider.getMaxHealth() - 1.0F);
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Health.FULL).canUse(), Component.literal("The full health goal runs for a hurt spider"));
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Health.HURT).canUse(), Component.literal("The hurt goal does not run for a hurt spider"));
		spider.setHealth(spider.getMaxHealth());
		helper.assertTrue(new ReturnHouseGoal(spider, ReturnHouseGoal.Health.FULL).canUse(), Component.literal("The full health goal does not run"));
		helper.assertTrue(!new ReturnHouseGoal(spider, ReturnHouseGoal.Health.HURT).canUse(), Component.literal("The hurt goal runs at full health"));
		Map<ReturnHouseGoal.Health, Integer> priorities = new EnumMap<>(ReturnHouseGoal.Health.class);
		for (WrappedGoal wrapped : ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
			if (wrapped.getGoal() instanceof ReturnHouseGoal goal) {
				priorities.put(goal.health(), wrapped.getPriority());
			}
		}
		helper.assertTrue(priorities.get(ReturnHouseGoal.Health.FULL) != null && priorities.get(ReturnHouseGoal.Health.HURT) != null
			&& priorities.get(ReturnHouseGoal.Health.FULL) > 5 && priorities.get(ReturnHouseGoal.Health.HURT) <= 4,
			Component.literal("The priorities are " + priorities));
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

	private static CaveSpider caveSpider(GameTestHelper helper, double x, double y, double z) {
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(x, y, z));
		((MobAccessor) spider).spiders$goalSelector().removeAllGoals(goal -> true);
		((MobAccessor) spider).spiders$targetSelector().removeAllGoals(goal -> true);
		return spider;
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

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void spiderReturnsToHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		((MobAccessor) spider).spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider));
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.succeed();
			}
		});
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

	/** The spider walks to and from its house at a slow pace. A pace above 0.6 of the movement speed looks hurried. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 40, structure = ARENA)
	public void houseWalksAreSlow(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		ReturnHouseGoal returning = new ReturnHouseGoal(spider);
		helper.assertTrue(returning.canUse(), Component.literal("The return goal did not start"));
		returning.start();
		double back = ((SurfaceNavigation<?>) spider.getNavigation()).speedModifier();
		returning.stop();
		spider.teleportTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
		WanderAwayGoal wandering = new WanderAwayGoal(spider, () -> 1.0, 4, 8, 20);
		// The goal picks random directions, so a try may find no path.
		boolean started = false;
		for (int i = 0; i < 20 && !started; i++) {
			started = wandering.canUse();
		}
		helper.assertTrue(started, Component.literal("The wander goal did not start"));
		wandering.start();
		double away = ((SurfaceNavigation<?>) spider.getNavigation()).speedModifier();
		helper.assertTrue(back <= 0.6 && away <= 0.6, Component.literal("The return pace is " + back + ", the wander pace is " + away));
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

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spawnerSpiderBuildsNoHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			EntitySpawnReason.SPAWNER, null);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("A spawner spider built a web"));
			helper.succeed();
		});
	}

	/** The stroll goal picks points next to walls and ceilings, not only on the floor. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void strollPicksWallAndCeilingPoints(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8);
		boolean ceiling = false;
		boolean wall = false;
		for (int i = 0; i < 400; i++) {
			stroll.trigger();
			if (!stroll.canUse()) {
				continue;
			}
			BlockPos point = stroll.wanted();
			boolean up = !helper.getLevel().getBlockState(point.above()).getCollisionShape(helper.getLevel(), point.above()).isEmpty();
			boolean side = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = point.relative(d);
				side |= !helper.getLevel().getBlockState(n).getCollisionShape(helper.getLevel(), n).isEmpty();
			}
			ceiling |= up;
			wall |= side;
		}
		helper.assertTrue(ceiling && wall, Component.literal("No ceiling point or no wall point: " + ceiling + " " + wall));
		helper.succeed();
	}

	/** A spider that strolls on a wall does not spin. Its total turn stays small compared with the way that it walks. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void wallStrollDoesNotSpin(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 2.5, 1.0, 2.5);
		SurfaceStrollGoal stroll = new SurfaceStrollGoal(spider, 0.8);
		((MobAccessor) spider).spiders$goalSelector().addGoal(5, stroll);
		double[] turn = new double[1];
		double[] walked = new double[1];
		int[] running = new int[1];
		float[] lastYaw = {spider.getYRot()};
		Vec3[] last = {spider.position()};
		helper.onEachTick(() -> {
			if (helper.getTick() % 40 == 0) {
				stroll.trigger();
			}
			if (!spider.getNavigation().isDone()) {
				running[0]++;
			}
			turn[0] += Math.abs(Mth.wrapDegrees(spider.getYRot() - lastYaw[0]));
			walked[0] += spider.position().distanceTo(last[0]);
			lastYaw[0] = spider.getYRot();
			last[0] = spider.position();
			if (helper.getTick() >= 380) {
				// A turn at a corner of a wall or ceiling counts as yaw. A walk turns the body by about 120 degrees per block. A spin
				// turns it by more than 1000 degrees per block.
				helper.assertTrue(walked[0] > 2.0, Component.literal("The spider walked only " + walked[0] + ", navigating " + running[0] + " ticks, at " + spider.position() + " side " + ((Climber) spider).spiders$state().groundSide));
				helper.assertTrue(turn[0] < 300.0 * walked[0], Component.literal("The spider turned " + turn[0] + " degrees for " + walked[0] + " blocks"));
				helper.succeed();
			}
		});
	}

	/**
	 * A spawn egg puts a mob in the center of the cell next to the clicked wall. A spider and a cave spider both stick to
	 * the wall from there.
	 */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spawnEggSpidersStickToWall(GameTestHelper helper) {
		buildHouseRoom(helper);
		for (int i = 0; i < 2; i++) {
			Mob mob = i == 0 ? helper.spawn(EntityTypes.SPIDER, new Vec3(2.5, 1.0, 1.5))
				: helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(2.5, 1.0, 2.5));
			Vec3 start = mob.position();
			((Mob) mob).finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(mob.blockPosition()),
				EntitySpawnReason.SPAWN_ITEM_USE, null);
			Vec3 snapped = mob.position().subtract(start);
			helper.runAfterDelay(40, () -> {
				helper.assertTrue(((Climber) mob).spiders$state().groundSide != Direction.DOWN,
					Component.literal(mob.getType() + " does not stick: side " + ((Climber) mob).spiders$state().groundSide
						+ ", y " + (mob.getY() - start.y) + ", scale " + mob.getAttributeValue(Attributes.SCALE)
						+ ", width " + mob.getBbWidth() + ", snap " + snapped));
			});
		}
		helper.runAfterDelay(45, helper::succeed);
	}

	/** A spider uses the surface stroll goal in place of the vanilla stroll goal. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderUsesSurfaceStroll(GameTestHelper helper) {
		Spider spider = helper.spawn(EntityTypes.SPIDER, new Vec3(8.5, 0, 2.5));
		boolean surface = false;
		boolean vanilla = false;
		for (WrappedGoal wrapped : ((MobAccessor) spider).spiders$goalSelector().getAvailableGoals()) {
			surface |= wrapped.getGoal() instanceof SurfaceStrollGoal;
			vanilla |= wrapped.getGoal() instanceof RandomStrollGoal && !(wrapped.getGoal() instanceof SurfaceStrollGoal);
		}
		helper.assertTrue(surface && !vanilla, Component.literal("surface " + surface + ", vanilla " + vanilla));
		helper.succeed();
	}

	/** A cave spider gets a random scale from 0.75 to 1.1. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void caveSpiderSpawnSetsRandomScale(GameTestHelper helper) {
		CaveSpider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(8.5, 0, 2.5));
		double low = Double.MAX_VALUE;
		double high = -Double.MAX_VALUE;
		for (int i = 0; i < 100; i++) {
			spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
				EntitySpawnReason.NATURAL, null);
			double scale = spider.getAttributeValue(Attributes.SCALE);
			low = Math.min(low, scale);
			high = Math.max(high, scale);
		}
		helper.assertTrue(low >= 0.75 && high <= 1.1, Component.literal("The scale range is " + low + " to " + high));
		helper.assertTrue(high - low > 0.2, Component.literal("The scale did not vary: " + low + " to " + high));
		helper.succeed();
	}

	/** A spawn gives the spider a random scale from 0.75 to 1.25. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spawnSetsRandomScale(GameTestHelper helper) {
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		double low = Double.MAX_VALUE;
		double high = -Double.MAX_VALUE;
		for (int i = 0; i < 100; i++) {
			spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
				EntitySpawnReason.NATURAL, null);
			double scale = spider.getAttributeValue(Attributes.SCALE);
			low = Math.min(low, scale);
			high = Math.max(high, scale);
		}
		helper.assertTrue(low >= 0.75 && high <= 1.25, Component.literal("The scale range is " + low + " to " + high));
		helper.assertTrue(high - low > 0.3, Component.literal("The scale did not vary: " + low + " to " + high));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void naturalSpawnSpiderBuildsHouse(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = houseSpider(helper, 2.5, 2.0, 2.5);
		spider.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(spider.blockPosition()),
			EntitySpawnReason.NATURAL, null);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(SpiderHouse.cells(spider).size() == 1, Component.literal("The house has " + SpiderHouse.cells(spider).size() + " cells"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spawnerMarkSurvivesSaveAndLoad(GameTestHelper helper) {
		buildHouseRoom(helper);
		Spider spider = idleSpider(helper, 8.5, 0, 2.5);
		((Climber) spider).spiders$state().spawnerSpawned = true;
		TagValueOutput out = TagValueOutput
			.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		SpiderHouse.save(spider, out);
		Spider other = idleSpider(helper, 6.5, 0, 2.5);
		SpiderHouse.load(other, TagValueInput.create(ProblemReporter.DISCARDING,
			helper.getLevel().registryAccess(), out.buildResult()));
		helper.assertTrue(((Climber) other).spiders$state().spawnerSpawned, Component.literal("The spawner mark was lost"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseMayThrowWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 8.5);
		BlockPos cell = absolute(helper, 2, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("A spider at its house did not throw at a target in range"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAwayFromHouseThrowsWeb(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 1.5, 0, 2.5);
		Pig pig = webTarget(helper, 12.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.assertTrue(SpiderWebs.tryThrow(spider, pig), Component.literal("A spider away from its house did not throw"));
		helper.succeed();
	}

	/** A spider with a house cell at x = 12. The spider is at x = 2.5 and has the given part of its health. */
	private static Spider hurtSpiderWithHouse(GameTestHelper helper, double healthPart) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth((float) (spider.getMaxHealth() * healthPart));
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 300, structure = ARENA)
	public void hurtSpiderFleesToHouse(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		// The attack goal pulls toward the pig, which is behind the spider. The flee goal must replace it.
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		MobAccessor access = (MobAccessor) spider;
		access.spiders$goalSelector().addGoal(4, new MeleeAttackGoal(spider, 1.0, true));
		access.spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		float pigHealth = pig.getHealth();
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(Vec3.atCenterOf(cell)) < 4.0) {
				helper.assertTrue(pig.getHealth() == pigHealth, Component.literal("The spider attacked while it fled"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void healthySpiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.9);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A healthy spider flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void emboldenedSpiderFleesAtLowerHealth(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A hurt spider does not flee"));
		((Climber) spider).spiders$state().emboldened = true;
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider flees at 40 percent"));
		spider.setHealth(spider.getMaxHealth() * 0.2F);
		helper.assertTrue(new FleeToHouseGoal(spider).canUse(), Component.literal("A bold spider does not flee at 20 percent"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderLeavingHouseBecomesEmboldened(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.stop();
		helper.assertTrue(((Climber) spider).spiders$state().emboldened, Component.literal("The spider is not bold after it left"));
		spider.setHealth(spider.getMaxHealth());
		SpiderHouse.tickHome(spider);
		helper.assertTrue(!((Climber) spider).spiders$state().emboldened, Component.literal("A healed spider is still bold"));
		helper.assertTrue(!spider.hasEffect(MobEffects.STRENGTH),
			Component.literal("A spider that is not bold has Strength"));
		spider.setHealth(spider.getMaxHealth() * 0.5F);
		((Climber) spider).spiders$state().emboldened = true;
		SpiderHouse.tickHome(spider);
		helper.assertTrue(spider.hasEffect(MobEffects.RESISTANCE),
			Component.literal("A bold spider has no Resistance"));
		MobEffectInstance strength = spider.getEffect(MobEffects.STRENGTH);
		helper.assertTrue(strength != null && strength.getAmplifier() == 0
			&& strength.getDuration() > 0, Component.literal("A bold spider has no Strength I"));
		helper.assertTrue(SpiderHouse.boldTicks(Difficulty.HARD)
			> SpiderHouse.boldTicks(Difficulty.EASY), Component.literal("Strength is not longer on hard"));
		helper.succeed();
	}

	private Spider spiderAtHouse(GameTestHelper helper, double healthPart) {
		Spider spider = hurtSpiderWithHouse(helper, healthPart);
		Vec3 home = helper.absoluteVec(new Vec3(12.5, 0, 2.5));
		spider.teleportTo(home.x, home.y, home.z);
		return spider;
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderRestsMakesItFight(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(8.5, 0, 2.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == culprit, Component.literal("The spider does not fight the culprit"));
		helper.assertTrue(!((Climber) spider).spiders$state().retreat, Component.literal("A spider that did not flee runs away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenWhileSpiderFledMakesItRunAway(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 0.4);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		goal.start();
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("A spider that fled does not run away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void houseBrokenFarFromSpiderOnlyClearsMemory(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		SpiderHouse.destroyed(spider, culprit);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(spider.getTarget() == null, Component.literal("A spider away from its house reacts"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderFindsHouseGoneAndRunsAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Pig culprit = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 0, 1.5));
		culprit.setNoAi(true);
		spider.setTarget(culprit);
		new FleeToHouseGoal(spider).start();
		helper.getLevel().setBlockAndUpdate(absolute(helper, 12, 0, 2), Blocks.AIR.defaultBlockState());
		SpiderHouse.prune(helper.getLevel(), spider);
		helper.assertTrue(SpiderHouse.cells(spider).isEmpty(), Component.literal("The house memory is not cleared"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("The spider does not run away"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderFightsWhenCornered(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(3.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((Climber) spider).spiders$state().retreat = true;
		RetreatGoal goal = new RetreatGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The retreat does not start"));
		goal.tick();
		helper.assertTrue(!((Climber) spider).spiders$state().retreat, Component.literal("A cornered spider keeps running"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void retreatingSpiderThrowsWebFromFarAway(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 0, 2.5));
		spider.teleportTo(start.x, start.y, start.z);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(12.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		spider.tickCount = 1000;
		((Climber) spider).spiders$state().retreat = true;
		new RetreatGoal(spider).tick();
		helper.assertTrue(((Climber) spider).spiders$state().nextWebTick > 1000, Component.literal("The spider threw no web"));
		helper.assertTrue(((Climber) spider).spiders$state().retreat, Component.literal("The spider stopped the retreat"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void spiderWandersAwayThenReturns(GameTestHelper helper) {
		Spider spider = spiderAtHouse(helper, 1.0);
		MobAccessor access = (MobAccessor) spider;
		// The room is 3 blocks wide, so a random direction often has no path. The chance stays 1 until the spider wanders.
		boolean[] wandered = {false};
		access.spiders$goalSelector().addGoal(4, new WanderAwayGoal(spider, () -> {
			wandered[0] |= ((Climber) spider).spiders$state().wandering;
			return wandered[0] ? 0.0 : 1.0;
		}, 6, 7, 20));
		access.spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider));
		BlockPos cell = absolute(helper, 12, 0, 2);
		boolean[] away = {false};
		helper.onEachTick(() -> {
			wandered[0] |= ((Climber) spider).spiders$state().wandering;
			double distance = spider.position().distanceTo(Vec3.atCenterOf(cell));
			if (distance > 5.5) {
				away[0] = true;
			}
			if (away[0] && distance < 4.0) {
				helper.assertTrue(!((Climber) spider).spiders$state().wandering, Component.literal("The spider still wanders"));
				helper.succeed();
			}
		});
	}

	/** A wander has up to three spikes. A random walk fills the time between two spikes, and each spike goes farther. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 900, structure = ARENA)
	public void wanderHasThreeSpikesWithRandomWalks(GameTestHelper helper) {
		isolate(helper, 0, 1, 44, 30);
		floor(helper, 0, 44, 1, 30, -1);
		Spider spider = idleSpider(helper, 22.5, 0, 15.5);
		BlockPos nest = absolute(helper, 22, 0, 15);
		helper.getLevel().setBlockAndUpdate(nest, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, nest);
		Vec3 home = Vec3.atCenterOf(nest);
		boolean[] wandered = {false};
		WanderAwayGoal goal = new WanderAwayGoal(spider, () -> wandered[0] ? 0.0 : 1.0, 5, 8, 20, () -> false, () -> 3, 40);
		((MobAccessor) spider).spiders$goalSelector().addGoal(4, goal);
		double[] farthest = {0.0};
		helper.onEachTick(() -> {
			boolean wandering = ((Climber) spider).spiders$state().wandering;
			farthest[0] = Math.max(farthest[0], spider.position().distanceTo(home));
			if (wandering) {
				wandered[0] = true;
			} else if (wandered[0]) {
				helper.assertTrue(goal.spikesStarted() == 3, Component.literal("The wander had " + goal.spikesStarted() + " spikes"));
				helper.assertTrue(goal.walksStarted() >= 2, Component.literal("The wander had " + goal.walksStarted() + " random walks"));
				helper.assertTrue(farthest[0] > 9.0, Component.literal("The spider went only " + farthest[0] + " blocks from the nest"));
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void wanderingSpiderIsNotCalledHome(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 1.0);
		helper.assertTrue(new ReturnHouseGoal(spider).canUse(), Component.literal("The spider is not called home"));
		((Climber) spider).spiders$state().wandering = true;
		helper.assertTrue(!new ReturnHouseGoal(spider).canUse(), Component.literal("A wandering spider is called home"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtOrTargetingSpiderDoesNotWander(GameTestHelper helper) {
		Spider hurt = spiderAtHouse(helper, 0.4);
		helper.assertTrue(!new WanderAwayGoal(hurt, () -> 0.0, 6, 7, 20).canUse(), Component.literal("A spider at 40 percent wanders"));
		Spider fit = spiderAtHouse(helper, 1.0);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		fit.setTarget(pig);
		helper.assertTrue(!new WanderAwayGoal(fit, () -> 1.0, 6, 7, 20).canUse(), Component.literal("A spider with a target wanders"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithoutHouseDoesNotFlee(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		spider.setHealth(spider.getMaxHealth() * 0.3F);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider without a house flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderWithRiderDoesNotFlee(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(2.5, 0, 2.5));
		rider.setNoAi(true);
		rider.startRiding(spider, true, false);
		helper.assertTrue(!new FleeToHouseGoal(spider).canUse(), Component.literal("A spider with a rider flees"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hurtSpiderAtHouseWaitsUnlessTargetIsClose(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(5.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The spider at its house does not wait for a far target"));
		pig.teleportTo(helper.absoluteVec(new Vec3(11.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(11.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(11.5, 0, 2.5)).z);
		helper.assertTrue(!goal.canUse(), Component.literal("The spider at its house does not fight a close target"));
		helper.succeed();
	}

	/** A house of three cells in a row. The center cell is the second one. */
	private static Spider hurtSpiderWithRowHouse(GameTestHelper helper, double spiderX) {
		Spider spider = hurtSpiderWithHouse(helper, 0.4);
		SpiderHouse.abandon(spider);
		for (int x = 9; x <= 11; x++) {
			BlockPos cell = absolute(helper, x, 0, 2);
			helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
			SpiderHouse.add(spider, cell);
		}
		Vec3 at = helper.absoluteVec(new Vec3(spiderX, 0, 2.5));
		spider.teleportTo(at.x, at.y, at.z);
		return spider;
	}

	/** A fleeing spider at its house hides. It fights only when the target is in melee distance of the center of the house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void hidingSpiderFightsOnlyNearHouseCenter(GameTestHelper helper) {
		Spider spider = hurtSpiderWithRowHouse(helper, 9.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("The spider does not hide from a target 4 blocks from the center"));
		Vec3 near = helper.absoluteVec(new Vec3(8.5, 0, 2.5));
		pig.teleportTo(near.x, near.y, near.z);
		helper.assertTrue(!goal.canUse(), Component.literal("The spider hides from a target in melee distance of the center"));
		helper.succeed();
	}

	/** A hiding spider walks to the center of its house. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 80, structure = ARENA)
	public void hidingSpiderMovesToHouseCenter(GameTestHelper helper) {
		Spider spider = hurtSpiderWithRowHouse(helper, 7.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(4.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		Vec3 center = helper.absoluteVec(new Vec3(10.5, 0, 2.5));
		helper.onEachTick(() -> {
			if (spider.position().distanceTo(center) < 1.0) {
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 160, structure = ARENA)
	public void spiderAtHouseRegeneratesAndRefreshes(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 2, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		spider.setHealth(spider.getMaxHealth() * 0.4F);
		float health = spider.getHealth();
		// The effect lasts 60 ticks. It must still be there after 120 ticks, so it must refresh.
		helper.runAfterDelay(120, () -> {
			helper.assertTrue(spider.hasEffect(MobEffects.REGENERATION), Component.literal("No regeneration"));
			helper.assertTrue(spider.getHealth() > health, Component.literal("The spider did not heal"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 60, structure = ARENA)
	public void spiderAwayFromHouseDoesNotRegenerate(GameTestHelper helper) {
		buildWebFloor(helper);
		Spider spider = idleSpider(helper, 2.5, 0, 2.5);
		BlockPos cell = absolute(helper, 12, 0, 2);
		helper.getLevel().setBlockAndUpdate(cell, Blocks.COBWEB.defaultBlockState());
		SpiderHouse.add(spider, cell);
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(!spider.hasEffect(MobEffects.REGENERATION), Component.literal("Regeneration away from the house"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 100, structure = ARENA)
	public void spiderHoldingAtHouseThrowsWebs(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		spider.setTarget(webTarget(helper, 4.5));
		((MobAccessor) spider).spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		helper.onEachTick(() -> {
			if (snowballNear(spider)) {
				helper.succeed();
			}
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseWaitsUntilFullyHealed(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		spider.setTarget(webTarget(helper, 4.5));
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		helper.assertTrue(goal.canUse(), Component.literal("A spider at 80% health does not wait"));
		spider.setHealth(spider.getMaxHealth());
		helper.assertTrue(!goal.canUse(), Component.literal("A healed spider still waits"));
		helper.succeed();
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 20, structure = ARENA)
	public void spiderAtHouseLeavesEarlierForWebbedTarget(GameTestHelper helper) {
		Spider spider = hurtSpiderWithHouse(helper, 0.8);
		spider.teleportTo(helper.absoluteVec(new Vec3(12.5, 0, 2.5)).x, helper.absoluteVec(new Vec3(12.5, 0, 2.5)).y,
			helper.absoluteVec(new Vec3(12.5, 0, 2.5)).z);
		Pig pig = webTarget(helper, 4.5);
		spider.setTarget(pig);
		FleeToHouseGoal goal = new FleeToHouseGoal(spider);
		pig.addEffect(new MobEffectInstance(MobEffects.WEAVING, 100, 0));
		helper.assertTrue(!goal.canUse(), Component.literal("The spider does not leave for a webbed target at 80% health"));
		spider.setHealth(spider.getMaxHealth() * 0.6F);
		helper.assertTrue(goal.canUse(), Component.literal("The spider leaves for a webbed target at 60% health"));
		helper.succeed();
	}

	/** The state of a pounce scene. The scene starts when the spider hangs on the ceiling of the overhang. */
	private static final class PounceRun {
		boolean armed;
		boolean done;
		int armedTick;
		double hangY;
		/** The ticks from the start of the scene to the leap, or -1 if the spider has not leapt. */
		int leapTick = -1;
		/** The value of nextWebTick when the leap began. It is 0 if the spider threw no web before the leap. */
		int webTickAtLeap;
	}

	/**
	 * Builds the overhang and moves a spider along it to the ceiling. The arm action runs once when the spider hangs
	 * there. The verdict runs the given number of ticks later.
	 */
	private static void pounceScene(GameTestHelper helper, Spider spider, Runnable arm, int window,
		Consumer<PounceRun> verdict) {
		PounceRun run = new PounceRun();
		BlockPos hang = helper.absolutePos(new BlockPos(4, 3, 2));
		helper.onEachTick(() -> {
			ClimbState state = ((Climber) spider).spiders$state();
			int tick = spider.tickCount;
			if (!run.armed) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (state.isOnCeiling() && spider.onGround() && spider.position().distanceTo(Vec3.atBottomCenterOf(hang)) < 1.5) {
					run.armed = true;
					run.armedTick = tick;
					run.hangY = spider.getY();
					spider.getNavigation().stop();
					arm.run();
				}
				return;
			}
			if (run.leapTick < 0 && spider.getY() < run.hangY - 0.5) {
				run.leapTick = tick - run.armedTick;
				run.webTickAtLeap = state.nextWebTick;
			}
			if (!run.done && tick - run.armedTick >= window) {
				run.done = true;
				verdict.accept(run);
			}
		});
	}

	/** Gives the spider a target pig on the floor of the overhang and the pounce goal. */
	private static void armPounce(GameTestHelper helper, Spider spider, double pigX) {
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(pigX, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(1,
			new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void ceilingSpiderPouncesOnTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		float health = spider.getHealth();
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0, Component.literal("The spider did not leave the ceiling"));
			// A spider may leap again after the landing, so only the health shows a safe fall.
			helper.assertTrue(spider.getHealth() == health, Component.literal("The spider took damage: " + spider.getHealth()));
			helper.succeed();
		});
	}

	/** A pounce over 9 blocks reaches the target. The air drag shortens a flight that a model without drag plans. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void ceilingSpiderPouncesAcrossNineBlocks(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		for (int y = 0; y <= 3; y++) {
			floor(helper, 19, 19, 1, 3, y);
		}
		floor(helper, 16, 19, 1, 3, 4);
		Spider spider = idleSpider(helper, 18.5, 0, 2.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(8.5, 0, 2.5));
		pig.setNoAi(true);
		BlockPos hang = helper.absolutePos(new BlockPos(17, 3, 2));
		boolean[] armed = { false };
		double[] closest = { Double.MAX_VALUE };
		helper.onEachTick(() -> {
			if (!armed[0]) {
				if (spider.getNavigation().isDone()) {
					spider.getNavigation().moveTo(hang.getX() + 0.5, hang.getY(), hang.getZ() + 0.5, 1.0);
				}
				if (((Climber) spider).spiders$state().isOnCeiling() && spider.onGround()
					&& spider.position().distanceTo(Vec3.atBottomCenterOf(hang)) < 1.5) {
					armed[0] = true;
					spider.getNavigation().stop();
					spider.setTarget(pig);
					((MobAccessor) spider).spiders$goalSelector().addGoal(1,
						new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
				}
				return;
			}
			closest[0] = Math.min(closest[0], spider.position().distanceTo(pig.position()));
		});
		helper.runAfterDelay(300, () -> {
			helper.assertTrue(closest[0] < 1.5, Component.literal("The closest approach is " + closest[0] + " blocks"));
			helper.succeed();
		});
	}

	/** A spider on the floor pounces from beyond the range of the surface leap, and throws a web before it leaps. */
	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void groundSpiderPouncesOnTarget(GameTestHelper helper) {
		isolate(helper, 0, 1, 20, 3);
		floor(helper, 0, 20, 1, 3, -1);
		Spider spider = idleSpider(helper, 4.5, 0, 2.5);
		Pig pig = helper.spawn(EntityTypes.PIG, new Vec3(12.5, 0, 2.5));
		pig.setNoAi(true);
		spider.setTarget(pig);
		((MobAccessor) spider).spiders$goalSelector().addGoal(1,
			new BetterLeapAtTargetGoal<>((Spider & Climber) spider, 0.4F));
		double floorY = spider.getY();
		int[] webAtLeap = { -1 };
		boolean[] leapt = { false };
		helper.onEachTick(() -> {
			if (!leapt[0] && spider.getY() > floorY + 0.15) {
				// The flat flight to a target on the same level peaks a few tenths of a block above the floor.
				leapt[0] = true;
				webAtLeap[0] = ((Climber) spider).spiders$state().nextWebTick;
			}
		});
		helper.runAfterDelay(160, () -> {
			helper.assertTrue(leapt[0], Component.literal("The spider did not leave the floor"));
			helper.assertTrue(webAtLeap[0] > 0, Component.literal("The spider leapt without a web throw"));
			helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), Component.literal("The pounce did not hurt the target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceSkipsWebAtCloseTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		// A target within 5 blocks draws no web. The pig is 3 blocks away, so the spider leaps at once.
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("The spider threw a web at a close target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceSkipsWebIfTargetWebbed(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			helper.setBlock(new BlockPos(4, 0, 2), Blocks.COBWEB);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("The spider threw a web at a webbed target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceIgnoresFarTarget(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> armPounce(helper, spider, 22.5), 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("The spider leapt at a far target"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void pounceNeedsLineOfSight(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			helper.setBlock(new BlockPos(4, 1, 2), Blocks.STONE);
			helper.setBlock(new BlockPos(4, 2, 2), Blocks.STONE);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("The spider leapt without a line of sight"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void caveSpiderPouncesWithoutWeb(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = helper.spawn(EntityTypes.CAVE_SPIDER, new Vec3(5.5, 0, 2.5));
		((MobAccessor) spider).spiders$goalSelector().removeAllGoals(goal -> true);
		((MobAccessor) spider).spiders$targetSelector().removeAllGoals(goal -> true);
		pounceScene(helper, spider, () -> armPounce(helper, spider, 4.5), 100, run -> {
			helper.assertTrue(run.leapTick >= 0 && run.leapTick <= 90, Component.literal("The leap came at " + run.leapTick));
			helper.assertTrue(run.webTickAtLeap == 0, Component.literal("A cave spider threw a web"));
			helper.succeed();
		});
	}

	@SuppressWarnings("unused")
	@GameTest(maxTicks = 400, structure = ARENA)
	public void riddenSpiderDoesNotPounce(GameTestHelper helper) {
		buildOverhang(helper);
		Spider spider = idleSpider(helper, 5.5, 0, 2.5);
		pounceScene(helper, spider, () -> {
			Skeleton rider = helper.spawn(EntityTypes.SKELETON, new Vec3(4.5, 3, 2.5));
			rider.setNoAi(true);
			rider.startRiding(spider);
			armPounce(helper, spider, 4.5);
		}, 100, run -> {
			helper.assertTrue(run.leapTick < 0, Component.literal("A spider with a rider leapt"));
			helper.succeed();
		});
	}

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
