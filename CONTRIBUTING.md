# Contributing to BatClient

Thank you for your interest in contributing.

---

## Repository layout

BatClient contains two independent Gradle projects. They share the same mod ID, product name, and version number, but have separate build systems due to fundamental incompatibilities between Minecraft generations.

| Directory         | Minecraft | Java | Mappings             |
|-------------------|-----------|------|----------------------|
| `minecraft-1.21/` | 1.21.11   | 21   | Yarn                 |
| `minecraft-26/`   | 26.3      | 25   | Mojang (no obfuscation) |

Changes that affect shared logic must be applied in both projects.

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
