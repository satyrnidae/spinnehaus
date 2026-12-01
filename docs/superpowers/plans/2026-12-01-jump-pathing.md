# Jump Pathing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A chasing spider crosses a gap by a jump to a floor or a wall face, and tilts its front up in the jump.

**Architecture:** A JUMP node kind in `SurfacePathFinder`, created only while the mob has a target. A new `JumpModel` holds the reach, the cost and the arc check. `SurfaceNavigation` and `ClimberMoveControl` run the jump. A jump pose value goes to modded clients in `ClimbStatePayload` and into the render rotation.

**Tech Stack:** Java 25, Fabric Loom, Mojang names, Fabric game tests and client game tests, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-01-jump-pathing-design.md`

## Global Constraints

- Source layout, comments and free text follow `C:\Users\maskr\.claude\CLAUDE.md` (STE, comments within 120 characters, script description before imports).
- A jump is a last resort: `JUMP_MALUS` about 8, plus 0.2 for each block of drop.
- JUMP nodes only if `mob.getTarget() != null`. Launch from side DOWN only. Landing at the same height or lower, drop 0 to 3 blocks.
- Pose: `JUMP_PITCH` about 25 degrees, eased out in about 5 ticks after the landing.
- Run `./gradlew test runGametest runClientGameTest` before each commit. Commits are signed and the subject starts with a gitmoji.
- A barrier is not climbable. Tests that need more than 8 blocks use the structure `spiders_test:arena`.

## Review Focus

- A gap wider than the reach: the path must not contain a JUMP node, and the spider must not jump.
- A block in the arc (a low ceiling over the gap): no JUMP node.
- A target but a walk route of similar length exists: the path uses the walk.
- The spider misses the landing and falls: it must find a new path and not jump into the same gap in a loop.
- A spider without a target on a map with a gap: no JUMP node, no jump.

---

### Task 1: Measure the jump reach

**Files:**
- Create: `src/main/java/dev/satyrn/spiders/path/JumpModel.java`
- Modify: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Produces: `JumpModel.maxGap(int drop) -> int` (gap in blocks for a drop of 0 to 3), `JumpModel.JUMP_MALUS` (float), `JumpModel.MAX_DROP` (int, 3).

- [ ] **Step 1: Write the game test `jumpReachMatchesModel` in the arena.** A floor strip with a gap of N blocks and a lower floor 0, 1, 2 and 3 blocks below. The spider runs to the edge with `strafe` and jumps with `ClimberJumpControl.jump(direction)`. For each drop the test records the largest gap that the spider lands on, over a series of gaps. Assert that `JumpModel.maxGap(drop)` is less than or equal to the measured value, and that it is at least 2 for drop 0.
- [ ] **Step 2: Run `./gradlew runGametest`.** Expected: FAIL (`JumpModel` missing).
- [ ] **Step 3: Create `JumpModel` with a first guess:** `maxGap` returns 2, 3, 3, 4 for drops 0 to 3, `JUMP_MALUS = 8.0F`, `MAX_DROP = 3`. Print the measured values in the test. Set the constants to the measured values minus 1 block of margin (never below 2 for drop 0).
- [ ] **Step 4: Run `./gradlew runGametest`.** Expected: all pass.
- [ ] **Step 5: Commit** (`✨ Add the jump reach model`).

### Task 2: JUMP nodes in the path finder

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/path/SurfaceNode.java` (add `JUMP` to `Kind`)
- Modify: `src/main/java/dev/satyrn/spiders/path/SurfacePathFinder.java` (`neighbors`, a new `addJumps`)
- Modify: `src/main/java/dev/satyrn/spiders/path/JumpModel.java` (add `arcFree`)
- Test: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Consumes: `JumpModel.maxGap`, `JumpModel.JUMP_MALUS`, `JumpModel.MAX_DROP`.
- Produces: `JumpModel.arcFree(BlockGetter level, BlockPos launch, BlockPos landing) -> boolean` (true if the cells on a straight arc with an apex about 1.25 blocks above the launch are free). A path node of kind JUMP holds the landing cell and the side of the landing; the node before it is the launch cell.

