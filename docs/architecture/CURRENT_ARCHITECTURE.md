# Текущая архитектура BatClient (срез до рефакторинга)

Документ описывает **фактическое** состояние кода, а не желаемое. Источник — аудит
коммита `65ed7ee` (tag `v1.0.0`, ветка `main`).

## 1. Базовые замеры baseline

| Проверка | Команда | Результат |
|---|---|---|
| Рабочее дерево | `git status --short` | чисто, кроме неиндексированного `.qoder/` |
| HEAD | `git log --oneline -1` | `65ed7ee chore: drop Minecraft 1.21.10 support` |
| CI-контракт (Python) | `python -m unittest discover -s scripts` | **OK, 38 тестов**, 0.629s |
| Релизный preflight | `python scripts/release.py preflight` | **OK**, `Validated version/changelog: 1.0.0` |
| Сборка 1.21 | `cd minecraft-1.21; ./gradlew :mc12111:build` | **BUILD SUCCESSFUL** (22s) |
| Сборка 26 | `cd minecraft-26; ./gradlew build` | **BUILD SUCCESSFUL** (9s) |

Замечание по сборке 1.21: loom печатает предупреждение
`Cannot remap method_49056 because it does not exists in any of the targets
[DisplayEntityRenderer$TextDisplayEntityRenderer]` — оно не приводит к ошибке и
существовало до начала работ.

## 2. Топология сборки

Два **независимых** Gradle-билда; общего Gradle-графа нет.

```
BatClient/
├── version.properties                    # единый источник версии (gradle.ext.batclientVersion)
├── scripts/
│   ├── release.py                        # preflight / stage-target / assemble / generate / verify
│   ├── release-metadata.gradle           # writeReleaseMetadata, применяется к распределяющим модулям
│   ├── publish_release.py
│   └── test_*.py
├── minecraft-1.21/                       # Gradle build #1
│   ├── common/                           # весь код клиента, Yarn-маппинги, MC 1.21.11, Java 21
│   │   ├── src/main/                     # ресурсы, Batclient, общие миксины
│   │   ├── src/client/                   # ВСЯ клиентская логика
│   │   └── src/checks/                   # BatChatStyleHitTest (dependency-free регресс-чек)
│   └── mc12111/                          # тонкая обёртка: собирает jar, инлайнит classes из :common
└── minecraft-26/                         # Gradle build #2, одиночный проект
    └── src/{main,client}/                # MC 26.3, Mojang-имена, без маппингов, Java 25
```

Ключевые свойства:

* `common` — **не** платформо-независимый модуль. Он компилируется против
  Yarn-названий Minecraft 1.21.11, то есть фактически является адаптером версии 1.21.
* `mc12111` зависит от `common` через `compileOnly project(path: ':common',
  configuration: 'namedElements')`, а кладёт его классы в jar вручную:
  `jar { from project(':common').sourceSets.main/client.output.classesDirs }`,
  затем `remapJar`. Архив именован `batclient-${version}+mc1.21.11.jar`.
* `minecraft-26` — одиночный проект, `remapJar` нет, имена уже Mojang.
  `archivesName = batclient+mc26.3`, но `archiveFileName` переопределён на
  `batclient-${version}+mc26.3.jar`.
