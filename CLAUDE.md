# CLAUDE.md

Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.

**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.

## 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

## 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

## 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

## 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:
- "Add validation" → "Write tests for invalid inputs, then make them pass"
- "Fix the bug" → "Write a test that reproduces it, then make it pass"
- "Refactor X" → "Ensure tests pass before and after"

For multi-step tasks, state a brief plan:
```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.

---

**These guidelines are working if:** fewer unnecessary changes in diffs, fewer rewrites due to overcomplication, and clarifying questions come before implementation rather than after mistakes.

## Project

A Gradle multi-project build. Two independent, server-side Fabric mods for Minecraft 1.21.8 (Yarn
mappings, Java 21) live here as sibling subprojects, sharing one root `settings.gradle` and
toolchain versions but building to separate jars:

- `reinforcedclaims/` — block reinforcement, territory claims, intrusion logging. See
  `reinforcedclaims/CLAUDE.md` for its architecture and `reinforcedclaims/README.md` for
  player-facing mechanics.
- `waystones/` — placeable waystones with a config-defined named teleport network. See
  `waystones/CLAUDE.md` and `waystones/README.md`.

Neither mod depends on the other. There is no shared source set between them; each independently
reimplements whatever conventions it needs (config loading, persistent state, GUI patterns) rather
than sharing a `common` module.

## Commands

```powershell
.\gradlew.bat build                     # builds every subproject; jars land in <subproject>/build/libs/
.\gradlew.bat :reinforcedclaims:build    # ./gradlew on Linux/macOS
.\gradlew.bat :waystones:build
.\gradlew.bat :reinforcedclaims:runServer
.\gradlew.bat :waystones:runServer
```

There is no test suite and no linter in either subproject. `build` is the only correctness gate.

Shared Fabric/Minecraft/Loom/Yarn versions live in the root `gradle.properties`. Each subproject's
own `gradle.properties` holds only what's specific to it (its `mod_version`, and any dependency
only it needs, e.g. `reinforcedclaims/gradle.properties`'s `middle_earth_version`).

## Working in a subproject

When your task is scoped to one mod, read that subproject's own `CLAUDE.md` first — it documents
that mod's architecture in detail. This root file only covers what's shared across the repo.
