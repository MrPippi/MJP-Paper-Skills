# Paper Resource Pack

## Purpose

Since 1.20.3 a server can send resource packs while the client is still in the **configuration phase**, before the player enters the world. Sent there, the player sees one loading screen and joins with the pack applied: no in-game reload, no textures popping in, no moment where custom items look wrong.

What the server does (read from the Paper 26.3 build 273 sources):

| Behavior | Detail |
|------|------|
| `AsyncPlayerConnectionConfigureEvent` | Fired on a virtual thread per connection; configuration does not finish until every handler returns, so **blocking in the handler holds the client on the loading screen** |
| Responses during configuration | Only the request's Adventure `ResourcePackCallback` is called; `PlayerResourcePackStatusEvent` is **not** fired (there is no `Player` yet) |
| Responses in game | The callback first, then `PlayerResourcePackStatusEvent` |
| `required(true)` | Only changes the client prompt; the server disconnects on decline only for the `server.properties` pack, so enforce plugin packs yourself |
| Hash | At most 40 characters (SHA-1); longer throws `IllegalArgumentException` |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: `AsyncPlayerConnectionConfigureEvent`, `PlayerConfigurationConnection`, Adventure `ResourcePackRequest` / `ResourcePackCallback` have identical signatures; compile-verified on both
- Needs a connected player, so there is no automated runtime test
- **Spigot**: no configuration-phase event and no Adventure; use `Player#addResourcePack` after join

---

## Generated Code

### PackDelivery.java (send during configuration and wait)

```java
@EventHandler
public void onConfigure(AsyncPlayerConnectionConfigureEvent event) {   // virtual thread, blocking is fine
    PlayerConfigurationConnection connection = event.getConnection();
    connection.getAudience().sendResourcePacks(request(current, (packId, status, audience) -> {
        if (!status.intermediate()) {
            results.get(packId).complete(status);                       // SUCCESSFULLY_LOADED, DECLINED, ...
        }
    }));
    awaitAll(results);                                                  // up to 2 minutes on the loading screen
    if (pack.required() && status != ResourcePackStatus.SUCCESSFULLY_LOADED) {
        connection.disconnect(refusal(status));                         // before the player joins
    }
}
```

### PackSpec.java (stable UUID)

```java
public static UUID idFor(String name) {    // same name, same UUID: a resend replaces the pack instead of stacking it
    return UUID.nameUUIDFromBytes(("resource-pack:" + name).getBytes(StandardCharsets.UTF_8));
}
```

---

## Rules

- Send and wait in `AsyncPlayerConnectionConfigureEvent`, not in `PlayerJoinEvent`; during configuration use only `getConnection()` (profile, audience, disconnect), never the world
- Bound the wait so a client that never answers is not held forever
- Track status with the request callback; `PlayerResourcePackStatusEvent` fires in the game phase only
- Enforce required packs yourself: disconnect on decline or failure
- Derive the UUID from the name; to update, keep the name and change the file and its SHA-1, and `replace(true)` removes packs dropped from the list
- The SHA-1 must be of the exact file served; the URL must be a direct download (not a Dropbox / Google Drive page)
- Add minigame packs with `ResourcePackRequest.addingRequest` and remove them with `removeResourcePacks(id)`, leaving the main pack alone
- Hashing or downloading a file is blocking I/O: never on a tick thread
