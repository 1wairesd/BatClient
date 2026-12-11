# BatClient

The official open-source Fabric client mod for BatMine.

Developed and maintained by the BatMine Team.

---

## Features

- **Custom chat system** — multiple floating windows with named tabs, per-window message filtering, and ping on mention.
- **Physgun beam** — client-side rendering of the physics gun beam from the BatPhysgun server plugin. Bezier curve, water interaction, configurable colors.
- **Viewmodel offset** — per-item first-person hand position and FOV, similar to `viewmodel_offset` in CS.
- **Performance optimizations** — particle culling, hologram occlusion checks, entity metadata deduplication, text render cache.
- **Quick chat** — keybinds that send chat messages or commands, with an optional hold-to-repeat mode.
- **Discord Rich Presence** — server activity status in Discord.
- **Scroll wheel lock** — while the physgun holds an object, the scroll wheel adjusts hold distance instead of switching hotbar slots.

All features are configurable via the in-game menu (default key: **B**) and stored in `batclient.json` in the config folder.

---

## Supported Minecraft versions

| Minecraft     | Subproject         | Java | Fabric Loader |
|---------------|--------------------|------|---------------|
| 1.21.11       | `minecraft-1.21/`  | 21   | ≥ 0.19.2      |
| 26.3          | `minecraft-26/`    | 25   | ≥ 0.20.1      |

---

## Requirements

- [Fabric Loader](https://fabricmc.net/use/installer/) for your Minecraft version.
- [Fabric API](https://modrinth.com/mod/fabric-api) for your Minecraft version.

The physgun beam and scroll lock features require the **BatPhysgun** server plugin from the BatMine ecosystem. All other features work on any Fabric server or even in singleplayer.

---

## Installation

1. Install Fabric Loader for your Minecraft version.
2. Download Fabric API and place it in your `mods/` folder.
3. Download the BatClient JAR for your Minecraft version from [Releases](https://github.com/1wairesd/BatClient/releases).
4. Place the JAR in your `mods/` folder.
5. Launch Minecraft.

---

## Building from source

There is no root Gradle project on purpose: the two Minecraft generations need
different Gradle, Java, Fabric Loom and mappings, so each stays an independent build
with its own wrapper. Build either one directly.

**MC 1.21.11** — requires Java 21 or higher.

```bash
cd minecraft-1.21
./gradlew :mc12111:build   # Minecraft 1.21.11
```

Output: `minecraft-1.21/mc12111/build/libs/`

**MC 26.3** — requires Java 25 or higher.

```bash
cd minecraft-26
./gradlew build
```

Output: `minecraft-26/build/libs/`

The requirement applies to the **Gradle daemon JVM**, not only to compilation: Fabric Loom
1.19.7 is published with `org.gradle.jvm.version=25`, so the plugin classpath cannot be
resolved on an older daemon and `minecraft-26` would fail with an opaque `Could not resolve`
error. The build therefore fails fast and prints the JVM the daemon actually runs
(`java.home`) next to the environment `JAVA_HOME` — when those differ, the launcher (an IDE's
Gradle JVM setting) selected it, not the environment.

To run both versions and the architecture checks from one entry point, use the
dependency-free recipe `tools/build.py` (it only calls each project's own wrapper):

```bash
python tools/build.py architectureCheck   # source/resource/doc audits, no build needed
python tools/build.py buildAll --clean    # both release JARs + release metadata
python tools/build.py testAll             # unit tests of both trees
python tools/build.py jarsCheck           # core is not duplicated inside the JARs
python tools/build.py gate --clean        # architecture + buildAll + jarsCheck
python tools/build.py buildAll --target 26.3     # a single version
python tools/build.py list                       # targets, pins and the gate contents
```

The mod version is read from `version.properties` in the repository root.

Continuous integration runs the same gate: the mandatory `architecture` job executes
`python tools/build.py architectureCheck` before any build, and `jarsCheck` runs against
the assembled artifacts. A non-zero finding count fails the pipeline.

For manifest generation, artifact validation, stable/prerelease publishing and
recovery rules, see [Releasing BatClient](docs/RELEASING.md).

---

## Repository structure

```
BatClient/
├── core/                    platform-independent logic, shared by both builds
│                            (compiled into each JAR from a single source of truth)
├── minecraft-1.21/          Gradle multi-project (MC 1.21.x, Yarn mappings, Java 21)
│   ├── common/              implementation compiled against MC 1.21.11
│   └── mc12111/             MC 1.21.11 artifact (versioned mixins)
├── minecraft-26/            single Gradle project (MC 26.x, Mojang names, Java 25)
├── scripts/                 release contract (release.py, publish_release.py)
├── tools/
│   ├── build.py             buildAll / testAll / cleanAll / architectureCheck / gate
│   └── audit/               mechanical architecture checks (exit code = findings)
├── docs/                    RELEASING.md, MANUAL_VERIFICATION.md (in-game checklist)
│   └── architecture/        TARGET (accepted design) / HISTORY (before/after numbers)
├── .github/workflows/       CI: architecture gate, build checks, release automation
├── version.properties       single source of product version
├── AGENTS.md                permanent rules for automated edits
├── LICENSE                  MIT
├── THIRD_PARTY_NOTICES.md   third-party license notices
├── CHANGELOG.md
└── CONTRIBUTING.md
```

---

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

---

## Links

- **Website:** https://batmine.org
- **Source code:** https://github.com/1wairesd/BatClient
- **Issue tracker:** https://github.com/1wairesd/BatClient/issues
- **Releases:** https://github.com/1wairesd/BatClient/releases

---

## License

MIT — see [LICENSE](LICENSE).

Copyright (c) 2026 1wairesd (BatMine).
