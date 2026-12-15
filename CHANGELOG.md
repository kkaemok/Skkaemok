# Changelog

## Unreleased

- Extended nicknames now use the Minecraft profile field and scoreboard
  components together. Full nicknames are retained in storage, Skript getters,
  and native command aliases. The wire profile name stays within Minecraft's
  16-unit limit and is allocated per viewer.
- Permanent Skript nickname changes use the standard changer syntax. Timed
  nickname changes still accept a duration. Resetting or deleting a nickname
  restores inherited names and preserves the skin.
- LuckPerms metadata changes reuse the existing display state. Matching vanilla
  and LuckPerms decorations are included once when the nametag template uses
  both placeholders.
- Updated the Gradle wrapper for the configured Shadow plugin and added a
  JUnit Platform launcher to the test runtime.
- Nickname profile allocation is confined to the server thread. Display
  updates requested from another thread are re-run on the server thread, and
  the allocator fails fast if it is reached from any other thread.
- A joining player's account name is reserved at the lowest join priority, so
  a nickname fragment equal to that name moves before Paper sends the joining
  player's list entry.
- `set nick of X to Y` with an unset value no longer clears the nickname. Like
  the timed form, it warns and changes nothing. Reset and delete still clear it.
- Regenerated `gradlew.bat` to match the official Gradle 9.3.1 wrapper.
- Vanilla join and leave translations use the nickname text with the original
  message style. Player labels in deaths, advancements and command feedback
  retain their contextual formatting. Custom literal messages are left alone.
- Styled account names and duplicate nicknames keep server-side player
  completion even when the only usable suggestions are account names.
  Whisper recipients use the same visible aliases as native command arguments.
- Registering another plugin's `/msg` no longer breaks nickname completion in
  vanilla whisper commands that share the same argument nodes.
- Death and advancement labels now match the viewer's hover text when outgoing
  name rewriting is enabled. A long chat alias works alongside a short nametag.
- Alias validation checks the spelling inserted by completion. Hidden players
  no longer resolve through alternate account spellings or appear as crosshair
  UUID suggestions.
- Player-list packets preserve unrelated tab names when adding display data.
  Queued profile and tab restores are discarded when either player disconnects.
- Reload and shutdown retire the HTTP client used by pending skin requests.
- Tab completion in vanilla commands matches vanilla. A player who sees no
  nicknames gets the native command tree. Otherwise only player names change:
  - `/tp` no longer lists the server's `~ ~ ~` next to the client's
    coordinates.
  - The UUID of the entity under the crosshair is suggested again.
  - `/op` and `/deop` keep their player filters.
  - Usage hints and quoted input behave as in vanilla.
  - Names match as in vanilla, after `_` and `.` too, and typing a hidden
    account name no longer suggests that player's nickname.
  - Suggestions continue after a space inside a quoted nickname.
- Hiding or showing a player re-checks the command tree of that viewer only,
  instead of every online player. With 500 players, hiding one player from
  everyone went from about 43 seconds of server time to 0.3 seconds. Each
  viewer's visible nicknames are computed once per name snapshot and shared by
  the command tree and suggestions. Name lookups skip UUID parsing and Unicode
  normalization when the input cannot need them, and reflection used by tab
  completion is resolved once per class.
- Name snapshots are updated incrementally. A change re-reads only the
  affected player, or player and viewer pair, and changes made inside one batch
  produce a single update.
- Nametag and tab list display work that does not depend on the viewer is
  computed once per target instead of once per viewer.
- Grapheme boundaries of long nicknames are cached. Nicknames of 16 units or
  fewer still skip segmentation.
- Removing a synthetic team from a viewer no longer scans every applied team.
- Added the `%offlineplayers% has [a] [custom] nick[name] [for %offlineplayer%]`
  condition and its negated form. With a viewer, a viewer-specific or a global
  nickname counts.
- Added `[all] players with nick[name] %string% [for %player%]` and the single
  `player with nick[name] %string% [for %player%]` lookup, which returns no
  player when the nickname is ambiguous. Matching uses the visible text,
  without formatting, and is case-sensitive.
- Added `reset nick of %offlineplayers% for all viewers` and
  `reset appearance of %offlineplayers% for all viewers`. They clear
  viewer-specific overrides, keep global values and refresh snapshots once.
- Added `hide nametag of %players% from %players%`, `show nametag of %players% to
  %players%` and `%player%'s nametag is hidden from %player%`. Hiding uses the
  viewer's synthetic team with NAME_TAG_VISIBILITY set to never, leaves the real
  team unchanged and lasts only for the session.
- Added `remaining nick time of %offlineplayer% [for %offlineplayer%]` and
  `remaining appearance time of ...`. They return a timespan, or nothing when the
  current value is not temporary.
- Added `copy appearance of %offlineplayer% to %offlineplayers% [for viewer
  %offlineplayer%] [for %timespan%]`. It copies nick, chat, tablist and skin in
  one validated change, the same way as applying a preset.
- Added `skin url of %offlineplayer% [for %offlineplayer%]` and `skin texture of
  ...`. They return the stored override, otherwise the account's texture, as
  the decoded skin URL or the raw base64 value.
- Added `plain nick of %offlineplayer% [for %offlineplayer%]` (also `visible
  nick`) and the read-only `profile name of %player% for %player%`.
