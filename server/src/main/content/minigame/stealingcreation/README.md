# Stealing Creation

The clay-gathering team minigame at the Mystic's Camp. The lobby's pens are `StealingCreationLobby.kt`, a game
`StealingCreationGame.kt`; the wiki page (`wiki/pages/Stealing Creation.wikitext`) states how it plays.

## Joining

- A stile takes a player into a pen with nothing carried or worn. A team holds at most 20. Bots never keep a person
  out: a pen is full for a person only when it holds 20 people, and a game takes the people in a pen first.
- A player's own AI characters (played by their account's AI with no client: `Characters.aiDriven`) join under three
  more rules (`content/minigame/TeamSeats.kt`):
  - **People first.** A pen full of people and AI characters gives a person the place of its last AI character to
    arrive, which is put back over the stile. A game takes people first, then AI characters, then bots.
  - **One account, one side.** All of one account's characters waiting for a game wait in one pen: the first picks
    it, and the other stile refuses the rest with a message.
  - **At most 5 of one account's characters in a game.** The next is refused with a message naming the cap.
- Server bots are not AI characters, and a person at the client is never refused by these rules.
