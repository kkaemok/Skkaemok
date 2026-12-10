This page lists every Skript pattern Skkaemok registers, grouped by task. The patterns are copied from the plugin's source.

## How to read the patterns

- `[...]` is optional, `(a|b)` means one of the choices, and `%type%` is a value.
- `%player%` must be online. `%offlineplayer%` also accepts players who are offline. A plural type such as `%offlineplayers%` accepts a list, for example `all players` or `{_team::*}`.
- In `... of X for Y`, X is the **target** and Y is the **viewer**. A value set for a viewer is seen only by that viewer. Without a viewer, the value is global.
- The optional `skkaemok` word, as in `set skkaemok nick of player to "Knight"`, avoids clashes with other addons.
- Text accepts MiniMessage (`<gradient:#fe1010:#1550ee>Knight</gradient>`) and legacy codes (`&aKnight`), depending on `format.nickname` in `config.yml`.

Getters for names follow the same order: the viewer's override, then the global value, then the real account name.

## Nicknames

A nickname sets the nametag, chat name and tablist name together.

```text
[skkaemok] nick of %offlineplayers% for %offlineplayer%
[skkaemok] nick of %offlineplayers%
set [skkaemok] nick of %offlineplayers% to %string%
set [skkaemok] nick of %offlineplayers% for %offlineplayer% to %string%
set [skkaemok] nick of %offlineplayers% to %string% for %timespan%
set [skkaemok] nick of %offlineplayers% for %offlineplayer% to %string% for %timespan%
reset [skkaemok] nick of %offlineplayers% for all viewers
```

`nick of` can also be reset and deleted, which clears the three names and keeps the skin. `for all viewers` removes every viewer-specific override and keeps the global value.

```applescript
set nick of player to "<gradient:#fe1010:#1550ee>Knight</gradient>"
set nick of player for {_viewer} to "Stranger"
set nick of player to "Disguised" for 30 seconds
set nick of all players to "Knight"
send nick of player
reset nick of player for {_viewer}
reset nick of player for all viewers
delete nick of player
```

### Reading a nickname

```text
[the] (plain|visible) [skkaemok] nick of %offlineplayer% for %offlineplayer%
[the] (plain|visible) [skkaemok] nick of %offlineplayer%
[the] [skkaemok] profile name of %player% for %player%
[the] (remaining|left) [skkaemok] nick (time|duration) of %offlineplayer% for %offlineplayer%
[the] (remaining|left) [skkaemok] nick (time|duration) of %offlineplayer%
```

- `plain nick` returns the visible text without formatting.
- `profile name` returns the up-to-16-character profile name the viewer's client holds. It is meant for diagnostics.
- `remaining nick time` is the time left on a temporary nickname, or nothing when the nickname is permanent.

```applescript
send plain nick of player
send profile name of player for {_viewer}
send "Disguise ends in %remaining nick time of player%" to player
```

## Nametag, tablist name and chat name

Each name can also be set on its own. These expressions return the effective value and accept `set`, `reset` and `delete`.

```text
nametag of %player%
nametag of %player% for %player%
nametag of %player% for all players
tablist name of %player%
tablist name of %player% for %player%
tablist name of %player% for all players
chat name of %player%
chat name of %player% for %player%
chat name of %player% for all players
```

`for all players` is the same as the global value.

```applescript
set nametag of player to "&cRed Knight"
set tablist name of player for {_viewer} to "Unknown"
reset chat name of player for all players
```

These older effects take the target as a name and remain for compatibility:

```text
set nametag of %player% to %string%
set nametag of %string% to %string%
reset nametag of %player%
reset nametag of %string%
set tablist name of %player% to %string%
set tablist name of %string% to %string%
reset tablist name of %player%
reset tablist name of %string%
set chat name of %player% to %string%
set chat name of %string% to %string%
reset chat name of %player%
reset chat name of %string%
```

## Skins

```text
set skin of %player% to %player%
set skin of %string% to %player%
set skin of %player% to %string%
set skin of %string% to %string%
set skin of %player% to url %string%
set skin of %string% to url %string%
set skin of %player% for %player% to %player%
set skin of %player% for %player% to %string%
set skin of %player% for %player% to url %string%
reset skin of %player%
reset skin of %string%
reset skin of %player% for %player%
```

