# Spider features: scope

Status: all four features are implemented.

## Intent

Four features make spiders more dangerous and more alive. All four are server features.
A client without the mod must still see a valid game.

## Order

1. Deep cave spiders (small, independent).
2. Scale support in the path finder (shared with the jump landing checks).
3. Web throw (ranged attack).
4. Idle webs and the house.

## Decisions made

- Thrown webs decay on a timer, like Grasp of Uthiir.
- House webs do not decay. A player can break them. The mod removes the webs of an abandoned house when nobody claims
  it in time.
- Cave spiders never use the web throw.
- A spider with a rider never uses the web throw and never builds a house.
- Spawner-spawned spiders are never replaced by the depth rule.
- Mineshaft cave spiders never build a house.
- A spider with a rider only paths through openings tall enough for the spider and the rider together.
- The house is stored as vanilla brain memory, as for allays and villagers. It is not a custom list.

## 1. Deep cave spiders

Status: implemented. Code: `spawn/DeepSpiderCurve`, `spawn/DeepSpiders`, `mixin/NaturalSpawnerMixin`,
`SpidersConfig.deepCaveSpiders`. The mixin swaps the mob that `NaturalSpawner.spawnCategoryForPosition` creates.
Tests: `DeepSpiderCurveTest` (8 unit tests) and 4 game tests. No test drives the real spawner, so the mixin effect
is checked by the rule tests and by the mixin applying at game start.

Goal: a natural spider spawn below a depth has a chance to become a cave spider.
The chance grows with depth.

Reference: `D:\satyrnidae\minecraft\plugins\deep-cave-spiders` (`SpawnEntityListener`).

Design:
- Hook the natural spawn of `Spider` (not `CaveSpider`, not jockeys, not spawner spawns).
- Replace the spawn when a roll passes. The roll uses the chance for the world difficulty, scaled by depth.
- Depth curves: CONSTANT, LINEAR, HYPERBOLIC, LOGARITHMIC (same as the plugin).
- Config keys in `config/spiders.json`: min Y, max Y, allow below min Y, curve, chance per difficulty,
  biome list, dimension list.
- A cave spider spawn from a spawner is never changed.

Non-goals: the baby zombie jockey of the plugin (port later if wanted).

Tests: game test with a forced spawn at a deep Y (becomes cave spider), at a high Y (stays spider),
and a spawner spawn (stays). Unit test for the curves.

## 2. Scale support

Status: implemented. Code: `path/Clearance`, used by `SurfacePathFinder.neighbors` and `SurfaceNavigation.tick`.
Tests: 8 path game tests (`pathDefaultSpiderFitsSlot`, `pathLargeSpider*`, `pathJockey*`, `pathUnmountedSpiderUsesLowOpening`).

Goal: a spider with a larger scale, or with a rider, does not path through cells that are too small for it.

Facts: a spider is 0.95 blocks wide and 0.85 blocks high (the `LivingEntityMixin` size). A cave spider is
0.7 x 0.5. Both fit a 1-block cell, so the rule changes nothing for them. The slot spin of the jump scenes
stays an accepted gap, because a default spider does fit the slot.

Rule:
- Width in cells = ceil(width). Height in cells = ceil(height + height of the tallest rider stack).
  The rider height is added in full, so the real clearance for a skeleton (about 2.4) is below the rule (2.84, 3 cells).
- A node needs free cells away from the surface for the height. Along each axis of the surface, the free run
  through the node cell must be at least the width. A run stops at a solid cell, so a corner does not refuse a node.
- Every node kind except SWIM obeys the rule. This includes jump and drop landings.
- The navigation compares the clearance on each tick. If a rider mounts or dismounts, it recomputes the path.

Open: the jump arc check (`JumpModel.arcFree`) still uses a fixed body height of 0.84. A large spider may
jump through an arc that is too low for it.

## 3. Web throw

Status: implemented. Code: `web/SpiderWebs`, `web/WebDecay`, `web/WebThrowGoal`, `mixin/SnowballMixin`,
`SpidersConfig.webThrow`. Tests: 10 game tests and 2 codec unit tests.
Notes: a mixin on `Snowball.onHit` places the web, so a projectile with a cobweb item keeps working after a reload.
`WebDecay` is saved data of the level, not one entity per web. Both triggers share a cooldown in `ClimbState.nextWebTick`.
In vanilla, Weaving makes a web less sticky, so Weaving and Slowness I together give a mild slow-down.
Game tests run in parallel and share `SpidersConfig`, so a test must not change a config field.

Goal: a spider throws a cobweb snowball. A web appears where it lands.

Reference: Grasp of Uthiir in `foxcraft-dungeon-loot-2` (`item/rare/grasp_of_uthiir/main.mcb`).

Design:
- The projectile is a vanilla `Snowball` with the cobweb as its item. A client without the mod
  draws a normal snowball.
- On hit: if the hit is an entity, put up to two webs on the ground in the 3x3x3 cube around it.
  Otherwise web the first replaceable cell of the 7-cell cross at the landing point.
- Each web block has a decay timer. The decay value is left to the builder (start from the datapack constant).
  The timer data is saved with the chunk. It must survive a restart.
