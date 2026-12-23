// The web throw of a spider. A spider throws a snowball with a cobweb as its item. A web appears where it lands.
package dev.satyrn.spiders.web;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.Difficulties;
import dev.satyrn.spiders.SpidersConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class SpiderWebs {
	/** The largest number of cobwebs that a web on an entity places. */
	private static final int MAX_ENTITY_WEBS = 2;

	private SpiderWebs() {
	}

	/**
	 * Returns true if the mob may throw a web. A cave spider and a spider with a rider never throw. A spider at its
	 * house may throw.
	 */
	public static boolean canThrow(Mob mob) {
		return SpidersConfig.webThrow.enabled && mob instanceof Climber && !(mob instanceof CaveSpider) && !mob.isVehicle()
			&& mob.isAlive() && !mob.level().isClientSide();
	}

	/** Returns true if the target is in a cobweb. A web that a spider threw or built holds a target in this way. */
	public static boolean isWebbed(LivingEntity target) {
		AABB box = target.getBoundingBox().deflate(1.0E-3);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
			BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (target.level().getBlockState(Objects.requireNonNull(pos)).is(Blocks.COBWEB)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns true if the mob may throw at the target now: the cooldown is over and the target is in range and in view.
	 */
	public static boolean ready(Mob mob, LivingEntity target) {
		if (!canThrow(mob) || mob.tickCount < Climber.stateOf(mob).behavior.nextWebTick) {
			return false;
		}
		Objects.requireNonNull(target);
		double range = SpidersConfig.webThrow.range;
		double min = SpidersConfig.webThrow.minRange;
		double distance = mob.distanceToSqr(target);
		return distance <= range * range && distance >= min * min && mob.getSensing().hasLineOfSight(target);
	}

	/** Throws a web at the target if the mob is ready. Returns true if it threw. */
	public static boolean tryThrow(Mob mob, LivingEntity target) {
		if (!ready(mob, target)) {
			return false;
		}
		Climber.stateOf(mob).behavior.nextWebTick = mob.tickCount + SpidersConfig.webThrow.cooldownTicks;
		Snowball web = new Snowball(mob.level(), mob, new ItemStack(Items.COBWEB));
		double dx = target.getX() - mob.getX();
		double dy = target.getEyeY() - 1.1 - web.getY();
		double dz = target.getZ() - mob.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		web.shoot(dx, dy + flat * 0.2, dz, 1.4F, 1.0F);
		mob.playSound(SoundEvents.LLAMA_SPIT, 1.0F, 1.0F);
		mob.level().addFreshEntity(web);
		return true;
	}

	/** Returns the duration of Weaving and Slowness in ticks for the difficulty. */
	public static int effectTicks(Difficulty difficulty) {
		SpidersConfig.WebThrow options = SpidersConfig.webThrow;
		return (int) Difficulties.pick(difficulty, options.easyEffectTicks, options.normalEffectTicks,
			options.hardEffectTicks);
	}

	/**
	 * Places the web of a landed projectile. An entity gets the effects and up to two cobwebs on the ground around it.
	 * A block hit gets a web in the first free cell of the cell of the hit and its 6 neighbors.
	 */
	public static void land(ServerLevel level, Entity owner, HitResult hit) {
		if (hit instanceof EntityHitResult entityHit) {
			Entity entity = entityHit.getEntity();
			if (entity == owner) {
				return;
			}
			if (entity instanceof LivingEntity living) {
				int ticks = effectTicks(level.getDifficulty());
				living.addEffect(new MobEffectInstance(MobEffects.WEAVING, ticks, 0));
				living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 0));
			}
			placeAround(level, entity.blockPosition());
		} else if (hit instanceof BlockHitResult blockHit) {
			Vec3 at = blockHit.getLocation();
			BlockPos center = blockHit.getType() == HitResult.Type.MISS ? BlockPos.containing(at)
				: blockHit.getBlockPos().relative(blockHit.getDirection());
			if (placeUnoccupied(level, center)) {
				return;
			}
			for (Direction d : Direction.values()) {
				if (placeUnoccupied(level, center.relative(d))) {
					return;
				}
			}
		}
	}

	/**
	 * Puts up to two cobwebs on the ground in the cube of 3 cells around the position. This works like the cobwebs of
	 * the Weaving effect when its bearer dies. A cell counts if it is free and has a solid block under it.
	 */
	private static void placeAround(ServerLevel level, BlockPos center) {
		List<BlockPos> cells = new ArrayList<>();
		BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1)).forEach(pos -> cells.add(pos.immutable()));
		Collections.shuffle(cells, new Random(level.getRandom().nextLong()));
		int placed = 0;
		for (BlockPos pos : cells) {
			BlockPos below = pos.below();
			if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) && place(level, pos)) {
				if (++placed >= MAX_ENTITY_WEBS) {
					return;
				}
			}
		}
	}

	/** Puts a web in the cell if the cell is free and no living entity is in it. A block hit must not trap a mob. */
	private static boolean placeUnoccupied(ServerLevel level, BlockPos pos) {
		Objects.requireNonNull(pos);
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty() && place(level, pos);
	}

	/** Puts a web in the cell if the cell is free. A web with a decay time is added to the saved list. */
	private static boolean place(ServerLevel level, BlockPos pos) {
		if (!placePermanent(level, pos)) {
			return false;
		}
		WebDecay.get(level).add(pos, level.getGameTime() + SpidersConfig.webThrow.decayTicks);
		return true;
	}

	/** Returns true if a new web may take the place of the block: it is free, dry and not a web. */
	public static boolean canHoldWeb(BlockState state) {
		return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(Blocks.COBWEB);
	}

	/** Puts a web in the cell if the cell is free. The web does not decay. A house uses it. */
	public static boolean placePermanent(ServerLevel level, BlockPos pos) {
		Objects.requireNonNull(pos);
		if (!canHoldWeb(level.getBlockState(pos))) {
			return false;
		}
		level.setBlockAndUpdate(pos, Blocks.COBWEB.defaultBlockState());
		return true;
	}
}