A `%string%` source is a Minecraft username, looked up through Mojang. A `url` source is uploaded through MineSkin, as configured in `config.yml`.

```applescript
set skin of player to "Notch"
set skin of player for {_viewer} to url "https://example.com/skin.png"
reset skin of player
```

### Requesting a skin

These start the lookup and return at once with the result `pending`. Use the `skin applied` and `skin request failed` events to see how it ended.

```text
request [skkaemok] skin of %offlineplayer% from username %string%
request [skkaemok] skin of %offlineplayer% for %offlineplayer% from username %string%
request [skkaemok] skin of %offlineplayer% from url %string%
request [skkaemok] skin of %offlineplayer% for %offlineplayer% from url %string%
```

### Reading a skin

```text
[the] [skkaemok] skin url of %offlineplayer% for %offlineplayer%
[the] [skkaemok] skin url of %offlineplayer%
[the] [skkaemok] skin texture of %offlineplayer% for %offlineplayer%
[the] [skkaemok] skin texture of %offlineplayer%
```

`skin texture` is the raw base64 `textures` value. `skin url` is the skin URL decoded from it. An offline player without a skin override returns nothing.

## Hiding nametags

```text
hide [skkaemok] nametag of %players% (from|for) %players%
show [skkaemok] nametag of %players% (to|for) %players%
```

Hiding affects only the listed viewers. The player stays in the tab list. Hidden nametags last until the viewer or the target leaves, or until the server restarts.

```applescript
on join:
    hide nametag of player from all players
```

## Appearances and presets

An appearance is the nametag, chat name, tablist name and skin together.

### Several names at once

```text
apply [skkaemok] appearance to %offlineplayers% with nametag %string%[,] chat %string%[,] tablist %string% [and skin of %-player%] [for %-timespan%]
apply [skkaemok] appearance to %offlineplayers% for viewer %offlineplayer% with nametag %string%[,] chat %string%[,] tablist %string% [and skin of %-player%] [for %-timespan%]
```

```applescript
apply appearance to player with nametag "Knight", chat "Sir Knight", tablist "Knight"
apply appearance to player for viewer {_viewer} with nametag "Unknown", chat "Stranger", tablist "Unknown" for 20 seconds
```

### Copying another player's appearance

```text
copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% for viewer %offlineplayer% [for %-timespan%]
copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% [for %-timespan%]
```

```applescript
copy appearance of {_leader} to {_team::*}
copy appearance of {_leader} to player for viewer {_viewer} for 1 minute
```

### Presets

```text
save [skkaemok] appearance of %offlineplayer% as [preset] %string%
save [skkaemok] appearance of %offlineplayer% for %offlineplayer% as [preset] %string%
apply [skkaemok] appearance preset %string% to %offlineplayers% [for %-timespan%]
apply [skkaemok] appearance preset %string% to %offlineplayers% for viewer %offlineplayer% [for %-timespan%]
delete [skkaemok] appearance preset %string%
[all] [skkaemok] appearance presets
```

```applescript
save appearance of player as preset "knight"
apply appearance preset "knight" to all players
delete appearance preset "knight"
set {_presets::*} to all appearance presets
```

### Resetting and timers

```text
reset [skkaemok] appearance of %offlineplayers%
reset [skkaemok] appearance of %offlineplayers% for %offlineplayer%
reset [skkaemok] appearance of %offlineplayers% for all viewers
[the] (remaining|left) [skkaemok] appearance (time|duration) of %offlineplayer% for %offlineplayer%
[the] (remaining|left) [skkaemok] appearance (time|duration) of %offlineplayer%
```

`remaining appearance time` is the longest time left among the four parts, or nothing when none is temporary.

## Conditions

