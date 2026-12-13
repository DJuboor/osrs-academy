# Castle Wars

The Saradomin and Zamorak capture-the-flag minigame north-west of Yanille. The game is `CastleWarsGame.kt`; the wiki
page (`wiki/pages/Castle Wars.wikitext`) states how it plays.

## Joining

- A person may take a god's portal unless that side already has more people than the other; Guthix's portal picks
  the side with fewer people. Bots never count, and they fill the short side (DESIGN M4). A person reaching a waiting
  room while a game runs joins it on the side with fewer people.
- A player's own AI characters (played by their account's AI with no client: `Characters.aiDriven`) join under three
  more rules (`content/minigame/TeamSeats.kt`):
  - **People first.** A person the balance rule would turn away takes the waiting place of that side's last AI
    character to arrive, which goes back to the lobby. An AI character already playing plays on, and people join a
    running game before AI characters.
  - **One account, one side.** All of one account's characters in a game play for one side. The first picks or is
    given its side by the rules above; the rest follow it (Guthix sends them there, the other god's portal refuses
    them), and one that would put that side ahead of the other by more than the account's characters on it is refused
    with a message.
  - **At most 10 of one account's characters in a game.** The next is refused with a message naming the cap.
- Server bots are not AI characters, and a person at the client is never refused by these rules.
