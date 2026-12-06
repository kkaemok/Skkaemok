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
