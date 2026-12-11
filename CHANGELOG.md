# Changelog

All notable changes are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
Versioning follows [Semantic Versioning](https://semver.org/).

---

## [Unreleased]

### MC 1.21.x
- Viewmodel offset for first-person hands (`physgunViewX/Y/Z`, `handViewX/Y/Z`, `physgunViewFov`, `handViewFov`)
- `/batview` and `/batmuzzle fp` commands for in-game adjustment

### MC 26.x
- Initial support for Minecraft 26.3
- Physgun beam rendering via `LevelRenderEvents.COLLECT_SUBMITS` / `SubmitNodeCollector`
- SDL key code support via `InputConstants` (GLFW removed in 26.x)
- `MouseButtonTracker` for mouse button state polling without GLFW
- Automatic migration of key bindings from 1.21.x config format (`BindCodec.fromLegacy`)
- Versioned mixins for 26.3: `ChatScreenRenderMixin`, `ScreenClickAccessor`

---

## [1.0.1]

### Fixed
- Physgun beam on Minecraft 26.3 rendered as alternating colour chunks marching along the
  beam. The streak strip requested `textures/entity/beacon_beam.png`, which 26.3 moved to
  `textures/entity/beacon/beacon_beam.png`, so the beam drew the missing-texture placeholder
  and its grid was scrolled by the animation instead of a texture. The relocated path is now
  requested; the texture format itself is unchanged.

### Changed
- Shared client logic (chat, config, discord, optimization, physgun, quickchat, render, UI)
  now lives in one version-free `core/` module compiled into both builds, so a behaviour
  change is applied once instead of twice. Config files, the Physgun network channel and the
  release artifact layout are unchanged.
- Both Gradle builds are driven through a single entry point,
  `python tools/build.py` (`buildAll` / `testAll` / `cleanAll` / `architectureCheck` /
  `jarsCheck` / `gate`), and the architecture gate is a mandatory CI job in `build.yml` and
  `release.yml`.
- Documentation restructured for the new layout: the finished refactor journal is collapsed
  into `docs/architecture/HISTORY.md`, and scenarios that still require a human running the
  client are tracked in `docs/MANUAL_VERIFICATION.md`.

---

## [1.0.0] — first public release (planned)

### Added
- Custom chat system: floating windows, tabs, message filtering, ping on mention
- Physgun beam: client-side Bezier curve beam, configurable color and water interaction
- Viewmodel offset: per-item hand position and FOV adjustment
- Performance: particle culling, hologram occlusion, entity metadata deduplication, text render cache
- Quick chat: keybinds for chat messages and commands, hold-to-repeat mode
- Discord Rich Presence
- Physgun scroll lock: scroll wheel adjusts hold distance when holding an object with the physgun
- In-game settings screen (key B)
- Support for Minecraft 1.21.11 and 26.3

### Fixed
- Backport wrapped settings descriptions and scrollable optimization rows from 26.3 to 1.21.11, keeping long descriptions inside the menu.

### Removed
- Drop the previously planned Minecraft 1.21.10 target before the first public release. The product version remains 1.0.0.

---

[Unreleased]: https://github.com/1wairesd/BatClient/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.0
