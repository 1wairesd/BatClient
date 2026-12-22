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

## [1.0.9]

### Улучшения
- Кнопка «Обновить активность» на вкладке «Discord» теперь показывает ту же круговую стрелку, что и кнопка «зажать и спамить» в биндах: вместо мелкого символа `↺` слева от подписи рисуется иконка 12×12, а вся группа из иконки и текста стоит по центру кнопки и светлеет при наведении.

### Исправления
- Окно чата BatClient больше не уезжает за пределы экрана: при уменьшении окна игры или увеличении масштаба интерфейса оно временно прижимается и сжимается под экран, а после возврата размера окна восстанавливает сохранённые позицию и ширину. Перетаскивание и изменение размера упираются в края экрана и не дают уменьшить окно меньше минимального размера, шапка не уходит за верхний край, а текст сообщений переносится по новой ширине окна.
- Если в шапке чата не помещаются все вкладки, лишние скрываются за многоточием, а полоса вкладок прокручивается колесом мыши при наведении на шапку (активная вкладка всегда остаётся видимой); длинное название окна сокращается, оставляя место вкладкам.
- Окно чата, расположенное у правого или верхнего края экрана, теперь остаётся у этого края при растягивании окна игры: перетаскивание и ресайз прилипают к краю (в пределах 4px) и запоминают привязку, а окна из старых конфигов, стоящие вплотную к правому или верхнему краю, привязываются автоматически при первом показе. Окно у левого края по-прежнему остаётся у левого.
- Окно «Бинды» теперь подстраивается под размер окна игры: на маленьком экране и при большом масштабе интерфейса панель целиком помещается в экран, поле команды сужается вместе с панелью, список показывает столько строк, сколько влезает по высоте (остальные доступны прокруткой), а длинные подсказки обрезаются многоточием. На большом экране окно выглядит и стоит как раньше.
- Меню «Фичи чата» тоже подстраивается под размер окна: панель сужается под экран, показывает столько строк настроек, сколько помещается по высоте, а остальные прокручиваются колесом мыши (справа видна полоса прокрутки); на большом экране окно выглядит и стоит как раньше.
- Главное окно BatClient теперь тоже помещается в экран при маленьком окне игры или большом масштабе интерфейса: панель целиком видна, боковая колонка сужается на узком экране, кнопки разделов сжимаются по высоте и остаются над подвалом и статусом Discord, вкладки «Оптимизации», «Обновления», «Discord» и «Чат» прокручиваются колесом мыши с полосой прокрутки, список биндов показывает столько строк, сколько влезает, а длинные подписи разделов, статуса Discord и команд обрезаются многоточием; на большом экране окно выглядит и стоит как раньше.

---

## [1.0.8]

### Улучшения
- Обновление BatClient теперь можно скачать прямо в клиенте: файл сохраняется в папку `batclient-updates` рядом с `mods` после проверки размера и контрольной суммы, в окне обновления показываются ход загрузки и сохранённый путь, а кнопки помогают открыть папки загрузок и модов; страница на сайте осталась запасным вариантом.

### Исправления
- Кнопки «Открыть папку» в окне обновления теперь действительно открывают папку `batclient-updates` / `mods`: используется системный проводник, а не AWT `Desktop`, который в рантайме лаунчера недоступен.
- Прокрутка разделов меню и списка изменений обновления больше не заставляет верхнюю строку пропадать целиком: частично видимые строки обрезаются по границе окна, а клики и наведение не срабатывают на скрытой части.

---

## [1.0.7]

### Улучшения
- У разделов меню BatClient убраны значки, а в шапке вместо жёсткой надписи «v1.0» теперь показывается установленная версия клиента.
- Красная точка о доступном обновлении теперь показывается и на кнопке «⚡ BatClient» в меню паузы (Esc), а не только в главном меню.

---

## [1.0.6]

### Улучшения
- Доступное обновление теперь заметнее: у кнопки «⚡ BatClient» в главном меню и у вкладки «Обновление» пульсирует красная точка, а карточка уведомления получила пульсирующую рамку, стрелку и кнопку «Открыть».

---

## [1.0.5]

