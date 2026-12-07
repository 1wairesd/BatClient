# BatClient

Клиентский Fabric-мод для серверов экосистемы BatMine.

Добавляет кастомный чат с вкладками и окнами, оптимизации рендеринга голограмм и частиц, луч физгана (совместно с серверным плагином BatPhysgun), быстрые команды, Discord RPC и настройки viewmodel.

---

## Поддерживаемые версии Minecraft

| Директория        | Minecraft        | Java | Загрузчик        |
|-------------------|------------------|------|------------------|
| `minecraft-1.21/` | 1.21.10, 1.21.11 | 21   | Fabric Loader ≥ 0.19.2 |
| `minecraft-26/`   | 26.3             | 25   | Fabric Loader ≥ 0.20.1 |

---

## Установка

1. Установи [Fabric Loader](https://fabricmc.net/use/installer/) для своей версии Minecraft.
2. Скачай [Fabric API](https://modrinth.com/mod/fabric-api) для своей версии.
3. Скачай JAR BatClient из [Releases](../../releases) и положи в папку `mods/`.

---

## Сборка из исходников

### Minecraft 1.21.10 / 1.21.11

Требуется **Java 21+**.

```bash
cd minecraft-1.21
./gradlew :mc12110:build   # Minecraft 1.21.10
./gradlew :mc12111:build   # Minecraft 1.21.11
```

Готовые JAR — в `minecraft-1.21/mc12110/build/libs/` и `minecraft-1.21/mc12111/build/libs/`.

### Minecraft 26.3

Требуется **Java 25+**.

```bash
cd minecraft-26
./gradlew build
```

Готовый JAR — в `minecraft-26/build/libs/`.

---

## Структура репозитория

```
BatClient/
├── minecraft-1.21/     # Gradle multi-project: common + mc12110 + mc12111
│   ├── common/         # весь общий код (Yarn-маппинги, MC 1.21.10)
│   ├── mc12110/        # артефакт для MC 1.21.10
│   └── mc12111/        # артефакт для MC 1.21.11 (версионные миксины)
├── minecraft-26/       # Одномодульный проект (Mojang names, MC 26.3)
├── .github/workflows/  # CI: сборка и выпуск релизов
├── version.properties  # единый источник версии продукта
├── CHANGELOG.md
└── CONTRIBUTING.md
```

---

## Совместимость с BatMine

BatClient работает на любом сервере как набор клиентских оптимизаций.  
Функции физгана (луч, блокировка колёсика) требуют серверного плагина **BatPhysgun** из экосистемы BatMine.

---

## Лицензия

Лицензия определяется отдельно перед публичным релизом.  
Текущие исходники предназначены для внутреннего использования.