* `scripts/release.py::project_for()` жёстко связывает цель релиза с директорией:
  `1.21.11 → minecraft-1.21/mc12111`, `26.3 → minecraft-26`, и ожидает ровно один
  jar `batclient-{version}+mc{target}.jar` в `build/libs/` (никаких glob'ов).
* `check` в 1.21 включает custom-source-set `checks` → JavaExec
  `checkChatStyleHit`, проверяющий API hit-теста текста без JUnit.

## 3. Точки входа и инициализация

`fabric.mod.json` (26.3):

* `client` → `BatclientClient`, `mc263.PhysgunBeamInit`
* `main`   → `Batclient`
* `mixins` → `batclient.mixins.json`, `batclient.client.mixins.json`, `batclient.mc263.mixins.json`

`BatclientClient` — де-факто **composition root**: регистрирует key mapping, tick-обработчик,
инициализирует QuickChat/Physgun, вызывает `ChatManager.get().ensureDefaults()`,
подписывается на `ClientSendMessageEvents.CHAT`, заменяет HUD-элемент чата
(`HudElementRegistry.replaceElement(VanillaHudElements.CHAT, ...)`) и управляет
жизненным циклом Discord RPC (`start()` / `CLIENT_STOPPING → stop()`).

## 4. Измеренное межверсионное дублирование

Инструменты: `tools/audit/dup_report.py`, `tools/audit/pair_diff.py`
(нормализация: снятие комментариев/пустых строк, схлопывание пробелов; классификация
по `difflib.SequenceMatcher`). Результат по парам `common/src/client` ↔ `minecraft-26/src/client`:

```
TALLY: {"only-121": 2, "near-dup": 3, "partial-dup": 31, "identical": 4, "diverged": 6, "only-26": 6}
дублирующиеся java-строки на стороне minecraft-26: 4200
всего java-строк на стороне minecraft-26:          4665   (≈90%)
```

Точные дубликаты (ratio 1.000): `ChatTab`, `ChatWindow`, `ChatMessage` (кроме импорта типа текста),
`ChatToast`. Почти дубликаты: `DiscordRPCManager` 0.975, `BatClientConfig` 0.929,
`ChatManager` 0.928. Частичные: `BatClientScreen` 0.770, `ChatSettingsScreen` 0.853,
`ChatFeaturesScreen` 0.850, `PhysgunViewModel` 0.850, `QuickChatHandler` 0.845,
`PhysgunViewCommand` 0.828, `PhysgunScroll` 0.809, `BatChatRenderer` 0.751,
`QuickChatScreen` 0.708. Расходящиеся: `BindCodec` 0.243, `EntityLabelDepthMixin` 0.449,
`EntityMoveMixin` 0.440, `ScreenAccessor` 0.438, `ChatHudMixin`, `PhysgunBeam`.

Классификация по §5 ТЗ:

* **(a) полностью идентичная логика** — `ChatTab`, `ChatWindow`, `ChatToast`,
  диапазоны `BindCodec`, бо́льшая часть `DiscordRPCManager` (транспорт, codec, переподключение).
* **(b) семантически идентична, различаются только маппинги** — подавляющее большинство
  `partial-dup`: `Text`↔`Component`, `MinecraftClient`↔`Minecraft`,
  `DrawContext`↔`GuiGraphicsExtractor`, `MathHelper`↔`Mth`, `Vec3d`↔`Vec3`,
  `KeyBindingHelper`↔`KeyMappingHelper`, `InputUtil`↔`InputConstants`,
  `addDrawableChild`↔`addRenderableWidget`, `render`↔`extractRenderState`,
  `close`↔`onClose`, `PacketCodec`↔`StreamCodec`.
* **(c) действительно версионно-зависимая** — рендер луча Physgun
  (немедленный `VertexConsumerProvider` против `SubmitNodeCollector`), хит-тест стилей
  (`getTextHandler()`/`OrderedText.accept` против `toFlatList(Style.EMPTY)`),
  `ChatHudMixin` (иная приватная сигнатура `addMessage`), `EntityLabelDepthMixin`
  (4 `@ModifyArg` против 2), `MouseButtonTracker` (GLFW удалён в 26.x),
  миграция GLFW→SDL в `BindCodec.fromLegacy`.
* **(d) общие ресурсы** — `assets/batmine/models/item/physgun.json` (398 строк, идентичен),
  `assets/batclient/lang/*.json`, `batclient.mixins.json`, `LICENSE`/`THIRD_PARTY_NOTICES.md`.
* **(e) общие модели данных** — `BatClientConfig` (~40 публичных полей), `ChatManager.SaveData`,
  персистентные поля `ChatWindow`/`ChatTab`.
* **(f) общие алгоритмы** — фильтрация вкладок, стакирование сообщений, маршрутизация,
  детект упоминаний, self-echo, форматирование timestamp, диапазоны биндов,
  нормализация параллельных массивов QuickChat, сборка JSON-fream Discord, little-endian codec.
* **(g) инфраструктура без зависимости от Minecraft** — атомарная запись конфига, Gson-хелперы,
  IPC-транспорт (`RandomAccessFile` / `UnixDomainSocketAddress`), `ScheduledExecutorService`.

## 5. Выявленные архитектурные дефекты

### 5.1 Обратная зависимость модели данных от глобального сервиса (§6)

`ChatTab.addMessage` читает глобальный синглтон:

```java
if (ChatManager.get().stackMessages && !messages.isEmpty() && !msg.plain().isBlank()) {
```

Модель вкладки зависит от менеджера, а менеджер — через окна — от вкладок. Это же
мешает протестировать стакирование без Minecraft.

### 5.2 Рендерер сохраняет конфиг (§6)

```java
public boolean handleTabClick(double mouseX, double mouseY) {
    ...
    h.window.setSelectedTab(h.index);
    ChatManager.get().save();          // запись файла из пути обработки клика
    return true;
}
```

### 5.3 God Object `ChatManager` (§2, §6, §10)

В одном классе смешаны: настройки фич (12 полей), список окон, `currentTick` (кадровое
состояние), отслеживание собственных сообщений, **весь drag/resize-runtime**
(`activeWindow, dragging, resizing, resizeRight, resizeTop, dragOffX/Y, startX/Y/W/H/MX/MY`),
обработка звука пинга (реестр Minecraft), Gson-персист и внутренний `SaveData`.

### 5.4 Обращение к состоянию Minecraft из фонового потока (§9)

`DiscordRPCManager.buildActivityPayload()` выполняется на потоке
`scheduled pool "BatClient-Discord-RPC"` и читает `Minecraft.getInstance()`,
`mc.level`, `mc.getCurrentServer()` / `mc.world`, `mc.getCurrentServerEntry()` —
без синхронизации с клиентским треадом. Гонка видима, потенциально нестабильна.

### 5.5 Прямая мутация глобального конфига из UI (§10, §12)

`BatClientConfig.get()` используется в 18 файлах на каждую версию; экраны
(`BatClientScreen`, `PhysgunViewScreen`, `QuickChatScreen`, `ChatSettingsScreen`)
пишут в публичные поля напрямую и сами вызывают `save()`. Валидации нет.

### 5.6 Дублирование внутри одного файла — «молчащий» баг (§11)

В 26-й версии `BatClientScreen.renderOptScrollbar` заново вычисляет высоту контента,
**продубливав строки описаний переключателей** уже объявленные в `buildOptimizationTab`.
1.21-версия хранит `optContentHeight`. При изменении подписи высота скролла разойдётся.

### 5.7 Некорректный clamp прокрутки (26) (§13)

```java
optScroll = Mth.clamp(optScroll - (int)(Math.signum(vAmt) * 20), 0, Math.max(0, 9999));
```

Верхняя граница константа `9999` вместо реальной высоты контента → скролл уезжает в пустоту.
В 1.21: `maxScroll = Math.max(0, optContentHeight - (contentH() - PAD * 2))`.

Также условие отсечения строк различается: 1.21 `if (cy < contentY() + PAD)`,
26 `if (cy + h <= contentY() + PAD)`.

### 5.8 Регрессия производительности в рендер-цикле Physgun (26) (§7, §13)

1.21 переиспользует scratch-массивы; 26 на **каждый стрип каждого кадра** выделяет
`float[] p = new float[(n + 1) * 6]` и `float[] v` (5 стрипов на луч). Дополнительно
`wet`-кэш создаёт `BlockPos.MutableBlockPos` на вызов вместо статического. Также в 26
утер двухпроходный порядок `BEFORE_TRANSLUCENT`/`END_MAIN` (разделение wet/dry слоёв).

### 5.9 Прочее

* `BatChatRenderer` — статический синглтон, хранит hit-тест-кеши (`tabHits`, `lineHits`,
  `titleBarBounds`) и одновременно знает о персистентности.
* `ChatMessage.plain()` вызывает `text.getString()` при каждом обращении (в т.ч. в циклах
  фильтрации и рендера).
* `BindCodec` и `BatClientConfig.normalizeQuickChat()` — параллельные массивы
  `quickChatCommands[] / quickChatKeys[] / quickChatRepeat[]` без инварианта длины.
* Конфиг пишется `Files.writeString` без атомарной замены → риск обрыва при падении JVM.
* Поведение `copyModifierKey` расходится: 26 делает миграцию `304/306/305 → InputConstants.KEY_*`,
  1.21 нет (обоснованно, но нигде не задокументировано).

## 6. Глобальные изменяемые синглтоны и число обращений

| Синглтон | Обращений (1.21) | Обращений (26) | Примечание |
|---|---|---|---|
| `ChatManager.get()` | 48 вызовов / 10 файлов | 48 вызовов / 10 файлов | в т.ч. из модели (`ChatTab`) и рендерера |
| `BatClientConfig.get()` | 18 файлов | 18 файлов | ~40 публичных изменяемых полей |
| `DiscordRPCManager.get()` | 3 файла | 3 файла | фоновый поток |
| `BatChatRenderer.get()` | 4 файла | 4 файла | статический, состояние хит-тестов |
| `Minecraft*/MinecraftClient.getInstance()` | 35 файлов | 35 файлов | оправдано жизненным циклом игры |

## 7. Что уже хорошо

* Релизный контракт закрыт тестами (`scripts/test_release.py`, `test_publish_release.py`)
  и схемой `schemas/manifest-v1.schema.json`; jar собирается детерминированно
  (`reproducibleFileOrder`, `preserveFileTimestamps = false`).
* Версионно-специфичные миксины уже изолированы в отдельные configs
  (`batclient.mc12111.mixins.json` / `batclient.mc263.mixins.json`).
* Сетевой протокол Physgun вынесен в отдельные классы payload'ов с явными
  `CustomPayload.Id` / `CustomPacketPayload.Type`, совместимость с BatMine-сервером
  выражена через регистр `PayloadTypeRegistry`.
* Оптимизации (`ParticleCullingMixin`, `EntityMetadataDeduplicator`, `TextRenderCache`,
  `ArmorStandRenderSkipMixin`, `EntityLabelDepthMixin`) — небольшие и точечные.
