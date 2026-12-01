// The web throw of a spider. A spider throws a snowball with a cobweb as its item. A web appears where it lands.
package dev.satyrn.spiders.web;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.house.SpiderHouse;
import net.minecraft.core.BlockPos;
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
	/** The largest number of cells that a web on an entity fills, along each axis. */
	private static final int MAX_ENTITY_CELLS = 3;

	private SpiderWebs() {
	}

	/** Returns true if the mob may throw a web. A cave spider, a spider with a rider and a spider at its house never throw. */
	public static boolean canThrow(Mob mob) {
		return SpidersConfig.webThrow.enabled && mob instanceof Climber && !(mob instanceof CaveSpider) && !mob.isVehicle()
			&& mob.isAlive() && !mob.level().isClientSide()
			&& !(mob instanceof net.minecraft.world.entity.monster.spider.Spider spider && SpiderHouse.isAtHome(spider));
	}

	/** Returns true if the mob may throw at the target now: the cooldown is over and the target is in range and in view. */
	public static boolean ready(Mob mob, LivingEntity target) {
		if (!canThrow(mob) || mob.tickCount < ((Climber) mob).spiders$state().nextWebTick) {
			return false;
		}
		double range = SpidersConfig.webThrow.range;
		return mob.distanceToSqr(target) <= range * range && mob.getSensing().hasLineOfSight(target);
	}

	/** Throws a web at the target if the mob is ready. Returns true if it threw. */
	public static boolean tryThrow(Mob mob, LivingEntity target) {
		if (!ready(mob, target)) {
			return false;
		}
		((Climber) mob).spiders$state().nextWebTick = mob.tickCount + SpidersConfig.webThrow.cooldownTicks;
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
		return switch (difficulty) {
			case PEACEFUL, EASY -> options.easyEffectTicks;
			case NORMAL -> options.normalEffectTicks;
			case HARD -> options.hardEffectTicks;
		};
	}

	/**
	 * Places the web of a landed projectile. An entity gets the effects and a web in each free cell of its box. A block hit
	 * gets a web in the first free cell of the cell of the hit and its 6 neighbors.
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
			AABB box = entity.getBoundingBox();
			BlockPos feet = entity.blockPosition();
			for (int x = Math.max(floor(box.minX), feet.getX() - 1); x <= Math.min(floor(box.maxX), feet.getX() + 1); x++) {
				for (int z = Math.max(floor(box.minZ), feet.getZ() - 1); z <= Math.min(floor(box.maxZ), feet.getZ() + 1); z++) {
					for (int y = floor(box.minY); y <= Math.min(floor(box.maxY), floor(box.minY) + MAX_ENTITY_CELLS - 1); y++) {
						place(level, new BlockPos(x, y, z));
					}
				}
			}
		} else if (hit instanceof BlockHitResult blockHit) {
			Vec3 at = blockHit.getLocation();
			BlockPos center = blockHit.getType() == HitResult.Type.MISS ? BlockPos.containing(at)
				: blockHit.getBlockPos().relative(blockHit.getDirection());
			if (place(level, center)) {
				return;
			}
			for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
				if (place(level, center.relative(d))) {
					return;
				}
			}
		}
	}

	private static int floor(double value) {
		return (int) Math.floor(value);
	}

	/** Puts a web in the cell if the cell is free. A web with a decay time is added to the saved list. */
	private static boolean place(ServerLevel level, BlockPos pos) {
		if (!placePermanent(level, pos)) {
			return false;
		}
		WebDecay.get(level).add(pos, level.getGameTime() + SpidersConfig.webThrow.decayTicks);
		return true;
	}

	/** Puts a web in the cell if the cell is free. The web does not decay. A house uses it. */
	public static boolean placePermanent(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.canBeReplaced() || !state.getFluidState().isEmpty() || state.is(Blocks.COBWEB)) {
			return false;
		}
		level.setBlockAndUpdate(pos, Blocks.COBWEB.defaultBlockState());
		return true;
	}
}
