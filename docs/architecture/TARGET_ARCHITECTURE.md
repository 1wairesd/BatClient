# Целевая архитектура BatClient

## 1. Принцип

Три слоя; стрелка читается как «зависит от», то есть зависимость направлена вниз
по списку — к ядру, которое ни от чего не зависит:

```
bootstrap/       composition root: `BatclientClient` собирает сервисы явно.
  ↓
adapters/        версионные границы: тип текста, рендер, ввод, HUD, звук, сеть.
  ↓              minecraft-1.21/common + mc12111 (Yarn, Java 21)
                 minecraft-26 (Mojang names, Java 25)
core/            платформо-независимая логика. Не видит Minecraft, Fabric, LWJGL.
                 Компилируется под Java 21. Покрыта JUnit-тестами.
```

Правило: **класс из `core` не может сослаться на `net.minecraft.*`,
`net.fabricmc.*`, `org.lwjgl.*`**. Граница механически проверяется тестом
`CoreDependencyTest`, который сканирует исходники `core` на запрещённые импорты —
это дешевле и надёжнее, чем Gradle-модуль с отдельным classpath.

## 2. Почему `core` — общая исходная директория, а не отдельный Gradle-проект

Рассмотрены три варианта.

| Вариант | Плюсы | Минусы | Решение |
|---|---|---|---|
| `includeBuild` + dependency substitution | честный модуль, свои тесты | loom положил бы зависимость во вложенный jar (`META-INF/jars`) либо потребовал бы `include`-конфигурации; `release.py::inspect_jar` и `fabric.mod.json::depends` завязаны на ровно один плоский jar; менялся бы артефакт релиза | отвергнуто |
| публиковать `core` в mavenLocal | изоляция | требует `publish` и сетевого доступа, ломает `--offline`, adds ещё одну версию | отвергнуто |
| **`sourceSets.client.java.srcDir('../core/src/main/java')`** в обоих билдах | один артефакт как сейчас; контракт релиза не меняется; работает офлайн; IDE видит исходники | байткод дублируется в двух jar (как и сейчас для всего кода); нет отдельного `:core:test` градал-таска | **принято** |

Тесты `core` подключаются к уже существующим `test`-source-set обоих билдов
(`sourceSets.test.java.srcDir('../core/src/test/java')` + JUnit 5 из `mavenCentral`,
артефакты есть в локальном gradle-кэше). Таким образом
`cd minecraft-26; ./gradlew build` и `cd minecraft-1.21; ./gradlew :mc12111:build`
запускают тесты общего ядра без новых CI-джобов; существующий `check`-граф
(`:mc12111:check → :common:check`) уже это покрывает.

## 3. Макет

Ниже — фактическое дерево после C1..C8 (в Phase 0 этот раздел был наброском; его
отличия от реализации вынесены в примечание под деревом).

