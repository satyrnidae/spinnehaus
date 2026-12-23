// Goal of a spider that rests. By chance it puts a cobweb in a corner, or next to a web of its house.
package dev.satyrn.spiders.house;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.web.SpiderWebs;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

public class IdleWebGoal extends Goal {
	/** The number of cells, from the center of the ovoid outward, that the next web may take. */
	private static final int NEXT_CHOICES = 3;
	/** A new web must touch this many solid blocks or webs of the house. */
	private static final int MIN_SUPPORTS = 2;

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
	static boolean isIdle(Mob mob) {
		return SpidersConfig.house.enabled && mob.getTarget() == null && !mob.isVehicle() && mob.isAlive()
			&& !Climber.stateOf(mob).behavior.spawnerSpawned;
	}

	@Override
	public boolean canUse() {
		return this.spider.level() instanceof ServerLevel level && isIdle(this.spider)
			&& this.spider.getRandom().nextDouble() < this.chance.getAsDouble()
			&& level.getGameRules().get(GameRules.MOB_GRIEFING)
			&& !SpiderHouse.inMineshaft(level, this.spider.blockPosition());
	}

	@Override
	public void start() {
		if (!(this.spider.level() instanceof ServerLevel level)) {
			return;
		}
		// One prune for the check frees the claims of houses that lost each web. crowded() does not prune.
		HouseRegistry.get(level).prune(level);
		SpiderHouse.prune(level, this.spider);
		List<BlockPos> house = SpiderHouse.cells(this.spider);
		if (house.size() >= SpidersConfig.house.maxCells) {
			return;
		}
		if (house.isEmpty() && SpiderHouse.joinOrClaim(level, this.spider)) {
			// A shared or abandoned house in range takes the place of a new house.
			return;
		}
		List<BlockPos> candidates = house.isEmpty() ? this.firstCells(level) : this.nextCells(level, house);
		if (candidates.isEmpty()) {
			return;
		}
		BlockPos pos = candidates.get(this.spider.getRandom().nextInt(candidates.size()));
		if (SpiderWebs.placePermanent(level, pos)) {
			SpiderHouse.add(this.spider, pos);
		}
	}

	/** The first web goes in the upper corner where the spider rests. A corner on the ground does not count. */
	private List<BlockPos> firstCells(ServerLevel level) {
		BlockPos corner = this.cornerCell(level);
		return corner == null || SpiderHouse.crowded(level, this.spider, corner) ? List.of() : List.of(corner);
	}

	/** The house grows from the corner outward, as an ovoid. Each web touches a wall or another web. */
	private List<BlockPos> nextCells(ServerLevel level, List<BlockPos> house) {
		BlockPos near = SpiderHouse.nearest(this.spider);
		BlockPos corner = near == null || near.distToCenterSqr(this.spider.position()) > this.reach() * this.reach()
			? null : SpiderHouse.corner(level, house);
		List<BlockPos> candidates = new ArrayList<>();
		if (corner == null) {
			return candidates;
		}
		for (BlockPos pos : SpiderHouse.ovoid(level, corner)) {
			Objects.requireNonNull(pos);
			if (SpiderWebs.canHoldWeb(level.getBlockState(pos)) && this.anchored(level, pos, house) && !SpiderHouse.crowded(level, this.spider, pos)) {
				candidates.add(pos);
				if (candidates.size() >= NEXT_CHOICES) {
					break;
				}
			}
		}
		return candidates;
	}

	/**
	 * Returns a free upper corner cell that the body of the spider touches, or null. A spider on a wall rests a little
	 * below its own cell, so the check covers each cell of the body.
	 */
	private @Nullable BlockPos cornerCell(ServerLevel level) {
		for (BlockPos pos : BlockPos.betweenClosed(this.spider.getBoundingBox().deflate(0.01))) {
			Objects.requireNonNull(pos);
			if (SpiderHouse.wallOf(level, pos) != null && SpiderWebs.canHoldWeb(level.getBlockState(pos))) {
				return pos.immutable();
			}
		}
		return null;
	}

	private double reach() {
		return SpidersConfig.house.restDistance + 1.0;
	}

	/** Returns true if the cell has two supports. A web must not float. */
	private boolean anchored(ServerLevel level, BlockPos pos, List<BlockPos> house) {
		return SpiderHouse.supports(level, pos, house) >= MIN_SUPPORTS;
	}

	@Override
	public boolean canContinueToUse() {
		return false;
	}
}
