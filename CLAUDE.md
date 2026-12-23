# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Fabric port of Spiders 2.0 (Forge 1.16, TheCyberBrick, LGPL 2.1) for Minecraft 26.3. Java 25, Fabric Loom.
The mod is required on the server and optional on the client. Design docs are in `docs/superpowers/specs/`.
The original Forge source is available as an extra working directory at `D:\TheCyberBrick\Spiders-2.0`.

## Commands

```
./gradlew build                                   # compile and package
./gradlew test runGametest -x deleteGameTestRunDir # JUnit tests plus server game tests
./gradlew runClientGameTest                        # client game tests (take screenshots)
./gradlew runClient                                # dev client
```

- Game tests run in parallel. A test must not change the shared static `SpidersConfig`.
- To run one game test, filter the `runGametest` output. Strip ANSI colors before grepping the log.
- Game tests are in `src/gametest/java/.../gametest/` (`*GameTests` bundles hold the server tests, with shared helpers in `GameTestSupport`; `*ClientTest` hold the scenes).
- JUnit tests are in `src/test/java/`. They hold pure logic (config, spawn curve, pounce math, web, house,
  debug payload, client store).

## Architecture

Spiders climb walls and ceilings. The mod replaces vanilla spider movement by mixins on `Spider`, `Mob`, `LivingEntity`
and `Entity`. Each spider implements the `Climber` interface (injected by `SpiderMixin`), which gives access to:

- `ClimbState` (`climb/`): per-spider data. Attachment side, orientation, and flags for the behavior goals
  (`fleeing`, `retreat`, `wandering`, `emboldened`, `nextWebTick`).
- `ClimbPhysics`, `Orientation`, `CollisionSmoothing`: movement and body orientation on any surface.
- `control/`: replacement move, look and jump controls, plus `BetterLeapAtTargetGoal`.
- `path/`: a surface A* path finder (`SurfacePathFinder`, `SurfaceNavigation`). `Clearance` checks body size and rider
  space. `JumpModel` decides which gaps the spider can jump.
- `net/`: server to client sync of climb state (`ClimbSync`, `ClimbStatePayload`). `NameRewrite` strips the
  "Dinnerbone" flip for clients. A client without the mod sees a normal spider.
- `client/`: render data store and path debug renderer. Client-only code must stay in `client/` and `mixin/client`.

### Behavior goals (`house/`, `web/`)

`SpiderMixin.replaceGoals` registers the goals. A lower priority number replaces a higher number on a flag conflict.
Goals run about every second tick.

- `WebThrowGoal` (3): a snowball with a cobweb item. `WebDecay` (`SavedData`) removes thrown webs later.
- `RetreatGoal` (1): run away to get range, throw webs, fight if cornered.
- `FleeToHouseGoal` (2): flee to the house at low health. `emboldened` lowers the flee health after a house visit.
- `ReturnHouseGoal`: three instances. In daylight (3), when hurt (4) and at full health (7).
- `WanderAwayGoal` (4), `IdleWebGoal` (5). `SurfaceStrollGoal` replaces the vanilla random stroll.
- `HouseRegistry` (`SavedData`) keeps the houses of a world. It handles shared, abandoned and claimed houses.
- `HouseTrap` slows and damages mobs in house webs. `HouseBuff` gives a spider a buff for the kills of its house.
- `SpiderHouse`: the house is a `List<BlockPos>` of web cells kept in a Brain memory. It is saved under the `Brain` tag.
  It reads the old `SpidersBrain` tag as a fallback. A house break (`SpidersMod` registers a Fabric
  `PlayerBlockBreakEvents.AFTER` hook) or a prune calls `SpiderHouse.destroyed`, which clears the memory.
- Spawner spiders build no house. Deep cave spiders are in `spawn/`.

All tunable values are in `SpidersConfig` (nested `House` class and others).

## Conventions

- Commits must be signed. The subject starts with a gitmoji. End with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.
- The sentinel mod adds a review line to edited files. Never remove it. If staging is blocked, stage the other files
  and tell the user which files are held back. Run `git add` as its own command.
- Write comments and docs in Simplified Technical English. ASCII only. Comment lines stay within 120 characters.
  Put the script description before the imports.
- Source files use tabs.
- Python heredocs with complex quoting fail in Bash. Write the script to a file and run it.