```
BatClient/
├── core/
│   └── src/
│       ├── main/java/com/wairesd/batmine/batclient/core/
│       │   ├── chat/       ChatMessage<T>, ChatTab<T>, ChatWindow<T>, ChatState
│       │   │               (модель и правила ленты), ChatRouter, ChatInteraction
│       │   │               (drag/resize), ChatConfigStore (persist-DTO),
│       │   │               ChatMentions, ChatTimeFormat, ChatGeometry (ширины ленты,
│       │   │               прижатие окна к экрану, привязка к правому/верхнему краю,
│       │   │               полоса вкладок),
│       │   │               ChatLineCache<T> (правило «годится ли посчитанная лента»),
│       │   │               ChatSoundLabel
│       │   ├── config/     ClientSettings (модель настроек + update/валидация),
│       │   │               ClientConfigStore (дерево JSON ↔ модель),
│       │   │               JsonFiles (атомарная запись)
│       │   ├── quickchat/  BindCode (диапазоны кодов и легаси-кодек), QuickChatBind,
│       │   │               QuickChatBinds (нормализация), QuickChatRepeats,
│       │   │               QuickChatSender (что отправлять), QuickChatFilter,
│       │   │               QuickChatLayout (адаптивная геометрия окна «Бинды»),
│       │   │               QuickChatConflicts (занятость клавиши: дубль или управление игры)
│       │   ├── physgun/    BeamMath, BeamCurve, BeamStrip, BeamTable (реестр лент),
│       │   │               StripPool (переиспользуемые scratch-буферы), ScrollLock,
│       │   │               MuzzleTransform, ViewModelProfile, SliderValue,
│       │   │               PhysgunWire (побайтовый контракт)
│       │   ├── discord/    DiscordFrame (IPC encode/decode), DiscordJson,
│       │   │               DiscordPresence (payload из снимка), DiscordStatus,
│       │   │               DiscordTransport, DiscordPipe, DiscordRpcClient
│       │   ├── ui/         UiTheme (палитра и правила цвета), PanelLayout,
│       │   │               BatClientLayout (адаптивная геометрия главного окна),
│       │   │               ChatFeaturesLayout (адаптивная геометрия окна «Фичи чата»),
│       │   │               ScrollGeometry, HitTest, ListSelection, SwitchStyle,
│       │   │               OptimizationRows (единый список вкладки «Оптимизации»),
│       │   │               NotificationLayout (геометрия карточки уведомления),
│       │   │               NotificationIndicator (пульс и маски бейджа обновления),
│       │   │               UpdateIcon (пиксельная маска стрелки обновления),
│       │   │               RepeatIcon (пиксельная маска пиктограммы повтора)
│       │   ├── update/     SemVer, VersionRequirement, ArtifactCompatibility,
│       │   │               UpdateModels, UpdatePreferences, UpdatePersistentState,
│       │   │               UpdateMirror, UpdateUrls, UpdateTiming, UpdateStatus,
│       │   │               UpdateFailure, UpdateCheckResult, UpdateSnapshot,
│       │   │               UpdateEvaluator, UpdateJsonParser, ChangelogSanitizer,
│       │   │               UpdateTransport, JdkHttpTransport, UpdateApiClient,
│       │   │               UpdateDownloadState, UpdateDownloadService,
│       │   │               UpdateStore, UpdateService, UpdatePresentation
│       │   ├── render/     HologramOcclusionMode (подписи и цикл режима)
│       │   └── optimization/ EntityDedupPolicy (границы дедупликации метаданных)
│       └── test/java/...   JUnit 5: characterize + unit (52 тестовый класс, 458 тестов
│                           в каждой версионной сборке; всего 916 прогонов)
├── minecraft-1.21/         (common = адаптер 1.21, mc12111 = распределение)
├── minecraft-26/           (адаптер 26.3)
├── scripts/                (релизный контракт — не трогаем)
├── tools/audit/            (постоянные проверки: дублирование, состояние и горячий
│                            кадр (§13), мёртвый код, граф зависимостей, кодировка
│                            документации, счётчики тестов)
└── docs/architecture/
```

Отличия наброска Phase 0 от реализации — и почему: пакет `platform/`
(`PlatformAdapter`-интерфейсы) не появился — дженерик над типом текста плюс тонкие
адаптеры закрыли границу без слоя интерфейсов-обёрток (запрет §5 на «универсальный
McBridge»); `ChatModel`/`ChatSettings` стали `ChatState`/`ChatConfigStore`,
`DiscordIpcCodec`/`DiscordActivity` — `DiscordFrame`/`DiscordPresence`,
`StripGeometry`/`ScrollPolicy`/`ViewModelAnchors` — `StripPool`/`ScrollLock`/
`ViewModelProfile`, `BindRanges`/`RepeatPolicy` — `BindCode`/`QuickChatRepeats`.
Отдельного класса `ConfigMigrations` нет: миграция биндов 26.x — версионный флаг
`bindsMigrated26` в `BatClientConfig` поверх `ClientConfigStore.optBoolean`, а
атомарность записи даёт `JsonFiles`.

Дженерики, а не абстракции-обёртки: `ChatMessage<T>` параметризован типом текста
(`Text` / `Component`). Это убирает дублирование без «гигантской обёртки над Minecraft API»
(запрет §5) и без рефлексии.

