# Spiders Fabric - Design

Date: 2026-11-29. Size: large project. Status: awaiting approval.

## Intent

Spiders must climb walls and ceilings in Minecraft 26.3. The mod is a rewrite of Spiders 2.0 (1.16, Forge) for
Fabric. The mod must run on the server. It is optional on a client.

- A vanilla client sees a spider on a ceiling upside down. The server uses the Dinnerbone render trick.
- A client with the mod sees the full rotation on walls and ceilings. It never sees the Dinnerbone name.

## Goals

- Spiders and cave spiders climb walls and ceilings. They find paths around obstacles, as in Spiders 2.0.
- All movement, pathfinding, and collision logic runs on the server.
- A vanilla client can join. It sees correct ceiling rendering and needs no mod.
- A client with the mod sees the spider rotate to face the surface it climbs.
- The real custom name of a spider stays intact on the server. Name tags, `/data`, and death messages show the
  real name.
- Spiders save and load without loss. The rotation state is stored in the entity data or is derived on load.
- The `non_climbable` block tag from Spiders 2.0 stays, in the new namespace.

## Non-goals

- No new entity, block, item, or registry entry.
- No support for other mobs. Only `Spider` and `CaveSpider`. The design must not block later mobs.
- No port of the Forge config file format. The mod has a small config for the options that exist now.
- No fix for the wall look of a vanilla client. Vanilla has no render trick for a 90 degree rotation.

## Anti-goals

- A spider must not show the name `Dinnerbone` to a client that has the mod.
- A spider must not lose a player-set custom name.
- A vanilla client must not need the mod, a resource pack, or Fabric API to join.
- Spiders must not suffocate in a block, or fall through a floor, because of the changed hitbox logic.
- The server must not send the name `Dinnerbone` to a vanilla client for a spider that is not on a ceiling.

## Constraints

- Minecraft 26.3. Fabric Loader 0.20.1. Fabric API 0.166.2+26.3. Loom 1.19-SNAPSHOT. Java 25.
- Build setup follows `C:\Users\maskr\sandbox\piston-block-entities`. Mojang names. 26.x has no obfuscation.
- License: Spiders 2.0 is LGPL 2.1. This mod copies its algorithms and some code. The new work must use LGPL 2.1
  or later. The files must keep the notice of TheCyberBrick. The mod metadata must credit the original author.
- Fabric API networking is a runtime dependency on the server. A client needs Fabric API only to receive the
  optional payload.
- Environment in `fabric.mod.json` is `*`. Client code is in a client-only mixin config and a client entrypoint.

## What the source of Spiders 2.0 shows

Facts from the 1.16 code in `D:\TheCyberBrick\Spiders-2.0`. About 5,300 lines of Java in total.

- Server logic: `ClimberEntityMixin` (1,141 lines), `AdvancedWalkNodeProcessor` (1,005),
  `AdvancedClimberPathNavigator` (476), `AdvancedPathFinder` (267), `ClimberMoveController`,
  `CollisionSmoothingUtil`, `Orientation`.
- The mod adds `DataParameter` values to the spider: movement target (3 floats), pathing targets and sides,
  and body and head rotations. A vanilla client cannot use them.
- Client code: `ClientEventHandlers` rotates the render `MatrixStack` with `RenderLivingEvent`. `LivingEntityClientMixin`
  changes the interpolation of position and head rotation.
- Forge hooks that need a replacement: `EntityEvent.Size` (hitbox size), access transformers for
  `TrackedEntity` and `ChunkManager`, and Forge event bus registration.
- The mod uses small hook interfaces (`IEntityMovementHook` and others). Mixins in `Entity`, `LivingEntity`, and
  `Mob` call them.

## What the source of 26.3 showed

The builder read the 26.3 source for each item. Items 1 to 5 were the open questions of the first draft.

1. Upside down render: the client flips an entity when the custom name is `Dinnerbone` or `Grumm`. The server
   rewrite of the name data gives a vanilla client the flip.
2. Entity data packets: the server sends `ClientboundSetEntityDataPacket` per player, also inside a
   `ClientboundBundlePacket` at spawn. `ServerCommonPacketListenerImplMixin` rewrites both.
3. Pathfinding: the `PathNavigation` constructor calls the abstract `createPathFinder`. A subclass must set
   `nodeEvaluator` inside that method. `Path`, `Node`, and `BinaryHeap` are reusable. `PathFinder.findPath` is
   overridable. The old classes did not port. The new path finder is a new design (see Pathfinding as built).
4. Rendering: the renderer fills a `LivingEntityRenderState`. A client mixin copies the orientation in the extract
   step and rotates the pose stack in `setupRotations`.