- [ ] **Step 1: Write these game tests (each gives the spider a target by `spider.setTarget(...)` unless it says otherwise):**
  - `pathJumpsFlatGap`: two floors with a gap of 2 blocks. The path reaches the far floor and has a JUMP node.
  - `pathJumpsToWallFace`: a floor, a gap, and a wall that goes below the floor level. The target is on the wall. The path has a JUMP node with a landing side facing the gap.
  - `pathPrefersWalking`: a gap with a walk route of about 12 blocks around it. The path has no JUMP node.
  - `pathNoJumpOverWideGap`: a gap of `maxGap(0) + 2`. No JUMP node.
  - `pathNoJumpUnderLowCeiling`: a slab over the gap at 1 block above the floor. No JUMP node.
  - `pathNoJumpWithoutTarget`: the flat gap, no target. No JUMP node (the path may be partial).
- [ ] **Step 2: Run `./gradlew runGametest`.** Expected: the five jump-related tests fail.
- [ ] **Step 3: Add `Kind.JUMP`.** Update `sameSide` in `SurfaceNavigation` to ignore side for JUMP like for DROP and SWIM.
- [ ] **Step 4: Implement `addJumps(level, nodes, pos, side, result)` in `SurfacePathFinder`.** Called from `neighbors` when `mob.getTarget() != null`, `current.kind == WALK` and `side == DOWN`, only at a convex edge (the cell in front has no floor). For each horizontal direction, each gap from 2 to `maxGap(drop)` and each drop from 0 to `MAX_DROP`: find a free, supported landing (floor, or a wall face on the side that faces the gap) and check `arcFree`. Skip a landing that a walk or drop move reaches. Cost is the distance plus `JUMP_MALUS` plus `DROP_MALUS * drop`. Store the target in `SurfacePathFinder` for the check (the mob is known in `findPath`).
- [ ] **Step 5: Implement `JumpModel.arcFree`.** Sample the straight arc in steps of 0.5 block. A sample is a cell on the arc with the width of the spider. All cells must satisfy `SurfacePathFinder.isFree`.
- [ ] **Step 6: Run `./gradlew runGametest`.** Expected: all pass.
- [ ] **Step 7: Commit** (`✨ Add jump nodes to the path finder`).

### Task 3: Run the jump

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/path/SurfaceNavigation.java`
- Modify: `src/main/java/dev/satyrn/spiders/control/ClimberMoveControl.java`
- Test: `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Consumes: JUMP nodes from Task 2, `ClimberJumpControl.jump(Vec3)`.
- Produces: `ClimberMoveControl.jumpTo(Vec3 landing)` (starts a jump toward the landing and keeps the heading in the air; the control is done when the mob is on the ground again).

- [ ] **Step 1: Write these game tests (the spider has a target, which stands at the goal):**
  - `spiderJumpsFlatGap`: the spider on one floor, the target on the other floor across a gap of `maxGap(0)`. The spider reaches the target within 200 ticks and does not fall below the floor.
  - `spiderJumpsToWallAndClimbs`: the spider jumps to a wall face below the edge, then climbs to a target on the wall, 3 blocks above the landing.
  - `spiderRecoversFromMissedJump`: a test sets the spider velocity to 0 at the launch so that it falls. It must compute a path again and not repeat the jump more than 3 times in 400 ticks. (Use the lower floor as the way out.)
- [ ] **Step 2: Run `./gradlew runGametest`.** Expected: FAIL.
- [ ] **Step 3: In `SurfaceNavigation.tick`, when the next node is JUMP:** move to the launch cell with the normal move control. At the edge call `ClimberMoveControl.jumpTo(landing center)`. After the mob is on the ground, advance the path to the landing node. If the mob is on the ground and not within 1 block of the landing, call `recomputePath()` (the existing method or the vanilla `recomputePath`).
- [ ] **Step 4: Implement `ClimberMoveControl.jumpTo`.** Set the jump direction as the unit vector toward the landing plus an up component, scale the horizontal speed so that the flight time and the gap fit (the formula from the measured jump in Task 1). Keep the yaw fixed in the air.
- [ ] **Step 5: Run `./gradlew runGametest`.** Expected: all pass.
- [ ] **Step 6: Commit** (`✨ Run jump nodes in navigation`).