## 4. Границы по модулям

| Модуль | `core` (общее) | Версионный адаптер |
|---|---|---|
| Chat | модель сообщения/вкладки/окна, маршрутизация, фильтрация, стакирование, детект упоминаний, self-echo, формат времени, persist-DTO, настройки | отрисовка (`DrawContext`/`GuiGraphicsExtractor`), хит-тест стилей, `ChatHudMixin`/`ChatScreenMixin`, звук пинга, тип текста |
| QuickChat | диапазоны кодов биндов, модель бинда, нормализация, логика повторов, занятость клавиши (дубль в списке или управление игры), адаптивная геометрия окна «Бинды» без выхода за экран (`QuickChatLayout`) | таблица имён клавиш (GLFW vs SDL), `fromLegacy` (только 26), занятость кода управлением игры (`BindCodec.usedByGame`), опрос ввода, обрезка подсказок версионным шрифтом, миксины |
| Physgun | математика луча, геометрия стрипов, scratch-буферы, политика скролла, якоря вьюмодели | рендер-пайплайн (немедленный vs submit-node), payload-реестр, FOV/рука миксины |
| Discord | IPC codec, JSON-escape, сборка payload из снимка, состояние переподключения | открытие named pipe / unix socket (общий код, но требует `os.name`-ветки — остаётся в core), чтение состояния игры — **только из клиентского треда** |
| Config | модель настроек, валидация, дерево JSON ↔ модель, атомарная запись | путь к `config/` через `FabricLoader`, версионный флаг миграции биндов `bindsMigrated26` |
| UI | арифметика макета и прокрутки (`PanelLayout`, `ScrollGeometry`), адаптивная геометрия главного окна BatClient без выхода за экран, сжатие боковой колонки и кнопок разделов (`BatClientLayout`), адаптивная геометрия окна «Фичи чата» без выхода за экран и окно видимых строк (`ChatFeaturesLayout`), предикаты попадания (`HitTest`), палитра и правила цвета состояний (`UiTheme`), геометрия и высота строки тумблера (`SwitchStyle`), список и тексты строк вкладки (`OptimizationRows`), размещение и внутренняя геометрия карточки уведомления без перекрытия кнопок (`NotificationLayout`), фаза пульса и пиксельные маски бейджа обновления (`NotificationIndicator`), пиксельная маска стрелки обновления (`UpdateIcon`), пиксельная маска пиктограммы повтора QuickChat и кнопки обновления Discord (`RepeatIcon`) | экраны, виджеты (`ModernButton`/`ModernToggle`/`NavButton`/`ModernTextRow`/`UpdateNotificationCard`/`UpdateButtonBadge`), рендер (`RenderUtil.drawUpdateBadge`), замер текста версионным шрифтом, вызовы API экрана |
| Обновления | SemVer и диапазоны версий, совместимость артефакта с Minecraft/Java/Fabric Loader/обязательными модами, выбор зеркала (`AUTO`/`GLOBAL`/`RU`) и URL, HTTP-клиент с таймаутами и разбором ошибок (404/429/5xx/редиректы/размер тела), парсер и санитайзер JSON/changelog, оценка релиза без отката версии, хранилище `batclient-updates.json`, тайминги авто-проверки и snooze/skip, постоянный индикатор доступного обновления (`isUpdateIndicatorVisible`: закрытие карточки его не скрывает, а snooze/skip/выключенные уведомления скрывают), `UpdateService` (асинхронность, отмена, состояние, слушатели), `UpdateDownloadState`/`UpdateDownloadService` (скачивание JAR с официального домена, проверка размера и SHA-256, атомарная запись в `batclient-updates`, отмена, состояние и слушатели), `UpdatePresentation` (ключи локализации и форматирование) | `UpdateManager` (метаданные Fabric, путь к конфигу и папкам `batclient-updates`/`mods`, жизненный цикл сервисов проверки и загрузки и игрового треда, открытие браузера через ОС и папок в проводнике), `UpdateScreen`, `UpdateNotificationCard` (пульсирующая рамка, стрелка, кнопка «Открыть»), `UpdateButtonBadge` (бейдж на кнопке главного меню), `TitleScreenMixin` (якорь, карточка и бейдж), `BatclientClient` (`start`/`shutdown`), вкладка «Обновления» в `BatClientScreen` (точка-бейдж на пункте, скачивание и статус загрузки) |
| Оптимизации и жизненный цикл | правило пригодности кеша строк (`ChatLineCache`), геометрия чата (`ChatGeometry`: ширины ленты, прижатие окна к экрану, привязка к правому/верхнему краю, полоса вкладок), границы дедупликации метаданных (`EntityDedupPolicy`), мемо форматтера времени, остановка фоновых задач (`awaitTermination`) | fastutil-карты и обращения к миру, перенос текста версионным шрифтом, кеширование лучей перекрытия (`HologramOcclusionCaches`), `RenderCaches` — инвентарная точка сброса на `JOIN`/`DISCONNECT` |

