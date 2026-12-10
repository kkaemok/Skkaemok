These screenshots come from a vanilla Minecraft 1.21.8 client. It was joined to a Paper 1.21.8 server running Skkaemok 1.9, Skript 2.17.1 and PacketEvents 2.14.0. The player taking the screenshots is `Tester`. Each nickname belongs to a separate test player. See [[Test Setup]] for details.

All five cases passed. A second test connection recorded the nametag and tab-list packets the server sent, and they matched what the client drew.

## Summary

| Case | Skript | Result |
|---|---|---|
| Short gradient | `set nick of player to "<gradient:#fe1010:#1550ee>Knight</gradient>"` | Pass |
| Long gradient (34 characters) | `set nick of player to "<gradient:#fe1010:#1550ee>Knight of the Eclipse and the Dawn</gradient>"` | Pass |
| Multi-word, Korean and emoji | `set nick of player to "기사 👩‍🚀 Long Nickname of the Eclipse"` | Pass (the emoji is drawn as boxes, see below) |
| Viewer-only nickname | `set nick of {_target} for {_viewer} to "<aqua>Only Tester Sees This"` | Pass |
| Hidden nametag | `hide nametag of {_target} from {_viewer}` | Pass |

## Short gradient

The red-to-blue gradient covers the whole name.

![Gradient nametag "Knight"](images/nametags/gradient-short.png)

## Long gradient

Minecraft limits a profile name to 16 characters. Skkaemok splits a longer nickname between the profile name and the scoreboard team prefix and suffix. The full 34-character name shows in one piece, with one continuous gradient.

![Long gradient nametag "Knight of the Eclipse and the Dawn"](images/nametags/gradient-long.png)

## Multi-word name with Korean and an emoji

Every word shows, including the Korean `기사`. The astronaut emoji `👩‍🚀` is drawn as small boxes because Minecraft's font has no glyph for it. The server sends the correct characters.

![Multi-word nametag](images/nametags/multi-word.png)

## Viewer-only nickname

This player's global nickname is `Public Name`. A viewer-specific override is set for `Tester`. `Tester` sees the aqua override.

![Nickname only Tester can see](images/nametags/viewer-only.png)

## Hidden nametag

The nametag is hidden from `Tester` only. Nothing is drawn above the player's head. The condition `{_target}'s nametag is hidden from {_viewer}` returned true.

![Player with a hidden nametag](images/nametags/hidden.png)

## Tab list

The tab list shows the same names, including both gradients and the viewer-only name. Hiding a nametag does not remove the player from the tab list, so `You should not see me` still appears there.

![Tab list with nicknames](images/nametags/tab-list.png)
