# Skkaemok

[![GitHub Downloads](https://img.shields.io/github/downloads/kkaemok/skkaemok/total?style=for-the-badge&label=GitHub%20Downloads&logo=github&color=181717)](https://github.com/kkaemok/skkaemok/releases)
[![Modrinth](https://img.shields.io/modrinth/dt/skkaemok?style=for-the-badge&label=Modrinth)](https://modrinth.com/plugin/skkaemok)
[![SpigotMC](https://img.shields.io/spiget/downloads/134313?style=for-the-badge&label=SpigotMC&color=ed8106)](https://www.spigotmc.org/resources/skkaemok.134313/)
[![bStats](https://img.shields.io/bstats/players/30391?style=for-the-badge&label=bStats)](https://bstats.org/plugin/bukkit/Skkaemok/30391)

Skkaemok is a Skript addon for Paper. It changes player nametags, tab-list names, chat names and skins, for everyone or for one viewer at a time.

![A gradient nickname above a player's head](wiki/images/nametags/gradient-long.png)

## Features

- **Nicknames:** one line changes the nametag, chat name and tab-list name. Names can be longer than 16 characters and use gradients, colors, spaces, Korean and other Unicode text.
- **Per-viewer names and skins:** show a different name or skin to each player.
- **Skins:** copy them from another player, or load them from a Minecraft username or an image URL.
- **Temporary changes:** they undo themselves after a set time.
- **Presets:** save and reuse appearances, or copy one player's appearance to others.
- **Hidden nametags:** hide a nametag from chosen players only.
- **Nicknames in commands:** they work in vanilla commands such as `/tp` and `/msg`, with Tab completion.
- **Events:** cancel or react to any change.
- **Other plugins:** vanilla scoreboard teams, LuckPerms prefixes and TAB keep working.

## Requirements

- Paper 1.21.5 or later, on Java 21 or newer
- [Skript](https://github.com/SkriptLang/Skript) 2.17.1 or later
- [PacketEvents](https://modrinth.com/plugin/packetevents) 2.14.0 or later
- Optional: LuckPerms and TAB

## Installation

1. Install Skript.
2. Put the Skkaemok JAR in `plugins/`.
3. Restart the server.

If PacketEvents is missing, Skkaemok downloads its latest stable 2.x release. Restart once more after the download finishes. To install PacketEvents yourself, set `dependencies.packetevents.auto-download: false` in `config.yml`. Do this when you run several servers, so each one has the same tested version.

On a Velocity or BungeeCord network, install Skkaemok on each Paper server. Each server keeps its own saved names, so give each one its own plugin folder. See [Known Limitations](https://github.com/kkaemok/Skkaemok/wiki/Known-Limitations#velocity-and-bungeecord-networks).

## Quick start

```applescript
command /nick [<text>]:
    trigger:
        if arg-1 is not set:
            send "Usage: /nick <name|reset>" to player
        else if arg-1 is "reset":
            reset nick of player
            send "Your nickname was reset." to player
        else:
            set nick of player to arg-1
            if last skkaemok change result of player is "success":
                send "You are now %plain nick of player%." to player
            else:
                send last skkaemok change reason of player to player

command /disguise <player>:
    trigger:
        # Only arg-1 sees the new name, and only for one minute.
        set nick of player for arg-1 to "<gray>Stranger" for 1 minute
```

Names accept MiniMessage styling, such as `<gradient:#fe1010:#1550ee>Knight</gradient>`, and legacy codes, such as `&aKnight`. Click, hover and other interactive tags stay as plain text in names.

Every syntax, with examples, is on the [Syntax](https://github.com/kkaemok/Skkaemok/wiki/Syntax) wiki page and on [SkriptHub](http://skripthub.net/docs/?addon=skkaemok).

## Good to know

- **Name lookup order:** a viewer's own value comes first, then the global value, then the real account name.
- **Typing nicknames in commands:** quote names with spaces, such as `/tp "Knight of the Eclipse"`. If two players share a nickname, use their account names.
- **Scoreboard teams:** the real team is never changed. Skkaemok sends each viewer a copy that carries the nickname.
- **Restarts:** hidden nametags last until either player leaves or the server restarts. Temporary changes also end on restart.
- **Chat:** player names in chat are replaced, but the text of chat messages is never changed.
- **Saved files:** if a file in the plugin folder fails to load, Skkaemok keeps its last values and won't overwrite the file. An empty file, or one holding only `null`, also counts as failed; an empty store is `{}`. `/skkaemok reload` lists the files that didn't load. Fix them, then reload again.
- **Skin URLs:** the saved source, logs and events show a skin URL without its query string. The full URL goes only to MineSkin. Keep `skin.url.allow-unsigned` off: an unsigned skin sends the whole URL to every player.

[How It Works](https://github.com/kkaemok/Skkaemok/wiki/How-It-Works) covers the details, and [Known Limitations](https://github.com/kkaemok/Skkaemok/wiki/Known-Limitations) lists what to watch out for.

## Commands and permissions

| Command | Permission | What it does |
|---|---|---|
| `/skkaemok reload` | `skkaemok.op` | Reloads `config.yml`, presets and saved names, and lists any file that did not load |
| `/skkaemok inspect <player> [viewer]` | `skkaemok.inspect` or `skkaemok.op` | Shows the names, skin, aliases and timers a viewer sees for a player |

Both permissions default to operators.

## Configuration

The settings you're most likely to change in `config.yml`:

| Setting | Default | Purpose |
|---|---|---|
| `format.nickname` | `auto` | How names are read: `auto`, `legacy` or `minimessage` |
| `output.nametag` | `%team_prefix%%prefix%%nickname%%suffix%%team_suffix%` | What a nametag is built from. `%prefix%` and `%suffix%` are LuckPerms metadata |
| `output.tablist` | `%prefix%%nickname%%suffix%` | What a tab-list name is built from |
| `names.reject-ambiguous-aliases` | `false` | Rejects a nickname that matches another online player's account name or nickname. Recommended on public servers |
| `format.nickname-tags` | `styles` | MiniMessage tags allowed in names: `styles` or `all` |
| `nickname-commands.private-message-plugin-commands` | `false` | Also lets other plugins' `/msg`, `/tell` and `/w` accept chat names |
| `skin.mineskin.api-key` | empty | Optional MineSkin key for skins loaded from URLs |
| `tab.integration` | `true` | Uses TAB's API for global tab-list names when TAB is installed |
| `tab.manage-names` | `true` | Set to `false` when another plugin owns the tab list, such as TAB on a proxy |
| `update-checker.enabled` | `true` | Tells operators when a new release is out |

## Documentation

- [Wiki](https://github.com/kkaemok/Skkaemok/wiki): syntax, how it works, and in-game test results with screenshots
- [Changelog](CHANGELOG.md)

## Building

```bash
./gradlew build
```

This runs the tests and writes the plugin JAR to `build/libs/`. The wiki's pages live in `wiki/`, and the `Publish wiki` workflow copies them to the GitHub wiki when they change on `main`.