### Task 4: Jump pose

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/net/ClimbStatePayload.java` (add `float jumpPose`), `ClimbSync.java`, `climb/ClimbState.java` (`public float jumpPose`, `public float sentJumpPose`)
- Modify: `src/main/java/dev/satyrn/spiders/climb/ClimbPhysics.java` (set and ease the pose, set the look pitch)
- Modify: `src/main/java/dev/satyrn/spiders/client/ClientClimbStore.java` (`rotation(Vec3 normal, float bodyYaw, float jumpPose)`)
- Test: `src/test/java/dev/satyrn/spiders/client/ClientClimbStoreTest.java`, `src/gametest/java/dev/satyrn/spiders/gametest/CeilingGameTests.java`

**Interfaces:**
- Consumes: the jump state from Task 3.
- Produces: `ClimbState.jumpPose` (0 to 1), `JumpModel.JUMP_PITCH` (float, degrees), `ClientClimbStore.rotation(Vec3, float, float)`.

- [ ] **Step 1: Write the unit tests.** `jumpPoseTiltsFrontUp`: with pose 1 the model forward vector (0,0,1) rotated by `rotation(up, yaw, 1)` has a positive angle of `JUMP_PITCH` from the one with pose 0, in the plane of the forward vector and the normal. `jumpPoseIsContinuous`: for pose from 0 to 1 in steps of 0.1 and 24 compass directions, the angle between two neighbors is at most `JUMP_PITCH / 10 + 1` degrees. Keep the old tests working by an overload `rotation(Vec3, float)` that calls the new one with pose 0.
- [ ] **Step 2: Write the game test `jumpSetsPoseAndPitch`.** In a jump, `jumpPose` becomes 1 and `getXRot()` is negative (up) on the server. After the landing, the pose is 0 within 8 ticks.
- [ ] **Step 3: Run `./gradlew test runGametest`.** Expected: FAIL.
- [ ] **Step 4: Implement.** `ClimbPhysics`: when the mob is in a jump from `jumpTo`, set `jumpPose` to 1 and the look pitch to `-JUMP_PITCH`; after the landing, ease `jumpPose` to 0 in 5 ticks and restore the pitch. `rotation(...)` adds a rotation of `JUMP_PITCH * pose` around the local X axis after the surface rotation. `ClimbSync` sends the pose when it changes by more than 0.01.
- [ ] **Step 5: Run `./gradlew test runGametest`.** Expected: all pass.
- [ ] **Step 6: Commit** (`✨ Tilt the spider up in a jump`).

### Task 5: Path preview, client test, spec

**Files:**
- Modify: `src/main/java/dev/satyrn/spiders/client/PathDebugRenderer.java` (draw a JUMP step as a green arc), `net/PathDebugSync.java` (kind value 3 is already the ordinal of `Kind.JUMP`)
- Create: `src/gametest/java/dev/satyrn/spiders/gametest/JumpClientTest.java`; register it in `src/gametest/resources/fabric.mod.json`
- Modify: `docs/superpowers/specs/2026-12-01-jump-pathing-design.md` (status), `docs/superpowers/specs/2026-11-29-spiders-fabric-design.md` (verification)

**Interfaces:**
- Consumes: Tasks 2 to 4. Use `TestSpiders.strip` for the spider.
- Produces: `PathDebugRenderer.jumpSteps() -> int` (count of JUMP steps in the stored paths).

- [ ] **Step 1: Write `JumpClientTest`.** A client world with a flat gap and a wall-face gap, F3+B on, a spider with a target. Assert `PathDebugRenderer.jumpSteps() >= 1`, the spider reaches the far side, the rendered pitch during the jump (sample `ClientClimbStore.get(...).rotation()`) is up by at least half of `JUMP_PITCH`, and take screenshots of the launch, the air and the landing. Use `gamerule spawn_mobs false`.
- [ ] **Step 2: Run `./gradlew runClientGameTest`.** Expected: FAIL.
- [ ] **Step 3: Implement `jumpSteps` and the green arc in `emitPath`.**
- [ ] **Step 4: Run `./gradlew test runGametest runClientGameTest`.** Expected: all pass. Read the screenshots.
- [ ] **Step 5: Update the two specs (status and tests), then commit** (`📝 Update specs for jump pathing`).
