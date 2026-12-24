<div align="center">

# MJP Skills — Minecraft Java Plugin Skills

**Agent Skills verificados por compilación para el desarrollo de plugins de Minecraft Paper**

NMS de bajo nivel con los nombres oficiales de Mojang y Paper API puro, para cualquier herramienta de programación con IA que lea `SKILL.md`

[![Paper](https://img.shields.io/badge/Paper-1.21.11%20%7C%2026.3-2ea44f)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%20%7C%2025-orange)](https://adoptium.net)
[![Skills](https://img.shields.io/badge/skills-49-blue)](https://mrpippi.github.io/MJP-Skills/docs/skills)
[![Agent Skills](https://img.shields.io/badge/format-Agent%20Skills-8a63d2)](https://agentskills.io)
[![Skills compile](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml/badge.svg)](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml)
[![License: MIT](https://img.shields.io/github/license/MrPippi/MJP-Skills)](LICENSE)

[**Documentación**](https://mrpippi.github.io/MJP-Skills) · [**Catálogo de skills**](https://mrpippi.github.io/MJP-Skills/docs/skills) · [**Registro de cambios**](CHANGELOG.md)

[English](README.md) · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · Español · [Português (BR)](README.pt-BR.md) · [Русский](README.ru.md)

</div>

---

MJP Skills da a las herramientas de programación con IA una guía contrastada para plugins de Paper: nombres de NMS actuales, los hilos correctos y las diferencias de API entre versiones. Los modelos más pequeños son los que más ganan. En nuestra propia evaluación, de tamaño reducido, Claude Haiku 5.5 superó 14 de 18 ejecuciones con los skills y 7 de 18 sin ellos; Claude Sonnet 5.6 superó casi todo en ambos casos (14 de 15 con ellos, 15 de 15 sin ellos), así que con un modelo de ese nivel conviene usar los skills como código de referencia comprobado. Hay un caso en el que también ganaron los modelos más potentes: al pedir un editor de kits con palabras corrientes, Claude Opus 5.6 y Sonnet 5.6 superaron 6 de 6 ejecuciones con el skill y 0 de 6 sin él, siempre por la misma caída poco frecuente del servidor que hace perder los ítems del jugador. Método y límites: [`eval/`](eval/RESULTS.md).

Cada skill es un `SKILL.md` con una plantilla de código, la configuración de compilación, las reglas de hilos y las alternativas de respaldo que el agente lee antes de escribir código.

## Aspectos destacados

- **Verificado por compilación**: la CI compila cada plantilla completa contra Paper **1.21.11** y **26.3** en cada cambio; las líneas específicas de una versión están marcadas en el propio código.
- **Verificado en servidor**: los skills cuyo comportamiento se puede comprobar en un servidor (mundos, recetas, componentes de objetos, registros, comandos, almacenamiento, GUI, marcadores, IA de mobs, el planificador de Folia) también se ejecutan en un servidor Paper real, con un jugador conectado simulado o una base de datos MySQL / MariaDB real cuando hace falta, y en Folia cuando importa; los escenarios están en [`verify/runtime/`](verify/runtime).
- **Nombres oficiales de Mojang**: el código NMS usa Paperweight userdev y los nombres que Minecraft distribuye sin ofuscar desde la 26.1.
- **Seguro entre hilos por diseño**: cada skill indica en qué hilo se ejecuta cada llamada (principal, Netty IO o asíncrono).
- **Independiente de la herramienta**: el formato abierto [Agent Skills](https://agentskills.io) funciona con Claude Code, OpenAI Codex, Cursor, GitHub Copilot, Gemini CLI y más.
- **Dos vertientes**: 16 skills de NMS para trabajo de bajo nivel y 33 skills de Paper API que solo necesitan `paper-api`.
- **Documentación legible**: cada skill también se publica en el [sitio de documentación](https://mrpippi.github.io/MJP-Skills), en inglés y chino tradicional.

## Contenido

- [Inicio rápido](#inicio-rápido)
- [Catálogo de skills](#catálogo-de-skills)
- [Cómo funciona](#cómo-funciona)
- [Compatibilidad](#compatibilidad)
- [Estructura del repositorio](#estructura-del-repositorio)
- [Contribuir](#contribuir)
- [Licencia](#licencia)

---

## Inicio rápido

### 1. Instalar los skills

La [CLI de skills](https://github.com/vercel-labs/skills) instala directamente desde este repositorio. Solo necesitas [Node.js](https://nodejs.org) para `npx`; no hace falta cuenta ni registro.

1. En la carpeta raíz de tu proyecto de plugin, ejecuta:

   ```bash
   npx skills add MrPippi/MJP-Skills
   ```

2. Elige los skills que quieras. La CLI detecta tus herramientas de IA (Claude Code, Codex, Cursor, …) y te pregunta para cuáles instalar, y si usar enlaces simbólicos (recomendado) o copiar.
3. Confirma el resultado con `npx skills list`.

Cada skill incluye la configuración de compilación y las reglas de hilos que necesita en su propia carpeta `references/`, así que instalar un único skill por sí solo funciona.

| Objetivo | Comando |
|------|---------|
| Listar los skills disponibles | `npx skills add MrPippi/MJP-Skills --list` |
| Instalar un skill | `npx skills add MrPippi/MJP-Skills --skill paper-dialog-ui` |
| Instalar todo para herramientas concretas, sin preguntas | `npx skills add MrPippi/MJP-Skills --skill '*' -a claude-code codex -y` |
| Instalar para todos tus proyectos (p. ej. `~/.claude/skills/`) | añade `-g` a cualquier comando `add` |
| Buscar actualizaciones | `npx skills check` |
| Actualizar los skills instalados | `npx skills update` |
| Instalar una versión publicada | `npx skills add MrPippi/MJP-Skills@v7.12.1 --skill paper-dialog-ui` |
| Eliminar un skill | `npx skills remove paper-dialog-ui` |

Las actualizaciones no son automáticas. `npx skills check` compara el commit de Git guardado en `skills-lock.json` con el último commit de este repositorio (no el número de versión), así que cualquier commit nuevo en `main` aparece como actualización. Para usar una versión probada, instala desde la etiqueta de una [release](https://github.com/MrPippi/MJP-Skills/releases).

<details>
<summary>Instalación manual</summary>

Copia `MJP-Skills/.claude/skills/` en la carpeta desde la que tu herramienta de IA carga los skills:

| Herramienta | Ruta de proyecto habitual |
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
> Las rutas de los skills varían entre herramientas y versiones; consulta la documentación de tu herramienta. Muchas también leen `.agents/skills/` como ubicación compartida.

**¿Tu herramienta no admite Agent Skills?** Apunta su archivo de instrucciones (`AGENTS.md`, `.cursorrules`, `.github/copilot-instructions.md`, …) hacia los skills:

```markdown
Before writing Paper plugin code, find the matching skill in <skills-folder>/skills-registry.yml
(by trigger_keywords) and follow its SKILL.md, plus the files in its references/ folder.
```

### 2. Pide lo que necesitas

Describe la funcionalidad con lenguaje natural. La herramienta compara tu petición con la descripción y las palabras clave de activación de cada skill:

```text
"Envía un mensaje en la action bar a un jugador mediante un paquete"
"Intercepta ServerboundChatPacket y filtra ciertas palabras"
"Crea una entidad Zombie personalizada con su propia IA de persecución"
"Muestra un borde del mundo que solo vea este jugador"
```

---

## Catálogo de skills

49 skills, todos verificados por compilación con Paper 1.21.11 y 26.3. Explóralos con filtros y plantillas completas en el [sitio de documentación](https://mrpippi.github.io/MJP-Skills/docs/skills); el índice legible por máquina es [`Skills/skills-registry.yml`](Skills/skills-registry.yml).

### NMS (16 skills, requiere Paperweight userdev)

| Categoría | Skill | Qué hace |
|----------|-------|--------------|
| Paquetes | [`nms-packet-sender`](Skills/nms/nms-packet-sender/SKILL.md) | Envía paquetes clientbound personalizados a un jugador, a un grupo o a todos |
| Paquetes | [`nms-packet-interceptor`](Skills/nms/nms-packet-interceptor/SKILL.md) | Intercepta y modifica paquetes en el pipeline de Netty |
| Entidades | [`nms-custom-entity`](Skills/nms/nms-custom-entity/SKILL.md) | Entidades NMS personalizadas con IA basada en PathfinderGoal |
| Entidades | [`nms-attribute-modifier`](Skills/nms/nms-attribute-modifier/SKILL.md) | Atributos dinámicos con AttributeMap y AttributeModifier |
| Jugadores | [`nms-player-profile`](Skills/nms/nms-player-profile/SKILL.md) | Inyección de skins mediante GameProfile para la apariencia de NPC |
| Jugadores | [`nms-fake-player`](Skills/nms/nms-fake-player/SKILL.md) | Jugadores falsos (bots) con ServerPlayer sin cliente |
| Datos | [`nms-nbt-manipulation`](Skills/nms/nms-nbt-manipulation/SKILL.md) | Lectura y escritura de NBT con CompoundTag en ítems, entidades y entidades de bloque |
| Datos | [`nms-data-component`](Skills/nms/nms-data-component/SKILL.md) | Componentes de ítem con DataComponentType |
| Mundo | [`nms-block-entity`](Skills/nms/nms-block-entity/SKILL.md) | Entidades de bloque personalizadas sobre bloques vanilla, con datos persistentes y ticks |
| Mundo | [`nms-chunk-access`](Skills/nms/nms-chunk-access/SKILL.md) | Acceso directo a bloques mediante LevelChunk y ChunkSection |
| Mundo | [`nms-particle-effect`](Skills/nms/nms-particle-effect/SKILL.md) | Efectos de partículas con ClientboundLevelParticlesPacket |
| Visualización | [`nms-scoreboard`](Skills/nms/nms-scoreboard/SKILL.md) | Scoreboards, objetivos y equipos |
| Visualización | [`nms-boss-event`](Skills/nms/nms-boss-event/SKILL.md) | Boss bars independientes por jugador con ServerBossEvent |
| Interfaz | [`nms-custom-menu`](Skills/nms/nms-custom-menu/SKILL.md) | GUI de contenedor basadas en AbstractContainerMenu |
| Puente | [`nms-reflection-bridge`](Skills/nms/nms-reflection-bridge/SKILL.md) | Acceso a NMS mediante reflexión, sin Paperweight |
| Puente | [`nms-version-adapter`](Skills/nms/nms-version-adapter/SKILL.md) | Patrón Adapter para soporte NMS multiversión |

### Paper API (33 skills, requiere solo `paper-api`)

| Categoría | Skill | Qué hace |
|----------|-------|--------------|
| Interfaz | [`paper-dialog-ui`](Skills/paper/paper-dialog-ui/SKILL.md) | Pantallas con la Dialog API y callbacks en el hilo principal |
| Interfaz | [`paper-chest-gui`](Skills/paper/paper-chest-gui/SKILL.md) | GUI de cofre con InventoryHolder, paginación y protección contra clics |
| Interfaz | [`paper-menu-type-gui`](Skills/paper/paper-menu-type-gui/SKILL.md) | Mesas de trabajo vanilla portátiles y pantallas de comercio con MenuType |
| Datos | [`paper-sqlite-repository`](Skills/paper/paper-sqlite-repository/SKILL.md) | Repositorio SQLite con migraciones por `user_version` y un único hilo de escritura |
| Datos | [`paper-mysql-pool`](Skills/paper/paper-mysql-pool/SKILL.md) | Pool de MySQL/MariaDB con HikariCP: transacciones y migraciones seguras, datos de jugadores entre servidores |
| Datos | [`paper-config-lang`](Skills/paper/paper-config-lang/SKILL.md) | Objetos de configuración inmutables, versionado de configuración y archivos de idioma con MiniMessage |
| Datos | [`paper-datapack-bundling`](Skills/paper/paper-datapack-bundling/SKILL.md) | Data packs dentro del jar del plugin, activados desde un bootstrapper |
| Datos | [`paper-item-storage`](Skills/paper/paper-item-storage/SKILL.md) | Serialización de ítems, bóvedas y mochilas sin perder ni duplicar ítems |
| Datos | [`paper-temporary-inventory`](Skills/paper/paper-temporary-inventory/SKILL.md) | Prestar otros ítems al jugador (editores de kits, equipo de arena) y devolver los reales tras una desconexión, muerte o caída del servidor |
| Integración | [`paper-service-api`](Skills/paper/paper-service-api/SKILL.md) | APIs entre plugins mediante ServicesManager |
| Integración | [`paper-softdepend-hook`](Skills/paper/paper-softdepend-hook/SKILL.md) | Hooks de dependencias suaves para Vault y PlaceholderAPI |
| Integración | [`paper-embedded-http`](Skills/paper/paper-embedded-http/SKILL.md) | API HTTP JSON embebida enlazada a localhost, con limitación de tasa |
| Integración | [`paper-discord-bridge`](Skills/paper/paper-discord-bridge/SKILL.md) | Puente de chat bidireccional con Discord usando solo el JDK: webhooks de salida, Gateway de entrada |
| Red | [`paper-packetevents-filter`](Skills/paper/paper-packetevents-filter/SKILL.md) | Filtrado de paquetes con PacketEvents o ProtocolLib |
| Red | [`paper-client-side-effects`](Skills/paper/paper-client-side-effects/SKILL.md) | Bordes del mundo, hora, clima y jugadores ocultos por jugador |
| Jugabilidad | [`paper-combat-tag`](Skills/paper/paper-combat-tag/SKILL.md) | Marca de combate PvP con atribución de daño y gestión de desconexión en combate |
| Jugabilidad | [`paper-safe-teleport`](Skills/paper/paper-safe-teleport/SKILL.md) | Búsqueda de ubicaciones seguras, teletransporte aleatorio, teletransporte asíncrono y tiempos de espera |
| Jugabilidad | [`paper-economy-ledger`](Skills/paper/paper-economy-ledger/SKILL.md) | Libro contable multimoneda, depósito en garantía y un proveedor de economía para Vault |
| Jugabilidad | [`paper-registry-events`](Skills/paper/paper-registry-events/SKILL.md) | Encantamientos y tipos de daño personalizados desde un bootstrapper, cambios a entradas vanilla y etiquetas |
| Jugabilidad | [`paper-data-components`](Skills/paper/paper-data-components/SKILL.md) | Componentes de ítems sin NMS: comida, armas, planeo y tooltips, con IDs en PDC |
| Jugabilidad | [`paper-custom-recipes`](Skills/paper/paper-custom-recipes/SKILL.md) | Recetas de crafteo, transmutación y destilado con una sola resincronización y soporte de reload |
| Comandos | [`paper-brigadier-command`](Skills/paper/paper-brigadier-command/SKILL.md) | Comandos Brigadier registrados mediante `LifecycleEvents.COMMANDS` |
| Mundo | [`paper-disposable-world`](Skills/paper/paper-disposable-world/SKILL.md) | Mundos desechables y reinicio de arenas |
| Mundo | [`paper-world-clock`](Skills/paper/paper-world-clock/SKILL.md) | Pausa, velocidad y bloqueo del reloj por mundo (solo 26.3) |
| Hilos | [`paper-folia-scheduler`](Skills/paper/paper-folia-scheduler/SKILL.md) | Programación de tareas común a Paper y Folia: planificadores de región, entidad, global y asíncrono |
| Visualización | [`paper-display-entities`](Skills/paper/paper-display-entities/SKILL.md) | Hologramas y objetos animados con TextDisplay e ItemDisplay, siempre una sola copia |
| Visualización | [`paper-scoreboard`](Skills/paper/paper-scoreboard/SKILL.md) | Barras laterales por jugador, prefijos de nombre y orden del tab, sin parpadeo ni NMS |
| Chat | [`paper-chat-renderer`](Skills/paper/paper-chat-renderer/SKILL.md) | Formato de chat con AsyncChatEvent y ChatRenderer por espectador: canales, listas de ignorados, silenciamientos, colores seguros para jugadores |
| Red | [`paper-resource-pack`](Skills/paper/paper-resource-pack/SKILL.md) | Paquetes de recursos enviados en la fase de configuración y cargados antes de entrar; paquetes obligatorios aplicados |
| Integración | [`paper-proxy-messaging`](Skills/paper/paper-proxy-messaging/SKILL.md) | Mensajería de plugins con BungeeCord / Velocity: enviar jugadores, conteos, lista de servidores, Forward |
| Jugabilidad | [`paper-custom-advancements`](Skills/paper/paper-custom-advancements/SKILL.md) | Pestañas de logros propias en un datapack incluido, otorgados desde Java, un JSON para ambas versiones |
| Jugabilidad | [`paper-mob-goals`](Skills/paper/paper-mob-goals/SKILL.md) | IA de mobs con la Mob Goal API: guardias y escoltas que sobreviven a los reinicios |
| Pruebas | [`paper-mockbukkit-testing`](Skills/paper/paper-mockbukkit-testing/SKILL.md) | Pruebas JUnit con MockBukkit, sin servidor: entradas, comandos, clics en GUI, ticks y aviso de pruebas omitidas en silencio |

---

## Cómo funciona

```text
Your request ──▶ skill description ──▶ SKILL.md ──▶ references/ ──▶ Generated code
                 (trigger keywords)     (template,     (build.gradle,
                                        inputs,        paper-plugin.yml,
                                        fallbacks)     threading, naming)
```

1. El agente asocia tu petición con un skill a través de su descripción y sus palabras clave de activación.
2. Lee el `SKILL.md` del skill (entradas, salidas, notas de seguridad entre hilos, alternativa de respaldo) y su plantilla de código: dentro del propio `SKILL.md` o, en los skills largos, en `template.md` en la misma carpeta, que `SKILL.md` indexa e indica leer primero. `examples.md` cubre más escenarios.
3. Aplica la configuración de compilación de la plataforma incluida en `references/`, generada a partir de [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md) o [`Skills/paper-api/PLATFORM.md`](Skills/paper-api/PLATFORM.md).
4. Sigue las reglas de hilos y de nomenclatura de Mojang incluidas en `references/`, generadas a partir de [`Skills/_shared/`](Skills/_shared).

Para las APIs que las plantillas no cubren, la [referencia rápida de NMS](docs/paper-nms) abarca paquetes, entidades, el pipeline de Netty y el puente Bukkit ↔ NMS.

---

## Compatibilidad

| Elemento | Compatible |
|------|-----------|
| Minecraft / Paper | 1.21.11 y 26.3 (las plantillas usan 26.3 por defecto; las diferencias de 1.21.11 se marcan con `// @1.21.11:`) (`paper-world-clock` solo 26.3) |
| Spigot | No es objetivo. Cada `SKILL.md` indica si es solo Paper, núcleo portable o funciona en Spigot (verificado con Spigot-API 26.3) |
| Paper dev bundle | `1.21.11-R0.1-SNAPSHOT` / `26.3.build.277-stable` |
| Java | 21 (1.21.11) / 25 (26.3) |
| Compilación | Gradle 9.7.1+ (verificado con 9.8.1), Groovy DSL |
| Paperweight userdev | `2.0.0-beta.24` (solo skills de NMS; no se necesita `reobfJar`) |
| Shadow (opcional) | `com.gradleup.shadow` `9.6.1`, para compilaciones multimódulo (`nms-version-adapter`) |
| Dependencias suaves | VaultAPI 1.7.1, PlaceholderAPI 2.12.3, packetevents 2.15.1, ProtocolLib 5.4.0, sqlite-jdbc 3.55.0.0 |

Las plantillas canónicas de `build.gradle` y `paper-plugin.yml` están en los dos archivos `PLATFORM.md`. ¿Actualizas desde las plantillas de 1.21.x? Consulta [CHANGELOG.md](CHANGELOG.md) y la sección 5 de [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md).

---

## Estructura del repositorio

```text
MJP-Skills/
├── .claude/skills/           # Carpeta de skills lista para copiar (refleja Skills/, salvo las carpetas PLATFORM)
├── Skills/                   # Fuentes canónicas de los skills
│   ├── skills-registry.yml   # Índice de los 49 skills (paper-nms + paper-api)
│   ├── _shared/              # Reglas de hilos y nomenclatura compartidas por todos los skills
│   ├── paper-nms/PLATFORM.md # Plantillas de build.gradle / paper-plugin.yml para NMS, tabla de versiones
│   ├── paper-api/PLATFORM.md # Configuración de compilación de Paper API, coordenadas de dependencias suaves
│   ├── nms/<skill-id>/       # SKILL.md + examples.md + references/ (16 skills de NMS)
│   └── paper/<skill-id>/     # SKILL.md (+ template.md para plantillas largas) + examples.md + references/ (33 skills de Paper API)
├── scripts/                  # sincronización de references/, extracción de plantillas, sincronización del catálogo, comprobaciones en servidor, canary del dev bundle
├── verify/                   # Proyecto Gradle que compila las plantillas extraídas para cada versión
│   └── runtime/              # Escenarios en servidor real: plugins de sondeo y comprobaciones esperadas por skill
├── eval/                     # Evaluación: las mismas tareas con y sin los skills, y los resultados
├── docs/paper-nms/           # Referencia rápida de la API de NMS
├── web/                      # Sitio de documentación en Next.js (exportación estática a GitHub Pages)
├── CHANGELOG.md
└── CLAUDE.md                 # Instrucciones para mantenedores y agentes de IA que trabajan en este repositorio
```

---

## Contribuir

Las contribuciones son bienvenidas. Para añadir un skill:

1. Crea `Skills/nms/<slug>/` o `Skills/paper/<slug>/` con `SKILL.md` y `examples.md` (al menos dos ejemplos). Mantén `SKILL.md` por debajo de unas 800 líneas; una plantilla más larga va en `template.md` en la misma carpeta.
2. Replícalo en la misma ruta bajo `.claude/skills/` y luego ejecuta `node scripts/sync-skill-references.mjs` para generar su carpeta `references/` (vuelve a ejecutarlo cuando cambie un `PLATFORM.md` o un archivo de `_shared/`).
3. Añade la entrada en ambos archivos `skills-registry.yml`.
4. Añade la página del sitio `web/data/skills/<slug>.md` y su versión en inglés `web/data/skills/en/<slug>.md`, y una fila en las tablas de skills de los ocho README, en el Skills Index de `CLAUDE.md` y, para skills de Paper API, en la lista de `Skills/paper-api/PLATFORM.md`. Después ejecuta `node scripts/sync-catalog.mjs` para actualizar el número de skills; `npm test` comprueba el catálogo con `--check`.
5. Asegúrate de que las plantillas compilan contra Paper 1.21.11 y 26.3. La CI lo ejecuta en cada pull request que toque `Skills/`; para ejecutarlo en local (JDK 25 para 26.3, JDK 21 para 1.21.11):

   ```bash
   node scripts/extract-skill-java.mjs 26.3
   cd verify && ./gradlew compileSkills -Pmc=26.3
   ./gradlew testSkills -Pmc=26.3   # ejecuta las pruebas JUnit de los skills que usan MockBukkit
   ```

6. Opcional: si el comportamiento se puede comprobar en un servidor sin un cliente de juego real (hay un jugador conectado simulado disponible), añade un escenario en `verify/runtime/` (consulta `CLAUDE.md`). La CI lo ejecuta en un servidor Paper real, o en Folia si el escenario lo pide. En local (esto acepta el EULA de Minecraft):

   ```bash
   cd verify && ./gradlew buildRuntimePlugins -Pmc=26.3 && cd ..
   node scripts/runtime-check.mjs 26.3 --accept-eula
   ```

[`CLAUDE.md`](CLAUDE.md) documenta el proceso completo y los invariantes del repositorio. Para trabajar en el sitio de documentación:

```bash
cd web
npm ci
npx tsc --noEmit   # type check
npm test           # tests (node:test + tsx)
npm run build      # static export to web/out/
```

La CI ejecuta las mismas comprobaciones en cada pull request. Consulta [`web/README.md`](web/README.md) para conocer el stack y los scripts del sitio.

---

## Licencia

[MIT](LICENSE) © MrPippi

No es un producto oficial de Minecraft. No está aprobado por Mojang ni Microsoft ni asociado a ellas.
