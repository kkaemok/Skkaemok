This page explains how Skkaemok resolves, sends and stores names. For the Skript syntax, see [[Syntax]].

## Name resolution

Nametag, tablist-name and chat-name getters use the same order:

```text
viewer-specific override
-> global custom value
-> real Minecraft account name
```

The `custom ...` conditions inspect stored values instead. If Steve has the global nametag `깨목` and no Alex-specific value, `nametag of Steve for Alex` returns `깨목`, while `Steve has a custom nametag for Alex` is false.

All player lookup expressions search online players only. If more than one online player resolves to the requested visible name, the expression returns no player instead of choosing one arbitrarily. Matching is exact and case-sensitive.

## Nicknames in commands

Native Brigadier player, entity, game-profile and score-holder arguments accept nametag and chat-name aliases, including viewer-specific names. Real account names, UUIDs, selectors and fake score holders keep their native behavior.

- **Completion:** it offers the full usable nickname, including names longer than 16 characters.
- **Spaces:** names containing spaces must be quoted, such as `/tp "Knight of Eclipse"`. Suggestions continue after a space inside the quote.
- **What an alias matches:** the nickname's visible text, without LuckPerms and scoreboard decorations.
- **Duplicate nicknames:** if two visible players share one, use their account names.
- **Private messages:** `/msg`, `/tell` and `/w` also accept a player's chat name. Only players the sender can see are matched, so a vanished player's chat name neither resolves nor makes another name ambiguous. Only the vanilla commands are rewritten. To rewrite another plugin's command of the same name, such as EssentialsX's `/msg`, set `nickname-commands.private-message-plugin-commands: true`.

This needs source-aware Brigadier parsing, verified on Paper 1.21.8 and 26.2, and Leaf 26.3. Older servers keep native command handling.

### Tab completion

Tab completion is kept as close to vanilla as the client allows:

- **No visible nicknames:** the player gets the server's command tree unchanged, so suggestions, usage hints and errors are vanilla's. The tree is sent again whenever the nicknames a player can see start or stop needing changes.
- **Visible nicknames:** where vanilla completes player names on the client, the first player argument asks the server instead, keeping its name and parser. Its player-argument siblings stop completing on the client.
- **The server's reply** holds only what those player arguments would have suggested on the client: names, selectors, and the UUID of the entity under the crosshair. Account names of nicknamed players are replaced by their nicknames. Coordinates and other siblings are still completed by the client, from where it looks, so nothing appears twice. Paper normally drops empty replies; these are sent, so the client shows the usage hint as vanilla does.
- **Matching:** names match as in vanilla, from the start or after `_` or `.`. A nickname is found by its own text, never by the hidden account name, and a provider's own filter still applies; for example, `/deop` offers operators only.
- **Long or spaced nicknames:** if a visible nickname has more than 16 characters or contains a space, a quotable branch such as `<targets (nickname)>` is added next to the argument so the client accepts it.

[[Known Limitations]] lists what still differs from vanilla when nicknames are visible.

`names.reject-reserved-aliases` (on by default) rejects names that would collide with selectors or score-holder syntax. `names.reject-ambiguous-aliases` (off by default) also rejects a name that matches another visible player's account name or alias. Duplicate display names are allowed by default, but an ambiguous command alias never resolves.

The server also handles player suggestions when the visible nickname has the same text as the account name but uses colors, or when all aliases are ambiguous. The client would otherwise offer its internal profile entries. Invisible format characters and variation selectors are omitted from suggestions. The original spelling still works when unambiguous.

The Skript `profile name` expression intentionally exposes the entry used by the viewer’s scoreboard. Use the real account name for other plugins that require usernames. Use `plain nick` for readable text.

## Vanilla messages

The default join, renamed-join and leave translations retain their keys and original formatting. Only the current player’s label changes. On Paper servers configured to use Bukkit display names on quit, Skkaemok recognizes its own display name and preserves the team decorations. Literal messages from other plugins remain theirs.

