<div align="center">

# MJP Skills — Minecraft Java Plugin Skills

**Agent Skills com compilação verificada para o desenvolvimento de plugins do Minecraft Paper**

NMS de baixo nível com os nomes oficiais da Mojang e Paper API pura, para qualquer ferramenta de programação com IA que leia `SKILL.md`

[![Paper](https://img.shields.io/badge/Paper-1.21.11%20%7C%2026.3-2ea44f)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%20%7C%2025-orange)](https://adoptium.net)
[![Skills](https://img.shields.io/badge/skills-49-blue)](https://mrpippi.github.io/MJP-Skills/docs/skills)
[![Agent Skills](https://img.shields.io/badge/format-Agent%20Skills-8a63d2)](https://agentskills.io)
[![Skills compile](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml/badge.svg)](https://github.com/MrPippi/MJP-Skills/actions/workflows/skills-compile.yml)
[![License: MIT](https://img.shields.io/github/license/MrPippi/MJP-Skills)](LICENSE)

[**Documentação**](https://mrpippi.github.io/MJP-Skills) · [**Catálogo de skills**](https://mrpippi.github.io/MJP-Skills/docs/skills) · [**Changelog**](CHANGELOG.md)

[English](README.md) · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · Português (BR) · [Русский](README.ru.md)

</div>

---

O MJP Skills dá às ferramentas de programação com IA um guia validado para plugins do Paper: nomes atuais do NMS, as threads corretas e as diferenças de API entre versões. Os modelos menores são os que mais ganham. Na nossa própria avaliação, de pequena escala, o Claude Haiku 5.5 passou em 14 de 18 execuções com as skills e em 7 de 18 sem elas; o Claude Sonnet 5.6 passou em quase tudo nos dois casos (14 de 15 com, 15 de 15 sem), então, com um modelo desse nível, use as skills como código de referência verificado. Há um caso em que os modelos mais fortes também ganharam: ao pedir um editor de kits com palavras do dia a dia, o Claude Opus 5.6 e o Sonnet 5.6 passaram em 6 de 6 execuções com a skill e em 0 de 6 sem ela, sempre pela mesma queda rara do servidor que faz o jogador perder os itens. Método e limites: [`eval/`](eval/RESULTS.md).

Cada skill é um `SKILL.md` com um modelo de código, a configuração de build, as regras de threads e os planos de contingência que o agente lê antes de escrever código.

## Destaques

- **Compilação verificada**: a CI compila todo modelo completo contra o Paper **1.21.11** e **26.3** a cada alteração; as linhas específicas de cada versão são marcadas no próprio código.
- **Verificado em servidor**: as skills cujo comportamento pode ser verificado em um servidor (mundos, receitas, componentes de itens, registros, comandos, armazenamento, GUIs, placares, IA de mobs, o agendador do Folia) também rodam em um servidor Paper real, com um jogador online simulado ou um banco de dados MySQL / MariaDB real quando necessário, e no Folia quando faz diferença; os cenários ficam em [`verify/runtime/`](verify/runtime).
- **Nomes oficiais da Mojang**: o código NMS usa o Paperweight userdev e os nomes que o Minecraft distribui sem ofuscação desde a 26.1.
- **Seguro entre threads por design**: cada skill informa em qual thread cada chamada é executada (principal, Netty IO ou assíncrona).
- **Independente de ferramenta**: o formato aberto [Agent Skills](https://agentskills.io) funciona com Claude Code, OpenAI Codex, Cursor, GitHub Copilot, Gemini CLI e outras.
- **Duas trilhas**: 16 skills de NMS para trabalho de baixo nível e 33 skills de Paper API que precisam apenas do `paper-api`.
- **Documentação legível**: cada skill também é publicada no [site de documentação](https://mrpippi.github.io/MJP-Skills), em inglês e chinês tradicional.

## Conteúdo

- [Início rápido](#início-rápido)
- [Catálogo de skills](#catálogo-de-skills)
- [Como funciona](#como-funciona)
- [Compatibilidade](#compatibilidade)
- [Estrutura do repositório](#estrutura-do-repositório)
- [Contribuindo](#contribuindo)
- [Licença](#licença)

---

## Início rápido

### 1. Instale as skills

A [CLI de skills](https://github.com/vercel-labs/skills) instala diretamente deste repositório. Você só precisa do [Node.js](https://nodejs.org) para o `npx`; não há conta nem cadastro.

1. Na pasta raiz do seu projeto de plugin, execute:

   ```bash
   npx skills add MrPippi/MJP-Skills
   ```

2. Escolha as skills que quiser. A CLI detecta suas ferramentas de IA (Claude Code, Codex, Cursor, …) e pergunta para quais instalar, e se deve usar links simbólicos (recomendado) ou copiar.
3. Confirme o resultado com `npx skills list`.

Cada skill inclui a configuração de build e as regras de threads de que precisa na sua própria pasta `references/`, então instalar uma única skill isoladamente funciona.

| Objetivo | Comando |
|------|---------|
| Listar as skills disponíveis | `npx skills add MrPippi/MJP-Skills --list` |
| Instalar uma skill | `npx skills add MrPippi/MJP-Skills --skill paper-dialog-ui` |
| Instalar tudo para ferramentas específicas, sem perguntas | `npx skills add MrPippi/MJP-Skills --skill '*' -a claude-code codex -y` |
| Instalar para todos os seus projetos (p. ex. `~/.claude/skills/`) | adicione `-g` a qualquer comando `add` |
| Verificar atualizações | `npx skills check` |
| Atualizar as skills instaladas | `npx skills update` |
| Instalar uma versão publicada | `npx skills add MrPippi/MJP-Skills@v7.13.0 --skill paper-dialog-ui` |
| Remover uma skill | `npx skills remove paper-dialog-ui` |

As atualizações não são automáticas. `npx skills check` compara o commit do Git registrado em `skills-lock.json` com o commit mais recente deste repositório (não o número da versão), então qualquer commit novo na `main` aparece como atualização. Para usar uma versão testada, instale a partir da tag de uma [release](https://github.com/MrPippi/MJP-Skills/releases).

<details>
<summary>Instalação manual</summary>

Copie `MJP-Skills/.claude/skills/` para a pasta de onde a sua ferramenta de IA carrega skills:

| Ferramenta | Caminho comum no projeto |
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
> Os caminhos das skills variam entre ferramentas e versões; consulte a documentação da sua ferramenta. Muitas também leem `.agents/skills/` como local compartilhado.

**Sua ferramenta não oferece suporte a Agent Skills?** Aponte o arquivo de instruções dela (`AGENTS.md`, `.cursorrules`, `.github/copilot-instructions.md`, …) para as skills:

```markdown
Before writing Paper plugin code, find the matching skill in <skills-folder>/skills-registry.yml
(by trigger_keywords) and follow its SKILL.md, plus the files in its references/ folder.
```

### 2. Peça o que precisa

Descreva a funcionalidade em linguagem natural. A ferramenta compara o seu pedido com a descrição e as palavras-chave de gatilho de cada skill:

```text
"Envie uma mensagem na action bar para um jogador usando um pacote"
"Intercepte o ServerboundChatPacket e filtre certas palavras"
"Crie uma entidade Zombie personalizada com IA própria de perseguição"
"Mostre uma borda de mundo que só este jogador consiga ver"
```

---

## Catálogo de skills

49 skills, todas com compilação verificada contra o Paper 1.21.11 e 26.3. Explore-as com filtros e modelos completos no [site de documentação](https://mrpippi.github.io/MJP-Skills/docs/skills); o índice legível por máquina é [`Skills/skills-registry.yml`](Skills/skills-registry.yml).

### NMS (16 skills, exige Paperweight userdev)

| Categoria | Skill | O que faz |
|----------|-------|--------------|
| Pacotes | [`nms-packet-sender`](Skills/nms/nms-packet-sender/SKILL.md) | Envia pacotes clientbound personalizados a um jogador, a um grupo ou a todos |
| Pacotes | [`nms-packet-interceptor`](Skills/nms/nms-packet-interceptor/SKILL.md) | Intercepta e modifica pacotes no pipeline do Netty |
| Entidades | [`nms-custom-entity`](Skills/nms/nms-custom-entity/SKILL.md) | Entidades NMS personalizadas com IA baseada em PathfinderGoal |
| Entidades | [`nms-attribute-modifier`](Skills/nms/nms-attribute-modifier/SKILL.md) | Atributos dinâmicos com AttributeMap e AttributeModifier |
| Jogadores | [`nms-player-profile`](Skills/nms/nms-player-profile/SKILL.md) | Injeção de skin via GameProfile para a aparência de NPCs |
| Jogadores | [`nms-fake-player`](Skills/nms/nms-fake-player/SKILL.md) | Jogadores falsos (bots) com ServerPlayer sem cliente |
| Dados | [`nms-nbt-manipulation`](Skills/nms/nms-nbt-manipulation/SKILL.md) | Leitura e escrita de NBT com CompoundTag em itens, entidades e block entities |
| Dados | [`nms-data-component`](Skills/nms/nms-data-component/SKILL.md) | Componentes de item com DataComponentType |
| Mundo | [`nms-block-entity`](Skills/nms/nms-block-entity/SKILL.md) | Block entities personalizadas sobre blocos vanilla, com dados persistentes e ticks |
| Mundo | [`nms-chunk-access`](Skills/nms/nms-chunk-access/SKILL.md) | Acesso direto a blocos via LevelChunk e ChunkSection |
| Mundo | [`nms-particle-effect`](Skills/nms/nms-particle-effect/SKILL.md) | Efeitos de partículas com ClientboundLevelParticlesPacket |
| Exibição | [`nms-scoreboard`](Skills/nms/nms-scoreboard/SKILL.md) | Scoreboards, objetivos e times |
| Exibição | [`nms-boss-event`](Skills/nms/nms-boss-event/SKILL.md) | Boss bars independentes por jogador com ServerBossEvent |
| Interface | [`nms-custom-menu`](Skills/nms/nms-custom-menu/SKILL.md) | GUIs de contêiner baseadas em AbstractContainerMenu |
| Ponte | [`nms-reflection-bridge`](Skills/nms/nms-reflection-bridge/SKILL.md) | Acesso ao NMS por reflexão, sem Paperweight |
| Ponte | [`nms-version-adapter`](Skills/nms/nms-version-adapter/SKILL.md) | Padrão Adapter para suporte a NMS em várias versões |

### Paper API (33 skills, exige apenas `paper-api`)

| Categoria | Skill | O que faz |
|----------|-------|--------------|
| Interface | [`paper-dialog-ui`](Skills/paper/paper-dialog-ui/SKILL.md) | Telas com a Dialog API e callbacks na thread principal |
| Interface | [`paper-chest-gui`](Skills/paper/paper-chest-gui/SKILL.md) | GUIs de baú com InventoryHolder, paginação e proteção contra cliques |
| Interface | [`paper-menu-type-gui`](Skills/paper/paper-menu-type-gui/SKILL.md) | Bancadas vanilla portáteis e telas de comércio com MenuType |
| Dados | [`paper-sqlite-repository`](Skills/paper/paper-sqlite-repository/SKILL.md) | Repositório SQLite com migrações via `user_version` e uma única thread de escrita |
| Dados | [`paper-mysql-pool`](Skills/paper/paper-mysql-pool/SKILL.md) | Pool de MySQL/MariaDB com HikariCP: transações e migrações seguras, dados de jogadores entre servidores |
| Dados | [`paper-config-lang`](Skills/paper/paper-config-lang/SKILL.md) | Objetos de configuração imutáveis, versionamento de configuração e arquivos de idioma com MiniMessage |
| Dados | [`paper-datapack-bundling`](Skills/paper/paper-datapack-bundling/SKILL.md) | Data packs dentro do jar do plugin, ativados por um bootstrapper |
| Dados | [`paper-item-storage`](Skills/paper/paper-item-storage/SKILL.md) | Serialização de itens, cofres e mochilas sem perder nem duplicar itens |
| Dados | [`paper-temporary-inventory`](Skills/paper/paper-temporary-inventory/SKILL.md) | Emprestar outros itens ao jogador (editores de kit, equipamento de arena) e devolver os reais após desconexão, morte ou queda do servidor |
| Integração | [`paper-service-api`](Skills/paper/paper-service-api/SKILL.md) | APIs entre plugins por meio do ServicesManager |
| Integração | [`paper-softdepend-hook`](Skills/paper/paper-softdepend-hook/SKILL.md) | Hooks de dependências opcionais para Vault e PlaceholderAPI |
| Integração | [`paper-embedded-http`](Skills/paper/paper-embedded-http/SKILL.md) | API HTTP JSON embutida, vinculada ao localhost, com limitação de taxa |
| Integração | [`paper-discord-bridge`](Skills/paper/paper-discord-bridge/SKILL.md) | Ponte de chat bidirecional com o Discord usando apenas o JDK: webhooks de saída, Gateway de entrada |
| Rede | [`paper-packetevents-filter`](Skills/paper/paper-packetevents-filter/SKILL.md) | Filtragem de pacotes com PacketEvents ou ProtocolLib |
| Rede | [`paper-client-side-effects`](Skills/paper/paper-client-side-effects/SKILL.md) | Bordas de mundo, horário, clima e jogadores ocultos por jogador |
| Jogabilidade | [`paper-combat-tag`](Skills/paper/paper-combat-tag/SKILL.md) | Marcação de combate PvP com atribuição de dano e tratamento de saída durante o combate |
| Jogabilidade | [`paper-safe-teleport`](Skills/paper/paper-safe-teleport/SKILL.md) | Busca de locais seguros, teletransporte aleatório, teletransporte assíncrono e cooldowns |
| Jogabilidade | [`paper-economy-ledger`](Skills/paper/paper-economy-ledger/SKILL.md) | Livro-razão multimoeda, custódia (escrow) e um provedor de economia para o Vault |
| Jogabilidade | [`paper-registry-events`](Skills/paper/paper-registry-events/SKILL.md) | Encantamentos e tipos de dano personalizados a partir de um bootstrapper, alterações em entradas vanilla e tags |
| Jogabilidade | [`paper-data-components`](Skills/paper/paper-data-components/SKILL.md) | Componentes de itens sem NMS: comida, armas, planar e tooltips, com IDs em PDC |
| Jogabilidade | [`paper-custom-recipes`](Skills/paper/paper-custom-recipes/SKILL.md) | Receitas de craft, transmutação e poções com uma única ressincronização e suporte a reload |
| Comandos | [`paper-brigadier-command`](Skills/paper/paper-brigadier-command/SKILL.md) | Comandos Brigadier registrados via `LifecycleEvents.COMMANDS` |
| Mundo | [`paper-disposable-world`](Skills/paper/paper-disposable-world/SKILL.md) | Mundos descartáveis e reinício de arenas |
| Mundo | [`paper-world-clock`](Skills/paper/paper-world-clock/SKILL.md) | Pausa, velocidade e bloqueio do relógio por mundo (somente 26.3) |
| Threads | [`paper-folia-scheduler`](Skills/paper/paper-folia-scheduler/SKILL.md) | Agendamento comum a Paper e Folia: agendadores de região, entidade, global e assíncrono |
| Exibição | [`paper-display-entities`](Skills/paper/paper-display-entities/SKILL.md) | Hologramas e itens animados com TextDisplay e ItemDisplay, sempre uma única cópia |
| Exibição | [`paper-scoreboard`](Skills/paper/paper-scoreboard/SKILL.md) | Barras laterais por jogador, prefixos de nome e ordem do tab, sem piscar e sem NMS |
| Chat | [`paper-chat-renderer`](Skills/paper/paper-chat-renderer/SKILL.md) | Formato de chat com AsyncChatEvent e ChatRenderer por espectador: canais, listas de ignorados, silenciamentos, cores seguras para jogadores |
| Rede | [`paper-resource-pack`](Skills/paper/paper-resource-pack/SKILL.md) | Pacotes de recursos enviados na fase de configuração e carregados antes de entrar; pacotes obrigatórios aplicados |
| Integração | [`paper-proxy-messaging`](Skills/paper/paper-proxy-messaging/SKILL.md) | Mensagens de plugin com BungeeCord / Velocity: enviar jogadores, contagens, lista de servidores, Forward |
| Jogabilidade | [`paper-custom-advancements`](Skills/paper/paper-custom-advancements/SKILL.md) | Abas de conquistas próprias em um datapack embutido, concedidas pelo Java, um JSON para as duas versões |
| Jogabilidade | [`paper-mob-goals`](Skills/paper/paper-mob-goals/SKILL.md) | IA de mobs com a Mob Goal API: guardas e escoltas que sobrevivem a reinícios |
| Testes | [`paper-mockbukkit-testing`](Skills/paper/paper-mockbukkit-testing/SKILL.md) | Testes JUnit com MockBukkit, sem servidor: entradas, comandos, cliques em GUI, ticks e proteção contra testes ignorados em silêncio |

---

## Como funciona

```text
Your request ──▶ skill description ──▶ SKILL.md ──▶ references/ ──▶ Generated code
                 (trigger keywords)     (template,     (build.gradle,
                                        inputs,        paper-plugin.yml,
                                        fallbacks)     threading, naming)
```

1. O agente associa o seu pedido a uma skill por meio da descrição e das palavras-chave de gatilho.
2. Ele lê o `SKILL.md` da skill (entradas, saídas, notas de segurança entre threads, contingência) e o modelo de código: no próprio `SKILL.md` ou, nas skills longas, em `template.md` na mesma pasta, que o `SKILL.md` indexa e manda ler primeiro. O `examples.md` cobre outros cenários.
3. Aplica a configuração de build da plataforma incluída em `references/`, gerada a partir de [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md) ou [`Skills/paper-api/PLATFORM.md`](Skills/paper-api/PLATFORM.md).
4. Segue as regras de threads e de nomenclatura da Mojang incluídas em `references/`, geradas a partir de [`Skills/_shared/`](Skills/_shared).

Para APIs além dos modelos, a [referência rápida de NMS](docs/paper-nms) cobre pacotes, entidades, o pipeline do Netty e a ponte Bukkit ↔ NMS.

---

## Compatibilidade

| Item | Suportado |
|------|-----------|
| Minecraft / Paper | 1.21.11 e 26.3 (os modelos usam 26.3 por padrão; as diferenças da 1.21.11 são marcadas com `// @1.21.11:`) (`paper-world-clock` somente 26.3) |
| Spigot | Não é alvo. Cada `SKILL.md` informa se é somente Paper, núcleo portável ou funciona no Spigot (verificado com Spigot-API 26.3) |
| Paper dev bundle | `1.21.11-R0.1-SNAPSHOT` / `26.3.build.277-stable` |
| Java | 21 (1.21.11) / 25 (26.3) |
| Build | Gradle 9.7.1+ (verificado com 9.8.1), Groovy DSL |
| Paperweight userdev | `2.0.0-beta.24` (somente skills de NMS; `reobfJar` não é necessário) |
| Shadow (opcional) | `com.gradleup.shadow` `9.6.1`, para builds multimódulo (`nms-version-adapter`) |
| Dependências opcionais | VaultAPI 1.7.1, PlaceholderAPI 2.12.3, packetevents 2.15.1, ProtocolLib 5.4.0, sqlite-jdbc 3.55.0.0 |

Os modelos canônicos de `build.gradle` e `paper-plugin.yml` estão nos dois arquivos `PLATFORM.md`. Atualizando a partir dos modelos 1.21.x? Veja [CHANGELOG.md](CHANGELOG.md) e a seção 5 de [`Skills/paper-nms/PLATFORM.md`](Skills/paper-nms/PLATFORM.md).

---

## Estrutura do repositório

```text
MJP-Skills/
├── .claude/skills/           # Pasta de skills pronta para copiar (espelha Skills/, exceto as pastas PLATFORM)
├── Skills/                   # Fontes canônicas das skills
│   ├── skills-registry.yml   # Índice das 49 skills (paper-nms + paper-api)
│   ├── _shared/              # Regras de threads e nomenclatura compartilhadas por todas as skills
│   ├── paper-nms/PLATFORM.md # Modelos de build.gradle / paper-plugin.yml para NMS, tabela de versões
│   ├── paper-api/PLATFORM.md # Configuração de build da Paper API, coordenadas das dependências opcionais
│   ├── nms/<skill-id>/       # SKILL.md + examples.md + references/ (16 skills de NMS)
│   └── paper/<skill-id>/     # SKILL.md (+ template.md para modelos longos) + examples.md + references/ (33 skills de Paper API)
├── scripts/                  # sincronização de references/, extração de modelos, sincronização do catálogo, verificações em servidor, canary do dev bundle
├── verify/                   # Projeto Gradle que compila os modelos extraídos para cada versão
│   └── runtime/              # Cenários em servidor real: plugins de sondagem e verificações esperadas por skill
├── eval/                     # Avaliação: as mesmas tarefas com e sem as skills, e os resultados
├── docs/paper-nms/           # Referência rápida da API do NMS
├── web/                      # Site de documentação em Next.js (exportação estática para o GitHub Pages)
├── CHANGELOG.md
└── CLAUDE.md                 # Instruções para mantenedores e agentes de IA que trabalham neste repositório
```

---

## Contribuindo

Contribuições são bem-vindas. Para adicionar uma skill:

1. Crie `Skills/nms/<slug>/` ou `Skills/paper/<slug>/` com `SKILL.md` e `examples.md` (pelo menos dois exemplos). Mantenha o `SKILL.md` abaixo de cerca de 800 linhas; um modelo mais longo vai em `template.md` na mesma pasta.
2. Espelhe-a no mesmo caminho em `.claude/skills/` e depois execute `node scripts/sync-skill-references.mjs` para gerar a pasta `references/` dela (execute-o novamente sempre que um `PLATFORM.md` ou um arquivo de `_shared/` mudar).
3. Adicione a entrada nos dois arquivos `skills-registry.yml`.
4. Adicione a página do site `web/data/skills/<slug>.md` e o seu corpo em inglês `web/data/skills/en/<slug>.md`, e uma linha nas tabelas de skills dos oito README, no Skills Index do `CLAUDE.md` e, para skills de Paper API, na lista de `Skills/paper-api/PLATFORM.md`. Depois rode `node scripts/sync-catalog.mjs` para atualizar a contagem de skills; o `npm test` verifica o catálogo com `--check`.
5. Garanta que os modelos compilem contra o Paper 1.21.11 e 26.3. A CI executa isso em todo pull request que altere `Skills/`; para executar localmente (JDK 25 para 26.3, JDK 21 para 1.21.11):

   ```bash
   node scripts/extract-skill-java.mjs 26.3
   cd verify && ./gradlew compileSkills -Pmc=26.3
   ./gradlew testSkills -Pmc=26.3   # executa os testes JUnit das skills que usam MockBukkit
   ```

6. Opcional: se o comportamento puder ser verificado em um servidor sem um cliente de jogo real (há um jogador online simulado disponível), adicione um cenário em `verify/runtime/` (veja o `CLAUDE.md`). A CI o executa em um servidor Paper real, ou no Folia quando o cenário pede. Localmente (isto aceita o EULA do Minecraft):

   ```bash
   cd verify && ./gradlew buildRuntimePlugins -Pmc=26.3 && cd ..
   node scripts/runtime-check.mjs 26.3 --accept-eula
   ```

O [`CLAUDE.md`](CLAUDE.md) documenta o processo completo e os invariantes do repositório. Para trabalhar no site de documentação:

```bash
cd web
npm ci
npx tsc --noEmit   # type check
npm test           # tests (node:test + tsx)
npm run build      # static export to web/out/
```

A CI executa as mesmas verificações em cada pull request. Veja [`web/README.md`](web/README.md) para conhecer a stack e os scripts do site.

---

## Licença

[MIT](LICENSE) © MrPippi

Não é um produto oficial do Minecraft. Não é aprovado pela Mojang nem pela Microsoft, nem associado a elas.