### Fixed (1.21.11 and 26.3)
- Quick-chat bind keys in the binds editor and in the main-screen bind preview now use vanilla
  control colors: a free key is white, and a key is yellow when the same code is assigned to
  another quick-chat bind or to any game control (vanilla and mod key mappings, including the
  BatClient menu key). The occupancy rule lives in core `QuickChatConflicts`, game-control
  lookup is `BindCodec.usedByGame`, and rows recolor immediately when a key changes so a
  duplicate neighbour turns white or yellow at once; the mouse wheel never conflicts with game
  controls.
- The hold-to-repeat button in the binds editor showed a tiny icon because it used the `↻`
  font glyph, which Minecraft draws only a few pixels wide. The button now renders a 12×12
  pixel circular arrow from the shared `RepeatIcon` mask, centered at full button height,
  green when repeat is on and dim gray when off.

---

## [1.0.4]

### Fixed
- Chat hover tooltips on Minecraft 26.3 were drawn as a single line even when the hover text
  contained line breaks: `renderHover` called the single-`Component` overload of
  `setTooltipForNextFrame`, which wraps the text into one visual line. It now splits the
  hover text with `Font.split` and passes the line list, matching vanilla
  `GuiGraphicsExtractor#componentHoverEffect`, so multiline hover texts render line by line.
- Hover and click styles on chat messages with many clickable segments (for example the
  WorldGuard `/rg region info` flag list with `[Add]` / `[Flags]` / `[Center]`) hit the wrong
  element on 26.3: hit-testing walked the whole message with unstyled character widths plus a
  bold-aware `leadWidth`, so the error accumulated over wrapped lines and styled text. It now
  measures inside the visual line via `FormattedCharSequence.accept` with per-style widths.

### Removed (1.21.11 and 26.3)
- Particle culling, entity display-name render cache and invisible armor stand body skip
  (`particleCulling`, `textRenderCache`, `invisibleArmorStandSkip`): the first was situational
  and had no measurements behind it, the render cache did not save work it was meant to and
  the armor stand skip duplicated what vanilla `isBodyVisible` already does. Old
  `batclient.json` files still load silently with those keys and the keys disappear on the
  next save. Hologram occlusion and entity metadata deduplication remain.

---

## [1.0.3]

### Fixed
- Quick-chat binds, physgun offsets and every other setting reverted to defaults after a
  restart, and the restore looked total: the config file itself was rewritten with defaults,
  so the binds were lost rather than merely hidden. The serialized model carried a private
  `Store` field of interface type, which Gson wrote into `batclient.json` as `"store": {}`
  and then refused to read back (`Interfaces can't be instantiated!`); the version layer
  treated that as a corrupt file, logged one line and continued with defaults, and the first
  save flushed them to disk. The field is now `transient`, so an existing poisoned file
  loads as before and the stray key disappears on the next save. Loading is also tolerant
  per key: an unreadable value costs only that one field, reported in the log, instead of
  discarding the whole config.
- The config could be initialized twice in one session, because `BatClientConfig.get()` was
  reached from the render thread and from the Discord RPC / update-check threads at the same
  time. The lazy singleton is now synchronized and is loaded once on the client thread at
  startup.

---

## [1.0.2]

### Added
- Update checker backed by the official BatMine release catalog: checks on startup (at most
  once every 6 hours) and on demand, shows a notification card on the main menu, and opens an
  update screen with release details, changelog, artifact requirements and a download action.
  Automatic checks, notifications and the update server (`AUTO` / `GLOBAL` / `RU`) are
  configurable in client settings, and individual versions can be skipped.
- Multiple chat ping keywords: keywords are managed on a dedicated screen with add, edit,
  delete, duplicate protection and scrolling. Existing single-keyword configs are migrated
  automatically into the new `pingKeywords` list.

### Changed
- Settings toggles apply immediately; the knob transition animation was removed.
- The chat features screen shows the number of configured ping keywords and opens the keyword
  list editor instead of editing a single keyword inline.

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

[Unreleased]: https://github.com/1wairesd/BatClient/compare/v1.0.9...HEAD
[1.0.9]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.9
[1.0.8]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.8
[1.0.7]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.7
[1.0.6]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.6
[1.0.5]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.5
[1.0.4]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.4
[1.0.3]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.3
[1.0.2]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.2
[1.0.0]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.0
