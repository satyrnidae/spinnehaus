# Pounce and No Fall Damage Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Spiders take no fall damage, pounce from walls and ceilings at far targets after a web throw, and the path finder drops its fall-damage limits.

**Architecture:** A `LivingEntity` mixin cancels fall damage for climbers. A new `HazardCheck` class rejects hazard cells in the path finder. `BetterLeapAtTargetGoal` gets a pounce branch that uses a pure ballistic solver (`PounceMath`) and the web throw from `SpiderWebs`.

**Tech Stack:** Java 25, Fabric Loom, Minecraft 26.3, Mixin, JUnit, Fabric game tests.

**Spec:** `docs/superpowers/specs/2026-12-05-pounce-and-fall-design.md`

## Global Constraints

- Commits must be signed. The subject starts with a gitmoji. End with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.
- The sentinel mod adds a review line to edited files. Never remove it. If staging is blocked, stage the other files and name the held-back files. Run `git add` as its own command.
- Write comments and docs in Simplified Technical English. ASCII only. Comment lines stay within 120 characters. Put the script description before the imports.
- Source files use tabs.
- Game tests run in parallel. A test must not change the shared static `SpidersConfig`.
- Client-only code stays in `client/` and `mixin/client`. This plan has none.
- Run tests with `./gradlew test runGametest -x deleteGameTestRunDir`. Strip ANSI colors before grepping the log.
- The `causeFallDamage` signature in Minecraft 26.3 must be checked with the minecraft-dev tools before the mixin is written.

## Review Focus

- A target farther than `pounceRange` does not draw a pounce. Pinned in Task 5.
- A target behind a block (no line of sight) does not draw a pounce. Pinned in Task 5.
- A cave spider cannot throw a web, so it pounces at once and does not wait. Pinned in Task 5.
- A spider with a rider does not pounce. Pinned in Task 5.
- A landing cell that holds a hazard is never a jump or drop node. Pinned in Task 2.

---

### Task 1: No fall damage

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/mixin/LivingEntityMixin.java`
- Test: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Produces: a `causeFallDamage` injection that returns false for any `Climber`.

- [ ] **Step 1: Write the failing game test `spiderTakesNoFallDamage`.** Use `isolate`, a stone floor at y=-1, and an idle spider placed 10 blocks above it (`idleSpider(helper, 1.5, 10, 2.5)`). Remember the health. After 60 ticks, assert `spider.getHealth() == health` and `spider.onGround()`.
- [ ] **Step 2: Run the test and confirm it fails with "took damage".** Run `./gradlew runGametest -x deleteGameTestRunDir`, then filter the log for `spiderTakesNoFallDamage`.
- [ ] **Step 3: Add `spiders$noFallDamage` to `LivingEntityMixin`.** Inject at `HEAD` of `causeFallDamage`, cancellable. If `this instanceof Climber`, set the return value to false.
- [ ] **Step 4: Run the test and confirm it passes.**
- [ ] **Step 5: Commit** `🐛 Cancel fall damage for spiders` (use the gitmoji that fits the change).

### Task 2: Hazard check in the path finder

**Files:**
- Create: `src/main/java/dev/satyrn/spiders/path/HazardCheck.java`
- Modify: `src/main/java/dev/satyrn/spiders/path/SurfacePathFinder.java` (`neighbors`, `addDrop`, `addJumps`)
- Test: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Produces: `static boolean HazardCheck.isPathHazard(BlockGetter level, BlockPos pos)` and `static boolean HazardCheck.isLandingHazard(BlockGetter level, BlockPos pos)`.
- Path hazards: fire, soul fire, lava, sweet berry bush, cactus, magma block, campfire, powder snow, wither rose.
- `isLandingHazard` returns true for a path hazard. It also returns true if the cell or the cell below holds pointed dripstone with its tip up.

- [ ] **Step 1: Write failing game tests.**
  - `pathAvoidsFireCell`: a floor with a fire block on the only straight line. Assert that no node of the path to a target behind it has the fire position.
  - `pathNoDropOntoBerryBush`: a ledge with a sweet berry bush on the floor below. Assert that no `DROP` node lands on the bush cell.
  - `pathNoJumpOntoStalagmite`: a far floor cell whose top cell holds `POINTED_DRIPSTONE` with `vertical_direction=up`. Assert that the path has no `JUMP` node at that cell.
- [ ] **Step 2: Run the tests and confirm they fail.**
- [ ] **Step 3: Implement `HazardCheck`.** Compare block states against the list. Prefer vanilla block tags and `BlockTags` where they exist (`FIRE`, `CAMPFIRES`).
- [ ] **Step 4: Call the check.** In `neighbors`, remove each `WALK` node where `isPathHazard` is true. In `addDrop`, `addJump` callers and the `DROP` node creation, skip a landing where `isLandingHazard` is true. In `addDrop`, a hazard cell on the fall column also stops the fall.
- [ ] **Step 5: Run the tests and confirm they pass.**
- [ ] **Step 6: Commit** `🦺 Reject hazard cells in spider paths`.

### Task 3: Remove the fall-damage limits

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/path/JumpModel.java`
- Modify: `src/main/java/dev/satyrn/spiders/path/SurfacePathFinder.java`
- Modify: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Consumes: `HazardCheck` from Task 2.
- Produces: `addJumps` has no floor-drop limit. `addDrop` has no `maxFall` limit.

