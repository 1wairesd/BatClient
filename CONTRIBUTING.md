# Contributing to BatClient

Thank you for your interest in contributing.

---

## Repository layout

BatClient contains two independent Gradle projects. They share the same mod ID, product name, and version number, but have separate build systems due to fundamental incompatibilities between Minecraft generations.

| Directory         | Minecraft | Java | Mappings             |
|-------------------|-----------|------|----------------------|
| `core/`           | both      | 21   | none (no Minecraft types) |
| `minecraft-1.21/` | 1.21.11   | 21   | Yarn                 |
| `minecraft-26/`   | 26.3      | 25   | Mojang (no obfuscation) |

Shared logic belongs in `core/`. Both builds compile it from the same sources
(`sourceSets.client.java.srcDir('../core/src/main/java')`), so a change there lands in
both JARs automatically and stays a single copy. Code that cannot move to `core/`
because it touches pixels, buffers, registries or input APIs is versioned — and then it
must be applied in both projects. `python tools/audit/jar_check.py` fails if a shared
class ends up duplicated or drifting between the artifacts.

There is deliberately no root Gradle project: see
[TARGET_ARCHITECTURE.md §8](docs/architecture/TARGET_ARCHITECTURE.md).

---

## Building locally

**MC 1.21.11** — requires Java 21+:

```bash
cd minecraft-1.21
./gradlew :mc12111:build :common:check
```

The build includes a dependency-free check of chat style hit testing against
Minecraft's text types. This does not start the game or replace in-game testing.

**MC 26.3** — requires Java 25+:

```bash
cd minecraft-26
./gradlew build
```

**Both versions at once** — `tools/build.py` is a plain recipe (standard library only)
that invokes each project's own wrapper; it adds no build configuration:

```bash
python tools/build.py list                # targets, Gradle/Java pins, gate contents
python tools/build.py architectureCheck   # audit tools, no build output required
python tools/build.py buildAll --clean    # both release JARs + release metadata
python tools/build.py testAll             # unit tests only
python tools/build.py cleanAll            # clean in both trees
python tools/build.py jarsCheck           # core single-source check on the JARs
python tools/build.py gate --clean        # architectureCheck + buildAll + jarsCheck
python tools/build.py buildAll --target 26.3   # one version only
```

Every command exits non-zero when a step fails, so the same invocation is used in CI.

The two projects require **different Gradle JVMs**. `minecraft-26` does not even configure on
Java 21: Fabric Loom 1.19.7 is published with `org.gradle.jvm.version=25`, so the *plugin
classpath* — not only compilation — needs a JDK 25 daemon, and
`java { toolchain.languageVersion = 25 }` cannot substitute for it (toolchains apply to tasks,
which are configured after plugin resolution). The recipe prints the JVM it resolved
(`org.gradle.java.home` → `JAVA_HOME` → `PATH`) before each Gradle step and refuses to start
Gradle when it is too old. If the build is launched from an IDE, the guard in
`minecraft-26/settings.gradle` reports the daemon's real `java.home` next to the environment
`JAVA_HOME`: when those two paths differ, the IDE's *Gradle JVM* setting
(Settings | Build Tools | Gradle | Gradle JVM, which defaults to the project SDK) is what wins.

---

## Continuous integration

`.github/workflows/build.yml` runs a mandatory `architecture` job
(`python tools/build.py architectureCheck`) before the per-version build matrix; a
finding from any tool in `ARCHITECTURE_TOOLS` turns the pipeline red. After the artifacts
are assembled, `jarsCheck` verifies that the shared core is not duplicated inside the
JARs. `release.yml` applies the same gate before anything is published.

Adding a new check means adding it to `ARCHITECTURE_TOOLS` in `tools/build.py` (and its
exit code must equal its finding count) — not editing the workflow files.

---

## Versioning

The product version lives in `version.properties` at the repository root:

```properties
batclient_version=1.0.0
```

Both Gradle projects read this file at configure time via `settings.gradle`. You do not need to update `gradle.properties` inside the subprojects — that file no longer declares `mod_version`.

For stable/prerelease version rules, exact changelog sections, local release
validation and the publishing procedure, see [Releasing BatClient](docs/RELEASING.md).

---

## Adding support for a new Minecraft version

### New version in the 1.21.x family (Yarn mappings)

1. Add a new subproject directory, e.g. `minecraft-1.21/mc12112/`.
2. Copy `mc12111/build.gradle` and update the Minecraft version, Yarn mappings, and Fabric API coordinates.
3. If the MC API changed in a way that breaks existing mixins, add versioned mixins under `mc12112/src/client/java/.../mixin/mc12112/`.
4. Add the subproject to `minecraft-1.21/settings.gradle`.
5. Add a build job for the new version in `.github/workflows/build.yml`.
6. Update the release target/project mapping and both caller workflow matrices as
   described in the release guide; keep Minecraft requirements exact.
7. Register the new target in `tools/build.py` (`TARGETS`: project directory, task prefix,
   Gradle and Java pins) and, if its JAR lands somewhere else, in
   `tools/audit/jar_check.py` (`DEFAULT_PROJECTS`) — otherwise `jarsCheck` keeps checking
   the old pair only.

### New version in the 26.x family

1. Update `minecraft_version` and `fabric_api_version` in `minecraft-26/gradle.properties`.
2. If the rendering API changed, update `PhysgunBeam.java` and the affected mixins.
3. If a new mixin target was renamed, add the mapping in a versioned mixin package.

### Entirely new generation (27.x or later)

Create a new top-level directory `minecraft-27/` following the structure of `minecraft-26/`. Add the corresponding jobs to both workflow files.

---

## Code style

- Encoding: UTF-8.
- Follow the conventions used in adjacent classes.
- Mixin methods that inject into version-specific targets should use `require = 0` so a missing target silently skips the injection instead of crashing.
- Comment any mixin that injects into a renamed or restructured class to explain the mapping.

---

## License

By contributing to this repository you agree that your contribution is licensed under the MIT License. See [LICENSE](LICENSE).