```text
%offlineplayers% (has|have) [a] [custom] nick[name] [for %-offlineplayer%]
%offlineplayers% (doesn't|does not|do not|don't) have [a] [custom] nick[name] [for %-offlineplayer%]
%player% has [a] custom nametag
%player% does(n't| not) have [a] custom nametag
%player% has [a] custom nametag for %player%
%player% does(n't| not) have [a] custom nametag for %player%
%player% has [a] custom tablist name
%player% does(n't| not) have [a] custom tablist name
%player% has [a] custom tablist name for %player%
%player% does(n't| not) have [a] custom tablist name for %player%
%player% has [a] custom chat name
%player% does(n't| not) have [a] custom chat name
%player% has [a] custom chat name for %player%
%player% does(n't| not) have [a] custom chat name for %player%
%player% has [a] custom skin
%player% does(n't| not) have [a] custom skin
%player% has [a] custom skin for %player%
%player% does(n't| not) have [a] custom skin for %player%
%player%'s [skkaemok] nametag is hidden (from|for) %player%
%player%'s [skkaemok] nametag (isn't|is not) hidden (from|for) %player%
```

- The `custom ...` conditions check only the stored value for that scope. If Steve has a global nametag and no value for Alex, `Steve has a custom nametag for Alex` is false.
- The nickname condition with a viewer is true when the viewer has an override or a global nickname exists, because the viewer sees either one.

```applescript
if player has a nick:
    send "Your nickname is %nick of player%" to player
if {_target} doesn't have a nick for {_viewer}:
    set nick of {_target} for {_viewer} to "Stranger"
```

## Finding players

```text
[all] [skkaemok] players with nick[name] %string% for %player%
[all] [skkaemok] players with nick[name] %string%
[skkaemok] player with nick[name] %string% for %player%
[skkaemok] player with nick[name] %string%
player with nametag %string%
player with nametag %string% for %player%
player with tablist name %string%
player with tablist name %string% for %player%
player with chat name %string%
player with chat name %string% for %player%
real name of %player%
original name of %player%
```

- **Who is searched:** online players only.
- **Matching:** exact and case-sensitive.
- **Nickname lookups:** formatting is ignored.
- **More than one match:** the single forms return nothing.
- **`real name` and `original name`:** always the account name.

```applescript
set {_knights::*} to all players with nick "Knight"
set {_target} to player with nickname arg-1 for player
send real name of player
```

## Change results

```text
[last] skkaemok change (result|status) of %offlineplayer%
[last] skkaemok change (result|status) of %offlineplayer% for %offlineplayer%
[last] skkaemok change (reason|message) of %offlineplayer%
[last] skkaemok change (reason|message) of %offlineplayer% for %offlineplayer%
```

The result is one of `success`, `unchanged`, `pending`, `invalid_name`, `too_long`, `reserved_alias`, `ambiguous_alias`, `invalid_skin`, `invalid_duration`, `unknown_preset`, `cancelled`, `busy`, `closed`, `storage_error` or `apply_failed`. The reason is a readable message.

```applescript
set nick of player to arg-1
if last skkaemok change result of player is not "success":
    send last skkaemok change reason of player to player
```

## Events

```text
[skkaemok] appearance chang(e|ing)
[skkaemok] appearance changed
[skkaemok] nametag chang(e|ing)
[skkaemok] nametag changed
[skkaemok] chat name chang(e|ing)
[skkaemok] chat name changed
[skkaemok] tablist name chang(e|ing)
[skkaemok] tablist name changed
[skkaemok] skin chang(e|ing)
[skkaemok] skin changed
[skkaemok] nick chang(e|ing)
[skkaemok] nick changed
[skkaemok] skin applied
[skkaemok] skin request fail[ed]
```

The `changing` events run before a change and can be cancelled, which stops the whole change. The `changed` events run after it succeeds.

### Event values

```text
appearance event (target|player)
appearance event viewer
appearance event old nametag
appearance event new nametag
appearance event old chat name
appearance event new chat name
appearance event old tablist name
appearance event new tablist name
appearance event cause
appearance event (reason|failure reason)
appearance event skin source
appearance event old skin source
appearance event new skin source
appearance event old skin texture
appearance event new skin texture
appearance event old skin signature
appearance event new skin signature
```

```applescript
on appearance changing:
    if appearance event new nametag is "Blocked":
        cancel event

on nametag changed:
    send "%appearance event old nametag% -> %appearance event new nametag%" to console

on skin request failed:
    send appearance event reason to console
```