- Nick, appearance and preset syntax accepts several target players. The
  viewer, and the source of `save appearance`, stays one player. A batch of
  changes refreshes snapshots once and each target's display once, after every
  value is stored.
- A data file that is empty, holds only whitespace or holds `null` is a failed
  load, like malformed JSON. Previously it loaded as an empty store, and the
  next save replaced the values in use. A file holding `{}` is an empty store.
  When some entries of a readable file are skipped, the file is first copied
  to `<name>.skipped-<date>-<time>.bak`.
- `/skkaemok reload` names the files that did not load, instead of always
  reporting success.
- A data file that fails to load is no longer overwritten. Skkaemok logs the
  error, keeps the values it loaded before and refuses to save that file until
  it loads again. Previously a later save replaced `viewer-names.json` with an
  empty file, and a failed `/skkaemok reload` dropped every loaded value. This
  covers every store, including `appearance-presets.json`.
- While TAB formats the tab list, TAB is the only writer of each player's
  shared tab-list name. Skkaemok sends its own name only to viewers with a
  viewer-specific tablist value, and resetting that value gives the name back
  to TAB. Previously both wrote the name and the last packet won.
- When TAB does not take a global tab-list name, for example because it has
  not loaded the player yet, Skkaemok sends that player's name to viewers
  itself, warns once and gives the name to TAB once TAB takes it. Previously
  nobody wrote the name. With `tab.manage-names: false` nothing is sent.
- Skkaemok's TAB event handlers are removed with TAB's matching method when
  Skkaemok is disabled. Previously TAB 6 kept them. They are registered once,
  and a registration that fails halfway is undone.
- Switching `tab.manage-names` and running `/skkaemok reload` gives every
  viewer the current name. Previously a viewer with a viewer-specific tablist
  value could keep the old TAB custom name until TAB reloaded. A name given
  back to TAB or the server is now read after the packets they already sent.
- A hidden nametag, or a nametag Skkaemok decorates, stays after `/tab reload`
  with TAB's scoreboard teams on. When another plugin's team packet moves the
  player out of Skkaemok's team on a client, Skkaemok puts it back on the next
  tick, for that viewer only. Its own packets do not trigger this, so the two
  plugins do not keep reassigning the player.
- Editing a LuckPerms group's prefixes, suffixes, meta, parents or weight
  updates nametags at once, also when LuckPerms saves the group to a remote
  database after the next tick. Previously the change showed only after the
  next recalculation, such as a world change or `/lp sync`.
- Resetting a tab-list name on a server without TAB clears it again when the
  server had sent none, so the client shows the player's team prefix and
  suffix, such as a LuckPerms prefix. Previously the plain name was sent and
  hid them.
- Custom tab-list names are set again after TAB reloads or reloads a player.
  If TAB is installed with tab-list name formatting turned off, Skkaemok warns
  once and writes the names itself.
- A reset, `tab.integration: false` or disabling Skkaemok clears only a TAB
  custom name that Skkaemok set and nobody changed since. Turning integration
  off now releases the name instead of leaving it in TAB.
- Added `tab.manage-names`. Set it to `false` when another plugin owns the tab
  list, such as TAB on a proxy, and Skkaemok writes no tab-list names.
- Removing a player's last LuckPerms prefix or suffix, or showing a hidden
  nametag, puts the player back into its real team on the viewer's client.
  Previously the player lost its team color and options until the next team
  update.
- Names players can set accept only styling tags by default: colors,
  decorations, gradient, rainbow, transition, reset and font. Click, hover,
  insertion, selector, score and NBT tags stay as plain text, so a name can no
  longer run a command for whoever clicks it. `format.nickname-tags: all`
  restores every tag. Chat names in vanilla command output are parsed the same
  way.
- A `%` in a global tablist name reaches TAB as a full-width `％`, so a player
  can no longer use TAB placeholders in their own name. Placeholders in
  `tab.custom-name-format` still work.
- `/msg`, `/tell` and `/w` match chat names only among players the sender can
  see. A vanished player's chat name no longer resolves or makes another name
  ambiguous.
- Only the vanilla `/msg`, `/tell` and `/w` are rewritten. Another plugin's
  command of the same name, such as EssentialsX's `/msg`, is left alone unless
  `nickname-commands.private-message-plugin-commands` is `true`.
- Nametags and tab-list names update when a player's LuckPerms contexts
  change or the player changes world, so world-specific prefixes apply at once.
- Without a chat name, Skkaemok no longer sets the player's Bukkit display
  name. Resetting a chat name clears the display name only if Skkaemok set it,
  so a chat formatter's display name stays.
- Resetting a skin keeps a skin that another plugin applied after Skkaemok's.
  If another plugin replaces Skkaemok's skin, that skin becomes the one a
  later reset restores.
- The recorded source of a skin loaded from a URL no longer includes the
  URL's query string, user info or fragment, which can hold access tokens.
  This covers MineSkin's queue, which kept the query when MineSkin answered
  later, the direct generate request, the failure event, warnings, `/skkaemok
  inspect`, presets and viewer skins. Sources saved by earlier versions are
  cleaned when they load. `skin.url.allow-unsigned` stays off by default: an
  unsigned skin's texture carries the whole URL to every client, so use only
  public links with it.
- The PacketEvents download no longer installs a new major version. It
  installs only the tested 2.x line and otherwise asks for a manual install.
- The wiki covers supported server versions, networks, other scoreboard
  plugins, duplicate nicknames and large servers.
