// Goal of a spider that rests. By chance it puts a cobweb in a corner, or next to a web of its house.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.web.SpiderWebs;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import dev.satyrn.spiders.Climber;

public class IdleWebGoal extends Goal {
	/** The number of cells, from the center of the ovoid outward, that the next web may take. */
	private static final int NEXT_CHOICES = 3;

	private final Spider spider;
	private final DoubleSupplier chance;

	public IdleWebGoal(Spider spider) {
		this(spider, () -> SpidersConfig.house.idleChance);
	}

	/** The chance supplier gives the chance of a web in each check. */
	public IdleWebGoal(Spider spider, DoubleSupplier chance) {
		this.spider = spider;
		this.chance = chance;
	}

	/** Returns true if the spider may build: it has no target and no rider. */
	static boolean mayBuild(Mob mob) {
		return SpidersConfig.house.enabled && mob.getTarget() == null && !mob.isVehicle() && mob.isAlive()
			&& !((Climber) mob).spiders$state().spawnerSpawned;
	}

	@Override
	public boolean canUse() {
		if (!(this.spider.level() instanceof ServerLevel level) || !mayBuild(this.spider)
			|| this.spider.getRandom().nextDouble() >= this.chance.getAsDouble()
			|| !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return false;
		}
		BlockPos here = this.spider.blockPosition();
		if (SpiderHouse.inMineshaft(level, here)) {
			return false;
		}
		// One prune for the check frees the claims of houses that lost each web. crowded() does not prune.
		HouseRegistry.get(level).prune(level);
		SpiderHouse.prune(level, this.spider);
		List<BlockPos> house = SpiderHouse.cells(this.spider);
		if (house.size() >= SpidersConfig.house.maxCells) {
			return false;
		}
		if (house.isEmpty() && SpiderHouse.joinOrClaim(level, this.spider)) {
			// A shared or abandoned house in range takes the place of a new house.
			return true;
		}
		BlockPos near = SpiderHouse.nearest(this.spider);
		List<BlockPos> candidates = new ArrayList<>();
		if (house.isEmpty()) {
			// The first web goes in the upper corner where the spider rests. A corner on the ground does not count.
			BlockPos corner = this.cornerCell(level);
			if (corner != null && !SpiderHouse.crowded(level, this.spider, corner)) {
				candidates.add(corner);
			}
		} else if (near != null && near.distToCenterSqr(this.spider.position()) <= this.reach() * this.reach()) {
			// The house grows from the corner outward, in the shape of an ovoid. Each web touches a wall or another web.
			BlockPos corner = SpiderHouse.corner(level, house);
			if (corner != null) {
				for (BlockPos pos : SpiderHouse.ovoid(level, corner)) {
					if (this.free(level, pos) && this.anchored(level, pos, house)
					&& !SpiderHouse.crowded(level, this.spider, pos)) {
						candidates.add(pos);
						if (candidates.size() >= NEXT_CHOICES) {
							break;
						}
					}
				}
			}
		}
		if (candidates.isEmpty()) {
			return false;
		}
		BlockPos pos = candidates.get(this.spider.getRandom().nextInt(candidates.size()));
		if (SpiderWebs.placePermanent(level, pos)) {
			SpiderHouse.add(this.spider, pos);
			return true;
		}
		return false;
	}

	/**
	 * Returns a free upper corner cell that the body of the spider touches, or null. A spider on a wall rests a little
	 * below its own cell, so the check covers each cell of the body.
	 */
	private BlockPos cornerCell(ServerLevel level) {
		for (BlockPos pos : BlockPos.betweenClosed(this.spider.getBoundingBox().deflate(0.01))) {
			if (SpiderHouse.wallOf(level, pos) != null && this.free(level, pos)) {
				return pos.immutable();
			}
		}
		return null;
	}

	private double reach() {
		return SpidersConfig.house.restDistance + 1.0;
	}

	private boolean free(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(Blocks.COBWEB);
	}

	/** Returns true if the cell touches a solid block or a web of the house. */
	private boolean anchored(ServerLevel level, BlockPos pos, List<BlockPos> house) {
		if (SpiderHouse.solidSides(level, pos) >= 1) {
			return true;
		}
		for (Direction d : Direction.values()) {
			if (house.contains(pos.relative(d))) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean canContinueToUse() {
		return false;
	}
}
