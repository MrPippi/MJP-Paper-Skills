<div align="center">

# MJP Skills — Minecraft Java Plugin Skills

**Agent Skills с проверенной компиляцией для разработки плагинов Minecraft Paper**

Низкоуровневый NMS с официальными названиями Mojang и чистый Paper API — для любого ИИ-инструмента для программирования, который читает `SKILL.md`

[![Paper](https://img.shields.io/badge/Paper-1.21.11%20%7C%2026.3-2ea44f)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%20%7C%2025-orange)](https://adoptium.net)
[![Skills](https://img.shields.io/badge/skills-49-blue)](https://mrpippi.github.io/MJP-Skills/docs/skills)
[![Agent Skills](https://img.shields.io/badge/format-Agent%20Skills-8a63d2)](https://agentskills.io)
[![Skills compile](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml/badge.svg)](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml)
[![License: MIT](https://img.shields.io/github/license/MrPippi/MJP-Skills)](LICENSE)

[**Документация**](https://mrpippi.github.io/MJP-Skills) · [**Каталог навыков**](https://mrpippi.github.io/MJP-Skills/docs/skills) · [**Журнал изменений**](CHANGELOG.md)

[English](README.md) · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Português (BR)](README.pt-BR.md) · Русский

</div>

---

MJP Skills даёт ИИ-инструментам для программирования проверенное руководство по плагинам Paper: актуальные названия NMS, правильные потоки и различия API между версиями. Больше всего выигрывают небольшие модели. В нашей собственной небольшой оценке Claude Haiku 5.5 прошёл 14 из 18 запусков с навыками и 7 из 18 без них; Claude Sonnet 5.6 прошёл почти всё в обоих случаях (14 из 15 с навыками, 15 из 15 без них), поэтому с моделью такого уровня используйте навыки как проверенный справочный код. Есть один случай, где выиграли и более сильные модели: на просьбу обычными словами сделать редактор наборов Claude Opus 5.6 и Sonnet 5.6 прошли 6 из 6 запусков с навыком и 0 из 6 без него, каждый раз из-за одного и того же редкого сбоя сервера, при котором игрок теряет предметы. Метод и ограничения: [`eval/`](eval/RESULTS.md).

Каждый навык — это файл `SKILL.md` с шаблоном кода, настройкой сборки, правилами работы с потоками и запасными вариантами, который агент читает перед написанием кода.

## Основные возможности

- **Проверенная компиляция**: CI при каждом изменении компилирует каждый полный шаблон под Paper **1.21.11** и **26.3**; строки, зависящие от версии, помечены прямо в коде.
- **Проверка на сервере**: навыки, поведение которых можно проверить на сервере (миры, рецепты, компоненты предметов, реестры, команды, хранилище, GUI, таблицы счёта, ИИ мобов, планировщик Folia), также запускаются на настоящем сервере Paper, при необходимости с симулированным игроком в сети или настоящей базой данных MySQL / MariaDB, а где это важно — и на Folia; сценарии лежат в [`verify/runtime/`](verify/runtime).
- **Официальные названия Mojang**: код NMS использует Paperweight userdev и названия, с которыми Minecraft поставляется без обфускации начиная с 26.1.
- **Потокобезопасность по умолчанию**: каждый навык указывает, в каком потоке выполняется каждый вызов (основной, Netty IO или асинхронный).
- **Не привязано к инструменту**: открытый формат [Agent Skills](https://agentskills.io) работает с Claude Code, OpenAI Codex, Cursor, GitHub Copilot, Gemini CLI и другими.
- **Два направления**: 16 навыков NMS для низкоуровневой работы и 33 навыков Paper API, которым нужен только `paper-api`.
- **Удобная документация**: каждый навык также опубликован на [сайте документации](https://mrpippi.github.io/MJP-Skills) на английском и традиционном китайском.

## Содержание

- [Быстрый старт](#быстрый-старт)
- [Каталог навыков](#каталог-навыков)
- [Как это работает](#как-это-работает)
- [Совместимость](#совместимость)
- [Структура репозитория](#структура-репозитория)
- [Участие в разработке](#участие-в-разработке)
- [Лицензия](#лицензия)

---

## Быстрый старт

### 1. Установите навыки

[CLI skills](https://github.com/vercel-labs/skills) устанавливает навыки прямо из этого репозитория. Вам нужен только [Node.js](https://nodejs.org) для `npx`; аккаунт и регистрация не требуются.

1. В корневой папке вашего проекта плагина выполните:

   ```bash
   npx skills add MrPippi/MJP-Skills
   ```

2. Выберите нужные навыки. CLI определяет ваши ИИ-инструменты (Claude Code, Codex, Cursor, …) и спрашивает, для каких из них установить, а также использовать ли символические ссылки (рекомендуется) или копирование.
3. Проверьте результат командой `npx skills list`.

Каждый навык включает нужные ему настройки сборки и правила работы с потоками в собственной папке `references/`, поэтому установка одного навыка отдельно работает.

| Цель | Команда |
|------|---------|
| Показать доступные навыки | `npx skills add MrPippi/MJP-Skills --list` |
| Установить один навык | `npx skills add MrPippi/MJP-Skills --skill paper-dialog-ui` |
| Установить всё для выбранных инструментов, без запросов | `npx skills add MrPippi/MJP-Skills --skill '*' -a claude-code codex -y` |
| Установить для всех ваших проектов (напр. `~/.claude/skills/`) | добавьте `-g` к любой команде `add` |
| Проверить обновления | `npx skills check` |
| Обновить установленные навыки | `npx skills update` |
| Установить опубликованную версию | `npx skills add MrPippi/MJP-Skills@v7.13.0 --skill paper-dialog-ui` |
| Удалить навык | `npx skills remove paper-dialog-ui` |

Навыки не обновляются автоматически. `npx skills check` сравнивает Git-коммит из `skills-lock.json` с последним коммитом этого репозитория (а не номер версии), поэтому любой новый коммит в `main` считается обновлением. Чтобы использовать проверенную версию, устанавливайте из тега [релиза](https://github.com/MrPippi/MJP-Skills/releases).

<details>
<summary>Ручная установка</summary>

Скопируйте `MJP-Skills/.claude/skills/` в папку, из которой ваш ИИ-инструмент загружает навыки:

| Инструмент | Типичный путь в проекте |
|------|---------------------|
| Claude Code | `.claude/skills/` |
| OpenAI Codex, Gemini CLI | `.agents/skills/` |
| Cursor | `.cursor/skills/` |
| GitHub Copilot | `.github/skills/` |

```bash
git clone https://github.com/MrPippi/MJP-Skills.git
cp -r MJP-Skills/.claude/skills .agents/skills   # adjust the target for your tool
```

</details>

> [!NOTE]
> Пути к навыкам различаются в зависимости от инструмента и версии; сверьтесь с документацией вашего инструмента. Многие инструменты также читают `.agents/skills/` как общее расположение.

**Инструмент не поддерживает Agent Skills?** Укажите в его файле инструкций (`AGENTS.md`, `.cursorrules`, `.github/copilot-instructions.md`, …) на навыки:

```markdown
Before writing Paper plugin code, find the matching skill in <skills-folder>/skills-registry.yml
(by trigger_keywords) and follow its SKILL.md, plus the files in its references/ folder.
```

### 2. Попросите то, что вам нужно

Опишите нужную функциональность обычным языком. Инструмент сопоставит ваш запрос с описанием и ключевыми словами-триггерами каждого навыка:

```text
"Отправь игроку сообщение в action bar с помощью пакета"
"Перехвати ServerboundChatPacket и отфильтруй определённые слова"
"Создай собственную сущность Zombie с уникальным ИИ преследования"
"Покажи границу мира, которую видит только этот игрок"
```

---

## Каталог навыков

49 навыков, все с проверенной компиляцией на Paper 1.21.11 и 26.3. Просматривайте их с фильтрами и полными шаблонами на [сайте документации](https://mrpippi.github.io/MJP-Skills/docs/skills); машиночитаемый индекс — [`Skills/skills-registry.yml`](Skills/skills-registry.yml).

### NMS (16 навыков, требуется Paperweight userdev)

| Категория | Навык | Что делает |
|----------|-------|--------------|
| Пакеты | [`nms-packet-sender`](Skills/nms/nms-packet-sender/SKILL.md) | Отправка пользовательских clientbound-пакетов одному игроку, группе или всем |
| Пакеты | [`nms-packet-interceptor`](Skills/nms/nms-packet-interceptor/SKILL.md) | Перехват и изменение пакетов в конвейере Netty |
| Сущности | [`nms-custom-entity`](Skills/nms/nms-custom-entity/SKILL.md) | Пользовательские сущности NMS с ИИ на основе PathfinderGoal |
| Сущности | [`nms-attribute-modifier`](Skills/nms/nms-attribute-modifier/SKILL.md) | Динамические атрибуты через AttributeMap и AttributeModifier |
| Игроки | [`nms-player-profile`](Skills/nms/nms-player-profile/SKILL.md) | Внедрение скинов через GameProfile для внешности NPC |
| Игроки | [`nms-fake-player`](Skills/nms/nms-fake-player/SKILL.md) | Фейковые игроки (боты) на базе ServerPlayer без клиента |
| Данные | [`nms-nbt-manipulation`](Skills/nms/nms-nbt-manipulation/SKILL.md) | Чтение и запись NBT через CompoundTag для предметов, сущностей и блок-сущностей |
| Данные | [`nms-data-component`](Skills/nms/nms-data-component/SKILL.md) | Компоненты предметов через DataComponentType |
| Мир | [`nms-block-entity`](Skills/nms/nms-block-entity/SKILL.md) | Пользовательские блок-сущности на основе ванильных блоков, с сохранением данных и тиками |
| Мир | [`nms-chunk-access`](Skills/nms/nms-chunk-access/SKILL.md) | Прямой доступ к блокам через LevelChunk и ChunkSection |
| Мир | [`nms-particle-effect`](Skills/nms/nms-particle-effect/SKILL.md) | Эффекты частиц через ClientboundLevelParticlesPacket |
| Отображение | [`nms-scoreboard`](Skills/nms/nms-scoreboard/SKILL.md) | Скорборды, цели и команды |
| Отображение | [`nms-boss-event`](Skills/nms/nms-boss-event/SKILL.md) | Индивидуальные боссбары для каждого игрока через ServerBossEvent |
| Интерфейс | [`nms-custom-menu`](Skills/nms/nms-custom-menu/SKILL.md) | GUI-контейнеры на основе AbstractContainerMenu |
| Мост | [`nms-reflection-bridge`](Skills/nms/nms-reflection-bridge/SKILL.md) | Доступ к NMS через рефлексию без Paperweight |
| Мост | [`nms-version-adapter`](Skills/nms/nms-version-adapter/SKILL.md) | Паттерн Adapter для поддержки NMS нескольких версий |

### Paper API (33 навыков, требуется только `paper-api`)

| Категория | Навык | Что делает |
|----------|-------|--------------|
| Интерфейс | [`paper-dialog-ui`](Skills/paper/paper-dialog-ui/SKILL.md) | Экраны Dialog API с колбэками в основном потоке |
| Интерфейс | [`paper-chest-gui`](Skills/paper/paper-chest-gui/SKILL.md) | GUI-сундуки на InventoryHolder с постраничной навигацией и защитой от кликов |
| Интерфейс | [`paper-menu-type-gui`](Skills/paper/paper-menu-type-gui/SKILL.md) | Переносные ванильные верстаки и окна торговли через MenuType |
| Данные | [`paper-sqlite-repository`](Skills/paper/paper-sqlite-repository/SKILL.md) | Репозиторий SQLite с миграциями через `user_version` и единственным потоком записи |
| Данные | [`paper-mysql-pool`](Skills/paper/paper-mysql-pool/SKILL.md) | Пул MySQL/MariaDB на HikariCP: безопасные транзакции и миграции, данные игроков между серверами |
| Данные | [`paper-config-lang`](Skills/paper/paper-config-lang/SKILL.md) | Неизменяемые объекты конфигурации, версионирование конфигурации и языковые файлы на MiniMessage |
| Данные | [`paper-datapack-bundling`](Skills/paper/paper-datapack-bundling/SKILL.md) | Датапаки внутри jar плагина, включаемые из бутстрапа |
| Данные | [`paper-item-storage`](Skills/paper/paper-item-storage/SKILL.md) | Сериализация предметов, личные хранилища и рюкзаки без потерь и дублирования |
| Данные | [`paper-temporary-inventory`](Skills/paper/paper-temporary-inventory/SKILL.md) | Временная замена инвентаря игрока (редактор наборов, снаряжение для арены) с возвратом настоящих предметов после выхода, смерти или сбоя |
| Интеграция | [`paper-service-api`](Skills/paper/paper-service-api/SKILL.md) | API между плагинами через ServicesManager |
| Интеграция | [`paper-softdepend-hook`](Skills/paper/paper-softdepend-hook/SKILL.md) | Хуки мягких зависимостей для Vault и PlaceholderAPI |
| Интеграция | [`paper-embedded-http`](Skills/paper/paper-embedded-http/SKILL.md) | Встроенный JSON HTTP API, привязанный к localhost, с ограничением частоты запросов |
| Интеграция | [`paper-discord-bridge`](Skills/paper/paper-discord-bridge/SKILL.md) | Двусторонний чат-мост с Discord только на JDK: webhook для отправки, Gateway для приёма |
| Сеть | [`paper-packetevents-filter`](Skills/paper/paper-packetevents-filter/SKILL.md) | Фильтрация пакетов через PacketEvents или ProtocolLib |
| Сеть | [`paper-client-side-effects`](Skills/paper/paper-client-side-effects/SKILL.md) | Границы мира, время, погода и скрытые игроки для отдельных игроков |
| Геймплей | [`paper-combat-tag`](Skills/paper/paper-combat-tag/SKILL.md) | Боевая метка PvP с учётом авторства урона и обработкой выхода из игры во время боя |
| Геймплей | [`paper-safe-teleport`](Skills/paper/paper-safe-teleport/SKILL.md) | Поиск безопасной точки, случайная телепортация, асинхронная телепортация и перезарядки |
| Геймплей | [`paper-economy-ledger`](Skills/paper/paper-economy-ledger/SKILL.md) | Мультивалютная книга учёта, эскроу и провайдер экономики для Vault |
| Геймплей | [`paper-registry-events`](Skills/paper/paper-registry-events/SKILL.md) | Свои зачарования и типы урона из бутстрапа, изменение ванильных записей и тегов |
| Геймплей | [`paper-data-components`](Skills/paper/paper-data-components/SKILL.md) | Компоненты предметов без NMS: еда, оружие, планирование, подсказки и ID в PDC |
| Геймплей | [`paper-custom-recipes`](Skills/paper/paper-custom-recipes/SKILL.md) | Рецепты крафта, трансмутации и зельеварения с одной синхронизацией и обработкой reload |
| Команды | [`paper-brigadier-command`](Skills/paper/paper-brigadier-command/SKILL.md) | Команды Brigadier, регистрируемые через `LifecycleEvents.COMMANDS` |
| Мир | [`paper-disposable-world`](Skills/paper/paper-disposable-world/SKILL.md) | Одноразовые миры и сброс арен |
| Мир | [`paper-world-clock`](Skills/paper/paper-world-clock/SKILL.md) | Пауза, скорость и блокировка часов для каждого мира (только 26.3) |
| Потоки | [`paper-folia-scheduler`](Skills/paper/paper-folia-scheduler/SKILL.md) | Общее планирование для Paper и Folia: планировщики региона, сущности, глобальный и асинхронный |
| Отображение | [`paper-display-entities`](Skills/paper/paper-display-entities/SKILL.md) | Голограммы и анимированные предметы на TextDisplay и ItemDisplay, всегда ровно одна копия |
| Отображение | [`paper-scoreboard`](Skills/paper/paper-scoreboard/SKILL.md) | Боковая панель для каждого игрока, префиксы имён и порядок в Tab без мерцания и NMS |
| Чат | [`paper-chat-renderer`](Skills/paper/paper-chat-renderer/SKILL.md) | Формат чата через AsyncChatEvent и ChatRenderer для каждого зрителя: каналы, игнор-листы, муты, безопасные цвета игроков |
| Сеть | [`paper-resource-pack`](Skills/paper/paper-resource-pack/SKILL.md) | Ресурспаки на этапе конфигурации, загрузка до входа игрока, обязательные паки с отключением |
| Интеграция | [`paper-proxy-messaging`](Skills/paper/paper-proxy-messaging/SKILL.md) | Сообщения плагинов BungeeCord / Velocity: перенос игроков, онлайн, список серверов, Forward |
| Геймплей | [`paper-custom-advancements`](Skills/paper/paper-custom-advancements/SKILL.md) | Свои вкладки достижений во встроенном датапаке, выдача из Java, один JSON для обеих версий |
| Геймплей | [`paper-mob-goals`](Skills/paper/paper-mob-goals/SKILL.md) | ИИ мобов через Mob Goal API: стражи и сопровождение, которые переживают перезапуск |
| Тестирование | [`paper-mockbukkit-testing`](Skills/paper/paper-mockbukkit-testing/SKILL.md) | Тесты JUnit с MockBukkit без сервера: вход игроков, команды, клики в GUI, тики, защита от незаметно пропущенных тестов |

---

## Как это работает

```text
Your request ──▶ skill description ──▶ SKILL.md ──▶ references/ ──▶ Generated code
                 (trigger keywords)     (template,     (build.gradle,
                                        inputs,        paper-plugin.yml,
                                        fallbacks)     threading, naming)
```

1. Агент сопоставляет ваш запрос с навыком по его описанию и ключевым словам-триггерам.
2. Он читает `SKILL.md` навыка (входные и выходные данные, заметки о потокобезопасности, запасной вариант) и шаблон кода: прямо в `SKILL.md` или, у длинных навыков, в `template.md` в той же папке — `SKILL.md` содержит его оглавление и указание прочитать его первым. `examples.md` описывает дополнительные сценарии.
3. Он применяет настройку сборки платформы, включённую в `references/` и сгенерированную из [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md) или [`Skills/paper-api/PLATFORM.md`](Skills/paper-api/PLATFORM.md).
4. Он следует правилам работы с потоками и именования Mojang, включённым в `references/` и сгенерированным из [`Skills/_shared/`](Skills/_shared).

Для API, не охваченных шаблонами, [краткий справочник по NMS](docs/paper-nms) описывает пакеты, сущности, конвейер Netty и мост Bukkit ↔ NMS.

---

## Совместимость

| Параметр | Поддерживается |
|------|-----------|
| Minecraft / Paper | 1.21.11 и 26.3 (шаблоны по умолчанию написаны под 26.3; отличия 1.21.11 помечены `// @1.21.11:`) (`paper-world-clock` только 26.3) |
| Spigot | Не поддерживается как цель. В каждом `SKILL.md` указано: только Paper, ядро переносимо или работает на Spigot (проверено по Spigot-API 26.3) |
| Paper dev bundle | `1.21.11-R0.1-SNAPSHOT` / `26.3.build.277-stable` |
| Java | 21 (1.21.11) / 25 (26.3) |
| Сборка | Gradle 9.7.1+ (проверено на 9.8.1), Groovy DSL |
| Paperweight userdev | `2.0.0-beta.24` (только навыки NMS; `reobfJar` не нужен) |
| Shadow (необязательно) | `com.gradleup.shadow` `9.6.1`, для многомодульных сборок (`nms-version-adapter`) |
| Мягкие зависимости | VaultAPI 1.7.1, PlaceholderAPI 2.12.3, packetevents 2.15.1, ProtocolLib 5.4.0, sqlite-jdbc 3.55.0.0 |

Канонические шаблоны `build.gradle` и `paper-plugin.yml` находятся в двух файлах `PLATFORM.md`. Обновляетесь с шаблонов 1.21.x? См. [CHANGELOG.md](CHANGELOG.md) и раздел 5 в [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md).

---

## Структура репозитория

```text
MJP-Skills/
├── .claude/skills/           # Готовая для копирования папка навыков (зеркало Skills/, кроме папок PLATFORM)
├── Skills/                   # Канонические исходники навыков
│   ├── skills-registry.yml   # Индекс всех 49 навыков (paper-nms + paper-api)
│   ├── _shared/              # Правила работы с потоками и именования, общие для всех навыков
│   ├── paper-nms/PLATFORM.md # Шаблоны build.gradle / paper-plugin.yml для NMS, таблица версий
│   ├── paper-api/PLATFORM.md # Настройка сборки Paper API, координаты мягких зависимостей
│   ├── nms/<skill-id>/       # SKILL.md + examples.md + references/ (16 навыков NMS)
│   └── paper/<skill-id>/     # SKILL.md (+ template.md для длинных шаблонов) + examples.md + references/ (33 навыков Paper API)
├── scripts/                  # синхронизация references/, извлечение шаблонов, синхронизация каталога, проверки на сервере, canary для dev bundle
├── verify/                   # Gradle-проект, компилирующий извлечённые шаблоны для каждой версии
│   └── runtime/              # Сценарии на настоящем сервере: проб-плагины и ожидаемые проверки для каждого навыка
├── eval/                     # Оценка: одни и те же задачи с навыками и без них, результаты
├── docs/paper-nms/           # Краткий справочник по API NMS
├── web/                      # Сайт документации на Next.js (статический экспорт на GitHub Pages)
├── CHANGELOG.md
└── CLAUDE.md                 # Инструкции для мейнтейнеров и ИИ-агентов, работающих в этом репозитории
```

---

## Участие в разработке

Вклад приветствуется. Чтобы добавить навык:

1. Создайте `Skills/nms/<slug>/` или `Skills/paper/<slug>/` с файлами `SKILL.md` и `examples.md` (не менее двух примеров). Держите `SKILL.md` в пределах примерно 800 строк; длинный шаблон кладите в `template.md` в той же папке.
2. Продублируйте его по тому же пути в `.claude/skills/`, затем выполните `node scripts/sync-skill-references.mjs`, чтобы сгенерировать его папку `references/` (запускайте заново при изменении `PLATFORM.md` или файла из `_shared/`).
3. Добавьте запись в оба файла `skills-registry.yml`.
4. Добавьте страницу сайта `web/data/skills/<slug>.md` и её английский текст `web/data/skills/en/<slug>.md`, а также строку в таблицы навыков восьми README, в Skills Index в `CLAUDE.md` и, для навыков Paper API, в список в `Skills/paper-api/PLATFORM.md`. Затем запустите `node scripts/sync-catalog.mjs`, чтобы обновить число навыков; `npm test` проверяет каталог с `--check`.
5. Убедитесь, что шаблоны компилируются под Paper 1.21.11 и 26.3. CI запускает это для каждого pull request, затрагивающего `Skills/`; чтобы запустить локально (JDK 25 для 26.3, JDK 21 для 1.21.11):

   ```bash
   node scripts/extract-skill-java.mjs 26.3
   cd verify && ./gradlew compileSkills -Pmc=26.3
   ./gradlew testSkills -Pmc=26.3   # запускает тесты JUnit навыков, использующих MockBukkit
   ```

6. Необязательно: если поведение можно проверить на сервере без настоящего игрового клиента (доступен симулированный игрок в сети), добавьте сценарий в `verify/runtime/` (см. `CLAUDE.md`). CI запускает его на настоящем сервере Paper или на Folia, если этого требует сценарий. Локально (это означает принятие EULA Minecraft):

   ```bash
   cd verify && ./gradlew buildRuntimePlugins -Pmc=26.3 && cd ..
   node scripts/runtime-check.mjs 26.3 --accept-eula
   ```

[`CLAUDE.md`](CLAUDE.md) описывает полный процесс и инварианты репозитория. Чтобы работать над сайтом документации:

```bash
cd web
npm ci
npx tsc --noEmit   # type check
npm test           # tests (node:test + tsx)
npm run build      # static export to web/out/
```

CI запускает те же проверки для каждого pull request. Стек и скрипты сайта описаны в [`web/README.md`](web/README.md).

---

## Лицензия

[MIT](LICENSE) © MrPippi

Не является официальным продуктом Minecraft. Не одобрено Mojang или Microsoft и не связано с ними.
