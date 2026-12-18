---
name: paper-embedded-http
description: "在 Paper 插件內以 JDK HttpServer 提供唯讀 JSON／靜態頁面：預設只綁 127.0.0.1、有界 daemon 執行緒池、handler 零 Bukkit 呼叫（主執行緒定時發布不可變快照）、每 IP token bucket 限流 / Read-only JSON and static page endpoint inside a Paper plugin using the JDK HttpServer with loopback bind, bounded daemon pool, main-thread snapshots and per-IP rate limiting"
---

# Paper Embedded HTTP

## Skill Name

`paper-embedded-http`

## Purpose

Let a plugin expose a small **read-only** web page or JSON API (leaderboards, market prices, online player count) with no extra dependencies: it uses the JDK's built-in `com.sun.net.httpserver.HttpServer` and the Gson bundled with paper-api.

Core design:

- **Handlers never call the Bukkit API.** Bukkit is not thread-safe; HTTP threads only read an immutable snapshot that the main thread rebuilds periodically and replaces as a whole (`AtomicReference`).
- Always respond **503** until the first snapshot exists.
- Binds only to `127.0.0.1` by default; to expose it publicly, put a reverse proxy (nginx/Caddy, see `examples.md`) in front, and let the proxy handle TLS and external rate limiting.
- A dedicated, bounded daemon thread pool; never use `ForkJoinPool.commonPool()`.
- Per-IP token bucket rate limiting; `X-Forwarded-For` is honored only when the request comes from a configured **trusted proxy**.
- If the port is already in use, log a warning and **disable only this feature**; the rest of the plugin keeps working.

## Paper Version Requirements

- Paper 1.21.11 / 26.3 (uses only the JDK `jdk.httpserver` module, Gson, and the Bukkit scheduler; identical on both versions)
- Pure Paper API; Paperweight is not required
- `com.sun.net.httpserver` belongs to the `jdk.httpserver` module, which ships with the Paper server's JRE; no extra Gradle configuration is needed to compile
- **Spigot**: Works on Spigot — the template uses only the JDK `HttpServer`, Gson and the Bukkit scheduler (not runtime-tested on Spigot)

## Triggers

- "內嵌 HTTP", "embedded HTTP server", "HttpServer", "web API", "JSON API"
- "排行榜網頁", "網頁面板", "status page", "REST endpoint"
- "限流", "rate limit", "token bucket", "X-Forwarded-For", "反向代理", "CORS"

## Inputs

| Parameter | Example | Description |
|------|------|------|
| `base_package` | `com.example.web` | Package that holds the HTTP classes |
| `bind` | `127.0.0.1` | Bind address; for public access keep loopback and add a reverse proxy |
| `port` | `8080` | Listening port |
| `routes` | `/api/players` | Read-only paths to expose (one `SnapshotStore` per path) |
| `refresh_ticks` | `100` | Interval at which the main thread rebuilds the snapshot |
| `static_resource` | `web/index.html` | Optional: static page bundled in the jar |

## Outputs

- `WebConfig.java` - Immutable config record (parsed once at startup)
- `SnapshotStore.java` - Publishes JSON snapshots through an `AtomicReference`
- `RateLimiter.java` - Per-IP token bucket (time is a parameter, so it can be tested without sleeping)
- `ClientAddress.java` - Resolves the client IP (`X-Forwarded-For` is only read for trusted proxies)
- `Responses.java` - Fixed headers, optional CORS, HEAD handling, error JSON
- `RequestGuard.java` - Method gate (405) and rate limiting (429)
- `JsonHandler.java` - Serves the snapshot (503/304/200)
- `StaticPageHandler.java` - Optional: serves a static page from the jar (BOM stripped)
- `EmbeddedHttpServer.java` - Lifecycle: bind, thread pool, stop
- `PlayersSnapshotTask.java` - Example main-thread task that builds a snapshot
- `WebPlugin.java` - Wiring: start in `onEnable`, shut down cleanly in `onDisable`
- `config.yml` snippet

## Build Setup

See [`references/paper-api-platform.md`](references/paper-api-platform.md). No new dependencies are needed; Gson is provided transitively by `paper-api` (the server also bundles it; do not shade it).

`config.yml`:

```yaml
web:
  enabled: false              # Disabled by default; enable after confirming bind/port
  bind: 127.0.0.1             # For public access use a reverse proxy; do not just change this to 0.0.0.0
  port: 8080
  threads: 2                  # Number of handler threads (fixed upper bound)
  rate-limit-per-minute: 120  # Per IP; 0 = no rate limiting
  trusted-proxies: []         # e.g. ["127.0.0.1"]; X-Forwarded-For is honored only for requests from these addresses
  cors-origin: ""             # Empty string = send no CORS headers; "*" or a single origin = enabled
  cache-seconds: 5            # Cache-Control: public, max-age
  refresh-ticks: 100          # Interval at which the main thread rebuilds the snapshot (20 ticks = 1 second)
```

## Code Template

The full source lives in [`template.md`](template.md) (about 710 lines, compiled against Paper 1.21.11 and 26.3 in CI). **Read `template.md` before writing any code for this skill**, and copy from it instead of rebuilding the classes from the table below.