## Name length and validation

- **Input limit:** names can use up to 1024 UTF-16 units of input, including formatting. Command input is also subject to the client's command length limit.
- **How long names fit:** after parsing, Skkaemok uses a grapheme-aligned profile fragment of at most 16 UTF-16 units and puts the remaining text into the team prefix and suffix.
- **Formatting-only entry:** a formatted name, or one with no usable fragment, can use a profile entry made only of formatting codes. The team components then carry the whole nickname and its styles.
- **What's rejected:** names need visible text. Control characters and most invisible format characters are rejected. Joiners and emoji tags are allowed.
- **What shows:** the client font decides which Unicode glyphs and emoji are drawn.

## Several targets

`nick of`, timed `set nick`, `apply appearance preset`, `reset appearance`, `apply appearance`, `copy appearance` and the `for all viewers` resets accept several target players. The viewer, and the source of `save appearance` and `copy appearance`, stays one player. Every target is validated and reported on its own, so one rejected name does not stop the others. All changes share one snapshot update, and each target's display is refreshed once. Setting a nickname for 50 players sends one round of packets.

## Temporary changes

Temporary changes stack separately for each channel. Expiry is checked once per second and restores the next unexpired layer or the previous raw value. A later permanent change takes over its channel, and an older timer cannot undo it. Expiry also works while players are offline.

Temporary changes end when the plugin is disabled or the server restarts. Recovery data restores their base values after an interrupted shutdown.

## Presets and copies

Presets capture the raw overrides for all three name channels and any stored skin texture. Applying one validates the complete change before writing values, then refreshes the player profile once. A missing value restores inheritance; it does not copy the source player's account name. `copy appearance` works the same way as saving a preset and applying it.

## Change results and events

- **Before-change events** (`appearance changing`, `nick changing`, `nametag changing`, `chat name changing`, `tablist name changing`, `skin changing`) can cancel the whole change.
- **After-change events:** their `changed` counterparts run after a successful change.
- **Expiry and startup recovery** restore values without a cancellable event, but still publish `changed` events.
- **Changes from inside an event:** a change to the same target and viewer scope is rejected as `busy`, to prevent recursion.
- **Thread:** events run on the server thread.
- **`skin applied`:** reports a stored or server-profile change, not an acknowledgment from every client.
- **Remote skin requests:** these return `pending`; use their events to see how they ended.

## Per-viewer packets

Skkaemok resolves the target separately for every online viewer. The profile fragment is unique in that viewer's player list and uses the original UUID and skin, unless a skin override is set. Changing only team decorations updates the existing team and any affected tablist display component.

**Tab-list names and TAB.** Each player's shared tab-list name has one writer:

- **TAB formats the tab list:** Skkaemok passes global tablist values to TAB's custom-name API and sends no tab-list name of its own. A viewer-specific tablist value goes to that viewer only, as a PLAYER_INFO packet, because TAB stores one global value per player. Resetting the viewer value gives the name back to TAB.
- **TAB reloads, or a player is reloaded in TAB:** TAB forgets the custom names, so Skkaemok sets them again.
- **TAB does not take a name:** when TAB throws, returns false or has not loaded the player yet, Skkaemok sends that player's shared name to viewers itself and logs one warning. Other players stay with TAB. When TAB loads the player or takes the name later, the name goes back to TAB.
- **TAB is installed with tab-list name formatting turned off:** Skkaemok logs one warning and writes the names itself.
- **Releasing a name:** a reset, `tab.integration: false` or disabling Skkaemok clears only a custom name Skkaemok set. If another plugin changed it since, that plugin's name stays.
- **`tab.manage-names: false`:** Skkaemok writes no tab-list names at all. Use it when another plugin owns the tab list, such as TAB on a Velocity or BungeeCord proxy, which a backend server cannot detect. Viewer-specific tablist values then have no effect.
- **Switching `tab.manage-names` at runtime:** after `/skkaemok reload`, Skkaemok releases or sets TAB's custom names first, then updates each viewer. A viewer whose name Skkaemok gives back gets the value TAB or the server sent last. That value is read on the viewer's connection, after the packets already queued for it, so TAB's fresh name is never replaced by an older one.