## 5. Управление зависимостями и состоянием (§12)

* Единственный синглтон, который остаётся оправданно глобальным, — экземпляр игры
  (`Minecraft.getInstance()`), он и так управляет жизненным циклом.
* `BatClientConfig`, `ChatManager`, `DiscordRPCManager`, `BatChatRenderer`, `UpdateManager`
  остаются ленивыми синглтонами (`get()`): их жизненный цикл действительно равен
  жизненному циклу клиента/Fabric, вызывающих mixins/экранов много, и §12 прямо такие
  синглтоны разрешает. Меняется не способ доступа, а владение состоянием: всё состояние и
  логика уезжают в классы ядра, версионный класс становится адаптером
  (`BatClientConfig extends ClientSettings`, `ChatManager extends ChatState`), а
  хранилище внедряется через `setStore(...)` при создании. `BatClientServices`
  намеренно не вводился: второй способ достучаться до того же объекта добавил бы
  ещё одну точку глобального доступа.
* Публичные поля модели настроек сохранены (их читают mixins каждый кадр), но правка
  из UI идёт через `ClientSettings.update(Consumer)` — изменение, валидация и
  атомарная запись одним вызовом. Отдельный `save()` остаётся там, где значение
  меняет чужой объект (редактор viewmodel) и сохранение намеренно отложено, чтобы
  не писать файл на каждый кадр перетаскивания.
* Drag/resize-state живёт в `ChatInteraction`, состояние и персист чата — в
  `ChatState` + `ChatConfigStore` (в наброске эти классы назывались
  `ChatInteractionState`/`ChatSettings`/`ChatTranscriptStore`). Подгонка окна под экран
  не хранится: `ChatGeometry.place` считает её на кадр/жест, поэтому сохранённые в
  конфиге позиция и размер не переписываются; прокрутка вкладок (`ChatWindow.tabScroll`)
  — runtime-поле `transient`, в `batclient-chat.json` не попадает. Привязка к
  правому/верхнему краю — наоборот, настройка окна (`anchorRight`/`anchorTop`):
  её ставят жесты-магнит и разовая миграция старых конфигов
  (`ChatGeometry.adoptEdges` через `ChatState.adoptEdgeAnchors`, один `save()` в
  момент появления привязки).
* Кадровые поля (`currentTick`) не хранятся в менеджере: они приходят параметром в
  метод отрисовки, а логика, которой тик нужен при приходе пакета, читает счётчик HUD
  сама (`ChatManager.onMessage`) — рендер не является источником данных (§10).
* Всё кешированное состояние кадра/мира имеет ровно одну точку сброса —
  `client/optimization/RenderCaches.reset()`, которую вызывают `JOIN` и `DISCONNECT`.
  Инвентарь проверяется инструментом `tools/audit/resources.py`: класс с полями-
  коллекциями и без доходящего до него сброса считается находкой (§13). Фоновый поток
  Discord останавливается детерминированно: `stop()` ставит `CLOSE` в очередь,
  делает `shutdown()` и ждёт `awaitTermination` с ограничением, после чего
  `shutdownNow()`. Проверка обновлений использует отдельный фоновый поток
  `BatClient-Update` с ограниченными таймаутами; `UpdateManager.shutdown()`
  отменяет текущую проверку и останавливает исполнитель по `CLIENT_STOPPING`.
