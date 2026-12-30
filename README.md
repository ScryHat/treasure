# ScryHat Treasure

Treasure adds opt-in reward pools to Minecraft 26.2. Luck increases quantity
and Magic Find increases the relative weights of eligible rewards. **No normal
reward pools ship by default.** Break-on-failure chests have [overridable
salvage tables](docs/rewards.md#break-on-failure-optional). Vanilla tables stay unchanged.

## Install

Use Java 25. Download **one** [release JAR](https://github.com/ScryHat/treasure/releases)
for your loader and install it on both the server and client.

- **Fabric:** Loader 0.20.1+ and Fabric API 0.156.0+ for Minecraft 26.2.
- **NeoForge:** 26.2.0.95 or newer in the 26.2 series.

No other ScryHat mods are required. Run `/treasure` to inspect attunement.
See the [reward guide](docs/rewards.md) for a datapack example, commands,
[dungeon chests and party drops](docs/rewards.md#dungeon-rewards), and the server API.

## Build

With JDK 25, run `./gradlew clean build` (`gradlew.bat clean build` on Windows).
This runs both test suites and writes one JAR each to `fabric/build/libs/`
and `neoforge/build/libs/`.

## Releases

Branch pushes and pull requests run read-only builds and tests. A push to
`main` must pass the same Java 25 checks for Fabric and NeoForge before
the shared ScryHat workflow can publish. Without a root `release.json`,
there is no release request.

Treasure is **beta only**. For an intentional release, add or update
`release.json` with a new `version` (`x.y.z-beta.N`), `channel` set to
`beta`, and a plain-text `changelog` paragraph. Gradle uses
that version for both JARs. The original `beta.json` supplies the build
version when the release manifest is absent; it no longer triggers publication.