- [ ] **Step 1: Rewrite the tests that encode the old limit.** Replace `pathNoJumpOntoOutcropBelow` with `pathJumpsOntoOutcropBelow` (path has a `JUMP` node). Replace `spiderDoesNotLaunchOntoOutcropBelow` with `spiderLaunchesOntoOutcropBelow` (health stays equal, `jumpsStarted() > 0`). Review `pathNoJumpToFaceBetweenWalls` and `spiderStaysSafeBetweenWalls` against the new rule and update them in the same way.
- [ ] **Step 2: Add `pathDropsFromHighLedge`.** A ledge 8 blocks above a floor. Assert a `DROP` node on the floor.
- [ ] **Step 3: Run the tests and confirm that they fail.**
- [ ] **Step 4: Remove the limits.** Delete `MAX_FLOOR_DROP` and its use at `SurfacePathFinder.java:241`. Remove the `maxFall` field and the `getMaxFallDistance` read. In `addDrop`, bound the loop with `private static final int DROP_LIMIT = 64`. Keep `JumpModel.MAX_DROP`, because the measured reach tables stop at 3.
- [ ] **Step 5: Run all game tests and confirm that they pass.**
- [ ] **Step 6: Commit** `♻️ Remove fall damage limits from spider paths`.

### Task 4: Pounce config and ballistic solver

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/SpidersConfig.java`
- Create: `src/main/java/dev/satyrn/spiders/control/PounceMath.java`
- Test: `src/test/java/dev/satyrn/spiders/control/PounceMathTest.java`

**Interfaces:**
- Produces: `SpidersConfig.pounce` with fields `boolean enabled = true`, `double range = 16.0`, `double maxSpeed = 1.2` (blocks per tick), `int webWaitTicks = 10`. Add it to `Data` and `load` like the other option groups.
- Produces: `static Optional<Vec3> PounceMath.launchVelocity(Vec3 from, Vec3 to, double maxSpeed)`. It uses gravity 0.08 blocks per tick squared and no drag. It returns empty if the target needs a speed above `maxSpeed`.
- Produces: `static List<Vec3> PounceMath.trajectory(Vec3 from, Vec3 velocity, int ticks)`.

- [ ] **Step 1: Write failing JUnit tests.**
  - `reachesTargetBelow`: from `(0, 10, 0)` to `(4, 0, 0)`. Step `trajectory` and assert that some point is within 0.5 blocks of the target.
  - `reachesTargetOnSameLevel`: from `(0, 0, 0)` to `(6, 0, 0)`, same assertion.
  - `emptyWhenTooFar`: from `(0, 0, 0)` to `(40, 0, 0)` with `maxSpeed` 1.2 returns `Optional.empty()`.
- [ ] **Step 2: Run `./gradlew test` and confirm the failures.**
- [ ] **Step 3: Implement the config and `PounceMath`.** Choose a flight time `t` from the horizontal distance and `maxSpeed`. Solve `vy = dy / t + 0.04 * t`. Take the lowest `t` that keeps the speed within `maxSpeed`.
- [ ] **Step 4: Run `./gradlew test` and confirm they pass.**
- [ ] **Step 5: Commit** `✨ Add pounce config and ballistic solver`.

### Task 5: Pounce branch and web-first rule

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/web/SpiderWebs.java`
- Modify: `src/main/java/dev/satyrn/spiders/control/BetterLeapAtTargetGoal.java`
- Test: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Consumes: `PounceMath`, `SpidersConfig.pounce`, `SpiderWebs.ready`, `SpiderWebs.tryThrow`.
- Produces: `static boolean SpiderWebs.isWebbed(LivingEntity target)`. It returns true if the bounding box of the target touches a cobweb block.

