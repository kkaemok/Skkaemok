## Where the chat bar differs from vanilla when nicknames are visible

A player who can see no nicknames gets the vanilla command tree, so their chat bar behaves exactly like vanilla. Once a player can see a nickname, a few things differ from vanilla:

- **Names come from the server.** The client can't know nicknames, so player-name suggestions take a round trip to the server instead of appearing at once.
- **Quoted names sort first.** A nickname with a space is suggested in quotes, and `"` sorts before `@` and letters.
- **Extra usage-hint lines.** If a visible nickname is longer than 16 characters or contains a space, the vanilla client can't read it as a player argument. Skkaemok then adds a quotable branch next to that argument, named after it, such as `<targets (nickname)>`. When nothing matches what you typed, the usage hint lists these branches too.

  ![Usage hint with nickname branches](images/chatbar/tp-account-name-hidden.png)

- **Fewer parse errors.** Where a command has two player arguments side by side, such as `/tp <targets>` and `/tp <destination>`, only one may ask the server, so the other is sent as a score-holder argument without client suggestions. That argument accepts some text the vanilla player argument rejects, such as an unclosed quote, so the chat bar shows the usage hint where vanilla shows a red error. The server still parses the command with the vanilla argument.

**Why:** the vanilla client completes player names from its own player list, which holds account names. To show nicknames instead, the argument must ask the server, and a client keeps only one server request per position in a command.

## Emoji in nicknames

Minecraft's font has no glyphs for most emoji, so the client draws them as boxes. Skkaemok stores and sends the characters unchanged.

## Hidden nametags still appear in the tab list

`hide nametag of {_target} from {_viewer}` hides only the nametag above the head. The player is still listed in the tab list and can still be used in commands.

## Server versions

Skkaemok loads on Paper 1.21.5 or later. Typing nicknames in vanilla commands needs source-aware Brigadier parsing and server internals that change between versions:

| Server | Nicknames in commands |
|---|---|
| Paper 1.21.8 | Tested: unit, native and real-client tests |
| Paper 26.2, Leaf 26.3 | Tested |
| Other versions and forks | Untested |

If a server lacks what the command adapter needs, Skkaemok logs a warning and leaves the vanilla commands unchanged. Nametags, chat, tab list and skins still work, but commands accept only account names. Test the exact Paper build and fork you run before upgrading.

## PacketEvents version

If PacketEvents is missing, Skkaemok downloads the latest stable 2.x release, so two servers installed on different days can get different builds. The download is checked against GitHub's SHA-256 digest, but that doesn't prove it works with your other plugins. Skkaemok won't download a new major version.

On servers you manage together, install the same tested PacketEvents version on each one and set `dependencies.packetevents.auto-download: false`.

## Duplicate nicknames

By default two players can have the same nickname. Commands never pick one of them: a duplicate nickname doesn't resolve, and the account name still works. Players can still confuse the two labels.

On public servers, set `names.reject-ambiguous-aliases: true` so a nickname that matches another online player's account name or nickname is rejected. Keep `names.reject-reserved-aliases` on. For bans, permissions and logs, use account names or UUIDs, never a nickname.

## Other scoreboard plugins

Skkaemok copies each player's team from the main scoreboard into a per-viewer team that carries the nickname. It can disagree with plugins that send their own teams:

- **Per-viewer scoreboards:** a plugin that gives a viewer its own scoreboard, or sends packet-only teams, can show different team settings from the main scoreboard Skkaemok reads.
- **Team relationships:** two teammates are in separate per-viewer teams on the client, so client-side checks that compare teams, such as seeing invisible teammates, can treat them as different teams.
- **Late writers:** a plugin that moves the player into its own team with a team packet loses the player again on the next tick, for viewers where Skkaemok keeps a team copy of that player. The other plugin's prefix, color and team options are then not shown to those viewers. A plugin that changes team membership without sending a team packet through PacketEvents is not seen.

Let one plugin own team membership and nametag formatting. If TAB sorts players or formats nametags, test sorting, nametag visibility, collision, friendly invisibility and team color with two teammates and one opponent before going live.

## Unsigned skins from URLs

`skin.url.allow-unsigned` is off by default. With it on, a skin MineSkin can't sign is built from the image URL itself. That texture is sent to every client as it is, so the whole URL, including any token in its query, reaches every player. Skkaemok only removes the query from its own records. Use it with public image links only.

## Velocity and BungeeCord networks

Skkaemok is a Paper plugin. It has no proxy part and doesn't share data between servers.

- **Each server keeps its own data.** Nicknames, skins, presets and viewer values are stored per server. A player who switches servers sees the values saved on the new one. Install Skkaemok, Skript and PacketEvents on every Paper server that should show nicknames, and use modern forwarding so each server gets the same UUID and original skin.
- **Never share one writable plugin folder.** Each server holds its own copy in memory, and the server that saves last replaces the other's changes. To keep values the same everywhere, apply each change on every server, for example from a script that runs on each one.
- **Hidden nametags end on switch.** They last only while both players are on the same server. Hide them again on join if you need them.
- **TAB or LuckPerms on the proxy only.** A backend server can't see a proxy plugin. With TAB on the proxy, set `tab.manage-names: false` so Skkaemok leaves the tab list to TAB; otherwise TAB replaces Skkaemok's tab-list names without Skkaemok knowing, and a viewer-specific name it already sent is not sent again until it changes. For LuckPerms prefixes in nametags, install LuckPerms on each Paper server, connected to the same database.
- **TAB's scoreboard teams on the proxy.** With TAB's `scoreboard-teams` on a Velocity proxy (which needs VelocityScoreboardAPI), the proxy's teams take priority over the backend's: a player in a TAB team is removed from Skkaemok's team before the client sees it. Skkaemok's hidden nametags and its nametag prefixes and suffixes then don't show for that player, while `nametag is hidden` still reports them as hidden. Turn off `scoreboard-teams` in the proxy's TAB, or use TAB's own nametag features.
- **Proxy commands.** Commands that the proxy handles, such as a network-wide `/msg`, never reach Skkaemok and accept only account names. Players on other servers aren't in the local nickname index, so they can't be typed by nickname even when the proxy's tab list shows them.

## Large servers

A full refresh, such as `/skkaemok reload` or changing many players at once, compares every player against every viewer, so its cost grows with the square of the player count. Unchanged pairs send no packets, and changes made inside one batch refresh once. Single changes only touch the affected player:

| Simulated with 100 nicknamed players | Median |
|---|---|
| Change one player's decoration | 1.5 ms |
| Change one long nickname | 133 ms |
| Batch of 50 nickname changes | 14 ms |
| Full refresh with nothing changed | 874 ms |

These come from the test harness with mocked players, not a live server. Measure reloads and mass changes on your own hardware, and avoid running them during busy hours.
