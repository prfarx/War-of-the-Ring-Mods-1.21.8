# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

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
