# ScryHat Treasure

A Minecraft 26.2 mod for treasure and loot. This starter includes Fabric and NeoForge
entrypoints but no gameplay yet.

With JDK 25 installed, run `./gradlew :fabric:build :neoforge:build`
(`gradlew.bat :fabric:build :neoforge:build` on Windows). Use the JAR for
your loader from `fabric/build/libs/` or `neoforge/build/libs/`, not both.

Both loaders compile `common/src/main/java`. Keep loader-specific code in
`fabric/` and `neoforge/`. The mod ID is `scryhat_treasure`.