- [ ] **Step 1: Write failing game tests.** A ceiling spider is a spider placed under a stone ceiling with `groundSide` UP.
  - `ceilingSpiderPouncesOnTarget`: target 6 blocks below on a floor. After the web wait, assert that the spider reaches the floor within 80 ticks and its health is unchanged.
  - `pounceThrowsWebFirst`: assert `nextWebTick` was set (a throw happened) before the first leap.
  - `pounceSkipsWebIfTargetWebbed`: put a cobweb at the target cell. Assert that the leap starts within 10 ticks and no throw happened.
  - `pounceIgnoresFarTarget`: target at `range + 4`. Assert no leap in 100 ticks.
  - `pounceNeedsLineOfSight`: a stone block between the spider and the target. Assert no leap.
  - `caveSpiderPouncesWithoutWeb`: a cave spider leaps within 10 ticks and throws nothing.
  - `riddenSpiderDoesNotPounce`: a spider with a rider does not leap.
- [ ] **Step 2: Run the tests and confirm they fail.**
- [ ] **Step 3: Implement `SpiderWebs.isWebbed`.** Scan the cells of the bounding box for `Blocks.COBWEB`.
- [ ] **Step 4: Add the pounce branch to `BetterLeapAtTargetGoal.canUse`.** The branch runs if `SpidersConfig.pounce.enabled`, the spider clings to a non-floor surface (`groundSide != Direction.DOWN`), and `onGround()` is true. Conditions, in order:
  - The spider has no vehicle and no rider.
  - The target is alive and within `range`.
  - `getSensing().hasLineOfSight(target)` is true.
  - A `long holdUntil` field has passed (`tickCount >= holdUntil`).
  - If `!isWebbed(target)` and `SpiderWebs.ready`: call `tryThrow`, set `holdUntil = tickCount + webWaitTicks`, return false.
  - `PounceMath.launchVelocity` returns a value and every sample of `trajectory` passes `level.noCollision` for the moved bounding box.
  - Keep the existing random gate. Store the velocity in a field.
- [ ] **Step 5: Launch in `start()`.** If the stored pounce velocity is set, call `setDeltaMovement` with it, face along it as the current code does, and clear the field. Leave the surface leap path unchanged.
- [ ] **Step 6: Run the full suite and confirm it passes.** Run `./gradlew build` and `./gradlew test runGametest -x deleteGameTestRunDir`.
- [ ] **Step 7: Commit** `✨ Add spider pounce from walls and ceilings`.

---

## Self-Review

- Spec coverage: no fall damage (Task 1), hazards (Task 2), removed limits (Task 3), pounce range (Tasks 4 and 5), web first and webbed shortcut (Task 5).
- Call recorded: `MAX_DROP` stays at 3 for jumps. The reach tables are measured to that drop. Drops by falling have no limit.
- Call recorded: the fall-damage mixin cancels all fall damage, including stalagmite damage.
