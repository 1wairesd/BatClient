# Журнал рефакторинга

Формат записи: что изменено → чем проверено (**свежий вывод, а не намерение**).
Гейт чанка = обе сборки + тесты + `release.py preflight`.

---

## Baseline (Phase 0)

* `git status --short` → чисто, кроме неиндексированного `.qoder/`.
* `python -m unittest discover -s scripts` → `Ran 38 tests ... OK`.
* `python scripts/release.py preflight` → `Validated version/changelog: 1.0.0`.
* `:mc12111:build` → `BUILD SUCCESSFUL in 22s`; `minecraft-26 build` → `BUILD SUCCESSFUL in 9s`.
* Дублирование до начала работ (`tools/audit/dup_report.py`):
  `duplicated java lines on the minecraft-26 side: 4200` из `4665` (≈90%).

---

## C0 — инфраструктура общего ядра

**Изменено**

* Новая директория `core/src/main/java` + `core/src/test/java` (платформо-независимое ядро).
* `minecraft-1.21/common/build.gradle`, `minecraft-26/build.gradle`:
  `sourceSets.client.java.srcDir('../core/src/main/java')`,
  `sourceSets.test.java.srcDir('../core/src/test/java')`,
  `testImplementation` JUnit 5 (`junit_version=5.13.4` в обоих `gradle.properties`),
  `useJUnitPlatform()`, системное свойство `batclient.core.srcDir`.
* `.github/workflows/build.yml`: в `paths` обоих триггеров добавлен `core/**`
  (без этого правка ядра не запускала бы CI).
* Ядро: `core/config/JsonFiles` (атомарная запись через tmp + move с fallback).
* Тест-стража: `CoreDependencyTest` (3 теста) — запрещает в ядре импорты
  `net.minecraft.*`, `net.fabricmc.*`, `org.lwjgl.*`, `org.spongepowered.asm.*`,
  `com.mojang.*`, `it.unimi.dsi.*`.
* `scripts/audit_*.py` перенесены в `tools/audit/` — `scripts/` остаётся зоной
  релизного инструмента, закрытой тестами.

**Проверено**

* `minecraft-26: build --offline` → `BUILD SUCCESSFUL`; `:test` выполнен.
* `minecraft-1.21: :mc12111:build` → `BUILD SUCCESSFUL`; `:common:test` выполнен;
  `Chat style hit testing: 11 checks passed` (существующий регресс-чек не сломан).
* `jar tf batclient-1.0.0+mc26.3.jar` и `...+mc1.21.11.jar` содержат
  `com/wairesd/batmine/batclient/core/...` — артефакт остался ровно один плоский jar.

---

## C1 — Discord RPC: протокол, транспорт и presence вынесены в ядро

**Изменено**

Ядро (одна копия, ~445 строк main):

* `core/discord/DiscordFrame` — little-endian кодек `[opcode:4][length:4][json]`,
  константы opcode, лимит тела 65536 байт **до** аллокации массива.
* `core/discord/DiscordJson` — экранирование JSON-строк, `handshake()`, `close()`.
* `core/discord/DiscordPresence` — `Snapshot`/`Text` + резолв строк + сборка
  `SET_ACTIVITY`; константы (`DEFAULT_APP_ID`, тексты) переехали в ядро.
* `core/discord/DiscordPipe` (+ интерфейс `DiscordTransport`) — именованный канал
  Windows / unix-сокет, перебор слотов 0..9.
* `core/discord/DiscordRpcClient` — вся оркестрация: старт, рукопожатие, отправка,
  периодические обновления, переподключение, корректная остановка.

Версионный слой: `DiscordRPCManager` сократился с 312 до 68 строк в каждой версии и
теперь делает ровно одну вещь — снимает состояние игры в immutable-`Snapshot`.

Дефекты, закрытые попутно (каждый — следствие классификации §5/§9, не косметика):

1. **§9, гонка потоков:** `buildActivityPayload()` читал `Minecraft.getInstance()`,
   `mc.level`/`mc.world` и адрес сервера **на фоновом потоке**. Теперь снимок формирует
   клиентский тред в `update()`; фоновый поток видит только готовый `Snapshot`.
2. **§9, interleaving:** пул был на 2 потока, `sendFrame` синхронизирован, а `readFrame`
   нет → две отправки могли перемешать байты в канале. Пул стал однопоточным,
   запись и чтение идут строго последовательно.
3. **NPE-тишина:** `server.ip == null` или `null` в `discordRpcState`/`discordRpcDetails`
   роняли `esc()` → немасштабируое исключение убивало периодическую задачу молча.
   `DiscordJson.escape(null)` теперь даёт `""`, а резолв — fallback.
4. **CLOSE без экранирования** vs **HANDSHAKE через Gson** — один и тот же app id давал
   разный JSON. Теперь один путь, оба экранируются.
5. **Включение без рестарта:** раньше при `discordRpcEnabled=false` цепочка
   переподключений обрывалась навсегда. Теперь `doConnect()` при выключенной настройке
   остаётся в графике, а `publish()` при выключении шлёт CLOSE и закрывает канал.
6. **Утечка задачи:** `doDisconnect()` не отменял `updateFuture`. Отменяет.

**Проверено** (обе сборки, один и тот же набор тестов — ядро общее)

```
JsonFilesTest          tests=8  failures=0 errors=0
CoreDependencyTest     tests=3  failures=0 errors=0
DiscordFrameTest       tests=8  failures=0 errors=0
DiscordJsonTest        tests=7  failures=0 errors=0
DiscordPresenceTest    tests=10 failures=0 errors=0
DiscordRpcClientTest   tests=8  failures=0 errors=0
```

* `minecraft-26: build --offline` → `BUILD SUCCESSFUL in 5s`.
* `minecraft-1.21: :mc12111:build --offline` → `BUILD SUCCESSFUL in 6s`,
  `Chat style hit testing: 11 checks passed`.
* Wire-формат зафиксирован тестом `setActivityCommandKeepsTheLegacyWireShape`
  (побайтовое совпадение с payload до рефакторинга) и
  `handshakeMatchesLegacyShape`.
* Измерение дублирования после C1 (`tools/audit/dup_report.py`):

```
TALLY: {"only-121": 2, "near-dup": 2, "partial-dup": 32, "identical": 4, "diverged": 6, "only-26": 6}
duplicated java lines on the minecraft-26 side: 4004   (было 4200)
total java lines on the minecraft-26 side:      4469   (было 4665)
shared core (main) java lines, one copy:         445
```

  Пара `discord/DiscordRPCManager.java`: `244 → 43` нормализованных строк
  (осталось только чтение `Minecraft`/`ServerData`/`ServerInfo` — честная версионная часть).

**Не проверено вручную:** реальное подключение к запущенному клиенту Discord
(нужен desktop). См. smoke-чеклист в `VALIDATION_REPORT.md`.

---

## C3 — Chat (§6)

**Изменено**

* Новое ядро `core/chat` — 9 классов, одна копия на обе версии: `ChatMessage`,
  `ChatTab`, `ChatWindow` (модели), `ChatState` (рантайм-состояние + раздача
  сообщений), `ChatConfigStore` (сериализация), `ChatGeometry` (арифметика
  окна/хит-тестов), `ChatInteraction` (состояние drag/resize), `ChatMentions`
  (детектор упоминаний), `ChatRouter` (маршрутизация по вкладкам).
* `client/chat/ChatManager.java` в обеих версиях переписан как адаптер
  (`extends ChatState`, 218/215 → 78/71 нормализованных строк): путь к `batclient-chat.json`,
  логгер, ник игрока, звук пинга и миграция кодов клавиш GLFW→SDL (только 26.x).
* Удалены дублированные модели `client/chat/{ChatMessage,ChatTab,ChatWindow}.java`
  в обоих деревьях.
* Выполнены требования §6: `ChatTab` больше не читает `ChatManager.get()`;
  `BatChatRenderer` ничего не сохраняет (`handleTabClick(...)` → `tabAt(...)`,
  чистый hit-тест, выбор вкладки и `save()` делает `ChatState.selectTab(...)`);
  `ChatScreenMixin` лишён геометрии (`MIN_W/MIN_H/EDGE`, `winBottom`,
  `titleBarBounds` удалены; состояние жеста — в `ChatInteraction`).

**Проверено (свежий вывод)**

* Гейт 26.x: `minecraft-26: cleanTest test --offline` → `BUILD SUCCESSFUL in 3s`.
* Гейт 1.21: `minecraft-1.21: :common:cleanTest :mc12111:build --offline` →
  `BUILD SUCCESSFUL in 4s`, `Chat style hit testing: 11 checks passed`
  (`:common:checkChatStyleHit` работает на реальных классах Minecraft без запуска игры).
* Тесты идентичны в обоих деревьях, `tools/audit/c3_gate_summary.py` по JUnit-XML:

```
ChatConfigStoreTest        tests=9   failures=0 errors=0 skipped=0
ChatLegacyEquivalenceTest  tests=9   failures=0 errors=0 skipped=0
ChatStateTest              tests=18  failures=0 errors=0 skipped=0
JsonFilesTest              tests=8   failures=0 errors=0 skipped=0
CoreDependencyTest         tests=3   failures=0 errors=0 skipped=0
DiscordFrameTest           tests=8   failures=0 errors=0 skipped=0
DiscordJsonTest            tests=7   failures=0 errors=0 skipped=0
DiscordPresenceTest        tests=10  failures=0 errors=0 skipped=0
DiscordRpcClientTest       tests=8   failures=0 errors=0 skipped=0
ИТОГО (каждое дерево): tests=80 failures=0 errors=0 skipped=0
```

* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0` (exit 0);
  `python -m unittest discover -s scripts` → `Ran 38 tests in 0.560s` / `OK`.
* Артефакты собраны под прежними именами: `batclient-1.0.0+mc26.3.jar` (138 записей)
  и `batclient-1.0.0+mc1.21.11.jar` (136 записей); оба содержат
  `core/chat/*.class` (15 записей) и тонкий адаптер `client/chat/{ChatManager,
  BatChatRenderer, ChatToast}.class`.
* Структурные проверки (§6) grep-ом по рабочему дереву:
  импортов `net.minecraft|net.fabricmc|org.lwjgl|com.mojang` в `core/chat` — **0**;
  вызовов `.save()` в `BatChatRenderer` (оба дерева) — **0**;
  ссылок на удалённые `client.chat.{ChatMessage,ChatTab,ChatWindow}` — **0**.
  Четыре упоминания `ChatManager` в ядре — только текст javadoc, не код.
* Измерение дублирования после C3 (`tools/audit/dup_report.py`):

```
TALLY: {"only-121": 2, "near-dup": 1, "partial-dup": 32, "identical": 2, "diverged": 6, "only-26": 6}
duplicated java lines on the minecraft-26 side: 3666   (было 4004 после C1, 4200 на baseline)
total java lines on the minecraft-26 side:      4131   (было 4469)
shared core (main) java lines, one copy:         989   (было 445)
```

  `identical` 4 → 2 и `near-dup` 2 → 1 — это удалённые байт-идентичные модели
  `ChatTab`, `ChatWindow`, `ChatMessage`. `tools/audit/pair_diff.py`: 40 → 39 пар
  с отличиями, 3794 → 3782 строк диффа.
* Отдельный замер по чату (`tools/audit/chat_pair_delta.py`, HEAD против рабочего
  дерева, нормализованные строки без комментариев):

```
version-side chat lines: HEAD 761 -> WORK 149
duplicated (both trees) chat lines: HEAD 379 counted twice -> WORK 71
core/chat single-copy lines: 544
```

  То есть 4 файла чата из двух деревьев (761 строка) схлопнулись в 149 строк
  адаптеров плюс 544 строки единственной копии в ядре.
  **Уточнение метрики (C5):** строка `duplicated … HEAD 379 -> WORK 71` была
  посчитана как `min(сторон)` — это верхняя оценка. Честный cross-tree overlap
  (совпадающие строки пары, `tools/audit/chat_pair_delta.py` переписан): **362 → 56**.
* Регресс, найденный гейтом и починенный (не отключён): в
  `DiscordRpcClientTest.publishSendsOnlyOnActualChange` —
  `java.util.ConcurrentModificationException` в `FakeTransport.count(...)`:
  поток клиента дописывал `ArrayList`, тестовый поток его обходил. Лечится
  `CopyOnWriteArrayList` в тестовой заглушке; это дефект теста эпохи C1,
  всплывший из-за изменения планирования в C3.

**Инцидент с кодировкой (побочная находка).** Запись C0/C1 в этом журнале была
записана как mojibake: файл дополняли через перенаправление PowerShell, которое
декодировало UTF-8 байты в CP1251 (плюс BOM). Потерь нет — текст восстановлен
обратимым `cp1251 -> utf-8` round-trip (`tools/audit/fix_mojibake.py`, 8 строк;
контроль: 1773 файла, проблемных 0). Дальше русские файлы пишутся только
редакторским инструментом, не `Add-Content`.

**Не проверено в игре (нужен запуск клиента, оба MC-пака):** перетаскивание и
resize окна на ощупь (в т.ч. переключение активного окна при перекрытии), бейджи
непрочитанных на вкладках, тост «Скопировано в буфер» и содержимое буфера по ПКМ,
звук пинга по нику/ключевому слову, regex-фильтры вкладок, кликабельные стили
(сылка/команда/hover-подсказка), таймстампы и стакинг `xN`, скролл с Shift,
загрузка `batclient-chat.json`, созданного **до** рефакторинга, и миграция
`copyModifierKey` 304/305/306 на 26.x. Компиляция и unit-тесты этого не доказывают.

---

## C2 — Конфигурация (§10)

Журнал хронологический: C2 идёт после C3, номера чанков не задают порядок работ.

**Изменено**

* Новое ядро `core/config`, одна копия на обе версии (222 нормализованные строки):
  `ClientSettings` — модель (24 поля, имена/порядок/значения по умолчанию как в
  прежнем `BatClientConfig`), `validate()`, `normalizeQuickChat()`, `copyFrom()`,
  `resetPhysgunView()/resetHandView()` и единая точка правки из UI `update(Consumer)`;
  `ClientConfigStore` — форма JSON (`toTree`/`toJson`/`write`/`writeJson`), чтение с
  различением «файла нет» и «файл битый» (`readTree`), применение дерева к живой
  модели (`apply`), строгий `optBoolean` для версионных флагов. `JsonFiles` — из C0.
* `client/BatClientConfig.java` в обеих версиях переписан как адаптер
  (`final … extends ClientSettings`; 26.x: 97 → 75, 1.21: 86 → 61 нормализованных
  строк): путь, логгер, вложенный `Store implements ClientSettings.Store`, а в 26.x
  ещё ключ `bindsMigrated26` и `BindCodec.fromLegacy`. Наследование сохраняет
  работоспособность ~100 вызовов `BatClientConfig.get().поле` без правок.
* Из версий убрано: дублирующий список полей, `normalizeQuickChat()`, `GSON`,
  `Files.writeString(...)`, `e.printStackTrace()`.
* Прямая запись в публичные поля заменена на `update(...)` — по 16 точек на каждое
  дерево: `BatClientScreen` (8 тумблеров, 3 поля Discord, кнопка режима голограмм),
  `QuickChatScreen.save()`, `PhysgunMuzzleCommand` (reset / fp / x y z).
  `Math.max(1, repeatIntervalTicks)` из экрана удалён — правило минимума теперь
  единственное, в модели.
* Осталось 6 `BatClientConfig.get().save()` на дерево — все в `PhysgunViewCommand`
  и `PhysgunViewScreen`, где значения пишет `PhysgunViewModel.Profile.set()/reset()`.
  Отложенное сохранение редактора слайдеров оставлено намеренно: запись файла на
  каждый кадр перетаскивания была бы регрессом по §13. Граница уходит в C5.

**Отклонение от наброска плана (осознанное)**

* Публичные поля сохранены вместо ~50 геттеров/сеттеров: их читают mixins каждый
  кадр (§13), а §2 запрещает абстракции ради паттернов. §10 требует убрать
  *необходимость* менять поля из UI — это делает `update()`, а не инкапсуляция.
* `dirty`-флаг и отложенное сохранение не вводил: синглтон создаётся лениво и
  shutdown-hook не зарегистрирован, поэтому отложенная запись молча теряла бы
  настройки при падении — прямо противоречит «не допускай незаметной потери
  пользовательских настроек». Запись осталась немедленной, но атомарной.

**Что чинит (§10: повреждённые конфиги, отсутствующие поля, null, сбои ФС)**

| Ситуация | Было | Стало |
| --- | --- | --- |
| битый JSON | `catch (IOException)` не ловил `JsonSyntaxException` → исключение уходило из `load()` → падение клиента | `JsonParseException` логируется, модель остаётся на значениях по умолчанию, файл **не** перезаписывается |
| пустой файл | `GSON.fromJson("")` → `null` → NPE на `cfg.quickChatCommands` | трактуется как первый запуск |
| `IOException` при чтении | fall-through → `new BatClientConfig(); cfg.save()` → затирание восстановимого файла | логируется, файл цел |
| отсутствующее поле | дефолт модели | то же, закреплено тестом |
| `null` в строке/массиве | пропуск Gson + починка в `load()` | то же, `validate()` |
| падение посреди записи | `Files.writeString` мог оставить обрезанный файл | tmp + `ATOMIC_MOVE` с fallback на обычную замену |

* `bindsMigrated26` больше не поле общей модели: читается и пишется через
  `toTree`/`writeJson`/`optBoolean`, поэтому файл 1.21 остаётся байт-в-байт прежним.
  Побочный эффект для 26.x: ключ переезжает в конец объекта (стоял между
  `quickChatKeys` и `quickChatRepeat`). `false` не пишется никогда — повторная
  конвертация уже новых кодов сломала бы бинды.

**Проверено (свежий вывод)**

* Гейт 26.x: `minecraft-26: cleanTest build --offline` → `BUILD SUCCESSFUL in 6s`.
* Гейт 1.21: `minecraft-1.21: :common:cleanTest :mc12111:build --offline` →
  `BUILD SUCCESSFUL in 6s`, `Chat style hit testing: 11 checks passed`.
* JUnit-XML обоих деревьев идентичны: 11 классов,
  `tests=108 failures=0 errors=0 skipped=0` (было 80; +15 `ClientConfigStoreTest`,
  +13 `ClientSettingsTest`, `JsonFilesTest 8` перекрывал атомарность и раньше).
  Отдельно зафиксировано фактическое поведение Gson: JSON-`null` для примитива
  пропускается, поэтому `quickChatRepeatIntervalTicks: null` оставляет 4, а не 0.
* `ClientSettingsTest` сверяет дефолты и `normalizeQuickChat()` с дословной копией
  прежнего класса (`LegacyConfigBaseline`) на формах массивов
  `{0,0,0} {3,1,5} {1,3,0} {2,2,2} {5,0,3}`; `update()` = ровно одна запись, валидация
  до записи; `copyFrom` покрывает все 34 поля сравнением JSON.
* `ClientConfigStoreTest`: побайтовая форма против прежнего Gson-вывода, порядок
  34 ключей, `{}` → объявленные дефолты (страховка от конструирования Gson через
  Unsafe), частичный файл, null-поля, значение не того типа → `JsonSyntaxException`
  при неприкосновенной модели, не-объект и битый JSON → `JsonParseException`,
  отсутствующий/пустой файл → `null`, round-trip по диску без `.tmp`-остатков,
  поля подкласса не текут в файл, версионный флаг через seam, эталонный конфиг
  26.x (35 ключей) читается и совпадает с прежним кодом.
* Границы ядра: `CoreDependencyTest` (3) зелёный; grep по `core/config` — 0
  запрещённых импортов, импортный список только `com.google.gson` + `java.*`.
* Дублирование (`tools/audit/dup_report.py`): пара `BatClientConfig.java` ушла с
  `near-dup ≥0.90 (a=86 b=97)` на `partial-dup 0.868 (a=61 b=75)`;
  `TALLY: {"only-121": 2, "partial-dup": 33, "identical": 2, "diverged": 6, "only-26": 6}`;
  duplicated на стороне 26.x `3647` (было 3666 после C3, 4200 на baseline),
  всего `4112`, `core` одной копией `1171` (было 989).
* `tools/audit/config_pair_delta.py`: version-side config строки `183 → 136`.
* `tools/audit/pair_diff.py`: пар с различиями 39, строк различий `3807`
  (было 3782 после C3) — растёт за счёт содержательного текста адаптеров
  (миграция, javadoc), при том что нормализованное совпадение пары упало.
* Артефакты: имена не менялись, `batclient-1.0.0+mc26.3.jar` — 143 записи,
  `batclient-1.0.0+mc1.21.11.jar` — 141 запись; в обоих 5 классов `core/config`
  плюс `client/BatClientConfig.class`.
* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0` (exit 0);
  `python -m unittest discover -s scripts` → `Ran 38 tests ... OK`.
* `git diff --stat` накопительно (C1+C2+C3): 29 файлов, `+588 −2016`.

**Не проверено в игре (нужен запуск клиента, оба MC-пака)**

* Собственный `batclient.json` пользователя, написанный прежней версией, —
  проигран только эталонной строкой JSON в тесте.
* Что миграция биндов действительно однократна на машине, где конфиг уже мигрирован.
* Поведение при недоступном/только-для-чтения `config`-каталоге, при каталоге вместо
  файла, на сетевой ФС без поддержки `ATOMIC_MOVE`.
* Сохранение тумблеров и текста через GUI, слайдеры `/batview edit`, закрытие игры
  (`alt-F4`) во время записи.
* Компиляция и unit-тесты этого не доказывают.

---

## C5 — Physgun (§7)

**Изменено**

* Новое ядро `core/physgun` — 10 классов, одна копия на обе версии (532 нормализованные
  строки): `BeamMath` (арифметика луча + **рецепт слоёв** — цвета, альфы, сдвиги),
  `BeamCurve` (кривая Безье, касательные, пробег, качание), `BeamStrip` (геометрия
  ленты, камера-фейсинг, фильтр мокрых сегментов), `BeamTable` (реестр лучей + руки +
  кэш воды — всё состояние), `StripPool` (переиспользуемые scratch-буферы),
  `ScrollLock`, `PhysgunWire` (расшифровка пакетов + метка предмета),
  `ViewModelProfile`, `SliderValue`, `MuzzleTransform` (модель → мир для дула).
* `PhysgunBeam` обеих версий переписан как тонкий адаптер (421/402 → 244/235
  нормализованных строк): где взять сущности, каким слоем рисовать и как отдать вершины.
  Немедленная отрисовка 1.21 (`VertexConsumerProvider.Immediate` + `BufferAllocator(262144)`,
  два прохода, `only = corePass ? 1 : 0`) и отложенная 26.3
  (`SubmitNodeCollector.submitCustomGeometry`, 5 лент на луч, `StripPool`) сохранены как есть.
* Вложенный `enum PhysgunViewModel.Profile` **удалён** (80 → 37 строк на дерево): его
  решения (`set`/`reset`/`hasOffset`/`describe`, ось «f = любая не x/y/z») переехали в
  `ViewModelProfile`, метка предмета — в `PhysgunWire.ITEM_TAG`.
* `PhysgunScroll` (94 → 90): классификация пакета, шаг колёсика и умение — в `PhysgunWire`;
  «занято ли колесо» — в `ScrollLock`; отправка и буфер остались версионными.
* `PhysgunViewCommand`, `PhysgunMuzzleCommand`, `gui/PhysgunViewScreen` и три миксина
  (`PhysgunArmPoseMixin`, `PhysgunHeldItemMixin`, `PhysgunHandFovMixin`) переведены на
  обращения к ядру; магические числа редактора (`-1..1`, `29`, `120`, `30`, квантование,
  «как в игре») и арифметика дула (`0.9375`, `1.501`, `180 − bodyYaw`, `/16f`) из них удалены.
* Выполнено требование §7 про аллокации: `StripPool` (`MAX_STRIPS=128`, `KEEP_FRAMES=4`)
  и переиспользуемые `BeamCurve`/`BeamStrip` вместо нового `float[]` под каждый слой.
* §10: все правки настроек идут через `BatClientConfig.get().update(...)`; reset дула —
  `update(ClientSettings::resetMuzzle)` вместо шести продублированных литералов.
* Сетевой слой не тронут (§7): id пакета, битовые форматы, регистрация — прежние,
  побитовая эквивалентность расшифровки закреплена против `LegacyBeamBaseline`.

**Осознанные отклонения**

* Общей «модели слоёв» не придумано (§2): в 26.3 всегда рисуется 5 лент одним
  Submit-проходом, в 1.21 3 ленты разложены по двум проходам с разным depth-write. Общее — только
  **числа** рецепта, они теперь в `BeamMath`; порядок и состав слоёв остался версионным.
* `StripPool` нужен только 26.3 (отложенная отрисовка держит ленты живыми несколько
  кадров); в 1.21 вершины уходят потребителю сразу, поэтому там одна переиспользуемая
  `BeamStrip`. Пул на обе версии был бы абстракцией ради симметрии.
* В редакторе слайдеров сохранение осталось **отложенным** (один `save()` на закрытие,
  а не `update()` на движение мыши): запись файла на каждый кадр перетаскивания —
  регресс по §13. Оси при этом пишутся через `ViewModelProfile.write`, правила
  слайдера — через `SliderValue`, то есть дублирования решений не осталось.
* Команды и GUI не переехали в ядро: `CoreDependencyTest` запрещает `com.mojang.*`
  (Brigadier) и `net.minecraft.*`, поэтому они обязаны остаться по копии на версию —
  но уже как делегирование решений ядру, а не как их второй экземпляр.

**Проверено (свежий вывод)**

* Гейт 26.x: `minecraft-26: compileJava compileClientJava --rerun-tasks --offline` →
  `BUILD SUCCESSFUL in 3s`; `test --rerun-tasks` → `BUILD SUCCESSFUL in 8s`; `build` →
  `BUILD SUCCESSFUL`.
* Гейт 1.21: `minecraft-1.21: :common:compileClientJava :mc12111:compileClientJava
  :common:test --rerun-tasks --offline` → `BUILD SUCCESSFUL in 8s`; `build` →
  `BUILD SUCCESSFUL in 4s`.
* JUnit-XML обоих деревьев идентичны (`tools/audit/count_tests.py`, новый):

```
minecraft-26:   suites=16 tests=153 failures=0 errors=0
1.21 :common:   suites=16 tests=153 failures=0 errors=0
  физганские суиты: BeamGeometryTest 12, PhysgunStateTest 8, PhysgunWireTest 7,
                    StripPoolTest 6, ViewModelSliderTest 12  → 45
```

  (было 150 на дерево до C5; +45 суитов физгана целиком новые)
* Замер аллокаций (§7/§13, печатает сам тест `StripPoolTest.allocationPerFrameDrops`,
  `<system-out>` свежего прогона): `C5 аллокации Physgun: прежний путь 114800 Б/кадр,
  пул 0 Б/кадр (сегментов 126, лучей 5)`. Прежний путь и новый считают одну и ту же
  арифметику — разницу даёт только аллокация.
* Побитовая эквивалентность переноса: `LegacyBeamBaseline` содержит дословные копии
  кривой, ленты, реестра, расшифровки пакетов и арифметики дула; сравнение — с
  допуском `0.0`/`0.0f`, а для `MuzzleTransform` ещё и через `doubleToLongBits`
  (5376 комбинаций в `muzzleToWorldMatchesLegacyMixin`), потому что прежний код
  считал `k`/`mx`/`my`/`mz` в float.
* Структурные проверки grep-ом по рабочему дереву:
  импортов `net.minecraft|net.fabricmc|org.lwjgl|org.spongepowered|com.mojang|it.unimi`
  в `core/physgun` — **0** (`CoreDependencyTest` зелёный);
  литеров рецепта (`0xFFFFFF`, `0x3F76E4`, `0.55f`, `0.28f`, `0.38f`, `0.18f`, `-0.004`,
  `-0.008`) в physgun-файлах версий — **0**;
  `"batmine:physgun"` в версиях — **0**; `0.9375` / `1.501` / `setHand` в версиях — **0**;
  ссылок на удалённый `PhysgunViewModel.Profile` — **0**;
  прямых `.save()` в physgun-файлах — **1 на дерево** (закрытие редактора),
  остальные записи (10 на дерево) идут через `update(...)`.
* Артефакты собраны под прежними именами: `batclient-1.0.0+mc26.3.jar` (154 записи),
  `batclient-1.0.0+mc1.21.11.jar` (153 записи), `batclient-common-1.0.0.jar`;
  в каждом 19 physgun-записей, из них **14 — классы `core/physgun`** (одна копия).
* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0` (exit 0);
  `python -m unittest discover -s scripts` → `Ran 38 tests in 0.645s` / `OK`.
* Дедупликация physgun-пары (`tools/audit/physgun_pair_delta.py`, теперь считает
  честный cross-tree overlap и включает миксины; HEAD против рабочего дерева):

```
version-side physgun lines: HEAD 1954 -> WORK 1522
duplicated (both trees) physgun lines: HEAD 642 -> WORK 457
core/physgun single-copy lines: 532

  client/PhysgunBeam.java            0.552 → 0.367  (partial-dup → diverged)
  client/PhysgunViewModel.java       0.850 → 0.676
  client/PhysgunScroll.java          0.809 → 0.800
  client/PhysgunViewCommand.java     0.828 → 0.812
  client/PhysgunMuzzleCommand.java   0.794 → 0.794
  client/gui/PhysgunViewScreen.java  0.709 → 0.712
  mixin/client/PhysgunArmPoseMixin.java   0.583 → 0.545
  mixin/client/PhysgunHeldItemMixin.java  0.491 → 0.525
  mixin/client/PhysgunHandFovMixin.java   0.468 → 0.468
```

  Команды, экран и `PhysgunScroll` почти не сдвинулись **по делу**: их строки — это
  Brigadier, виджеты Minecraft и имена методов маппинга, то есть настоящие различия
  платформ (§5). Снизить их сходство дальше можно только обёртками ради DRY, что §2
  запрещает. `PhysgunHeldItemMixin` подрос (0.491 → 0.525) за счёт одинакового
  делегирования `ViewModelProfile` — это сближение текста при расхождении решения,
  поэтому оно и не считается дублированием в `dup_report` (`diverged`).
* Глобальное дублирование (`tools/audit/dup_report.py`):

```
TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8, "only-26": 6}
duplicated java lines on the minecraft-26 side: 3126   (было 3647 после C2, 4200 на baseline)
total java lines on the minecraft-26 side:      3883   (было 4112)
shared core (main) java lines, one copy:        1717   (было 1171)
```

  `partial-dup` 32 → 31 и `diverged` 6 → 8 — физганская пара ушла из «частичного
  дублирования» в «разные файлы» (`PhysgunBeam`, `PhysgunArmPoseMixin`).
  `tools/audit/pair_diff.py`: 39 пар, 3728 строк различий (было 3807 после C2).
* Пересчитаны по новой метрике и прежние чанки: `chat_pair_delta.py` — duplicated
  `362 → 56` (в записи C3 было 379 → 71 по `min(сторон)`), `config_pair_delta.py` —
  `85 → 59` при version-side `183 → 136`.
* Накопительно (C1+C2+C3+C5): `git diff --stat` → **43 файла, +1011 −2881**.
* Мусор проверки убран: `build-scratch/` (23 файла отладочных прогонов) удалён,
  он не был в `.gitignore`.

**Не проверено в игре (нужен запуск клиента, оба MC-пака)**

* Луч: толщина у дула и на дистанции, пульс, качество кривой на коротких и длинных
  лучах (16..160 сегментов), свечение поверх воды и **под** водой, отсутствие
  «дырки» в воде вокруг луча, поведение при `physgunBeam=false` и при смене цвета.
* 1.21: правильность разделения проходов (сердцевина пишет глубину, свечение — нет);
  26.3: порядок в OIT-трансляции и жизнь лент на 4 кадра (`KEEP_FRAMES`) — при
  неправильном поколении возможны шлейфы за быстрым движением мыши.
* Дуло: совпадение начала луча со стволом при беге, рывке, приседании, взгляде строго
  вверх/вниз, от 3-го лица и при спектаторе (gamemode 3); `physgunHand*` через
  `/batmuzzle` и его `reset`.
* Редактор `/batview edit`: слайдеры (включая «как в игре» при FOV < 30), сохранение
  только на закрытии экрана, профиль PHYSGUN против HAND, `hasOffset`, подсказка
  «возьми предмет в руку»; отсутствие записи файла на каждый кадр перетаскивания.
* Колесо мыши: `ScrollLock` (капс-пакет, удержание физгана, `physgunScrollLock`),
  отправка notch на сервер, `BEAM_ON/OFF` при переключении настройки.
* Чит старого `batclient.json`: поля `physgunView*`/`handView*`/`physgunMuzzle*`
  прочитаны новой моделью без изменения значений. Компиляция и unit-тесты этого
  не доказывают.

---

## C4 — QuickChat (§8)

**Изменено**

* Новое ядро `core/quickchat` — 6 классов, одна копия на обе версии (265 нормализованных
  строк): `BindCode` (диапазоны кодов `-1`, `0..1999`, `2000..2999`, `3001`, `3002`,
  предикаты, `encodeMouse`/`mouseButton`, направление колеса, имена «—»/«КОЛЕСО ↑/↓»),
  `QuickChatBind` (модель бинда), `QuickChatBinds` (единственное место, знающее форму
  хранения), `QuickChatRepeats` (фронт нажатия + удержание, состояние `wasPressed`/
  `repeatCooldown`, границы интервала), `QuickChatSender` (решение «команда или
  сообщение»), `QuickChatFilter` (запрос → строки, арифметика окна прокрутки).
* Требование §8 «замена параллельных массивов commands/keys/repeat единой моделью
  бинда»: оба редактора (`gui/QuickChatScreen`, 305 → 280 нормализованных строк на
  дерево) держат `List<QuickChatBind>`; три параллельных `List` из экрана удалены.
* `QuickChatHandler` обеих версий: 80/81 → 41/45 нормализованных строк. Осталось только
  «чем опрашивать ввод» (`InputConstants.isKeyDown` + `MouseButtonTracker` в 26.x против
  `glfwGetKey`/`glfwGetMouseButton` в 1.21) и «как отправить»
  (`player.connection.sendCommand/sendChat` против `networkHandler.sendChatCommand/
  sendChatMessage`). Оба `static boolean[] wasPressed` / `static int[] repeatCooldown`
  удалены — состоянием владеет `QuickChatRepeats`.
* `BindCodec` перестал быть носителем схемы: в 1.21 остался только `displayName`
  (GLFW-имена + порядок кнопок 0=ЛКМ, 1=ПКМ, 2=СКМ), в 26.x — таблица
  `InputConstants` (1=ЛКМ, 2=СКМ, 3=ПКМ) и `fromLegacy` для миграции старых кодов.
  Константы диапазонов и предикаты из обеих копий вычеркнуты.
* `MouseButtonTracker` (только 26.x): размер массива кнопок берётся из
  `BindCode.MOUSE_SLOTS`, а не из независимой литеры `9`.
* `BatClientScreen` обеих версий: `totalBinds()` и цикл предпросмотра читают
  `QuickChatBinds` (`read`/`countFilled`), верхняя граница прокрутки —
  `QuickChatFilter.maxScroll`; ручной `Math.min(commands.length, keys.length)` убран.
* §10: сохранение редактора идёт через `BatClientConfig.get().update(...)`
  (правка + `validate()` + запись), прямой `cfg.save()` из экрана удалён; минимум
  интервала навязывает модель, а не экран.

**Осознанные отклонения**

* Форма хранения не изменилась (§8 — обратная совместимость): те же три массива
  `quickChatCommands`/`quickChatKeys`/`quickChatRepeat` плюс
  `quickChatRepeatIntervalTicks`. Форма закреплена тестом
  `QuickChatBindsTest.jsonShapeStaysBackwardCompatible`.
* Опрос ввода идёт по **сырым** слотам конфига, а не по списку экрана: состояние
  повторов привязано к индексу массива, сдвиг индексов из-за пустой команды дал бы лишний
  или пропущенный выстрел. Закреплено
  `QuickChatRepeatsTest.blankSlotKeepsItsIndexAndItsHeldState`.
* `fromLegacy` и таблицы имён клавиш не уехали в ядро: `CoreDependencyTest` запрещает
  `com.mojang.*` и `org.lwjgl.*`, а нумерация кнопок действительно различается — это
  настоящие различия платформ (§5). Экраны тоже остаются по копии на версию.
* Единственное отличие от прежнего кода, найденное при разборе: прежний конструктор
  экрана индексировал `quickChatKeys[i]` по длине `quickChatCommands`, то есть при
  рассогласованных вручную массивах ловил `ArrayIndexOutOfBoundsException`;
  `QuickChatBinds.read` берёт `min(...)`. На согласованном конфиге
  (`ClientSettings.normalizeQuickChat`) этот путь недостижим.

**Проверено (свежий вывод)**

* Гейт 26.x: `compileClientJava test build --offline --rerun-tasks` →
  `BUILD SUCCESSFUL in 7s` (задачи `:compileClientJava`, `:test`, `:build` выполнены).
* Гейт 1.21: `:common:compileClientJava :mc12111:compileClientJava :common:test build
  --offline --rerun-tasks` → `BUILD SUCCESSFUL in 9s`.
* JUnit-XML обоих деревьев идентичны (`tools/audit/count_tests.py`):

```
minecraft-26:   suites=21 tests=188 failures=0 errors=0
1.21 :common:   suites=21 tests=188 failures=0 errors=0
  quickchat-суиты: BindCodeTest 6, QuickChatBindsTest 9, QuickChatFilterTest 5,
                   QuickChatRepeatsTest 10, QuickChatSenderTest 5  → 35
```

  (было 16/153 на дерево до C4; +35 тестов чанка, все новые)
* Характеризация **до** переноса кода (§14): `LegacyQuickChatBaseline` содержит дословные
  прежний тик-цикл (stateful `LegacyTicker` с теми же `wasPressed`/`repeatCooldown`),
  обработку колеса, выстрел слота, решение об отправке и арифметику фильтра/окна;
  `QuickChatRepeatsTest.tickMatchesLegacyOnRandomTimelines` сравнивает точные
  последовательности `"tick:slot"` на 400 случайных таймлайнах по 1..14 тиков
  (> 2000 тиков, seed 20261210), включая рост массивов состояния на живом удержании.
* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0`; `python -m unittest discover -s scripts` →
  `Ran 38 tests in 0.707s` / `OK`.
* Структурные проверки grep-ом по рабочему дереву: обращений к
  `quickChatCommands`/`quickChatKeys`/`quickChatRepeat` в деревьях версий — **1**
  (миграция `bindsMigrated26` в `BatClientConfig`), `quickChatRepeatIntervalTicks` —
  по паре чтений/записей на экран; констант схемы (`2000`, `3001`, `3002`) в коде версий —
  **0** (только в комментариях и цветах); `wasPressed`/`repeatCooldown` в
  quickchat-классах — **0**; запрещённых импортов в `core/quickchat` — **0**
  (`CoreDependencyTest` зелёный).
* Дедупликация пары (`tools/audit/quickchat_pair_delta.py`, новая метрика — честный
  cross-tree overlap, HEAD против рабочего дерева):

```
version-side quickchat lines: HEAD 1051 -> WORK 909
duplicated (both trees) quickchat lines: HEAD 325 -> WORK 247
core/quickchat single-copy lines: 265

  client/QuickChatHandler.java     0.845 → 0.605  (overlap  68 →  26)
  client/BindCodec.java            0.243 → 0.173  (overlap  26 →  17)
  client/gui/QuickChatScreen.java  0.708 → 0.675  (overlap 216 → 189)
  mixin/client/MouseScrollBindMixin.java   0.833 → 0.833
  client/MouseButtonTracker.java           только в 26.x (only-26)
  mixin/client/MouseButtonTrackerMixin.java только в 26.x (only-26)
```

  Остаток в паре экранов — вызовы виджетов и отрисовки под разными маппингами
  (`ctx.text` против `ctx.drawTextWithShadow`, `withStyle` против `styled`,
  `EditBox` против `TextFieldWidget`, `KeyEvent`/`MouseButtonEvent` против
  `KeyInput`/`Click`) плюс совпадающие структурные строки (`}`, `rebuild();`).
  Решения (модель бинда, фильтр, интервал, запись) во второй копии больше нет.
  Ни одна пара не пересекла порог `dup_report` (0.55) в худшую сторону, категории
  TALLY не сдвинулись.
* Глобальное дублирование (`tools/audit/dup_report.py`):

```
TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8, "only-26": 6}
duplicated java lines on the minecraft-26 side: 3059   (было 3126 после C5)
total java lines on the minecraft-26 side:      3808   (было 3883)
shared core (main) java lines, one copy:        1982   (было 1717)
```

  `tools/audit/pair_diff.py`: 39 пар, 3754 строки различий (было 3728 — пара экранов
  редактора разошлась по имени классов и виджетам).
* Артефакты собраны под прежними именами: `batclient-1.0.0+mc26.3.jar` (168 записей,
  20 quickchat-related, из них **12 — классы `core/quickchat`**, одна копия),
  `batclient-1.0.0+mc1.21.11.jar` (167 записей, 18/12), `batclient-common-1.0.0.jar`.
* Накопительно (C1..C5, отслеживаемые файлы): `git diff --stat` →
  **48 файлов, +1226 −3261**.

**Не проверено в игре (нужен запуск клиента, оба MC-пака)**

* Клавиатурные бинды: одиночное нажатие, «зажать и спамить» с выбранным интервалом,
  отсутствие повтора при выключенном `↻`, смена интервала на лету.
* Мышиные бинды: ЛКМ/СКМ/ПКМ/боковые — нумерация платформ разная (26.x: 1=ЛКМ,
  2=СКМ, 3=ПКМ; 1.21: 0=ЛКМ, 1=ПКМ, 2=СКМ), имена в UI и реальное срабатывание
  должны совпадать; проверка после разовой миграции `bindsMigrated26`.
* Колесо: выстрел вверх/вниз, назначение колеса биндом из редактора, что миксин колеса
  не дергает слоты при открытом экране/чате.
* Отправка: `/cmd` уходит командой (без слэша, без префикса в аргументе), текст —
  сообщением, пустая/пробельная строка молчит.
* Редактор: захват бинда (ESC = сбросить), тумблер `↻`, поиск по команде и по имени
  клавиши, прокрутка ▲/▼ и колесом, «+ Добавить бинд» скроллит к новому слоту,
  сохранение только по «✓ Сохранить» и закрытие экрана.
* Чит прежнего `batclient.json` (три массива) без изменения значений. Компиляция и
  unit-тесты этого не доказывают.

---

## C6 — UI (§11)

**Изменено**

* Новое ядро `core/ui` (7 классов) и `core/render` (1 класс) — одна копия на обе
  версии, 359 нормализованных строк:
  * `UiTheme` — палитра и правила цвета (54 константы и 13 хелперов, включая
    `lerp`): `navText`/`navIcon`/`buttonFill`/`buttonBorder`/`buttonText`/
    `rowTitle`/`listRowText`/`listDeleteGlyph`/`trackFill`/`trackBorder`/
    `trackGlow`/`knobFill`);
  * `PanelLayout` — формулы положений панели (`left`/`contentTop`/`contentInnerW`/
    `contentVisibleH`/`headerBottom`/`footerTop`/`centeredX`/`rightInsetX`/
    `footerButtonY`);
  * `ScrollGeometry` — высота содержимого, `maxScroll`/`clampScroll`, `thumb`/
    `thumbOffset` (минимум ползунка 16 и 14 — параметр, а не две разные правки) и
    `layout(heights, top, scroll, visibleH)` — единое правило отсечения строк;
  * `HitTest` — `between`/`betweenInclusive`/`inRect` (15 обращений на дерево);
  * `ListSelection.clamp` — одно правило вместо четырёх ручных подгонок индексов
    выбора в `ChatSettingsScreen`;
  * `SwitchStyle` — геометрия тумблера и формула высоты строки;
  * `OptimizationRows` — единый источник списка, текстов, порядка и реакций
    вкладки «Оптимизации» (`Row.Toggle`/`Row.Mode`, `Effect.NONE`/`REBUILD`/
    `REFRESH_BEAM`): экран больше не знает, какие поля настроек меняются, а ядро
    не знает версионных классов;
  * `core/render/HologramOcclusionMode` — подписи и цикл «По пиксельно / Целиком /
    Построчно» (на HEAD тексты и переход были вписаны в каждый экран).
* Темизация: инлайновых `0xRRGGBB` в `client/gui` было **93 на дерево**, стало **0**.
  Значения живут в `UiTheme`, в экранах — только короткие `private static final`
  псевдонимы (compile-time константы: цвет не вычисляется каждый кадр); в ядро
  обращаются за правилами цвета состояний — `buttonFill`, `trackFill`,
  `listRowText` и подобные. Объявлений псевдонимов по файлам: 19/7/13/3/24/0/4 —
  одинаково в обеих версиях.
* `BatClientScreen` (815 → 737 строк в 26.x, 787 → 735 в 1.21.11): кэш `layout()`
  с пересчётом только при смене размера экрана; `OptimizationRows` вместо
  повторного перечисления строк (в 26.x `renderOptScrollbar` в третий раз
  восстанавливал высоту списка литералами описаний — 12 вхождений на HEAD, в 1.21.11
  — 6; сейчас в обеих версиях **0**, `renderOptScrollbar` читает
  `optContentHeight`); `SwitchStyle` в `ModernToggle` (локальные
  `SWITCH_W`/`SWITCH_H`/`SWITCH_GAP`/`INNER_PAD` и смещения `+7`/`+2` убраны,
  параметр `idx` из конструктора больше не нужен); `ScrollGeometry` в ползунке
  превью и в clamp прокрутки; `HitTest` в полосах попадания; `lerpColor`
  (11 строк) удалён — его три вызова заменили
  `UiTheme.trackFill`/`trackBorder`/`knobFill`, а сама интерполяция
  переехала в `UiTheme.lerp`; приватный `rebuildWidgets()` в 1.21.11 переименован в
  `rebuildPanel()` — то же имя, что в 26.x.
* `ChatFeaturesScreen` (185 → 169 строк на дерево): `ChatTimeFormat` и
  `ChatSoundLabel` из `core/chat` вместо локальных копий `timeFormatLabel`/
  `nextTimeFormat`/`shortSound`; кэш `layout()` (`sideW = 0`); футер через
  `centeredX(84)`/`footerTop()`; десять правок через `m.edit(...)`.
* `ChatSettingsScreen` (322 → 344 в 26.x, 324 → 345 в 1.21.11): `PanelLayout`
  (`sideW = LIST_W`), `HitTest` (13 обращений), `ListSelection.clamp`,
  `UiTheme.listRowText`/`listDeleteGlyph`, все правки окон, вкладок и фильтров
  через `mgr.edit(...)`. Экран вырос: добавлены блок псевдонимов, кэш макета и
  многострочные записи — при этом решения читаются из ядра.
* `TextEditScreen` (106 → 112) и `PhysgunViewScreen` (125 → 138 в 26.x, 126 → 139
  в 1.21.11): палитра через `UiTheme`. `RenderUtil` не менялся.
* §10: прямых `.save()` в экранах было **34 на дерево**, стало **1** — отложенное
  сохранение `PhysgunViewScreen` (правка на каждый кадр перетаскивания, обоснована
  в C5); обращений `edit`/`update` — с 3 до 28. Экраны больше не пишут в поля
  состояния напрямую.
* §8: удалены 16 мёртвых псевдонимов палитры и `UiTheme.BG`/`ACCENT_GLOW`/
  `ON_DIM`. По `git show HEAD:` `BG`/`ACCENT_GLOW`/`C_MUTED`/`C_ON_DIM` не
  использовались ещё до рефакторинга, а `C_ON`/`C_OFF` умерли, когда правило
  состояния тумблера переехало в `UiTheme.trackFill`/`trackBorder`/`knobFill`.
  Сканер `tools/audit/dead_code.py` даёт ровно те же 6 (26.x) и 7 (1.21.11)
  результатов по методам без вызовов, что и на HEAD: это `init()` (вызывает игра) и
  `applyValue` (method reference) — новых мёртвых методов нет.
* Новый постоянный инструмент: `tools/audit/ui_pair_delta.py` — честный cross-tree
  overlap по семи парам `client/gui` плюс одна копия `core/ui` + `core/render`,
  HEAD против рабочего дерева. Вторая проверка — `tools/audit/dead_code.py`
  (инлайновые hex, мёртвые псевдонимы палитры, необращённые константы `UiTheme`,
  методы без вызовов, прямой `.save()` и обращения к синглетам в экранах).

**Осознанные отклонения**

* Общего GUI-фреймворка нет, как и требует §11: виджеты (`ModernButton`,
  `ModernToggle`, `NavButton`), отрисовка и вызовы API экрана остаются по копии на
  версию. `CoreDependencyTest` не пустил бы `DrawContext`/`GuiGraphicsExtractor` в
  ядро, поэтому в `core` уехали только числа, тексты и решения; замер текста —
  версионный (1.21.11: `wrapLines(...).size() * font.fontHeight`, 26.x:
  `wordWrapHeight`), а формула высоты — общая.
* Два места, где копии вели себя по-разному, сведены к одному правилу — это
  изменение поведения 26.x, а не косметика (§13 требует назвать явно):
  * верхняя граница прокрутки вкладки «Оптимизации» в 26.x была
    `Math.max(0, 9999)`, то есть колесо уводило список за конец содержимого;
    теперь `ScrollGeometry.clampScroll(..., optContentHeight, visibleH)` как в
    1.21.11 (проверка на HEAD: 26.x — `9999`, 1.21.11 — реальный `maxScroll`);
  * 26.x пропускал строку, только если она целиком ушла за верхнюю границу
    (`cy + h <= top`), из-за чего частично ушедшая строка дорисовывалась поверх
    шапки; принято правило 1.21.11 (`cy < top`), оно единственное не выпускает
    содержимое за границы панели. Оба зафиксированы `ScrollGeometryTest`.
* Внешний вид, позиции, размеры, анимации и формулировки не менялись (§11, §17);
  палитра перенесена строго «значение в значение», а не подобрана заново —
  `UiThemeTest.paletteValuesAreUnchanged`.

**Проверено (свежий вывод)**

* Гейт 26.x: `compileClientJava test build --offline --rerun-tasks` →
  `BUILD SUCCESSFUL in 8s`.
* Гейт 1.21: `:common:compileClientJava :mc12111:compileClientJava :common:test build
  --offline --rerun-tasks` → `BUILD SUCCESSFUL in 12s`.
* JUnit-XML обоих деревьев идентичны (`tools/audit/count_tests.py`):

```
minecraft-26:   suites=27 tests=219 failures=0 errors=0
1.21 :common:   suites=27 tests=219 failures=0 errors=0
  ui-суиты: HitTestTest 4, PanelLayoutTest 4, ScrollGeometryTest 6,
            SwitchStyleTest 7, OptimizationRowsTest 5, UiThemeTest 5  → 31
всего тестов: 438
```

  (было 21/188 на дерево после C4; +31 тест чанка, все новые)
* Характеризация **до** переноса формул (§14): `UiThemeTest` пинит значения палитры
  и формулы хелперов; `SwitchStyleTest` — прежнюю арифметику высоты строки
  (`titleH + 7` и `titleH + 2 + descH + 7`), положение ручки и её прежний
  `knobX` без клампа; `PanelLayoutTest` — прежние константы положений
  (в том числе `centeredX` ≡ `x + W / 2 - 42`); `ScrollGeometryTest` — правило
  ползунка, clamp и отсечение строк; `OptimizationRowsTest` — состав, порядок и
  реакции строк вкладки; `HitTestTest` — границы (правый край списка исключается,
  полоса превью — включает).
* Удаление `UiTheme.BG`/`ACCENT_GLOW`/`ON_DIM` сначала сломало `:compileTestJava`
  (три проверки `paletteValuesAreUnchanged`) — это был единственный сбой гейта.
  Решение: константы остаются удалёнными (мёртвый production-код, §8), из теста
  убраны и три проверки, в javadoc записано почему. Значения живых 54 констант
  по-прежнему закреплены тестом.
* Дедупликация пары (`tools/audit/ui_pair_delta.py`):

```
version-side gui lines: HEAD 3014 -> WORK 2863
duplicated (both trees) gui lines: HEAD 1158 -> WORK 1104
core/ui + core/render single-copy lines: 359

  client/gui/BatClientScreen.java     0.770 → 0.781  (overlap 458 → 407)
  client/gui/ChatFeaturesScreen.java  0.850 → 0.832  (overlap 119 → 104)
  client/gui/ChatSettingsScreen.java  0.853 → 0.863  (overlap 223 → 239)
  client/gui/TextEditScreen.java      0.616 → 0.635  (overlap  49 →  53)
  client/gui/PhysgunViewScreen.java   0.709 → 0.722  (overlap  73 →  78)
  client/gui/RenderUtil.java          0.870 → 0.870  (overlap  20 →  20)
  client/gui/QuickChatScreen.java     0.708 → 0.690  (overlap 216 → 203)
```

  Похожесть пары по четырём файлам немного **выросла** — это ожидаемый эффект
  чанка: после него две копии экрана стали дословными зеркалами одних и тех же
  правил ядра (одинаковые блоки псевдонимов, `layout()`, `rebuild()`), совпадений
  больше при меньшем общем объёме версионных строк (3014 → 2863). Абсолютное
  дублирование gui-строк упало: 1158 → 1104. `QuickChatScreen` приведён для
  полноты: с цифры C4 (0.675) он поднялся до 0.690, потому что палитра экрана
  добавила 14 нормализованных строк уже после закрытия C4. Ни одна пара не
  пересекла порог `dup_report` (0.55) в худшую сторону, категории TALLY не
  сдвинулись.
* Глобальное дублирование (`tools/audit/dup_report.py`):

```
TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8, "only-26": 6}
duplicated java lines on the minecraft-26 side: 3008   (было 3059 после C4)
total java lines on the minecraft-26 side:      3757   (было 3808)
shared core (main) java lines, one copy:        2412   (было 1982)
```

* `tools/audit/pair_diff.py`: 39 пар, 3643 строки различий (было 3754 после C4).
* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0`; `python -m unittest discover -s scripts` →
  `Ran 38 tests in 0.563s` / `OK`.
* Кодировка документации: `python tools/audit/check_doc_encoding.py` →
  `problems: 0` (все четыре файла UTF-8 без BOM, mojibake нет). В сам инструмент
  добавлены код возврата и UTF-8-вывод: раньше он падал с `UnicodeEncodeError`
  на символе `→` при запуске через pipe в cp1251-консоли.
* Структурные проверки рабочего дерева (`python tools/audit/dead_code.py`, числа
  одинаковы в обеих версиях): инлайновых `0xRRGGBB` в `client/gui` — 0 (на HEAD 93);
  `.save()` — 1; обращений к синглетам — 21; мёртвых псевдонимов палитры — 0;
  необращённых констант `UiTheme` — 0 из 54; методов без вызова — те же 6/7, что и
  на HEAD. Запрещённых импортов в ядре — 0 (`CoreDependencyTest` зелёный).
  Остальные счётчики — grep-ом по рабочему дереву (числа одинаковы в обеих
  версиях): `HitTest.` — 15; `layout().` — 39; `UiTheme.` — 81; `SwitchStyle.` — 17;
  `ScrollGeometry.` — 10; `ListSelection.` — 4; `OptimizationRows.` — 4.
  Единственное текстовое различие пар — осознанное: 26.x зовёт `rebuildWidgets()`,
  1.21.11 — `clearAndInit()`; это один вызов под разными маппингами, а не
  различие поведения.
* §12: обращений к синглетам (`BatClientConfig`/`ChatManager`/`BatChatRenderer`/
  `DiscordRPCManager.get()`) в `client/gui` — 21 на дерево; на HEAD было 21 (1.21.11)
  и 22 (26.x). Новых точек доступа не появилось: экраны остались адаптерами и
  берут состояние тем же способом; расхождение закрыто удалением мёртвого кода.
* Артефакты собраны под прежними именами: `batclient-1.0.0+mc26.3.jar` (186 записей,
  15 классов `core/ui` + `core/render`), `batclient-1.0.0+mc1.21.11.jar` (185/15),
  `batclient-common-1.0.0.jar` (178/15) — по-прежнему один плоский jar на версию.
* Накопительно (C1..C6, отслеживаемые файлы): `git diff --stat` →
  **52 файла, +1951 −4033**.

**Не проверено в игре (нужен запуск клиента, оба MC-пака)**

* Главная панель: четыре вкладки; высота строк с переносом описания (длинными
  «Пока держишь объект, колесо двигает его, а слот не меняется» и «Руки вперёд,
  как с арбалетом…»); прокрутка колесом на среднюю строку и положение ползунка;
  отсечение частично ушедшей строки сверху — в 26.x это изменённое поведение;
  тумблер с анимацией ручки; кнопка «Режим: …» и цикл «По пиксельно / Целиком /
  Построчно»; строка режима появляется и исчезает вместе с тумблером голограмм
  (состав списка меняется — `Effect.REBUILD`).
* Смена размера окна: `layout()` обязан пересчитаться, позиции шапки, футера,
  списка и ползунка — не съехать.
* «Окна и вкладки»: добавление, переименование и удаление окна, вкладки и
  фильтра; выбор строки после удаления (кламп индекса); клик по лейблу
  «◉ Принимает все сообщения» переключает режим вкладки; hover-подсветка и
  крестик удаления.
* «Фичи чата»: подпись формата времени и её цикл, «Звук: —/…», ключевое слово,
  все десять переключателей после закрытия и повторного открытия экрана.
* Редактор биндов и `/batview edit`: цвета кнопок, подсветка строки при наведении,
  затемнение фона и подписи.
* `batclient.json` и файл чата записываются без изменения значений; внешний вид
  (цвета, отступы, анимации, порядок) не изменился. Это визуальная проверка —
  компиляция и unit-тесты её не доказывают (§14).

## C7 — Оптимизации и жизненный цикл (§13)

**Изменено**

* Новые классы ядра — одна копия на обе версии:
  * `core/chat/ChatLineCache<T>` (61 непустая строка) — правило «годится ли посчитанная
    лента»: ключ `revision` вкладки + ширина текста + ширина метки времени + «оттиск»
    шрифта (`System.identityHashCode(font)`), хранение в `WeakHashMap`. Оттиск шрифта
    нужен потому, что перезагрузка ресурсов (F3+T) меняет объект шрифта, не трогая
    содержимое вкладки; без четвёртого измерения кеш оставлял бы прежний перенос.
    `ChatTab.revision` инкрементируется ровно в трёх точках (`absorb`, `add`, `clear`) —
    grep-ом по `\.messages\b` подтверждено, что других мест изменения ленты нет;
  * `core/optimization/EntityDedupPolicy` (43) — границы правила дедупликации метаданных:
    `NO_HASH`, `STATIC_THRESHOLD_TICKS = 100`, `MAX_REPEATED_PACKETS = 5`,
    `MAX_TRACKED_ENTITIES = 4096` и предикаты `standsStill`/`hashChanged`/
    `repeatedBeyondLimit`/`overCapacity`. Сами fastutil-карты остались в версии —
    `CoreDependencyTest` не пускает `it.unimi.dsi` в ядро;
  * `ChatMessage.timestamp` (ядро) — форматтер запоминается: пара «паттерн + форматтер»
    публикуется целиком через `volatile`, блокировок нет, неудачный паттерн не кешируется.
* Рендер чата (обе версии, 414 → 446 непустых строк): `buildLines` берёт строки из
  `ChatLineCache` и переносит текст только при изменении ленты, ширины или шрифта;
  `getStyleAt` мемоизирует поиск стиля под курсором (ключ — тот же источник форматирования
  + `targetX`, для 26.x с учётом `leadWidth`); добавлен `reset()`. На HEAD
  (`git show HEAD:`) `tr.split(msg.text, effW)` / `tr.wrapLines(...)` стояли внутри цикла
  по `tab.messages` — то есть выполнялись для каждого сообщения ленты на каждый кадр,
  при `ChatTab.MAX_MESSAGES = 500`.
* Новый версионный glue-класс `client/optimization/RenderCaches.java` (по копии на
  версию, 26 непустых строк) — единственная инвентарная точка сброса: `TextRenderCache`,
  `EntityMetadataDeduplicator`, кеши лучей окклюзии, `BatChatRenderer.reset()`.
  Вызывается из `JOIN` и `DISCONNECT`. Кеши лучей в этом списке значились как
  `EntityLabelRendererMixin.reset()` — в C8 они вынесены в `HologramOcclusionCaches`.
* `BatclientClient` (обе версии): из HUD-лямбды убрана покадровая запись
  `mgr.currentTick = ticks;` (§10 — рендер был источником данных для логики);
  `ChatManager.onMessage` читает счётчик HUD сам (`mc.gui.hud.getGuiTicks()` /
  `inGameHud.getTicks()`) и поле `ChatManager.currentTick` удалено;
* `EntityMetadataDeduplicator` (обе версии): решения через ядро, добавлен
  `enforceCapacity()` (самоочищение при перевале за 4096 записей), мёртвый
  `public onEntityRemoved(int)` удалён;
* `TextRenderCache` (обе версии): мёртвый `public invalidate(int)` удалён, `clear()`
  документирован как единственный путь сброса;
* `EntityLabelRendererMixin` (обе версии): добавлен `public static void reset()` —
  статические члены миксина не сливаются с целевым классом, поэтому вызов законен из
  `RenderCaches`. Окно пересчёта (`% 2` / `% 3`) сохранено как есть. Это решение
  породило цикл `client <-> mixin`, и в C8 состояние переведено в обычный класс —
  ниже в разделе C8;
* Discord (ядро, `DiscordRpcClient`): именованный поток `THREAD_NAME =
  "BatClient-Discord-RPC"`, `STOP_TIMEOUT_MS = 1000`, `awaitWorker()` с
  `awaitTermination` + `shutdownNow` + восстановлением `interrupt`, и `onPeriodicTick()`,
  который закрывает сессию, если настройку выключили без переподключения. Пакетная
  видимость `onPeriodicTick` позволяет проверять тик без ожидания 15 секунд;
* Инструменты: новый `tools/audit/resources.py` (инвентарь §13: состояние, сброс,
  горячий кадр, остановка потока, мёртвые public-методы; код возврата = число находок),
  `tools/audit/bench/FormatterBench.java`, починенный `tools/audit/dead_code.py`
  (раньше считал справочный счётчик `hex_work` проблемой и всегда возвращал 0;
  `init`/`applyValue` исключены как переопределения, вызываемые базовым классом).

**Осознанные отклонения и незакрытое**

* Wall-clock-бенчмарков клиента нет и не заявлено: §13 запрещает придумывать цифры,
  а измерить кадр Fabric-клиента в этом окружении нельзя. Все числа ниже — счётчики
  вызовов, строки и микрозамер чистой JDK-операции.
* Particle culling и кеши окклюзии голограмм не переписаны. `ParticleCullingMixin`
  состояния не хранит (проверено чтением), а `lineCache`/`wholeCache` чистятся каждые
  2 и 3 кадра — рост памяти там ограничен, двойная проба ради «точности» означала бы
  удвоение работы в горячем участке без измеримой пользы (§13).
* Лента чата намеренно не очищается на `DISCONNECT`: она ограничена `MAX_MESSAGES`, а
  исчезновение истории при выходе из мира было бы видимым изменением поведения (§17).
* Единственное сознательное изменение поведения: потолок ёмкости дедупликатора
  (`MAX_TRACKED_ENTITIES = 4096` → полный `clear()`). Хук удаления сущности не вводили —
  без запуска игры его нельзя проверить; промах стоит лишь отмены дедупликации на один
  пакет, обработчик получает корректные метаданные.
* `addedTick` теперь берётся из счётчика HUD в момент пакета, а не из последнего
  отрисованного кадра: расхождение не больше одного тика, зато рендер перестал быть
  источником данных (§10). Это осознанное расхождение, а не «полное совпадение».
* `DateTimeFormatter` кешируется ровно в одном месте — том, куда смотрит рендер каждый
  кадр. Микрозамер (`java tools/audit/bench/FormatterBench.java`, три прогона):
  `JVM: 25.0.5`, конструирование 98/100/105 нс/оп, `format` готовым форматтером
  50/51/50 нс/оп, прежний путь `ofPattern + format` 108/103/115 нс/оп. Это экономия
  ~50–100 нс на вызов, а не ускорение кадра: при ~40 видимых строках речь о
  единицах микросекундах на кадр.
* Дублирование по `dup_report` **выросло** на 46 строк (3008 → 3054): чанк добавлял
  симметричный glue (`RenderCaches` +12 как `near-dup`) и подключение кеширования в двух
  рендерах, а не перенос правил. Строк в одном экземпляре в ядре стало больше:
  2412 → 2509.
  Это честно: C7 — чанк жизненного цикла и горячего пути, а не дедупликации.

**Проверено (свежий вывод)**

* Гейт 26.x: `test --offline` → `BUILD SUCCESSFUL`, `build --offline` →
  `BUILD SUCCESSFUL`; артефакт `batclient-1.0.0+mc26.3.jar`.
* Гейт 1.21: `compileClientJava test --offline` → `BUILD SUCCESSFUL in 6s`,
  `build --offline` → `BUILD SUCCESSFUL`; артефакты
  `batclient-1.0.0+mc1.21.11.jar`, `batclient-common-1.0.0.jar`.
* JUnit-XML обоих деревьев (`tools/audit/count_tests.py`):

```
minecraft-26:   suites=30 tests=247 failures=0 errors=0
1.21 :common:   suites=30 tests=247 failures=0 errors=0
  новые сьюты чанка: ChatLineCacheTest 11, EntityDedupPolicyTest 6, ChatTimestampTest 6
  расширен: DiscordRpcClientTest 8 → 12
всего тестов: 494
```

* Характеризация **до** переноса (§14): `EntityDedupPolicyTest` сверяет каждое решение с
  дословной копией прежнего кода (`LegacyDedup`) на детерминированном потоке из 3000
  раундов — пауза тиков 1–220, серия одинаковых пакетов 1–10, движение в 1 случае из 3,
  серия после движения 1–4; поток гарантированно доходит и до отбрасывания (`dropped > 0`),
  и до сброса при движении (`passedAfterMove > 0`). Границы закреплены отдельно:
  99/100/101 тик, 5/6 одинаковых пакетов, 4096/4097 записей, первый пакет стоящей
  сущности. `ChatLineCacheTest` (11) — попадание/промах по каждому из четырёх измерений
  ключа, в том числе `fontReloadInvalidatesEntry`. `ChatTimestampTest` (6) — вывод
  совпадает с прежним кодом на 12 паттернах (валидные, литеральные, битые, `null`),
  чередование паттернов не смешивает форматы, неудачный паттерн не оседает в кеше,
  `null`-время по-прежнему бросает NPE.
* Инвентарь §13 (`python tools/audit/resources.py`, код возврата 0, находок 0) —
  хвост свежего вывода дословно:

```
[26] горячий кадр:
        вызовов переноса текста в рендере: 1; кеш строк подключён: True
        покадровых записей в общий state в minecraft-26/.../BatclientClient.java: 0
        остановка Discord-потока на CLIENT_STOPPING: 1
[1.21] горячий кадр:
        вызовов переноса текста в рендере: 1; кеш строк подключён: True
        покадровых записей в общий state в minecraft-1.21/.../BatclientClient.java: 0
        остановка Discord-потока на CLIENT_STOPPING: 1
[core] планировщик создаётся: True; ожидания завершения потока в stop(): True
[core] конструирований DateTimeFormatter.ofPattern: ['ChatMessage.java:1'] ; в public-методе (это каждый кадр): нет
ИТОГ находок: 0
```

  Верхняя часть того же вывода перечисляет 11 держателей состояния; для всех четырёх
  версионных кеширующих классов — `HEAD n -> WORK n` полей-коллекций, `clear/reset
  объявлен: True`, `вызовов снаружи: 2` (по одному на дерево через `RenderCaches`),
  `public-методов без единого вызова: 0`. У `BeamTable` — `HEAD 0 -> WORK 2` поля и
  2 вызова сброса, у `ScrollLock` — 4 вызова, у `ChatTab` — 1 вызов через `ChatState`.
  Первый прогон инструмента на дереве до правок C7 дал 16 находок = 2 дерева × 8
  (четыре кеша без сброса, рендер без кеша строк, покадровая запись в общий state,
  два мёртвых public-метода). Дословно тот вывод не воспроизводится: он относился к
  дереву до правок, а две проверки (`awaitTermination`, форматтер в public-методе)
  добавлены в инструмент уже по ходу чанка и поймали по одной реальной проблеме.
* Состояние на HEAD по каждой проверке — из `git show HEAD:` и `git grep HEAD` (это
  воспроизводится заново):

```
HEAD:.../client/BatclientClient.java:68:                    mgr.currentTick = ticks;
HEAD:.../client/chat/ChatManager.java:70:    public int currentTick = 0;
HEAD:.../client/chat/ChatManager.java:122:        ChatMessage msg = new ChatMessage(message, currentTick);
HEAD:.../client/optimization/TextRenderCache.java:33:    public void invalidate(int entityId) { cache.remove(entityId); }
HEAD:.../client/optimization/EntityMetadataDeduplicator.java:60:    public void onEntityRemoved(int entityId) {
HEAD:.../client/chat/BatChatRenderer.java:324:            List<FormattedCharSequence> wrapped = tr.split(msg.text, effW);
HEAD:.../client/discord/DiscordRPCManager.java:68:        scheduler = Executors.newScheduledThreadPool(2, r -> {
HEAD:.../client/discord/DiscordRPCManager.java:88:            scheduler.shutdown();
```

  `git grep -n awaitTermination HEAD` — пусто (ни в одной версии). `git grep -n
  "TextRenderCache\.|EntityMetadataDeduplicator\.|BatChatRenderer\.get()\." HEAD` —
  только `getCached`/`put`/`shouldSkip`/`onEntityMoved`/`render*`/`handle*`, ни одного
  `clear()`/`reset()`: на HEAD кеши переживали выход из мира. `invalidate` и
  `onEntityRemoved` встречаются в репозитории только как объявления — мёртвый код (§8).
  Разметка ленты на HEAD переносила текст внутри цикла по сообщениям (строка 324),
  `ChatLineCache` на HEAD не существовал.
* Первая попытка гейта дала две падавшие проверки, и обе оказались честными находками:
  `DiscordRpcClientTest.periodicTickClosesSessionWhenSettingTurnedOff` считал
  `SET_ACTIVITY` до того, как рабочий поток успевал его отправить (гонка в тесте —
  заменили на `await(...)` с русским сообщением), а `EntityDedupPolicyTest` на равномерно
  случайном потоке за 20 000 шагов ни разу не собирал 100 неподвижных тиков плюс 6
  одинаковых пакетов, то есть не проверял отбрасывание (поток переписан структурно).
* Дедупликация и пара деревьев: `dup_report` →
  `TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8, "only-26": 6,
  "near-dup": 1}`; дублирующихся строк 3054 (было 3008), всего на стороне 26.x 3803
  (было 3757), строк ядра в единственном экземпляре 2509 (было 2412). Новая строка
  TALLY `near-dup: 1` — это `RenderCaches.java`. `pair_diff.py`: 40 пар, 3685 строк
  различий (было 39 пар / 3643).
* `python tools/audit/dead_code.py` → `ИТОГ мёртвых находок: 0`, код возврата 0;
  `0xRRGGBB` в `client/gui` по-прежнему 0 (на HEAD 93), `.save()` 1, обращений к
  синглетам 21.
* Релизный контракт: `python scripts/release.py preflight` →
  `Validated version/changelog: 1.0.0`; `python -m unittest discover -s scripts` →
  `Ran 38 tests in 1.081s` / `OK`.
* Кодировка документации: `python tools/audit/check_doc_encoding.py` → `problems: 0`.
* Артефакты: `batclient-1.0.0+mc26.3.jar` — 193 записи, 141 класс, 74 класса ядра;
  `batclient-1.0.0+mc1.21.11.jar` — 192/140/74; `batclient-common-1.0.0.jar` —
  185/136/74. Классы чанка внутри jar: `ChatLineCache`, `ChatLineCache$Key`,
  `ChatLineCache$Cached`, `EntityDedupPolicy` — по одному экземпляру на сборку.
* Накопительно (C1..C7, отслеживаемые git-ом файлы): `git diff --stat` →
  **60 файлов, +2159 −4082**.
* Сырые выводы всех прогонов (`resources`, `dead_code`, `dup_report`, `pair_diff`,
  `count_tests`, `check_doc_encoding`, `release.py preflight`, `unittest`, замер
  форматтера и `git grep HEAD`) сохранены в `build/audit/c7-evidence/` — каталог
  игнорируется git-ом и пересоздаётся повторным запуском инструментов.

**Не проверено в игре (нужен запуск клиента, оба MC-пака)**

* Лента чата после правки окна, после прихода нового сообщения, после стакания
  повторяющегося сообщения и после F3+T: перенос обязан пересчитываться, а не
  оставаться прежним; прокрутка и подсветка упоминания — без изменений.
* Наведение курсора на сообщение в режиме подробностей: стиль под курсором
  соответствует прежнему (мемоизация может его вернуть, а не пересчитать).
* Выход из мира и вход на другой сервер: имена над стойками не должны получать прежний
  ответ проверки перекрытия, метки времени и дедупликация — не тащить записи из
  прежнего мира.
* Долгая сессия на сервере со множеством стойлок (больше 4096 сущностей за жизнь мира):
  дедупликация сбрасывается потолком, лагов и утечки памяти быть не должно — это
  единственное место, где поведение изменилось намеренно.
* Выключение клиента с выключенным и с включённым Discord RPC: фрейм CLOSE успевает
  уйти, фоновый поток не переживает `CLIENT_STOPPING`; выключение настройки в меню
  закрывает сессию не позже следующего периода (15 с), не дожидаясь переподключения.
* Fade-анимация новых сообщений: сдвиг не заметен глазу (≤1 тик), сообщения не
  «перепрыгивают».
* `batclient.json` и файл чата записываются без изменения значений. Компиляция и
  unit-тесты этого не доказывают (§14).

## C8 — Валидация: граф зависимостей и контракты (§16, §18)

**Изменено**

* Новый постоянный инструмент `tools/audit/core_deps.py` (143 непустые строки): строит
  граф узлов по явным `import` **и** ссылкам полным именем (комментарии и собственная
  строка `package` глушатся, чтобы упоминание в javadoc не становилось зависимостью),
  считает сильные компоненты Тарьяном и печатает файлы, породившие каждое ребро цикла.
  Графов четыре: ядро, `minecraft-26`, `minecraft-1.21/common`, `minecraft-1.21/mc12111`.
  Код возврата — число циклов;
* `client/optimization/HologramOcclusionCaches.java` (новый, по копии на версию, 57
  непустых строк): `Slot` — пара «fastutil-карта + номер кадра» с `beginFrame`/`get`/`put`;
  два экземпляра — `LABEL` (пересчёт `% 2`) и `NEARBY` (пересчёт `% 3`); единственная
  точка сброса — `reset()`;
* `EntityLabelRendererMixin` (обе версии): из mixin-класса убраны `lineCache`,
  `wholeCache`, `lineCacheFrame`, `wholeCacheFrame` и `public static reset()` — миксин
  снова только инъекции (26.x: 105 → 97 непустых строк; 1.21: 89, на HEAD было 86);
* `RenderCaches` (обе версии): импорт пакета `mixin` убран, сброс кеширования лучей идёт
  через `HologramOcclusionCaches.reset()`;
* `tools/audit/resources.py`: держателем состояния §13 вместо mixin-класса числится
  `client/optimization/HologramOcclusionCaches.java` (по копии на дерево).

**Почему это правка архитектуры, а не перекладывание файлов (§17)**

Mixin-класс владел глобальным изменяемым состоянием, и клиентский слой был вынужден
зависеть от пакета инъекций — машина это видит как цикл `client <-> mixin`. После
правки: граф ацикличен, у кешированного состояния есть обычный тестируемый владелец с
одной точкой сброса, а mixin перестал быть местом хранения. Поведение не изменилось:
тот же ключ, тот же интервал пересчёта, то же самообнуление при смене кадра.

**Осознанные расхождения и ограничения**

* `Slot.get` возвращает `Boolean` (`null` = значения нет) вместо прежней пары
  `containsKey` + `get`: число проб то же, боксинг `boolean` идёт через
  `Boolean.valueOf`, а он не аллоцирует (кэш `TRUE`/`FALSE`);
* `UNSET = Integer.MIN_VALUE` вместо прежних `-1` и `0`: на первом обращении кеш пуст в
  обоих случаях, поэтому сброс пустой карты — тот же сброс;
* дублирование выросло на 28 строк (новый файл симметричен обеим версиям и отличается
  только меткой версии в javadoc). В ядро его перенести нельзя: `CoreDependencyTest` не
  пускает `it.unimi.dsi`, а примитивная карта нужна в горячем кадре;
* интерфейсы-аксессоры (`*Accessor`) считаются отдельным узлом `accessor`: они ничего
  не внедряют и на клиентский слой не ссылаются, так что цикл через них был бы ложным.
  Аксессор, который начнёт импортировать `client`, упадёт обратно в узел `mixin` и
  цикл покажет;
* проверка текстовая: рефлексия и динамически собранные имена классов в граф не попадут.

**Проверено (свежий вывод)**

* Эволюция самого замера — честно по трём прогонам: (1) только явные импорты, один узел
  на пакет → `ИТОГ циклов: 2` («`ЦИКЛ: client <-> mc263 <-> mixin`» в 26.x и
  «`ЦИКЛ: client <-> mixin`» в 1.21); (2) добавлены полные имена, аксессоры ещё не
  разделены → `ИТОГ циклов: 3`, и все три цикла шли через `accessor -> mixin`, то есть
  из ложного `package`-ребра; (3) после правки графа и переноса состояния:

```
[core] узлов: 7; рёбер: 6; аксессоров: 0 нет
    chat -> config  (1 файлов)
    config -> render  (1 файлов)
    discord -> ui  (1 файлов)
    physgun -> config  (2 файлов)
    quickchat -> config  (2 файлов)
    ui -> config  (1 файлов)
    циклов между узлами нет
[26] узлов: 5; рёбер: 6; аксессоров: 2 ['ScreenAccessor', 'ScreenClickAccessor']
    client -> core  (19 файлов)
    mc263 -> accessor  (1 файлов)
    mc263 -> client  (2 файлов)
    mixin -> client  (18 файлов)
    mixin -> core  (3 файлов)
    mixin -> mc263  (1 файлов)
    циклов между узлами нет
[1.21] узлов: 4; рёбер: 4; аксессоров: 2 ['GameRendererFovAccessor', 'ScreenAccessor']
    client -> accessor  (1 файлов)
    client -> core  (18 файлов)
    mixin -> client  (16 файлов)
    mixin -> core  (3 файлов)
    циклов между узлами нет
[1.21 :mc12111] узлов: 4; рёбер: 4; аксессоров: 1 ['ScreenClickAccessor']
    mc12111 -> accessor  (1 файлов)
    mc12111 -> client  (2 файлов)
    mixin -> client  (1 файлов)
    mixin -> mc12111  (1 файлов)
    циклов между узлами нет

ИТОГ циклов: 0
```

* Гейт чанка: `minecraft-26> .\gradlew.bat compileClientJava test --offline` →
  `BUILD SUCCESSFUL in 4s` (6 задач: 2 выполнено); `minecraft-1.21>` то же →
  `BUILD SUCCESSFUL in 5s` (10: 3 выполнено); `build` в обоих → `BUILD SUCCESSFUL
  in 1s` / `BUILD SUCCESSFUL in 3s`;
* Тесты: `minecraft-26: suites=30 tests=247 failures=0 errors=0`,
  `1.21 :common: suites=30 tests=247 failures=0 errors=0`, `всего тестов: 494`;
  `CoreDependencyTest tests= 3 failures=0 errors=0` в обеих сборках (новых запрещённых
  импортов в ядре нет — `HologramOcclusionCaches` остался в версии);
* `python tools/audit/resources.py` → `ИТОГ находок: 0`; для нового владельца
  состояния: `полей-коллекций: HEAD 0 -> WORK 1 ['values']; clear/reset объявлен: True;
  вызовов снаружи: 2 -> сбрасывается` и `public-методов без единого вызова: 0 []`;
* `python tools/audit/dead_code.py` → `ИТОГ мёртвых находок: 0`, `0xRRGGBB: HEAD 93 ->
  WORK 0` в обеих версиях;
* Дедупликация: `TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8,
  "only-26": 6, "near-dup": 2}`; дублирующихся строк **3082** (было 3054), всего на
  стороне 26.x **3831** (было 3803), строк ядра в единственном экземпляре **2509**
  (без изменений) — прирост ровно из-за копии `HologramOcclusionCaches`;
* Контракты (сверочный скрипт `build/audit/c8-evidence/compat_head.py`, вывод —
  `compat_head.out`): HEAD `minecraft-26/…/BatClientConfig.java` — 29 публичных полей,
  HEAD `minecraft-1.21/…` — 28, `core/…/ClientSettings.java` — 28; «ключей, пропавших из
  batclient.json: [`bindsMigrated26`]» (осознанно ещё в C2: ключ живёт в адаптере 26.x),
  «новых ключей: нет»; числа протокола Physgun на HEAD в обеих версиях —
  `[-1, 1, 2, 3, 4, 5, 10, 11, 12]`, что ровно константы `PhysgunWire`
  (`S2C 1..4`, `C2S 1/-1/10/11`, длины `1/5/12`); канал `batmine:physgun` —
  `HEAD=True WORK=True` в обеих сборках; `ITEM_TAG` в ядре — `True`;
* Релизные файлы не тронуты: `git diff --name-only HEAD -- "*resources*"` — пусто
  (значит `fabric.mod.json`, оба `*.mixins.json`, lang-файлы и иконки без изменений),
  `git diff --stat HEAD -- "*fabric.mod.json"` — пусто; `python scripts/release.py
  preflight` → `Validated version/changelog: 1.0.0`; `python -m unittest discover -s
  scripts` → `Ran 38 tests in 5.847s` / `OK`;
* Артефакты: `batclient-1.0.0+mc26.3.jar` — 341463 байт, 195 записей;
  `batclient-1.0.0+mc1.21.11.jar` — 337127, 194; `batclient-common-1.0.0.jar` — 343548,
  187; `HologramOcclusionCaches.class` и `HologramOcclusionCaches$Slot.class` есть в
  обеих сборках по одному разу;
* Накопительно (отслеживаемые git-ом файлы): `git diff --shortstat HEAD` →
  **60 файлов, +2165 −4110**;
* Сырые выводы — `build/audit/c8-evidence/` (`core_deps.out`, `resources.out`,
  `dead_code.out`, `dup_report.out`, `count_tests.out`, `compat_head.out`,
  `preflight.out`, `unittest.out`, `docenc.out`).

**Не проверено в игре**

* Всё из списка C7 остаётся в силе. Добавляется: после выхода из мира кеш лучей
  обязан быть пуст (`HologramOcclusionCaches.reset()` вызывается из `RenderCaches`, а
  тот — из `JOIN`/`DISCONNECT`), и интервалы `% 2` / `% 3` на глаз не изменились —
  это проверяется только прогоком клиента.

**Документация (§16) — что добавлено и что исправлено в самих документах**

* Новый корневой `AGENTS.md` (10 разделов): слои и направление `mixin → client →
  core`, правила добавления функции (правило — в ядро, адаптер тонкий, тест до
  использования), чек-лист новой версии Minecraft с обязательной проводкой
  `srcDir('../core/src/main/java')` и `systemProperty 'batclient.core.srcDir'`,
  запрет состояния в mixin-классах и в новых глобальных реестрах, гейт из раздела 7,
  таблица инструментов против возврата дублирования и запрет выдуманных замеров;
* `TARGET_ARCHITECTURE.md` §3 переписан по фактическим именам классов: в Phase 0 это
  был набросок, и часть имён не совпала с реализацией (`ChatModel` → `ChatState`,
  `DiscordIpcCodec` → `DiscordFrame`, `StripGeometry` → `BeamStrip`/`StripPool`, и
  т. д.). Пакета `platform/` и класса `ConfigMigrations` в коде нет — это записано
  отдельным примечанием вместо того, чтобы оставить документ утверждающим
  несуществующее. То же уточнение в §4 (строка Config) и в `VALIDATION_REPORT.md`
  раздел 7;
* Проверка: `python tools/audit/check_doc_encoding.py` → семь файлов (пять документов
  + `AGENTS.md` + `README.md`), `problems: 0`, строк `MISSING` нет; код возврата 0.

---

## C9 — Build-инфраструктура: единый запуск обеих сборок и гейт в CI (§18)

**Изменено**

* `tools/build.py` (новый, 199 непустых строк, только стандартная библиотека) — точка
  входа `buildAll` / `testAll` / `cleanAll` / `architectureCheck` / `jarsCheck` /
  `reports` / `gate` / `list`. Каждый таргет вызывается **своим** штатным wrapper'ом
  (`minecraft-1.21/gradlew.bat :mc12111:build :mc12111:writeReleaseMetadata`,
  `minecraft-26/gradlew.bat build writeReleaseMetadata`), всегда с `--console=plain`,
  прочие аргументы Gradle пробрасываются через `--gradle-arg`. Код возврата — число
  неудавшихся шагов;
* `tools/audit/jar_check.py` (новый, 151 непустая строка) — проверка **артефактов**, а не
  исходников: нет вложенных jar и дублей записей, каждый верхний тип `core/` присутствует
  в jar, класс ядра не дублируется под другим FQCN, множества классов ядра двух сборок
  совпадают. Код возврата = число находок;
* `tools/audit/check_doc_encoding.py`: отсутствующий документ теперь тоже находка
  (`bad += 1`), раньше `MISSING` печатался, но не влиял на код возврата — то есть удалённый
  `AGENTS.md` не ронял бы CI;
* `dead_code.py`, `count_tests.py`: добавлен `sys.stdout.reconfigure(encoding="utf-8")` —
  без него вывод на Windows-консоли уходил в cp866 и не читался из файлов-доказательств;
* `core/src/test/java/com/wairesd/batmine/batclient/core/discord/DiscordRpcClientTest.java`:
  добавлен `awaitSession()` вместо «ждать только рамку HANDSHAKE» в четырёх проверках. Это
  единственный `.java`-файл, которого коснулся чанк, и он тестовый — правка найдена самим
  новым гейтом, детали в разделе «Находка гейта» ниже;
* `minecraft-26/settings.gradle`: guard по JVM (`Runtime.version().feature() < 25` →
  `GradleException` до разрешения плагинов) — текстом, где печатается **путь JVM демона**, а
  не только `JAVA_HOME` из окружения;
* `tools/build.py`: предпроверка JVM перед каждым шагом Gradle (`jvm_home()` /
  `jvm_major()` / `check_jvm()` / `gradle_step()`), порядок выбора как у Gradle:
  `org.gradle.java.home` → `JAVA_HOME` → PATH; при несоответствии шаг проваливается **без
  вызова Gradle**;
* `.github/workflows/build.yml`: новая обязательная джоба `architecture`
  (`python tools/build.py architectureCheck`), `build` теперь `needs: [contract,
  architecture]`, в `verify-artifacts` добавлен `python tools/build.py jarsCheck
  build/release`; в фильтры путей добавлены `tools/**`, `docs/**`, `README.md`,
  `CONTRIBUTING.md`, `AGENTS.md`;
* `.github/workflows/release.yml`: та же джоба `architecture`, `build` →
  `needs: [verify-version, architecture]`, `jarsCheck` в `prepare` перед генерацией
  манифеста;
* `docs/architecture/TARGET_ARCHITECTURE.md` §8 (новый) — обоснование отказа от корневого
  Gradle со снятыми числами; README/CONTRIBUTING/AGENTS обновлены под оркестратор.

**Почему это правка архитектуры, а не «ещё один скрипт»**

До C9 архитектурные проверки существовали только как локальная привычка: их состав не был
записан ни в одном исполняемом месте, и CI про них ничего не знал — ветка могла попасть в
`main` с циклом в графе ядра или с классом ядра, продублированным в jar. После C9 состав
гейта объявлен один раз (`ARCHITECTURE_TOOLS` в `tools/build.py`), и тот же вызов стоит в
пайплайне: «локально зелёное» и «CI зелёное» перестали быть разными утверждениями. Свойство
«`core` — единственный источник общей логики» из намерения превратилось в механическую
проверку по байткоду артефакта.

**Осознанные расхождения и ограничения**

* Корневого `gradlew` нет. Composite build был собран и замерен, а не отвергнут на словах:
  `includeBuild` обеих деревьев собрался (`BUILD SUCCESSFUL in 1m 13s`, 26 задач), но
  `minecraft-1.21` при этом собирался Gradle **9.8.0** вместо запиненного **9.4.0** и на
  JVM Java 25 вместо Java 21, а два Loom (1.14.10 и 1.19.7) жили в одном процессе. Плюс
  `core` — не зависимость, а `srcDir`, так что dependency substitution не подставила бы
  ничего: корневой проект остался бы обёрткой над чужими тасками ценой третьего wrapper'а;
* `tools/build.py` намеренно не умеет ничего, кроме запуска: нет кэша, параллелизма,
  «умного» выбора таргета по diff. Это рецепт, и он прозрачен — печатает ровно те команды,
  которые можно ввести руками;
* `jarsCheck` проверяет jar, а не поведение: он доказывает однократность общей логики, а
  не её корректность (это делают 494 теста и `release.py::inspect_jar`);
* **гейт заработает в CI только после коммита**: `core/`, `docs/` и весь `tools/` сейчас
  не отслеживаются git-ом (`git status` помечает их `??`), а workflow уже ссылается на
  `tools/build.py`. Без `git add` этих путей джоба `architecture` упадёт на «no such
  file» — это ожидаемое и правильное поведение; сам коммит здесь не делался;
* дублирование Java-строк не менялось: из `src/main` / `src/client` чанк не тронут ни один
  файл, изменён только тест `DiscordRpcClientTest` (см. ниже).

**Находка гейта: флапающий тест общего ядра**

Первый же полный холодный прогон `gate --clean` упал на 1.21 — и это была не поломка
инфраструктуры, а реальный дефект теста, который тёплые прогоны скрывали:

```
> Task :common:test FAILED
DiscordRpcClientTest > disablingAfterConnectClosesSessionGracefully() FAILED
    org.opentest4j.AssertionFailedError at DiscordRpcClientTest.java:116
247 tests completed, 1 failed
  ШАГ НЕ ПРОЙДЕН: 1.21.11: build (код возврата 1)
ИТОГ неудавшихся шагов: 1
```

Механизм: тест ждал `await(transport::hasHandshake)`, но рамка HANDSHAKE уходит в транспорт
внутри `DiscordRpcClient.handshake()` — то есть **до** `connected.set(true)` в `doConnect()`.
«HANDSHAKE виден» не означает «сессия установлена». Если переключить настройку в этом
окне, `publish()` попадает в ветку «ещё не подключены» и не ставит `doDisconnect` в
очередь — фрейм CLOSE не появляется никогда, и проверка «CLOSE не отправлен при
выключении» падает через 3 с ожидания. На тёплой JVM окно перекрывалось, тест был зелёный
(в сводках C7–C8 — «247 + 247, failures=0»); на холодной сборке с нуля планировщик
успевал в него попасть.

Тот же скрытый зазор имели `publishSendsOnlyOnActualChange` (его `count >= 2` мог не
набраться), `stopClosesTransportAndSendsCloseFrame` и `stopDoesNotReturnBeforeCloseFrameIsWritten`
(без `connected` `doDisconnect` не пишет CLOSE вовсе). Исправление — на стороне теста:
`awaitSession()` ждёт и рамку, и `isConnected()`, поэтому премисса «сессия установлена»
произносится явно.

Продакшен-код не изменён сознательно: если настройку выключают ровно во время подключения,
сессия закрывается следующим периодическим тиком, что и есть задокументированный контракт
(«не позже следующего периода (15 с)», smoke-пункт 7); этот путь отдельно проверяет
`periodicTickClosesSessionWhenSettingTurnedOff`. Менять рантайм ради удобства теста —
ровно то, чего чанк делать не должен.

**Находка: сборка 26.x на Java 21 (Gradle JVM из IDE)**

Через несколько минут после зелёного гейта та же версия упала на конфигурации:
`A problem occurred configuring root project 'BatClient'` → `Could not resolve
net.fabricmc:fabric-loom:1.19.7 … requires at least JVM runtime version 25. This build uses a
Java 21 JVM`. Имя `BatClient` сбивает с толку: так называются **оба** корневых проекта
(`minecraft-1.21/settings.gradle` и `minecraft-26/settings.gradle`), а report-файл лежал в
`minecraft-26/build/` — собиралась именно она.

Причина не в окружении, а в том, кто запускает Gradle:

```
daemon-7668: javaHome=…jdk-21.0.10.7-hotspot, javaVersion=21, daemonOpts=-Xmx2G,…
             (start 16:09:38 — ровно за 8 с до problems-report.html этой сборки)
JAVA_HOME (машинный)  = C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot\
minecraft-26/gradle.properties: org.gradle.jvmargs=-Xmx2G, org.gradle.java.home — нет
~/.gradle/gradle.properties — нет; init.d/init.gradle — нет; wrapper: только distributionUrl
```

`-Xmx2G` в контексте демона — это `org.gradle.jvmargs` из `minecraft-26/gradle.properties`,
то есть демона породила именно эта сборка; при этом его JVM — 21, а `JAVA_HOME` в окружении —
25. Значит JVM выбрал **запускающий**, а не переменная окружения: на этой машине это IDE
(`.idea/misc.xml` → `project-jdk-name="temurin-21"`, а в `.idea/gradle.xml` для linked-проектов
`gradleJvm` не задан; каталог `.idea/` целиком в `.gitignore`, поэтому в репозитории править
нечего). `java { toolchain.languageVersion = 25 }` от этого не защищает: toolchain относится к
задачам компиляции, а classpath `plugins {}` резолвится на JVM демона. Локально (вне git) в
`.idea/gradle.xml` теперь задан явный `gradleJvm` для обоих linked-проектов: `temurin-21`
для `minecraft-1.21` и `#JAVA_HOME` для `minecraft-26` — Gradle run-конфигураций в проекте нет,
значит сборку запускало окно Gradle/синхронизация, которые читают именно этот файл.

Сделано два шага, чтобы случай был виден сразу:

* guard в `minecraft-26/settings.gradle` — падает до разрешения плагинов и печатает путь JVM
  демона рядом с `JAVA_HOME` из окружения. Проверено запуском с `JAVA_HOME=jdk-21`:
  `the Gradle daemon itself runs Java 21 from C:\Program Files\…jdk-21.0.10.7-hotspot
  (java.vm.version=21.0.10+7-LTS). Environment JAVA_HOME is '…'`, `rc 1`, ~1 с вместо
  нечитаемого `Could not resolve`;
* предпроверка в `tools/build.py` — `buildAll` / `testAll` / `cleanAll` сначала определяют JVM
  (`org.gradle.java.home` → `JAVA_HOME` → PATH) и не вызывают Gradle при несоответствии:
  `rc 1` за **0.28 с**, `Gradle вызывался: False`; `list` печатает найденную JVM (на JDK 25 → `25`).

Асимметрия подтверждена прогонами: `buildAll --target 1.21.11` на Java 21 → `rc 0` (её
контракт — ≥21), на Java 25 она тоже собирается; `minecraft-26` на Java 21 не конфигурируется
ни в каком варианте. CI защищён был раньше: `build-target.yml` ставит Java через `setup-java`
по матрице (21 для 1.21.11, 25 для 26.3), то есть каждая джоба получает свою JVM.

Побочный эффект самой проверки (задокументирован, потому что он воспроизводится): **в одном
дереве нельзя смешивать JVM**. Прогон 1.21 на Java 21 оставил живой демон, который держит
открытую ручку на `common/build/devlibs/batclient-common-1.0.0-dev.jar`, и следующий за ним
`buildAll --clean` на Java 25 споткнулся на удалении:

```
> Task :common:clean FAILED
Execution failed for task ':common:clean'.
> java.io.IOException: Unable to delete directory '…\minecraft-1.21\common\build'
    Failed to delete some children. This might happen because a process has files open …
    - …\common\build\devlibs\batclient-common-1.0.0-dev.jar
```

Лечится `.\gradlew.bat --stop` в затронутом дереве (выполнено в обоих деревьях, `rc 0`); после
этого `gate --clean` снова зелёный — `rc 0`, **43.7 с** (`1.21`: `BUILD SUCCESSFUL in 20s`,
20 задач; `26`: `in 20s`, 11 задач; `ИТОГ неудавшихся шагов: 0`). 43 с вместо прежних 21–23 с —
это не деградация гейта, а холодный старт демонов после `--stop` (в `VALIDATION_REPORT.md` §13
добавлено отдельным пунктом).

**Проверено (свежий вывод)**

* Полный гейт `python tools/build.py gate --clean` после правки теста — `exit 0`, два
  прогона подряд: 21.2 s и 23.1 s (второй — уже после финальной правки документов):

```
── check_doc_encoding.py …      problems: 0
── core_deps.py …               ИТОГ циклов: 0
── resources.py …               ИТОГ находок: 0
── dead_code.py …               ИТОГ мёртвых находок: 0
BUILD SUCCESSFUL in 9s          (minecraft-1.21: clean :mc12111:build :mc12111:writeReleaseMetadata, 20 задач)
BUILD SUCCESSFUL in 9s          (minecraft-26: clean build writeReleaseMetadata, 11 задач)
── jar_check.py …
исходников ядра: 47 типов верхнего уровня
batclient-1.0.0+mc26.3.jar: записей 195, классов 143, верхних классов 96, классов ядра 47
batclient-1.0.0+mc1.21.11.jar: записей 194, классов 142, верхних классов 95, классов ядра 47
сравнение множеств классов ядра (batclient-1.0.0+mc26.3.jar=47, batclient-1.0.0+mc1.21.11.jar=47)
ИТОГ находок: 0
ИТОГ неудавшихся шагов: 0
```

* Первый прогон после правки, отдельно (`buildAll --clean`): `BUILD SUCCESSFUL in 22s`
  (20 задач выполнено) для 1.21 и `BUILD SUCCESSFUL in 19s` (11 задач) для 26.x;
* Тесты в обеих чистых сборках: `minecraft-26: suites=30 tests=247 failures=0 errors=0`,
  `1.21 :common: suites=30 tests=247 failures=0 errors=0`, `всего тестов: 494`;
  `1.21 :mc12111` тестов не имеет (`:mc12111:test NO-SOURCE`) — версионных unit-тестов
  там нет и в этом чанке не появилось;
* Стабильность исправленной проверки замерена отдельно: `--tests *DiscordRpcClientTest
  --rerun-tasks` пять раз подряд в каждой версии — коды возврата `[0, 0, 0, 0, 0]` там и там
  (скрипт замера `build/audit/loop_discord.py`, каталог игнорируется git-ом);
* Независимость сборок сохранена: `buildAll --target 26.3` и
  `testAll --target 1.21.11 --dry-run` показывают и запускают только своё дерево;
  ручные `cd minecraft-26; ./gradlew build` и
  `cd minecraft-1.21; ./gradlew :mc12111:build` работают как раньше и ничем не связаны;
* **Гейт действительно падает** (проверено двумя пробами, а не «на веру»):
  (1) временный `docs/architecture/tmp-gate-probe.md` с BOM →
  `tmp-gate-probe.md utf-8 bom=True`, `problems: 1` → `ШАГ НЕ ПРОЙДЕН:
  check_doc_encoding.py (код возврата 1)` → `ИТОГ неудавшихся шагов: 1`, `exit 1`
  (проб удалён, после удаления — снова `problems: 0`);
  (2) `jarsCheck build/no-such-dir` → `НАХОДКА: нет файла: build\no-such-dir`,
  `ИТОГ находок: 1`, `exit 1`;
* Релизный контракт не тронут: имена и содержимое артефактов те же
  (`batclient-1.0.0+mc26.3.jar` — 341463 байт, `batclient-1.0.0+mc1.21.11.jar` — 337127),
  `writeReleaseMetadata` вызывается в составе `buildAll`; правка ни разу не запускала
  `publish_release.py` и не меняла `version.properties` / `CHANGELOG.md`;
* Дедупликация (для сверки с C8 — не изменилась):
  `TALLY: {"only-121": 2, "partial-dup": 31, "identical": 2, "diverged": 8, "only-26": 6,
  "near-dup": 2}`, дублирующихся строк 3082, строк ядра в единственном экземпляре 2509;
* Накопительно (отслеживаемые git-ом файлы): `git diff --shortstat HEAD` →
  **63 файла, +2273 −4114**; новые файлы `tools/build.py` и `tools/audit/jar_check.py`
  пока не в индексе;
* Сырые выводы — `build/audit/c9-evidence-*.txt` (`buildall`, `gradle`, `gate`,
  `gate-pass`, `gate-fail`, `jars-pass`, `jars-missing`, `reports`, `dup`) и
  `build/audit/final-*.txt` (`gate` — падение на флапе, `gate2`–`gate4` — зелёные прогоны
  после правки, `arch`, `jars`, `reports`, `testall`, `release`); по JVM-случаю —
  `build/audit/jvm21-26.txt` (первая версия guard'а), `jvm21-26b.txt` (текущий текст с
  путём JVM демона), `jvm21-orch.txt` (предпроверка оркестратора: Gradle не вызван),
  `jvm21-121.txt` (`buildAll --target 1.21.11` на Java 21 → `exit 0`).

**Не проверено в игре**

* Игровое поведение не менялось: из рантайм-исходников чанк не тронул ни одного файла
  (изменён только тест `DiscordRpcClientTest`), поэтому список непроверенного сценарного
  теста остаётся ровно таким, каким он закрыт в C8;
* Фактическое поведение `DiscordRpcClient` после правки не менялось — ужесточилась только
  синхронизация теста, так что пересматривать smoke-лист из C8 не нужно.

**Документация**

* `TARGET_ARCHITECTURE.md`: §8 (новый) — сравнение четырёх вариантов оркестрации с
  снятыми числами и отказ от корневого Gradle; в §7 добавлен соответствующий пункт
  «что сознательно не делается»;
* `README.md`: в «Building from source» добавлен оркестратор и объяснение, почему нет
  корневого проекта; в «Repository structure» появились `core/`, `scripts/`, `tools/`,
  `docs/architecture/`, `AGENTS.md` (до этого дерево репозитория показывало только две
  gradle-папки, что расходилось с фактом после C0–C8);
* `CONTRIBUTING.md`: в таблице макета появился `core/`; устаревшее «Changes that affect
  shared logic must be applied in both projects» заменено на правило «общее — в `core`,
  версионное — в оба дерева»; добавлены разделы про `tools/build.py` и про CI-гейт, а в
  чек-лист новой версии Minecraft — пункт про регистрацию таргета в `TARGETS` и
  `DEFAULT_PROJECTS`;
* `AGENTS.md`: §1 (строка про `tools/build.py`), §7 (гейт переписан на единый вход с
  пояснением, что в `ARCHITECTURE_TOOLS` входят только инструменты с кодом возврата
  «число находок»), §8 (строка про `jar_check.py`, `check_doc_encoding.py` теперь считает
  и отсутствующие документы), §9 (чанки C0…C9);
* Проверка: `python tools/build.py architectureCheck` → `problems: 0`,
  `ИТОГ неудавшихся шагов: 0`, `exit 0` (семь документов, все UTF-8 без BOM и mojibake).