5. Hitbox: the server box stays axis aligned. The climb uses an attachment normal, offsets, and a sticking force.

Findings that the first draft did not expect:

- `Mob.createNavigation` runs inside the `Mob` constructor. Fields that a mixin adds are not set yet. The mixin
  must not read them there.
- The `Entity` constructor sets the size from the entity type. It does not call `getDefaultDimensions`. A mixin
  on `getDefaultDimensions` has an effect only after `refreshDimensions()`. The spider mixin calls it at the end
  of the constructor.
- Vanilla path debug (`DebugSubscriptions.ENTITY_PATHS`) runs only with a developer flag. A custom payload
  carries the path preview.
- Game tests share space with neighbor tests. A large arena can touch blocks of another test.

## Approaches

### A. Rewrite for Fabric with an optional client mod and a name rewrite for vanilla clients. Chosen.

- Server logic: port the algorithms to Mojang names and the 26.3 pathfinding API.
- Modded client: gets the orientation by an optional payload. It renders the rotation with a mixin.
- Vanilla client: gets a copy of the metadata packet with the Dinnerbone name while the spider is on a ceiling.

### B. Port the Forge mod with only API renames. Rejected.

Pathfinding and rendering changed too much. The synced `DataParameter` values would also reach a vanilla client.
The result needs the mod on the client.

### C. Server only, no client rendering. Rejected.

It is simpler. A vanilla client sees a wall spider upright and inside the wall. A modded client gains nothing.
The goal says that a client with the mod sees the full rotation.

### D. Send the orientation in synced entity data to every client. Rejected.

Extra data ids on the spider reach a vanilla client. The result depends on how a vanilla client treats unknown
ids. A custom payload to chosen players avoids the risk.

## Design

### Packages

- `dev.satyrn.spiders` (final name is open, see Open questions).
- `climb`: `Orientation`, `ClimbState`, attachment search, and collision helpers. Plain classes, no mixin types.
- `path`: pathfinding classes ported from Spiders 2.0 to the 26.3 API.
- `net`: the payload record, the codec, the sender, and the packet rewrite helper.
- `mixin`: thin mixins that call plain classes.
- `mixin/client`: client only mixins.

### Server logic

1. A `ClimbState` object holds the orientation of one spider. It holds the attached side, the surface normal, and
   the local axes. `Orientation` is a plain class that ports from Spiders 2.0.
2. A duck interface `Climber` marks a `Spider`. It gives access to `ClimbState`. A mixin class on `Spider`
   implements it.
3. A mixin on `Mob` and `Spider` replaces the navigator, the move control, the look control, and the jump control
   with the ported classes. The ported classes extend the 26.3 base classes.
4. A mixin on `Entity.move` and `LivingEntity.travel` calls `Climber` hooks. The hooks apply the movement relative to
   the attached surface.
5. The hitbox follows the attached surface. The first design: keep the vanilla size and offset the position by the
   attachment offset, as Spiders 2.0 does. The builder must test this on a ceiling and a wall.
6. The rotation state is saved in the entity NBT under one key. It is derived again on load if the key is missing.

### Name rewrite for vanilla clients

1. The server tracks which players have the mod. It uses `ServerPlayNetworking.canSend` for the payload type.
   Fabric completes the channel registration in the configuration phase. The result is known before the first
   entity packet.
2. A mixin on the send path of `ServerGamePacketListenerImpl` checks each outgoing packet.
   - If the packet is `ClientboundSetEntityDataPacket` for a `Climber`, replace it. Do this only for a player
     without the mod.
   - If the packet is `ClientboundBundlePacket`, check each sub packet and replace it.
3. The replacement copy changes the custom name data. While the spider is on a ceiling, the name is `Dinnerbone`
   and the name visibility is false. Otherwise the copy keeps the real name and visibility.
4. When `ClimbState` changes between ceiling and non ceiling, the server sends the metadata again to the
   vanilla players that track the spider. The server entity data does not change, so the game does not send it
   alone. The tracker method for this must be found in the source.
5. A player with the mod gets the unchanged packet. The server never changes the real entity data.

### Optional payload

As built, three payloads exist. All are optional. A vanilla client never receives them.

1. `ClimbStatePayload` (clientbound): entity id, attachment normal, attachment offset, and body yaw. `ClimbSync`
   sends it to modded players that track the spider. It sends it when the state or the yaw changes, and every 20
   ticks as a refresh. The refresh covers a player that starts to track the spider.
2. `PathDebugRequest` (serverbound): one boolean. The client sends it when the entity hitbox debug option
   (F3 + B) turns on or off.