- An entity hit gives Weaving and Slowness I. This includes a player.
  The datapack uses a higher slowness level. The spider version uses Slowness I.
- The game difficulty sets the duration of both effects. Hard is longer than normal, and normal is longer than easy.
  Left to the builder: the durations for each difficulty. Start from the datapack decay time for normal.
- Sound: the llama spit sound, played at the throw. The builder must check the sound event name in the 26.x source.
- No throw for `CaveSpider`.
- No throw while the spider has a rider.

Triggers:
- The spider cannot path to the target. The hook is the point where `SurfaceNavigation.moveTo(Entity)`
  gives up the target. The throw happens before the target is dropped, if the target is in range and visible.
- Far target with a chance per tick. Example: the target is on the ground and the spider is on a wall.
  The distance threshold, the chance and the cooldown are left to the builder.

Tests: game test that the projectile places a web at the landing and on an entity.
Game test that a player hit by the projectile gets Weaving and Slowness I, with a longer duration on a higher difficulty. Game test that the web decays. Game test for the unreachable trigger (reuse the 5 block gap scene).
Game test that a cave spider never throws. Game test that a spider with a rider never throws.

## 4. Idle webs and the house

Status: implemented. Code: `house/SpiderHouse`, `house/IdleWebGoal`, `house/ReturnHouseGoal`, the brain in `SpiderMixin`
and `MobMixin`, `SpidersConfig.house`. Tests: 8 game tests.
Notes:
- The memory type `spiders:house` is a registered `MemoryModuleType` with a codec. Each spider has a `Brain<Spider>`
  with that memory only. `MobMixin` ticks it, saves it under the `Brain` tag, as allays and villagers do, and loads it. The load method also reads the old `SpidersBrain` tag.
- Idle webs respect the mob griefing game rule. The thrown web does not.
- A spider builds its first web only in an upper corner: a free cell with a solid block above it and a solid wall
  beside it. A corner on the ground does not count. The check covers each cell of the body, because a spider on a
  wall rests below its own cell.
- The house grows as an ovoid from that corner (`SpiderHouse.ovoid`): along the wall, out from the wall under the
  ceiling, and down the wall. The half sizes are `along`, `out` and `down` in the config. Each new web takes one of the
  3 free cells nearest the center that touch at least two solid blocks or house webs. A spider within `restDistance` + 1
  blocks of a house cell may add webs. A spider farther than `restDistance` walks back to the nearest cell.
- A spider that a spawner or a trial spawner made never builds. `MobMixin` marks it in `finalizeSpawn`, and
  `SpiderHouse.save` keeps the mark.
- A mineshaft spider is a spider whose cell is inside a mineshaft piece. The check is not tested, because a game test
  has no mineshaft.

Goal: a spider that rests in a corner sometimes builds a web. It returns to its webs when it has no target.

Design:
- The house is a memory of the vanilla brain system. A spider is a goal mob and has no brain today,
  so the mod adds one:
  - Register a `MemoryModuleType` with a codec for a list of positions (`spiders:house`).
  - Build a `Brain` for the spider with that memory type. A mixin on `Spider` holds the brain,
    ticks it in the server AI step, and saves and loads it with the entity data, as `Allay` and `Villager` do.
  - Goals stay for movement and attack. The idle and return goals read and write the memory.
    A later step may move them to brain behaviors and activities.
- The web throw cooldown may also be a memory. Left to the builder.
- Idle goal: when the spider has no target and its cell is a corner (2 or more adjacent solid sides),
  it rolls a low chance per interval and places a cobweb in a free cell next to it.
  The web is added to the house memory. House webs do not decay.
- Return goal: with no target, the spider walks to the nearest house web. It rests there.
- Expansion: while it rests at the house, new idle webs can add cells next to existing house cells.
- House limits: a maximum number of cells, and a check that a house cell is still a cobweb.
  A broken web leaves the memory.
- A spider with a rider does not build. The idle goal and the return goal check for passengers.
- Mineshaft cave spiders and spiders from spawners with the mineshaft marker do not build.
  Left to the builder: how to detect a mineshaft spawn (spawn reason plus structure check).
- The brain data is saved in the vanilla format. A client without the mod is not affected.
  The code must be checked against the 26.x brain API before the design is final.

Tests: game test that a spider in a corner builds a web with a forced roll.
Game test that it returns to the house. Game test that a broken web leaves the memory.
Game test that the house survives a save and a load. Game test that a spider with a rider builds no web.

## Shared risks

- Block placement by mobs needs a rule check (protected regions, mob griefing game rule).
  The mob griefing rule should apply to idle webs. The thrown web is an attack, so it may ignore it.
  Decision needed before the builder starts.
- Decay timers for many webs cost ticks. Store them in a per-chunk structure, not one entity per web.
- The jump tests use `chase(helper, spider)`. A new target drop or a new throw must not break them.

## Left to the builder

- All numeric values: chances, cooldowns, ranges, decay time, house size.
- The exact scale clearance rule for floor nodes.
- The brain API details (memory codec, mixin points) after a check of the 26.x source.
- The mineshaft detection method.