TAB configurations that keep replacing PLAYER_INFO or scoreboard-team packets can still override Skkaemok. The delayed reapply (`tab.reapply`) handles normal late updates.

**LuckPerms.** Prefixes and suffixes are read again when LuckPerms recalculates a player, when the player's contexts change, when the player changes world and when a group's prefixes, suffixes, meta, parents or weight change. A group change updates every online player once on the next tick, and clears their cached LuckPerms data first: LuckPerms clears it only after saving the group, which with a remote database can be later. Updates for one player within a tick are combined.

Per-viewer chat names are applied to outgoing fields that expose the sender or its decorated display name. Signed and unsigned message bodies are never changed, so chat plugins that bake a name into the message body keep their own rendering.

A global chat name is also set as the player's Bukkit display name. Without a chat name, Skkaemok leaves the display name alone. Resetting the chat name clears the display name only if it is still the one Skkaemok set, so a display name from another plugin stays.

### Hidden nametags

Hiding sends the viewer its own copy of the target's team with NAME_TAG_VISIBILITY set to `never`. The copy mirrors the real team's prefix, suffix, color and other options. The real scoreboard team is never changed, and other viewers are unaffected.

This state is session-only. It is kept in memory, not saved to disk, and ends when either player leaves, the plugin is disabled or the server restarts. Showing the nametag again removes the copy when nothing else needs it. It also puts the target back into its real team on the viewer's client, if the viewer uses the main scoreboard.

**Other plugins' teams.** A client keeps each entry in one team, so a team packet from another plugin that adds the player, such as TAB's after `/tab reload`, moves the player out of the copy and shows the nametag again. Skkaemok watches outgoing team packets for this. When one moves an entry that Skkaemok's copy holds for that viewer, Skkaemok adds the entry back on the next tick, for that viewer only. Skkaemok's own team packets skip this check, so it never answers itself, and a plugin that does not re-add the player triggers nothing. This applies to every copy, so LuckPerms decorations and nicknames keep their team too.

## Vanilla scoreboard teams

The player's real main-scoreboard team is never modified. If the server team is `red` with entry `Steve`, it stays that way after Steve is shown as `깨목`.

Clients identify scoreboard entries by the rewritten profile name. Skkaemok therefore sends each viewer a packet-only `sm...` team containing that viewer's profile-name entry. It is not registered with Bukkit. Each packet mirrors the real team from `mainScoreboard.getEntryTeam(player.getName())`, including:

- the display name, prefix and suffix
- the team color, or RESET when there is none
- the friendly-fire and friendly-invisibility flags
- the exact `NAME_TAG_VISIBILITY` and `COLLISION_RULE` values

Team options that compare client team membership still depend on the client's team layout. Players in different synthetic teams can look like separate teams to the client, even when their server teams match.

Paper's `DEATH_MESSAGE_VISIBILITY` is part of the mirrored snapshot, but the clientbound team packet has no field for it. The real server team still decides who receives death messages.

**Keeping the copies in sync:**
- **Team packets:** outgoing team packets from vanilla `/team` and the Bukkit scoreboard API trigger one debounced comparison on the main thread. If such a packet moves the player into another team on a client, the copy takes the player back on the next tick.
- **Fallback check:** a snapshot comparison of active players catches changes hidden by other scoreboard plugins. It runs every 20 ticks by default (`vanilla-team-sync.fallback-interval-ticks`), does no disk I/O, and sends nothing when the team state is unchanged.

## Nametag and tablist templates