3. `PathDebugPayload` (clientbound): entity id, index of the next node, the nodes, and the move target. Each node
   has a block position, a side, and a kind. `PathDebugSync` sends it only to players that asked for it. It sends
   it only when the path, the index, or the target changes.
4. The client keeps a map from entity id to state. It drops the entry when the entity leaves.
5. If a payload is late or missing, the client draws the spider upright. It does not crash.

### Pathfinding as built

`SurfacePathFinder` is an A* search. It replaces the vanilla path finder for climbers. The Forge classes were not
ported.

1. A state is a free cell plus the side of the solid block that the climber clings to. Nodes are `SurfaceNode`.
   Each node has a side and a kind: WALK, DROP, or SWIM.
2. Moves of a WALK node:
   - a step on the same side;
   - a diagonal step in the plane of the side, with no corner cut;
   - a convex turn around an edge, and a concave turn onto a block in front;
   - a drop from a ledge. It applies to the DOWN side. A spider takes no fall damage, so only `DROP_LIMIT` (64
     blocks) bounds the fall. A drop adds 0.1 cost for each block.
   - entry into water.
3. A side change adds 0.2 cost. A SWIM node adds 1.0 cost, so that the climber prefers dry cells. A SWIM node
   ignores the side. A SWIM node may exit onto any supported cell.
4. The heuristic is the Manhattan distance. If no path reaches the target, the path goes to the best node.
5. `SurfaceNavigation` follows the path. It may skip up to 4 nodes ahead. A node of kind DROP or SWIM does not
   need the matching side.
6. Doors: an open fence gate has no collision, so the climber may pass. An open door keeps a thin collision
   slab. The free width is about 0.81 blocks. The spider is 0.95 blocks wide, so an open door blocks the path.
   Spiders 2.0 allowed doors in the path. The port does not, because the spider cannot fit.
7. Smoothing: Spiders 2.0 had a direct path smoothing option (`findDirectPathPoints`). The spider navigator
   never turned it on. The port has no smoothing. The look-ahead of 4 nodes is the only part that it keeps.
8. Rain: if `preventClimbingInRain` is on, WALK nodes on a horizontal side are removed where rain falls.

### Rendering of a turn

1. The orientation frame of Spiders 2.0 flips its sign at a point between a wall and a ceiling. At the same
   tick the server changes the local yaw by about 180 degrees, so the world heading stays continuous.
2. A vanilla-style client smooths the yaw of the entity over about 3 ticks. The frame flips at once. The model
   then spins for those ticks. A measurement gave 171 degrees of heading change in one tick.
3. The payload carries the body yaw of the same tick as the normal. The client builds one rotation for each
   sample (frame, then yaw) and interpolates between two samples with a quaternion slerp. The vanilla yaw
   rotation is cancelled. The same measurement now gives at most 15 degrees in one tick.
4. Leg animation: the client computes its own limb swing from position change and ignores the vertical part.
   A mixin on `LivingEntity.calculateEntityAnimation` forces the vertical part for climbers. A vanilla client
   still sees no leg movement on a vertical wall. The server does not sync the limb swing.

### Path preview

1. The client turns the preview on with the hitbox debug option (F3 + B). The tick handler sends
   `PathDebugRequest` when the option changes.
2. `DebugRendererMixin` calls `PathDebugRenderer.emit()` at the end of `DebugRenderer.emitGizmos`. The renderer
   draws with `Gizmos`.
3. For each node: a WALK node shows a face on the clung side. A DROP node shows an orange box. A SWIM node shows a
   blue box. Arrows join the nodes. The next node is yellow. A magenta box shows the move target.

### Hitbox

1. A mixin on `LivingEntity.getDefaultDimensions` scales a spider to 0.95 x 0.85 blocks. Cave spiders keep the
   vanilla size of 0.7 x 0.5, which equals the size that Spiders 2.0 set.
2. `SpiderMixin` calls `refreshDimensions()` at the end of the constructor.
3. A vanilla client keeps the vanilla size of 1.4 x 0.9 blocks. The server does not send the size. The client
   hitbox can differ from the server hitbox by a small amount.

### Other behaviors

1. Follow range: a transient modifier adds 8 to `FOLLOW_RANGE`. The navigation refreshes its node limit.
2. Leap: `BetterLeapAtTargetGoal` replaces `LeapAtTargetGoal`. It leaps along the surface of the spider.
3. Target memory: each `TargetGoal` of the spider keeps an unseen target for 200 ticks.
4. Rain: a spider does not cling to a wall where rain falls, unless it jumps. The path finder agrees with this.

### Client rendering

1. A client only mixin on the spider renderer reads the orientation. It rotates the pose stack before the model
   draws, as `ClientEventHandlers` does in 1.16.
