## Suggestions stop after a space inside quotes

When you type a multi-word nickname by hand, suggestions disappear once you type a space inside the opening quote. The chat bar shows a red `Incorrect argument` line.

![Suggestions stop after a space inside quotes](images/chatbar/limitation-space-in-quotes.png)

**Workaround:** type the quote and the first word, such as `/tp "Knight`, then press Tab. The full quoted name is filled in. A full quoted name typed by hand also works; the error disappears once the closing quote is typed.

![Tab after the first word](images/chatbar/tp-quoted-first-word.png)

**Why it isn't fixed:** the client checks a command as you type, before the server sees it. Skkaemok sends it an argument type that accepts unquoted nicknames the vanilla player argument rejects, such as `기사` or `[VIP]Knight`. That argument type reads `"Knight` as a complete word, so the client treats the rest as an error and never asks the server for suggestions. Vanilla clients have no argument type that rejects a leading quote and still accepts those nicknames and selectors such as `@a[tag=x]`. Each alternative would break something that works today.

## Emoji in nicknames

Minecraft's font has no glyphs for most emoji, so the client draws them as boxes. Skkaemok stores and sends the characters unchanged.

## Hidden nametags still appear in the tab list

`hide nametag of {_target} from {_viewer}` hides only the nametag above the head. The player is still listed in the tab list and can still be used in commands.
