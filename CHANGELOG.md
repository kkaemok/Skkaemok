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