2. The renderer must interpolate the orientation between two ticks. Spiders 2.0 does this with
   `calculateOrientation(partialTicks)`.
3. The mixin works with the render state. It copies the orientation in the state extract step.

### Config

The file `config/spiders.json` has one option: `preventClimbingInRain` (default true). The server reads the file
once at start. The `non_climbable` tag is a data pack tag, so a data pack can change it. Options per mob type are
not built.

## Verification

- Unit tests (JUnit 5, no game bootstrap) for `Orientation`, the attachment search, the packet rewrite helper,
  and the name rule. These classes must not import mixin types.
- Game tests in a headless server (`verifyGametests`):
  - A spider climbs a wall to a target above it.
  - A spider crosses to a ceiling and keeps its position.
  - A spider with a player-set custom name keeps that name on the server after it climbs a ceiling.
  - The packet rewrite gives `Dinnerbone` to a vanilla player and the real name to a modded player.
  - A spider saves and loads on a ceiling and keeps its state.
- Status: 17 game tests and 5 unit tests pass. The game tests cover the name rewrite, the hitbox, floor, wall and
  ceiling climbing, pathing over a wall to a ceiling, diagonal paths, drops, swimming, and an open fence gate. The
  path tests for drops, swimming, and gates check the path only. They do not check that the spider moves along it.
- Diagonal tests: a spider walks a diagonal line to a target. A strip with pairs of diagonal pillars checks that no
  path step cuts a corner. The tests that need more than 8 blocks use the structure `spiders_test:arena` (24 x 20 x 24).
  The default structure has barrier blocks at its edge.
- Rough terrain test: a spider crosses a hill with steps up and down, through 4 waypoints.
- Route tests (game test and client game test, one target each): a tetromino route (floor, up a wall, left to right
  along a ceiling, up a second wall with a concave turn), and the overhang route (floor, up the west face of a wall,
  left along a ceiling, a convex turn around the slab end, up the end face). Each test checks the order of the surfaces
  that the spider clings to. Barrier walls close the sides of the lane. A barrier is not climbable.
- Client game tests: a diagonal path (path preview has diagonal steps, the spider stays near the line), a hillside
  (4 waypoints), and the two routes above.
- Known issue: the model pitch on a stepped hill starts early on a down step and late on an up step. The smoothing
  constants equal those of Spiders 2.0, so the cause is not found yet.
- Unit tests of the model rotation (`ClientClimbStoreTest`): the rotation is continuous on a turn from a floor to a
  ceiling in 24 compass directions, with the yaw compensation of the server, and the blend between two ticks takes
  the short way, also at the wrap of the yaw from 179 to -179.
- Not tested: the leap goal, the rain rule, target memory, the save and load of a ceiling spider, and a vanilla
  client after the physics port. The client heading continuity on the wall-ceiling-wall route is not tested.
- Client game test with the mod: a spider on a wall, a screenshot to check the rotation.
- Manual check with a vanilla client: join, watch a spider cross to a ceiling, check the flip and the offset.
- `verifyGametests` must fail if the report has no test of this mod, as in Pushables.

## Risks

- The pathfinding was the largest work item. It is a new design. It has no door opening, no path smoothing, and
  no node type costs of the vanilla evaluator (fire, danger, and similar). A spider may path through them.
- Swimming and drops are tested only at the path level. The climb physics may not follow them well.
- The hitbox on a vanilla client is a risk. The server box is axis aligned. The flip render adds a vertical offset
  of about 0.1 blocks. A ceiling spider can look detached or clip. The spike must measure it.
- The packet rewrite depends on the send path and the bundle format. A change in 26.x can break it. Keep the
  rewrite in one plain helper with tests.
- Another mod that changes spider navigation or the entity data packet can conflict.
- A vanilla client with a mod that draws custom names in a special way shows the swapped name.

## Open questions

- Mod id, name, and package. Package `dev.satyrn.spiders` is in use. The id and the name need a final check.
- Whether to support `Grumm` or `Dinnerbone` by config. Default: `Dinnerbone`. Not built.
- Walls are in the first release. Walls look wrong on a vanilla client, but they work.
- Whether the path preview needs a permission check. Now any player with the mod may turn it on.
- Whether to let the spider open doors. The spider is too wide for an open door slab.

## Build order

Status of each step:

1. Spike: ceiling climbing with server logic only. Done. The hitbox stays axis aligned.
2. Packet rewrite and payload, with tests. Done.
3. Pathfinding. Done as a new design.
4. Client renderer mixin. Done. The path preview is also done and is not checked in a running client.
5. Behaviors: follow range, leap, target memory, rain, config. Done.
6. Open: tag and metadata check, `verifyGametests` task, unit tests, version control, and the release jar.