* Настройки обновлений живут в общем `batclient.json` (`updateAutoCheck`,
  `updateNotifications`, `updateServer`); состояние snooze/skip и время последней
  успешной проверки — в `config/batclient-updates.json`. Старые конфиги без новых
  полей загружаются с дефолтами (`true`, `true`, `AUTO`) и не сбрасываются.
* Внутри версионной сборки направление зависимостей жёсткое: `mixin` → `client` →
  `core`. Классы-инъекции не владеют изменяемым состоянием — иначе клиентский слой
  вынужден импортировать пакет `mixin` и граф замыкается (в C8 кеши лучей убраны из
  `EntityLabelRendererMixin` в `client/optimization/HologramOcclusionCaches`).
  Интерфейсы-аксессоры (`*Accessor`) — отдельный слой контрактов: на них ссылаться
  можно, сами они на `client` не ссылаются. Проверка —
  `python tools/audit/core_deps.py` (код возврата = число циклов).
* Ядро ациклично и по пакетам: `chat`/`physgun`/`quickchat`/`ui`/`update` → `config`,
  `config` → `render`, `discord` → `ui`. Это тоже проверяет `core_deps.py`, поэтому
  «общий слой» можно пересобирать и тестировать по частям.

## 6. Совместимость, которая обязана сохраниться

1. **Формат конфигов.** `batclient.json` и `batclient-chat.json` — те же имена файлов,
   те же ключи JSON, та же семантика чисел. Пользовательский конфиг, записанный до
   рефакторинга, должен загрузиться без предупреждений и не быть перезаписанным
   «в новую схему» без необходимости.
2. **Сеть Physgun.** `CustomPayload.Id` / `CustomPacketPayload.Type`, payload ID и побайтовый
   формат — без изменений (совместимость с BatMine-сервером).
3. **Артефакт релиза.** `batclient-{version}+mc1.21.11.jar` и `batclient-{version}+mc26.3.jar`,
   один плоский jar, `writeReleaseMetadata`, вложенные `LICENSE_batclient` /
   `THIRD_PARTY_NOTICES_batclient`.
4. **Внешнее поведение и вид.** геометрия, цвета, анимации, позиции элементов экранов —
   как до рефакторинга.
5. **Обе версии остаются поддерживаемыми.**

## 7. Что сознательно НЕ делается

* Никаких DI-фреймворков, «синтетических» интерфейсов по одному имплементатору,
  универсального `McBridge` над Minecraft API.
* Никакого редизайна UI и никакого «модульного GUI-фреймворка».
* Никакого переноса в `core` кода, который касается пикселей, буферов или реестров, —
  риск регрессии выше выгоды от переиспользования.
* Никаких «улучшений производительности» без замеров: изменения горячего пути
  (аллокации в рендер-цикле) допускаются только как устранение уже доказанной
  регрессии и оформляются с числами.
* Никакого корневого Gradle-проекта, DI-обвязки сборки или «общего» `build.gradle`
  над двумя версионными деревьями (обоснование и снятые числа — в §8).

## 8. Запуск обеих сборок: почему нет корневого Gradle

Корневой `gradlew` в репозитории сознательно **нет**. Решение принято после эмпирической
проверки, а не «по аналогии»: был собран временный composite-проект (вне дерева сборки,
`build/scratch-composite/`, в git не попадает) с `includeBuild '../../minecraft-1.21'` и
`includeBuild '../../minecraft-26'` и корневой задачей `buildAll`.

```
$ gradle buildAll            # Gradle 9.8.0, Java 25
> Configure project :minecraft-1.21   Fabric Loom: 1.14.10
> Configure project :minecraft-26     Fabric Loom: 1.19.7
BUILD SUCCESSFUL in 1m 13s
26 actionable tasks: 18 executed, 8 up-to-date
```

