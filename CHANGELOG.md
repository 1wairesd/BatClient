# CHANGELOG

Все значимые изменения фиксируются здесь.  
Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).  
Версионирование следует [Semantic Versioning](https://semver.org/lang/ru/).

---

## [Unreleased]

### minecraft-1.21 (1.21.10 / 1.21.11)
- Добавлен viewmodel offset для первого лица (`physgunViewX/Y/Z`, `handViewX/Y/Z`, `physgunViewFov`, `handViewFov`)
- Команды `/batview` и `/batmuzzle fp` для настройки
- Миксины `PhysgunHandFovMixin`, `PhysgunHeldItemMixin` для коррекции FOV и положения рук

### minecraft-26 (26.3)
- Первичная поддержка Minecraft 26.3 (неофициальная нумерация)
- Новый rendering pipeline: `LevelRenderEvents.COLLECT_SUBMITS` / `SubmitNodeCollector`
- Поддержка SDL-нумерации клавиш (замена GLFW); конвертация старых конфигов через `BindCodec.fromLegacy()`
- `MouseButtonTracker` — отслеживание кнопок мыши без GLFW polling
- Версионные миксины `mc263`: `ChatScreenRenderMixin`, `ScreenClickAccessor`

---

## [1.0.0] — первый публичный релиз (планируется)

### Добавлено
- Кастомный чат: несколько окон, вкладки, фильтрация, пинг по упоминанию
- Оптимизация рендеринга: culling частиц, дедупликация метаданных сущностей, кэш имён
- Луч физгана: визуализация на клиенте, Bezier-кривая, блокировка колёсика
- Быстрые команды (QuickChat): бинды на клавиши, режим удержания
- Discord RPC: статус, активность
- Поддержка MC 1.21.10, 1.21.11, 26.3

---

[Unreleased]: https://github.com/1wairesd/BatClient/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/1wairesd/BatClient/releases/tag/v1.0.0
