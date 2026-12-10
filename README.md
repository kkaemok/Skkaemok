# Skkaemok

[![GitHub Downloads](https://img.shields.io/github/downloads/kkaemok/skkaemok/total?style=for-the-badge&label=GitHub%20Downloads&logo=github&color=181717)](https://github.com/kkaemok/skkaemok/releases)
[![Modrinth](https://img.shields.io/modrinth/dt/skkaemok?style=for-the-badge&label=Modrinth)](https://modrinth.com/plugin/skkaemok)
[![SpigotMC](https://img.shields.io/spiget/downloads/134313?style=for-the-badge&label=SpigotMC&color=ed8106)](https://www.spigotmc.org/resources/skkaemok.134313/)
[![bStats](https://img.shields.io/bstats/players/30391?style=for-the-badge&label=bStats)](https://bstats.org/plugin/bukkit/Skkaemok/30391)

Skkaemok is a Java addon for Skript on Paper. It controls player nametags,
tablist names, chat names, and skins, including values that differ for each
viewer.

In-game test results with screenshots are on the
[wiki](https://github.com/kkaemok/Skkaemok/wiki). Its pages live in `wiki/`
and are published by the `Publish wiki` workflow when they change on `main`.

## Requirements

- Java 21 or newer (use the Java version required by your server)
- Paper 1.21.5 or later
- Skript 2.17.1 or a compatible later release
- PacketEvents 2.14.0 or a compatible later release
- LuckPerms and TAB are optional

Install the dependencies, put the Skkaemok JAR in `plugins/`, and restart the
server.

If PacketEvents is missing, Skkaemok downloads the latest stable official Spigot
JAR automatically. Restart the server once after the download finishes. Existing
PacketEvents installations are never replaced. Set
`dependencies.packetevents.auto-download: false` to install it manually.

## Name resolution

Nametag, tablist-name, and chat-name getters use the same resolution order:

```text
viewer-specific override
-> global custom value
-> real Minecraft account name
```

The conditions below inspect stored values instead. For example, if Steve has
the global nametag `깨목` and no Alex-specific value, `nametag of Steve for Alex`
returns `깨목`, while `Steve has a custom nametag for Alex` is false.

All player lookup expressions search online players only. If more than one
online player resolves to the requested visible name, the expression returns no
player instead of choosing one arbitrarily. Matching is exact and case-sensitive.

Native Brigadier player, entity, game-profile, and score-holder arguments also
accept nametag and chat-name aliases, including viewer-specific names. Real account
names, UUIDs, selectors, and fake score holders keep their native behavior. Command
completion offers the full usable nickname, including names longer than 16
characters. Quote names containing spaces, such as `/tp "Knight of Eclipse"`.
Suggestions stop once a space is typed inside an unclosed quote, because the
client parses the first word on its own. Type the first word, such as
`/tp "Knight`, and press Tab to complete the full name.
Aliases use the nickname's visible text and exclude LuckPerms and scoreboard
decorations. If two visible players share a nickname, use their account names.
This command integration needs source-aware Brigadier parsing (verified on Paper
1.21.8 and 26.2, and Leaf 26.3). Older servers retain native command handling.

## Nicknames and appearances

`nick` changes the nametag, chat name, and tablist name together. It accepts
online and offline players, including viewer-specific overrides. The getter
returns the complete stored nickname, including any formatting syntax. It
checks the viewer's override, then the global nickname, then the account name.
`reset` and `delete` clear the three name overrides for the specified scope and
preserve the skin.

```skript
set nick of player to "Knight"
send nick of player
set {_nick} to nick of player
set nick of player to "TheLegendaryPlayerOfEclipse"
set nick of player for {_viewer} to "Stranger"
send nick of player for {_viewer}
set nick of player to "Disguised" for 30 seconds
reset nick of player
reset nick of player for {_viewer}
delete nick of player
set skkaemok nick of player to "Knight"
send skkaemok nick of player
```

The plain form returns the same nickname as visible text, without formatting.
The profile name is read-only and returns the profile name (at most 16 units)
that the viewer's client holds for an online target, as described below. When
the nametag team carries the whole nickname, the profile name is a
formatting-only entry of 16 legacy `§` characters, which has no visible text.
It is read on the server thread and is useful for diagnostics.

```skript
[the] (plain|visible) [skkaemok] nick of %offlineplayer% [for %offlineplayer%]
[the] [skkaemok] profile name of %player% for %player%
```

```skript
set nick of player to "<gradient:#fe1010:#1550ee>Knight</gradient>"
send plain nick of player
send visible nick of player for {_viewer}
send profile name of player for {_viewer}
```

### Several targets

`nick of`, `set nick of ... for <timespan>`, `apply appearance preset ... to`,
`reset appearance of`, `apply appearance to`, `copy appearance ... to` and the
`for all viewers` resets accept several target players. The viewer, and the
source of `save appearance` and `copy appearance`, stays one player. Every
target is validated and reported on its own, so one rejected name does not stop
the others. All the changes share one snapshot update, and each target's display
is refreshed once, after every value is stored. Setting a nickname for 50
players therefore sends one round of packets.

```skript
set nick of all players to "Knight"
set nick of {_team::*} for {_viewer} to "Enemy" for 30 seconds
apply appearance preset "knight" to all players
reset appearance of {_team::*}
reset nick of all players
send nick of all players
```

Names can use up to 1024 UTF-16 units of input, including formatting. After
parsing the nickname, Skkaemok uses a grapheme-aligned profile fragment of at
most 16 UTF-16 units and puts the remaining text into the team components. A
formatted name or a name with no available fragment can use a formatting-only
profile entry so the team component carries the whole nickname and its styles.
The underlying client font and Minecraft's text renderer determine which
Unicode glyphs and emoji sequences are displayed. Command input is also
subject to the client's command length limit.

Appearance presets capture the raw overrides for all three name channels and
any stored skin texture. Applying a preset validates the complete change before
writing values, then refreshes the player profile once. A missing value restores
inheritance; it does not copy the source player's real account name.

```skript
save appearance of player as preset "knight"
save appearance of player for {_viewer} as preset "stranger"
apply appearance preset "knight" to player
apply appearance preset "stranger" to player for viewer {_viewer} for 30 seconds
reset appearance of player
reset appearance of player for {_viewer}
delete appearance preset "knight"
set {_presets::*} to all appearance presets
```

To remove every viewer-specific override of a player at once, reset it for all
viewers. Global values stay. `nick` clears the three name channels; `appearance`
also clears viewer-specific skins. Running timers for those viewer scopes end.
All viewers are updated in one snapshot refresh, and each affected viewer gets
one display update. The combined result is recorded as the target's global
`last skkaemok change result`.

```skript
reset nick of player for all viewers
reset appearance of all players for all viewers
```

To copy one player's appearance to others, use `copy appearance`. It copies the
raw nickname, chat-name, tablist-name and skin overrides in one validated
change, the same way saving a preset and applying it would. A value the source
does not override restores inheritance on the target. `reset appearance`
restores the target's own account appearance, and a timed copy restores the
previous values when it expires. With a viewer, the source's overrides for that
viewer are copied into the targets' overrides for that viewer.

```skript
copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% [for %timespan%]
copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% for viewer %offlineplayer% [for %timespan%]
```

The viewer needs the `viewer` keyword, like `apply appearance preset`. After a
bare `for`, a variable could be either a viewer or a duration, so that position
is always read as the duration.

```skript
copy appearance of {_leader} to {_team::*}
copy appearance of {_leader} to player for 30 seconds
copy appearance of {_leader} to player for viewer {_viewer} for 1 minute
```

For a direct batch, supply the names together. The optional skin source must be
an online player with an available skin texture. Without it, the stored skin is
kept. URL and username skins can be resolved first and saved in a preset.

```skript
apply appearance to player with nametag "Knight", chat "Sir Knight", tablist "Knight"
apply appearance to player with nametag "Knight", chat "Sir Knight", tablist "Knight" and skin of {_source}
apply appearance to player for viewer {_viewer} with nametag "Unknown", chat "Stranger", tablist "Unknown" for 20 seconds
```

Temporary changes stack separately for each channel. Expiry is checked once per
second and restores the next
unexpired layer or the previous raw value. A later permanent change takes
ownership of its channel and cannot be undone by an older timer. Expiry also
works while players are offline. Temporary changes end on plugin disable or
server restart; recovery data restores their base values after an interrupted
shutdown.

The remaining time of a temporary change is a timespan, or nothing when the
current value is not temporary:

```skript
[the] (remaining|left) [skkaemok] nick (time|duration) of %offlineplayer% [for %offlineplayer%]
[the] (remaining|left) [skkaemok] appearance (time|duration) of %offlineplayer% [for %offlineplayer%]
```

The nick form follows the nametag channel, which is what `nick of` returns. The
appearance form returns the longest remaining time among the nametag, chat,
tablist and skin. Each field counts the layer that is currently shown, so the
result is the time until the current value changes. With a viewer, a field
without its own viewer value follows the global timer. Expiry runs once per
second, so the result can be zero briefly before the value is restored.

```skript
set nick of player to "Disguised" for 30 seconds
send "Disguise ends in %remaining nick time of player%" to player
if remaining appearance time of player for {_viewer} is not set:
    send "No temporary appearance." to {_viewer}
```

Presets are stored in `appearance-presets.json`. Existing name and skin files
keep their formats. Offline edits use player UUIDs and take effect on join.

## Change results and events

```skript
set {_status} to last skkaemok change result of player
set {_reason} to last skkaemok change reason of player
set {_status} to last skkaemok change result of player for {_viewer}

on appearance changing:
    if appearance event new nametag is "Blocked":
        cancel event

on nametag changed:
    set {_target} to appearance event target
    set {_viewer} to appearance event viewer
    set {_old} to appearance event old nametag
    set {_new} to appearance event new nametag
    set {_cause} to appearance event cause

on skin applied:
    send "Skin applied." to console

on skin request failed:
    send appearance event reason to console
```

Before-change events (`appearance changing`, `nick changing`, `nametag changing`,
`chat name changing`, `tablist name changing`, and `skin changing`) can cancel the
complete batch. Their corresponding `changed` events run after a successful
change. Expiry and startup recovery restore values without a cancellable event;
they still publish changed events. A change to the same target/viewer scope from
inside its change event is rejected as `busy` to prevent recursive updates.

Event expressions expose `target`, optional `viewer`, `old nametag`, `new nametag`,
`old chat name`, `new chat name`, `old tablist name`, `new tablist name`, and `cause`.
Skin changes also expose old/new `skin source`, `skin texture`, and `skin signature`.
Skin failures additionally expose `reason` and `skin source`. Events run on the
server thread. `skin applied` reports a stored/server-profile change, rather than
an acknowledgment from every viewer's client.

Results include `success`, `unchanged`, `pending`, `invalid_name`, `too_long`,
`reserved_alias`, `ambiguous_alias`, `invalid_skin`, `invalid_duration`,
`unknown_preset`, `cancelled`, `busy`, `closed`, `storage_error`, and `apply_failed`.
Remote skin requests return `pending`; use their events for completion.

```skript
request skin of {_offlinePlayer} from username "Notch"
request skin of player for {_viewer} from url "https://example.com/skin.png"
```

Names require visible text and reject control characters and most invisible
format characters. Joiners and emoji tags are allowed in Unicode text.
`names.reject-reserved-aliases`
rejects native selector/score-holder aliases by default.
`names.reject-ambiguous-aliases` optionally rejects collisions with another
visible player's account name or alias. Duplicate display names remain allowed
by default, while ambiguous command aliases never resolve.

`/skkaemok inspect <account name or UUID> [viewer account name or UUID]` shows the
effective names, override sources, skin request status, usable aliases, temporary
fields, and last result. It requires `skkaemok.inspect` or `skkaemok.op`. Unknown
offline players can be inspected by UUID without a remote username lookup.

## Changeable name expressions

These expressions return the effective value and accept `set`, `reset`, and
`delete` changers.

```skript
# Nametag
nametag of %player%
nametag of %player% for %player%
nametag of %player% for all players

set nametag of %player% to %string%
set nametag of %player% for %player% to %string%
set nametag of %player% for all players to %string%
reset nametag of %player%
reset nametag of %player% for %player%
reset nametag of %player% for all players

# Tablist name
tablist name of %player%
tablist name of %player% for %player%
tablist name of %player% for all players

set tablist name of %player% to %string%
set tablist name of %player% for %player% to %string%
set tablist name of %player% for all players to %string%
reset tablist name of %player%
reset tablist name of %player% for %player%
reset tablist name of %player% for all players

# Chat name
chat name of %player%
chat name of %player% for %player%
chat name of %player% for all players

set chat name of %player% to %string%
set chat name of %player% for %player% to %string%
set chat name of %player% for all players to %string%
reset chat name of %player%
reset chat name of %player% for %player%
reset chat name of %player% for all players
```

`for all players` is an alias for the global value. The older effect forms with
a `%string%` target remain available for compatibility:

```skript
set nametag of %string% to %string%
reset nametag of %string%
set tablist name of %string% to %string%
reset tablist name of %string%
set chat name of %string% to %string%
reset chat name of %string%
```

## Conditions

Global conditions check only the global custom value. Per-viewer conditions
check only the explicit override for that target/viewer pair.

```skript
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
```

### Nickname condition

```skript
%offlineplayers% (has|have) [a] [custom] nick[name] [for %-offlineplayer%]
%offlineplayers% (doesn't|does not|do not|don't) have [a] [custom] nick[name] [for %-offlineplayer%]
```

Without a viewer, only the global nickname counts. With a viewer, the condition
is true when that viewer has its own override or when a global nickname exists,
because the viewer sees that nickname. This differs from the nametag
conditions above, which check only the explicit override. With several players,
every listed player must match.

```skript
if player has a nick:
    send "Your nickname is %nick of player%" to player
if all players have a nickname for {_viewer}:
    send "Everyone is disguised for you." to {_viewer}
if {_target} doesn't have a nick for {_viewer}:
    set nick of {_target} for {_viewer} to "Stranger"
```

## Lookup and account-name expressions

```skript
player with nametag %string%
player with nametag %string% for %player%
player with tablist name %string%
player with tablist name %string% for %player%
player with chat name %string%
player with chat name %string% for %player%

real name of %player%
original name of %player%
```

The real/original expressions always return `Player#getName()`, independent of
all Skkaemok overrides.

### Lookup by nickname

```skript
[all] [skkaemok] players with nick[name] %string% [for %player%]
[skkaemok] player with nick[name] %string% [for %player%]
```

These search online players by the nickname that `nick of` returns for the
viewer: the viewer's override, then the global nickname, then the account name.
Formatting is removed from the stored nickname and from the requested text, and
the remaining visible text must match exactly, including case. The plural form
returns every match. The single form returns no player when the nickname is
ambiguous.

```skript
set {_knights::*} to all players with nick "Knight"
set {_target} to player with nickname arg-1 for player
if {_target} is not set:
    send "No single player uses that nickname." to player
```

## Skins

```skript
set skin of %player% to %player%
set skin of %player% to %string%
set skin of %player% to url %string%
reset skin of %player%

set skin of %player% for %player% to %player%
set skin of %player% for %player% to %string%
set skin of %player% for %player% to url %string%
reset skin of %player% for %player%
```

The first player is the target and the player after `for` is the viewer.
Username sources use Mojang profile data. URL sources use MineSkin according to
`config.yml`. The legacy `%string%` target forms remain supported globally:

```skript
set skin of %string% to %player%
set skin of %string% to %string%
set skin of %string% to url %string%
reset skin of %string%
```

### Reading a skin

```skript
[the] [skkaemok] skin url of %offlineplayer% [for %offlineplayer%]
[the] [skkaemok] skin texture of %offlineplayer% [for %offlineplayer%]
```

These return the skin the viewer gets for the target. Skkaemok checks the
viewer's skin override, then the global override, then the account's own
texture. While a global override is active, the account texture is the one the
player logged in with. The account texture is known only while the player is
online, so an offline player without an override returns nothing. The texture
form is the raw base64 `textures` property value. The url form is the decoded
`textures.SKIN.url`, or nothing if the value has no URL.

```skript
send skin url of player
set {_texture} to skin texture of player for {_viewer}
```

## Per-viewer packet behavior

Skkaemok resolves the target independently for every online viewer. The
profile fragment is unique in that viewer's player list and uses the original
UUID and skin unless a skin override is set. Changing only team decorations
updates the existing team and any affected tablist display component.
Global values continue to use TAB's custom-name API when TAB
integration is enabled; viewer-specific tablist values use PLAYER_INFO because
TAB exposes a global value for this purpose. TAB configurations that continually
replace PLAYER_INFO or scoreboard-team packets can still override Skkaemok's
result; the configured delayed reapply handles normal late updates without a
continuous packet fight.

### Hiding a nametag from one viewer

```skript
hide [skkaemok] nametag of %players% (from|for) %players%
show [skkaemok] nametag of %players% (to|for) %players%
%player%'s [skkaemok] nametag is hidden (from|for) %player%
%player%'s [skkaemok] nametag (isn't|is not) hidden (from|for) %player%
```

Hiding sends the viewer its own copy of the target's team with
NAME_TAG_VISIBILITY set to `never`. The copy mirrors the real team's prefix,
suffix, color and other options, and the real scoreboard team is never changed.
Other viewers are unaffected.

This state is session-only. It is kept in memory and is not saved to disk. It
ends when either player leaves, and when the plugin is disabled or the server
restarts. Showing the nametag again removes the copy when nothing else needs
it, and puts the target back into its real team on the viewer's client if the
viewer uses the main scoreboard.

```skript
on join:
    hide nametag of player from all players
if player's nametag is hidden from {_viewer}:
    show nametag of player to {_viewer}
```

Per-viewer chat names are applied to outgoing protocol fields that expose the
sender or decorated display component. Skkaemok leaves signed and unsigned player message
bodies unchanged. Server or chat plugins that bake a name into a message body
may therefore retain their own rendering. The legacy
`output-name-rewrite.rewrite-chat-message-content` option no longer rewrites bodies.

## Vanilla scoreboard teams

The real player's main-scoreboard membership remains authoritative and is never
modified. If the server team is `red` with entry `Steve`, it remains exactly
that way after Steve is shown as `깨목`.

Clients identify scoreboard entries by the rewritten profile name. Skkaemok
therefore sends each viewer a packet-only `sm...` team containing that viewer's
effective profile-name entry. It does not register the synthetic team with
Bukkit. Each packet mirrors the real team found with
`mainScoreboard.getEntryTeam(player.getName())` and carries:

- display name, prefix, and suffix
- all 16 vanilla named team colors (or RESET when no source color exists)
- friendly-fire and friendly-invisibility flags
- exact `NAME_TAG_VISIBILITY` status
- exact `COLLISION_RULE` status

Team options that compare client team membership still depend on the client's
team layout. Players with different synthetic nametag teams can appear to
the client as separate team members even when their server teams match.

Paper's `DEATH_MESSAGE_VISIBILITY` value is captured in the mirrored snapshot
and participates in change detection. It has no field in the clientbound
scoreboard-team packet; the real server team remains authoritative for deciding
which recipients receive death messages.

The named team color is sent in the packet's color field. It colors the central
profile-name section independently from any rich Adventure formatting in the
prefix or suffix.

The default nametag composition is configurable:

```yaml
output:
  nametag: "%team_prefix%%prefix%%nickname%%suffix%%team_suffix%"
```

`%team_prefix%` and `%team_suffix%` are vanilla components, `%prefix%` and
`%suffix%` are LuckPerms metadata, `%nickname%` is the full nickname slot, and
`%original%` is the account name. Existing templates remain valid. A template
without `%nickname%` falls back to the safe default.

For `output.tablist`, the legacy `%prefix%` and `%suffix%` tokens continue to
mean the vanilla team decorations. `%team_prefix%` and `%team_suffix%` are their
explicit aliases, while `%lp_prefix%` and `%lp_suffix%` make LuckPerms metadata
available to custom tablist templates. Whenever the rewritten profile name
differs from the independently resolved tablist name, Skkaemok sends an explicit
colored `UPDATE_DISPLAY_NAME` component so the tablist never falls back to the
nametag/profile name.

Outgoing non-Skkaemok SCOREBOARD_TEAM packets trigger one debounced main-thread
comparison. This catches vanilla `/team` changes and Bukkit/Paper scoreboard API
changes as their packets are sent. A configurable active-player-only snapshot
comparison (20 ticks by default) catches updates hidden by another scoreboard
plugin. It performs no disk I/O and sends no display packets when the team state
has not changed. Join, leave, team movement, option changes, color changes, and
prefix/suffix changes all use the same snapshot path.

## Persistence and compatibility

Existing `nicknames.json`, `tablist-names.json`, `chat-names.json`, and
`skins.json` files remain the global stores and require no migration. New
viewer-specific values are stored by UUID in `viewer-names.json` and
`viewer-skins.json`. Files are loaded into concurrent in-memory indexes; packet
and expression lookups never read from disk.

LuckPerms and TAB remain soft dependencies. LuckPerms prefix/suffix changes
refresh active displays. Skins, Unicode profile names, tablist values, chat-name
rewriting, joins/quits, deaths, advancements, persistence, and the older Skript
effect forms continue through the same service layer.

## Nickname regression checks

Run `./gradlew test build` for the unit suite and plugin JAR. To run the native
command tests, pass `-PnicknameNativeRuntime=/path/to/paper-server-directory`
with the `versions` and `libraries` directories of a bootstrapped Paper server.
For a Skript smoke test, copy `src/test/resources/runtime/nickname-smoke.sk`
into the scripts directory of a test server. Run `/nickcheck`,
`/setnickcheck TheLegendaryPlayerOfEclipse`, and `/temporarynickcheck` as a
player, and use `/privatecheck <viewer>` with a second player connected.

## Example

```skript
command /nick <text>:
    trigger:
        if arg-1 is not set:
            send "Usage: /nick <name|reset>" to player
            stop
        if arg-1 is "reset":
            reset nametag of player
            stop
        set nametag of player to arg-1
```

[![SkriptHubViewTheDocs](http://skripthub.net/static/addon/ViewTheDocsButton.png)](http://skripthub.net/docs/?addon=skkaemok)