То есть composite build **технически работает** — обе версии собираются и тестируются из
одной команды. Но в том же логе видно и цену: `minecraft-1.21` собрался Gradle **9.8.0**,
хотя его wrapper запинен на **9.4.0**, на JVM Java 25, хотя таргет требует Java 21
(`options.release = 21` спасает компиляцию, но не проверенную среду сборки), и два Loom
(1.14.10 и 1.19.7) оказались сконфигурированы в одном процессе.

Обратная сторона того же ограничения получена практикой, а не теорией: при запуске
`minecraft-26` на JVM 21 (на этой машине это Gradle JVM из IDE, унаследованная от project
SDK) проект **не конфигурируется вообще** — `fabric-loom 1.19.7` публикуется с атрибутом
`org.gradle.jvm.version=25`, и отказ происходит на classpath плагинов, а не на компиляции:
`java { toolchain.languageVersion = 25 }` не спасает, потому что toolchain относится к
задачам, которые настраиваются уже после разрешения плагинов. Запись демона:
`javaHome=…jdk-21.0.10.7-hotspot, javaVersion=21, daemonOpts=-Xmx2G` (`-Xmx2G` — это
`org.gradle.jvmargs` из `minecraft-26/gradle.properties`) при машинном `JAVA_HOME`, указывающем
на JDK 25. То есть один корневой проект неизбежно зафиксировал бы что-то одно: на Java 21
`minecraft-26` не собирается, на Java 25 `minecraft-1.21` уходит со своего pin'а.

| Вариант | Что даёт | Цена | Решение |
|---|---|---|---|
| корневой Gradle-проект + wrapper | одна команда `./gradlew buildAll` | третий wrapper, который надо обслуживать; `core` не является *зависимостью* (это `srcDir`), поэтому dependency substitution ничего не подставляет — корневой проект остался бы пустой обёрткой над чужими тасками | отвергнуто |
| composite build (`includeBuild`) | то же + общий кеш конфигурации | снятие pin'ов Gradle/Java с одной из версий (доказано выше: 9.4.0 → 9.8.0), один daemon на две несовместимые среды, расхождение с CI-матрицей, где каждый таргет собирается на своей Java | проверено и отвергнуто |
| только CI-матрица (`build.yml`) | уже есть: два джоба, свои Java | локально версии не запускаются одной командой, состав архитектурного гейта нигде не зафиксирован | недостаточно |
| **`tools/build.py` — рецепт на Python** | `buildAll` / `testAll` / `cleanAll` / `architectureCheck` / `jarsCheck` / `gate` / `reports`; каждый таргет вызывает **свой** штатный wrapper | ~230 строк без зависимостей; не умеет ничего, кроме запуска | **принято** |

Оркестратор ничего не конфигурирует: он печатает и выполняет ровно те команды, которые
разработчик мог бы ввести руками, и суммирует коды возврата. За счёт этого независимость
версионных сборок сохраняется полностью — `cd minecraft-26; ./gradlew build` и
`cd minecraft-1.21; ./gradlew :mc12111:build` остаются каноническими, а поодиночке
оркестратор запускается через `--target 26.3` / `--target 1.21.11`.

Одна точка правды важнее удобства: состав гейта объявлен в `ARCHITECTURE_TOOLS` внутри
`tools/build.py`, а GitHub Actions вызывает `python tools/build.py architectureCheck`
(`build.yml` и `release.yml`, джоба `architecture`, обязательная перед сборкой) и
`python tools/build.py jarsCheck build/release` после появления артефактов. Локальный
`gate` и CI проверяют одно и то же, поэтому «у меня локально зелёное» не может расходиться
с пайплайном.

Требование к JVM теперь объявлено там, где оно и исполняется: guard в
`minecraft-26/settings.gradle` падает до разрешения плагинов и печатает **фактический** путь
JVM демона (`System.getProperty('java.home')`) рядом с `JAVA_HOME` из окружения — именно
по расхождению этих двух строк видно, что JVM выбрал запускающий (IDE), а не переменная
окружения. `tools/build.py` перед каждым шагом Gradle делает ту же проверку дешёвым способом
(`org.gradle.java.home` → `JAVA_HOME` → PATH) и не вызывает Gradle при несоответствии.
