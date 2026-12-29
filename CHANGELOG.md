# Changelog

## 0.1.3

### New: in-game calls

* `/voxc call <player>` calls another player at any distance, also in another dimension. `Y` answers, `H` hangs up
  or declines; both keys can be rebound.
* A phone window shows the other player live: skin, armor, held item, head movement and sneaking. The head nods
  while they talk.
* Calls are private: people nearby do not hear what you say in a call, and only the two callers know about it.
* Permission `vox.call` (Paper, allowed by default) controls who may start calls.

### Fixed

* Minecraft 1.21.11: the game could crash when quitting.
* NeoForge 26.2: Vox no longer causes a mod warning screen at startup.
* Switching microphones now closes the previous one.

### Updating

Calls need 0.1.3 on the server and on both players' clients. Mixed with 0.1.2, normal voice chat keeps working, but
calls do not.
