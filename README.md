# War of the Ring Mods (Fabric 1.21.8)

A Gradle multi-project build housing two independent, server-side Fabric mods for a Middle-earth
themed server. Each is its own subproject with its own mod id, config, and jar — building one does
not require or affect the other.

- [`reinforcedclaims/`](reinforcedclaims/README.md) — block reinforcement, territory claims, and
  intrusion logging.
- [`waystones/`](waystones/README.md) — placeable waystones with named teleport networks.

## Building

```powershell
.\gradlew.bat build                    # builds every subproject; jars land in <subproject>/build/libs/
.\gradlew.bat :reinforcedclaims:build   # build just one subproject
.\gradlew.bat :waystones:build
.\gradlew.bat :reinforcedclaims:runServer
.\gradlew.bat :waystones:runServer
```

Shared toolchain versions (Minecraft, Yarn, Loader, Loom, Fabric API) live in the root
`gradle.properties`; each subproject's own `gradle.properties` only holds its `mod_version` and any
dependency it alone needs.
