These screenshots come from the same client and server as the [[Nametag Tests]]. They show nicknames used as command arguments. The player typing is `Tester`, and the nicknames are the ones from that page.

## Tab completion in the chat bar

Skkaemok adds nicknames to the suggestions of player arguments in vanilla commands such as `/tp`, `/msg` and `/give`. Each player sees the names they can see. A viewer-only nickname is suggested only to its viewer. Nicknames with spaces are suggested in quotes.

### Empty argument

The list holds 15 entries:
- the four quoted nicknames;
- the selectors `@a`, `@e`, `@n`, `@p`, `@r` and `@s`;
- `Knight`;
- `Tester`, who has no nickname;
- the `~` coordinates.

The list shows 10 entries at a time, so the second screenshot is scrolled to the end.

The account names of nicknamed players are left out, so the list doesn't reveal them.

![/tp suggestions, top of the list](images/chatbar/tp-list-top.png)
![/tp suggestions, end of the list](images/chatbar/tp-list-end.png)

### Filtering as you type

`K` narrows the list to the two Knight nicknames.

![/tp K](images/chatbar/tp-k.png)

The start of an account name suggests that player's nickname. `Gr`, from `Gradient_Bot`, suggests `Knight`.

![/tp Gr suggests Knight](images/chatbar/tp-account-prefix.png)

A player without a nickname is suggested by their account name.

![/tp T suggests Tester](images/chatbar/tp-plain-name.png)

### Quoted nicknames

Starting with a quote suggests the matching multi-word names. The viewer-only name `Only Tester Sees This` is offered to `Tester`.

![/tp "Only](images/chatbar/tp-viewer-only.png)
![/tp "Knight](images/chatbar/tp-quoted-first-word.png)

A full quoted name typed by hand is accepted with no error.

![Full quoted name accepted](images/chatbar/tp-full-quoted-name.png)

Suggestions stop once a space is typed inside an unclosed quote. See [[Known Limitations]].

### Other commands

`/msg` and `/give` show the same names.

![/msg suggestions](images/chatbar/msg-list.png)
![/give suggestions](images/chatbar/give-list.png)

## Running commands with nicknames

`/tp "Knight of the Eclipse and the Dawn"` teleported `Tester` to the player with that nickname. The reply shows the nickname with its gradient.

![/tp to a long nickname](images/commands/tp-result.png)

`/msg "Only Tester Sees This" hello from Tester` sent a private message to the player whose nickname only `Tester` can see.

![/msg to a viewer-only nickname](images/commands/msg-result.png)

## /skkaemok

`/skkaemok` completes its subcommands `inspect` and `reload`. `reload` needs the `skkaemok.op` permission. `inspect` needs `skkaemok.inspect` or `skkaemok.op`.

![/skkaemok subcommands](images/commands/skkaemok-subcommands.png)

`inspect` completes online account names. It takes a target and an optional viewer.

![/skkaemok inspect player list](images/commands/skkaemok-inspect-players.png)

`/skkaemok inspect Private_Bot Tester` shows what `Tester` sees for that player:
- the nametag, chat and tab-list names, and where each comes from;
- the skin and skin request state;
- whether the nametag is visible;
- whether the nickname can be typed in commands;
- the result of the last change.

![/skkaemok inspect output](images/commands/skkaemok-inspect-output.png)

## Join and leave messages

Join and leave messages show the nickname. Before commit `e16901a`, the MiniMessage tags appeared as raw text.

Before the fix:

![Join message before the fix](images/chat/join-before-fix.png)

After the fix, the same messages show the gradients:

![Join message after the fix](images/chat/join-after-fix.png)
