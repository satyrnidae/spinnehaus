# Jump pathing

Status: implemented. Tests: JumpModelTest-style unit tests, 28 game tests, and `JumpClientTest`.

## Intent

A spider that chases a target must cross a gap that it cannot walk around. Today the path finder has no move for a
gap, so the target is unreachable. A jump move lets the spider cross a gap to a floor or to a wall face. The user
wants this for chase pathing only. The user gave two sketches:

- A flat gap between two platforms at the same height.
- A gap to a wall. The spider lands on the wall face below the launch edge, then climbs.

## Goals

- The path finder returns a path with a JUMP node when a jump is the only route, or much shorter than walking.
- The spider runs to the launch edge, jumps, and lands on the landing of the node.
- A jump is a last resort. The cost is high, so walking wins when a walk route exists.
- Only a mob with an attack target gets JUMP nodes. A wandering spider never jumps.

## Non-goals

- A jump to a landing above the launch edge.
- A jump from a wall or a ceiling. The first version jumps from a floor edge (side DOWN) only.
- A jump over a block in the arc. The arc must be free.
- Path smoothing and doors (still not ported).

## Anti-goals

- A spider that jumps when a short walk exists.
- A spider that jumps and misses, then falls into the gap in a loop.

## Constraints

- The jump uses `ClimberJumpControl.jump(direction)` and the jump impulse in `ClimbPhysics`.
- The reach must match the real jump of the spider. A game test measures the reach. The path finder uses the
  measured value with a margin.

## Approaches

- A. JUMP node kind in the path finder (chosen). Fits the structure of WALK, DROP and SWIM. Testable at path level and
  by behavior. Needs a reach model.
- B. Treat small gaps as walkable and rely on the stall jump. Little code. The spider often falls, because no code
  aims the jump.
- C. Simulate trajectories during the search. Most accurate. Too slow for a search with 6 sides per cell.

## Design

1. Measure. A game test runs a spider off an edge at full speed and records the horizontal distance at the launch
   height, and the distance when it falls 1, 2 and 3 blocks. The values become constants `JUMP_REACH` for each drop.
   The test fails if the measured reach is lower than the constants.
2. Node. `SurfaceNode.Kind` gets JUMP. A JUMP node holds the landing cell and the side of the landing. The node before
   it is the launch cell at the edge.
3. Search. In `neighbors`, if the mob has a target and the current node is WALK with side DOWN at a convex edge, scan
   each horizontal direction. For each gap length from 2 to `JUMP_REACH` blocks and each drop from 0 to 3 blocks, check:
   - the landing cell is free and supported (a floor, or a wall face on the side of the landing),
   - the arc cells are free, for a straight line with an apex of about 1.25 blocks above the launch,
   - the landing is not a cell that a walk or drop move already reaches.
   The cost is the distance plus `JUMP_MALUS` (about 8) plus 0.2 for each block of drop.
4. Execution. `SurfaceNavigation` treats the JUMP node as a hard target. The spider moves to the launch cell and
   faces the landing. When it is at the edge, the move control calls the jump with a direction that gives the needed
   horizontal speed for the gap. In the air the move control keeps the heading. After the landing, the path
   continues from the landing node. If the spider falls out of the arc, the navigation computes a new path.
5. Preview. The path debug payload and the renderer show a JUMP step as a green arc (new kind value 3).
6. Rule. JUMP nodes are generated only if `mob.getTarget() != null`.
7. Pose. In a jump the spider tilts its front up, as a real spider shows its fangs. The tilt is about 25 degrees
   (a constant `JUMP_PITCH`). It starts at the launch, stays in the air, and eases out in about 5 ticks after the landing.
   - A modded client rotates the model body up around the local X axis. The pose is part of the render rotation, so it
     blends with the surface orientation. The server sends the pose as a float in `ClimbStatePayload` (0 to 1).
   - A vanilla client cannot rotate the body. The server also sets the look pitch of the mob up during the jump, so the
     head of the spider lifts. The pose ends with the jump.
   - The unit tests for the rotation check that the pose stays continuous at the start and the end of the jump.

## Tests

- Game test: the measured jump reach.
- Path tests: a path crosses a flat gap with a JUMP node. A path crosses a gap to a wall face. A path does not use
  a jump when a walk route exists. A path has no JUMP node when the mob has no target. A path does not use a jump over
  a gap that is too wide, or with a block in the arc.
- Behavior game tests: a spider with a target crosses a flat gap and reaches the other side. A spider with a target
  jumps to a wall face and climbs it.
- Client game test: the same as the behavior tests, with screenshots of the path preview.

## Left to the builder

- Exact values of `JUMP_REACH`, `JUMP_MALUS` and the arc check. The measurement test sets them.
- The method that gives the needed horizontal speed (a direction scale, or a goal like `BetterLeapAtTargetGoal`).