```yaml
output:
  nametag: "%team_prefix%%prefix%%nickname%%suffix%%team_suffix%"
  tablist: "%prefix%%nickname%%suffix%"
```

**Nametag tokens:**
- `%team_prefix%` and `%team_suffix%` are the vanilla team components.
- `%prefix%` and `%suffix%` are LuckPerms metadata.
- `%nickname%` is the full nickname slot.
- `%original%` is the account name.

A nametag template without `%nickname%` falls back to the default.

**Tablist tokens:**
- `%prefix%` and `%suffix%` mean the vanilla team decorations.
- `%team_prefix%` and `%team_suffix%` are aliases for them.
- `%lp_prefix%` and `%lp_suffix%` add LuckPerms metadata.

When the profile name differs from the tablist name, Skkaemok sends an explicit display name, so the tab list never falls back to the profile name.

**Formatting in names players can set.** Nicknames, chat names and tablist names accept only styling tags by default: colors, decorations, `gradient`, `rainbow`, `transition`, `reset` and `font`. Other MiniMessage tags, such as `click`, `hover`, `insert`, `selector`, `score` and `nbt`, stay as plain text, so a name cannot run a command or open a link for whoever clicks it. Templates in `config.yml` and LuckPerms metadata keep every tag. On servers where players can never choose these names, `format.nickname-tags: all` allows every tag in names too.

TAB expands `%placeholders%` in custom names. The `tab.custom-name-format` template may use them, but a `%` inside the name itself reaches TAB as a full-width `％`, so a player cannot show another player's placeholder values.

## Storage

- **Global names and skins:** `nicknames.json`, `tablist-names.json`, `chat-names.json` and `skins.json`.
- **Viewer-specific values:** `viewer-names.json` and `viewer-skins.json`, keyed by UUID.
- **Presets:** `appearance-presets.json`.

Files are loaded into in-memory indexes. Packet handling and expressions never read from disk. Offline edits use player UUIDs and take effect when the player joins.

**A file that fails to load is never overwritten.** If a file can't be read or parsed, Skkaemok logs an error, keeps the values it loaded before (none, at startup) and refuses to write that file. Changes that would be saved to it fail with a reason. Fix or restore the file, then run `/skkaemok reload`. The other files keep working.

- **Empty files:** a file that is empty, holds only whitespace or holds `null` is a failed load too, because it usually means the file was cut short. An empty store is written as `{}`, and a missing file loads as empty.
- **Skipped entries:** an entry with an invalid UUID or value is skipped with a warning, and the rest of the file still loads. Before that, the file is copied to `<name>.skipped-<date>-<time>.bak`, so the next save does not lose the entry for good.
- **Reload result:** `/skkaemok reload` lists the files that did not load, or reports plain success.

**Skin sources.** A skin loaded from a URL records its source as `mineskin:url:` or `url:` followed by the URL without its query, user info or fragment. Failure events, warnings, `/skkaemok inspect`, presets and viewer skins use the same form, and sources saved by earlier versions are cleaned when they load. The whole URL is sent only to MineSkin.

Each server writes its own files. Never point two servers at one writable plugin folder: each holds its own copy in memory, and the server that saves last replaces the other's changes. See [[Known Limitations]] for networks.

## Testing

`./gradlew test build` runs the unit tests and builds the plugin JAR.

**Native command tests:** pass `-PnicknameNativeRuntime=/path/to/paper-server-directory`, pointing at a bootstrapped Paper server with its `versions` and `libraries` directories.

**Skript smoke test:**
1. Copy `src/test/resources/runtime/nickname-smoke.sk` into a test server's scripts folder.
2. Run `/nickcheck`, `/setnickcheck TheLegendaryPlayerOfEclipse` and `/temporarynickcheck` as a player.
3. With a second player connected, run `/privatecheck <viewer>`.

The in-game results are on [[Nametag Tests]] and [[Command Tests]], with the setup on [[Test Setup]].
