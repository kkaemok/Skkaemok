The [[Nametag Tests]] and [[Command Tests]] were run on Linux with the setup below. All components ran on one machine.

## Server

| Component | Version |
|---|---|
| Paper | 1.21.8, build 60 |
| Skkaemok | 1.9, built from `main` |
| Skript | 2.17.1 |
| PacketEvents | 2.14.0 (Spigot build) |

`server.properties` settings that differ from the defaults:

```properties
online-mode=false
server-ip=127.0.0.1
level-type=minecraft:flat
difficulty=peaceful
gamemode=creative
```

`online-mode=false` lets offline test accounts join. Keep it only on a server that is bound to `127.0.0.1` and used for testing.

## Client and test players

- **Client:** the vanilla Minecraft 1.21.8 client with an offline profile named `Tester`, the player who took the screenshots. `Tester` is an operator.
- **Test players:** [Mineflayer](https://github.com/PrismarineJS/mineflayer) connections named `Gradient_Bot`, `LongGrad_Bot`, `MultiWord_Bot`, `Private_Bot` and `Hidden_Bot`, one per test case.
- **Packet recorder:** one more connection, `Watcher`, recorded the team, player-info and chat packets it received. This checked that the server sent what the client drew.

## Skript test commands

These console commands set each case. Save the script in `plugins/Skript/scripts/`.

```applescript
command /tnick <player> <text>:
    executable by: console
    trigger:
        set nick of arg-1 to arg-2
        send "%arg-1% -> %nick of arg-1% | plain: %plain nick of arg-1% | result: %last skkaemok change result of arg-1%" to console

command /tviewnick <player> <player> <text>:
    executable by: console
    trigger:
        set nick of arg-1 for arg-2 to arg-3
        send "%arg-1% for %arg-2% -> %nick of arg-1 for arg-2% | result: %last skkaemok change result of arg-1 for arg-2%" to console

command /thide <player> <player>:
    executable by: console
    trigger:
        set {_target} to arg-1
        set {_viewer} to arg-2
        hide nametag of {_target} from {_viewer}
        if {_target}'s nametag is hidden from {_viewer}:
            send "hidden %{_target}% from %{_viewer}%: true" to console
```

The cases were set up from the server console:

```
tnick Gradient_Bot <gradient:#fe1010:#1550ee>Knight</gradient>
tnick LongGrad_Bot <gradient:#fe1010:#1550ee>Knight of the Eclipse and the Dawn</gradient>
tnick MultiWord_Bot 기사 👩‍🚀 Long Nickname of the Eclipse
tnick Private_Bot Public Name
tviewnick Private_Bot Tester <aqua>Only Tester Sees This
tnick Hidden_Bot <gold>You should not see me
thide Hidden_Bot Tester
```

Nicknames, including viewer-specific ones, are saved and survive a restart. Hidden nametags are session-only by design, so `thide` was run again after each restart.

The repository also has a Skript smoke test, `src/test/resources/runtime/nickname-smoke.sk`, which uses Skkaemok's syntax. Load it on a test server and check that it parses without errors.
