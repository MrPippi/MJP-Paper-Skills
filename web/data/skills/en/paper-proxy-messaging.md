# Paper Proxy Messaging

## Purpose

Backend servers behind BungeeCord or Velocity talk to the proxy through plugin messages on the `BungeeCord` channel: send a player to another server, ask how many players a server has, list the servers, forward custom data to other backends. The protocol is old and many failures produce no error:

| Trap | Detail |
|------|------|
| Needs a player | Plugin messages travel over a player's connection; with nobody online nothing can be sent or received |
| Silent drop | Paper only sends on channels the connection registered (`CraftPlayer#sendPluginMessage` checks `channels()`); the proxy registers `bungeecord:main` for its players. Not behind a proxy, or Velocity with `bungee-plugin-message-channel = false`: every message is dropped without an error |
| No request ids | Responses carry only the subchannel and arguments; match them yourself (`PlayerCount` by server name) and time out |
| `ALL` excludes you | `Forward` to `ALL` reaches only the other servers; a target with no players cannot receive it |

**Clients can forge plugin messages.** Paper gives a serverbound custom payload to every plugin that registered the channel, with no check that it came from the proxy. A modded client can send fake forwarded messages and fake responses (a forged `PlayerCount` completes the pending future with any value). The template therefore signs forwarded data (HMAC + timestamp, secret in `config.yml`) and turns forwarding off when the secret is missing, too short or still the placeholder; responses cannot be signed, so use them for display only.

Paper's `StandardMessenger` maps `BungeeCord` ↔ `bungeecord:main`, so plugins keep using `BungeeCord`; incoming messages are dispatched on the thread that processes packets (the main thread on Paper).

---

## Platform Requirements

- Paper 1.21.11 / 26.3: `Messenger`, `PluginMessageListener` have identical signatures; compile-verified on both
- Velocity needs `bungee-plugin-message-channel = true` in `velocity.toml`
- Without a proxy, `Player#transfer(host, port)` (1.20.5+) moves a player directly (the target needs `accepts-transfers=true`)
- Needs a proxy and players, so there is no automated runtime test

---

## Generated Code

### ProxyMessenger.java (matching requests and responses)

```java
public CompletableFuture<Integer> playerCount(String server) {
    return request("PlayerCount:" + server, encode("PlayerCount", server))   // matched by server name
            .thenApply(r -> Integer.parseInt(r[1]));
}

private CompletableFuture<String[]> request(String key, byte[] data) {
    Optional<? extends Player> carrier = carrier();                         // any online player
    if (carrier.isEmpty()) {
        return CompletableFuture.failedFuture(new NoCarrierException());
    }
    // queued per key, oldest completed first; 5 s timeout
    ...
}
```

### Back on the main thread

```java
messenger.playerCount("survival").whenCompleteAsync((count, error) -> {
    // error is set on timeout, with nobody online, or for an unknown server name
}, messenger.sync());   // main thread (Folia: global region)
```

---

## Rules

- Use the channel name `BungeeCord`; enable `bungee-plugin-message-channel` on Velocity
- Requests fail with nobody online: keep a cached value or use a database
- Match responses by subchannel and arguments and always time out; a timed-out future completes on the JDK timer thread, so return to the main thread with `whenCompleteAsync(..., sync())` before touching the world
- Send custom data with `Forward` and a namespaced subchannel (`example:announce`), at most 32767 bytes
- `ALL` excludes the sending server, so apply it locally too; store data that must arrive (purchases, bans) in a database
- Forwarded data is signed with HMAC-SHA256 over subchannel, timestamp and payload (constant-time compare, 30 s window; replays inside the window are possible, add a random id if that matters) and handlers only run for verified messages; still validate every field and length and never run commands from forwarded text
- Responses (`PlayerCount`, `GetServers`, `GetServer`) can be forged by any client; never base security decisions on them
- The `player` in `onPluginMessageReceived` is the carrier connection, not the player the message is about
