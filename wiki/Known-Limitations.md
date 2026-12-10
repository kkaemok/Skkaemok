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
