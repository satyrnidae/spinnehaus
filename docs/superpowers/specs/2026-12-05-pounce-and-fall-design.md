# Pounce and no fall damage: design

## Intent

Spiders must be a threat. A spider that clings to a wall or ceiling leaps at its target from a long range. Spiders take no
fall damage, so the path finder needs no fall-damage limits.

## Goals

- A spider takes no fall damage from any source of fall distance.
- A spider on a wall or ceiling leaps at its target from up to a configured range, including a full drop.
- A spider throws a web before the leap. If the target is already webbed, the spider leaps at once.
- The path finder allows ledge jumps and drops of any height.
- The path finder rejects hazard cells. This covers cells to walk through and cells to land on.

## Non-goals

- No change to the surface leap on a floor.
- No change to web decay, the house, or retreat and flee goals.
- No new damage on the leap.

## Anti-goals

- A spider must not leap into fire, lava, a berry bush, a cactus, or onto a stalagmite.
- A spider must not leap without line of sight or without a free arc.

## Approaches

- A. Extend `BetterLeapAtTargetGoal` with a wall and ceiling branch. Small change. Reuses the existing goal slot.
- B. Add a separate `PounceGoal`. Leaves the old goal untouched. Needs two goals with the same flags.

Pick: A. The user set the range and the web rule. The approach was proposed by Claude and is not yet confirmed.

## Design

### No fall damage

- A hook on `LivingEntity` fall damage (`causeFallDamage`) returns false for a `Climber` spider.
- No other fall rules change.

### Pounce

- The branch runs if the spider clings to a surface that is not the floor, and the target is in range.
- Range: new config value `pounceRange` in `SpidersConfig`. Default is a Claude call: 16 blocks.
- The launch speed comes from a ballistic solution to the target position, capped at a maximum speed.
- The launch needs line of sight and an arc free of blocks. The arc check follows `JumpModel.firstBlocked`.
- The check runs about every second tick, with a random gate as in the current goal.

### Web first

- If `SpiderWebs.ready` is true and the target is not webbed, the goal calls `SpiderWebs.tryThrow` and waits.
- The wait ends after a short timeout. Then the spider leaps.
- If the web cooldown blocks the throw, the spider leaps at once.
- Webbed means that the bounding box of the target touches a cobweb block. This is a Claude call.

### Path finder

- Remove `MAX_FLOOR_DROP` as a limit in `addJumps`.
- Remove the `maxFall` limit in `addDrop`. Keep a sane loop bound, such as the world height.
- Add a hazard check on each node cell and each landing cell.
  - Path hazards: fire, lava, berry bush, cactus, magma block, campfire, powder snow.
  - Landing hazards: the path hazards, plus pointed dripstone that points up.

## Left to the builder

- Exact launch speed cap and web wait timeout.
- Whether to use vanilla `PathType` values or a block tag in `SpidersTags` for the hazard set.
- Game tests for ceiling pounce, web-first order, and hazard rejection.