| File | Role |
|------|------|
| `WebConfig.java` | Immutable, validated config |
| `SnapshotStore.java` | Holds the current JSON bytes and ETag; written on the main thread, read by HTTP threads |
| `RateLimiter.java` | Token bucket per client with a bounded table |
| `ClientAddress.java` | Client key: trusts `X-Forwarded-For` only from listed proxies, canonical IPv6, /64 keys |
| `Responses.java` | Single place that writes responses and security headers |
| `RequestGuard.java` | Method check and rate limit in front of every handler |
| `JsonHandler.java` | Serves one snapshot with `ETag` / `If-None-Match` |
| `StaticPageHandler.java` | Serves a page bundled in the jar |
| `EmbeddedHttpServer.java` | Starts and stops the JDK `HttpServer` and its thread pool |
| `PlayersSnapshotTask.java` | Builds the player snapshot on the main thread |
| `WebPlugin.java` | Wiring |

## Recommended Directory Structure

```
src/main/
├── java/com/example/web/
│   ├── WebPlugin.java              ← Wiring (start in onEnable, stop in onDisable)
│   ├── WebConfig.java
│   ├── EmbeddedHttpServer.java     ← The only place in the project that uses HttpServer
│   ├── RequestGuard.java / RateLimiter.java / ClientAddress.java
│   ├── Responses.java / JsonHandler.java / StaticPageHandler.java
│   ├── SnapshotStore.java
│   └── PlayersSnapshotTask.java    ← The only class that touches Bukkit (main thread)
└── resources/
    ├── config.yml
    └── web/index.html              ← Optional, saved as UTF-8 without BOM
```

## Thread Safety

- **HTTP threads must not call any Bukkit API** (including `Bukkit.getOnlinePlayers()`, `Player#getName()`, `getConfig()`). Data they need is first converted to JSON bytes in the main-thread `PlayersSnapshotTask` and then published.
- Snapshots are **replaced as a whole**: `AtomicReference.set` publishes an immutable object, so handlers always see a complete one and no lock is needed. Never modify a published collection or array in place.
- Config is parsed into an immutable record at startup; changes to `bind`/`port`/`enabled` require a restart, and reload does not rebind.
- In `onDisable`, call `cancelTasks(this)` first, then `web.stop()`; `server.stop(0)` closes immediately, `shutdownNow()` interrupts the threads, and daemon threads will not hold up JVM exit.
- If the snapshot task throws, nothing is published that round and the old snapshot keeps being served; catching and logging inside the task is better than letting the scheduler print a stack trace.
- See [`references/paper-threading.md`](references/paper-threading.md).

## Security

- Defaults to `127.0.0.1`; public access goes through a reverse proxy (TLS, external rate limiting, access logs), and `X-Forwarded-For` is honored only after the proxy's address is added to `trusted-proxies`.
- Return only **publicly shareable** data; never include UUIDs paired with IPs, coordinates, permissions, or any write operation. Read-only, no sessions, no cookies.
- The player list skips players that carry the `vanished` metadata (set by some vanish plugins; adjust `VANISHED_METADATA` or filter on your own rule), so vanished staff are not published.
- Only GET/HEAD are allowed; other methods get 405 with an `Allow` header.
- CORS is off by default. Set `cors-origin` only when browsers need cross-origin reads, and prefer a single origin over `*`.
- If authentication is also needed, do the token comparison after rate limiting and use `MessageDigest.isEqual` (constant-time comparison).
- Always save static pages as **UTF-8 without BOM** (`StaticPageHandler.load` strips a BOM again as a safeguard), and send responses with `charset=utf-8` and `X-Content-Type-Options: nosniff`. HTML responses also get a Content-Security-Policy (inline script and style allowed, no external loads, no framing), `X-Frame-Options: DENY` and `Referrer-Policy: no-referrer`; loosen the policy in `Responses.HTML_CSP` only if your page needs more.

## Fallback

| Error | Cause | Solution |
|------|------|------|
| `java.net.BindException: Address already in use` | Port already in use (another plugin/process) | `EmbeddedHttpServer.start()` already catches it: logs a warning, returns false, and disables the feature; change `web.port` and restart |
| Always returns 503 | The snapshot task is not scheduled, or throws on every build | Confirm `runTaskTimer` is scheduled; check console exceptions; catch and log inside the task |
| Server lag, `ConcurrentModificationException`, odd Bukkit async exceptions | A handler touched Bukkit or a shared mutable collection | Read Bukkit only in `PlayersSnapshotTask`; convert to JSON before publishing |
| Everyone is rate limited (429) | Behind a reverse proxy, all requests come from `127.0.0.1` | Add the proxy IP to `trusted-proxies` and have the proxy set `X-Forwarded-For` |
| IPv6 visitors from one network share a limit | Intended: the key is the /64 prefix, because one subscriber owns a whole /64 | Raise the limit, or change `ClientAddress.key` |
| Rate limiting is easily bypassed | `X-Forwarded-For` from arbitrary sources is trusted | Honor the header only for socket addresses in `trusted-proxies` (`ClientAddress`) |
| Garbled text in the browser | Page saved as UTF-16 / with BOM, or `charset` missing | Save as UTF-8 without BOM; include `charset=utf-8` in the response `Content-Type` |
| Browser CORS error | Frontend domain differs from the API origin | Set `cors-origin` to the frontend origin, or have the reverse proxy serve the page and API on the same domain |
| Threads linger / port still occupied after shutdown | `onDisable` did not call `stop()` | `server.stop(0)` + `executor.shutdownNow()`; use daemon threads |
| No rebind after `/reload` | By design: bind/port changes require a restart | Restart the server |
