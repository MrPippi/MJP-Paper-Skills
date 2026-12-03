# Paper Chat Renderer

## Purpose

Chat on Paper goes through three stages, each with its own rules. Mixing them up leads to overwritten formats, players making others run commands through `<click>` tags, or world access from the chat thread:

| Stage | Event / API | Use it for | Do not |
|------|------|------|------|
| 1. Decorate the typed text | `AsyncChatDecorateEvent#result(Component)` | Colors, emoji, links in the message body | Add the player name or prefix here |
| 2. Choose who receives it | `AsyncChatEvent#viewers()` (mutable `Set<Audience>`) | Channels, ignore lists, local chat | Send the message yourself and cancel the event |
| 3. Render the line | `AsyncChatEvent#renderer(ChatRenderer)` | Name, prefix, channel tag, per-viewer highlights | Touch the world or block |

What the server does with the result (read from Paper 26.3 build 273's `ChatProcessor`):

| Behavior | Detail |
|------|------|
| Thread | Player chat runs on the `chatExecutor` pool (`isAsynchronous()` is true); `Player#chat` called on the main thread fires the same event synchronously |
| Render calls | A viewer-aware `ChatRenderer` is called once **per viewer**, console included (an `Audience`, not a `Player`); `ChatRenderer.viewerUnaware` is called once |
| Chat type | The default renderer uses the vanilla `chat` type (the client draws `<name> message`); any other renderer uses `paper:raw`, so **your output is the whole line** |
| Signed message | Changing the message or the renderer sends your text as the *unsigned content* of the player's signed message; clients show a gray "modified" indicator with the original text on hover, unless only styling changed and the plain text is the same |

---

## Platform Requirements

- Paper 1.21.11 / 26.3: `AsyncChatEvent`, `AsyncChatDecorateEvent`, `ChatRenderer` have identical signatures; 26.3 ships Adventure 5.2 and 1.21.11 Adventure 4.26, and every call used exists in both; compile-verified on both
- No world access and no scheduler in the chat path, so the template also runs on Folia
- Chat needs a connected player, so there is no automated runtime test
- **Spigot**: only `AsyncPlayerChatEvent` with a string format; none of this API exists there

---

## Generated Code

### ChatInput.java (tags players may use)

```java
private static final MiniMessage COLOR = MiniMessage.builder()
        .tags(TagResolver.resolver(StandardTags.color(), StandardTags.decorations(), StandardTags.reset()))
        .build();                                   // no click, hover or insert: <click:run_command> would run commands for others

@EventHandler(ignoreCancelled = true)
public void onDecorate(AsyncChatDecorateEvent event) {
    if (event.player() != null && event.player().hasPermission("chat.format.color")) {
        String typed = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        event.result(COLOR.deserialize(typed));    // styling only, same plain text -> no "modified" indicator
    }
}
```

### ChatFormatter.java (channels, ignore, rendering)

```java
@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
public void onChat(AsyncChatEvent event) {
    UUID senderId = event.getPlayer().getUniqueId();
    Channel channel = state.channel(senderId);
    event.viewers().removeIf(viewer -> viewer instanceof Player player       // the console stays, so chat is logged
            && !player.getUniqueId().equals(senderId)
            && (!channel.canUse(player) || state.ignores(player.getUniqueId(), senderId)));
    event.renderer(new Renderer(style.format(channel), style.mentionColor()));
}

// Called once per viewer: pure, no I/O
public Component render(Player source, Component sourceDisplayName, Component message, Audience viewer) {
    Component body = viewer instanceof Player player && !player.equals(source)
            ? highlightMention(message, player.getName(), mentionColor) : message;
    return MINI_MESSAGE.deserialize(format,                                   // written by admins
            Placeholder.component("name", sourceDisplayName),
            Placeholder.component("message", body));                          // player text inserted as a component, never parsed
}
```

---

## Rules

- Use `AsyncChatEvent`, not the deprecated `AsyncPlayerChatEvent`; when a plugin listens to the old event, it fires first and its format becomes a renderer
- On the chat thread, read only the event, player names / UUIDs / permissions and concurrent plugin state; **never** read or change the world, entities or locations. Need positions (local chat)? Keep a snapshot updated on the player's own thread
- With a replaced renderer (`paper:raw`) put the name in the format yourself, exactly once
- Parse player input only with a `MiniMessage` limited to styling tags; insert player text into admin formats with `Placeholder.component`
- When filtering viewers remove only `Player`s and keep the sender and the console; cancel muted messages at `LOWEST` so loggers and bridges with `ignoreCancelled = true` skip them
- Do not hide words by editing `message()`: the original stays readable on hover; cancel instead
- Deleting messages: when `signedMessage().canDelete()` is true keep `signature()`, then `Bukkit.getServer().deleteMessage(signature)` removes it from every online client; not possible in offline mode or with `enforce-secure-profile: false`
- `/me` and `/say` fire `AsyncChatCommandDecorateEvent` (its own handler list); listen to it too if commands need the same formatting
