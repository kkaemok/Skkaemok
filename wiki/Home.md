Skkaemok is a Skript addon for Paper. It changes player nametags, chat names, tab-list names and skins, globally or for one viewer at a time.

![Five nicknamed players seen from a real client](images/nametags/overview.png)

## Pages

- [[Syntax]]: every Skript pattern Skkaemok supports, grouped by task, with examples.
- [[How It Works]]: name resolution, per-viewer packets, scoreboard teams, storage and testing.
- [[Nametag Tests]]: gradient, long, multi-word, viewer-only and hidden nametags, and the tab list.
- [[Command Tests]]: nicknames as command arguments, Tab completion in the chat bar, `/skkaemok inspect`, and join and leave messages.
- [[Known Limitations]]: behavior that is expected and has a workaround, supported versions, networks and large servers.
- [[Test Setup]]: the server, plugins, client and Skript commands used for these tests, so you can repeat them.

## Quick example

```applescript
command /knight:
    trigger:
        set nick of player to "<gradient:#fe1010:#1550ee>Knight of the Eclipse and the Dawn</gradient>"
```

The full nickname appears above the player's head, in chat and in the tab list. It can be typed in commands such as `/tp "Knight of the Eclipse and the Dawn"`. Installation and configuration are in the [README](https://github.com/kkaemok/Skkaemok#readme). Every syntax is on [[Syntax]].
