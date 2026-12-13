# Soul Wars

Nomad's team minigame on the island west of Edgeville's portal (map squares 7218, 7473-7475, 7730-7731, 7986-7987).

## Sources

- **Rules**: the RuneScape Wiki's Soul Wars, Zeal, Avatar, Obelisk, Graveyard and Activity bar pages as of
  2010-06-01 (the Wayback copy); experience formulas from the 2010 Zeal page; charm counts and pet prices from
  the 2010 reward pages.
- **Ids**: 575's cache (OpenRS2) for locs 42010-42031, 42192, 42219-42220, NPCs 8591-8624 and objs 14638-14660.
  Ours are 59400-59424 (locs), 9100-9113 (NPCs) and 16700-16712 (objs), listed with their 575 ids in `SoulWars.kt`.
  The map (with the sea around it), the defs and 149 new models (80000-80148) are ported by
  `server/tools/cache/src/SoulWars575.kt`.
- **NPC models**: one that is 530's byte for byte (the pyrefiend's 34385, the jelly's 34593) stays 530's, drawn
  with 530's textures, and stands and walks on 530's own BAS (8, 12) and seqs; others take 575's textures 530 lacks as
  plain colour.
- **Edgeville's portal**: 575's map puts it (42219, 3x3) at 3082, 3473 and clears 530's garden fence and plant
  there; `object_overrides.json` does the same.
- **Zimberfizz**: today's wiki's NPC map (1890, 3176).
- **Examines**: the wiki's item and NPC pages.
- **Pyrefiend and jelly stats**: our 2009 configs (1633, 1637).

## Academy choices

- **Rewards**: through Nomad. This is 2009's behaviour, as Nomad's Requiem isn't in this world. The window is
  rt4.AcademyZeal (interface 809).
- **Gamble!**: gives no coins (DESIGN E7). Zeal is scaled by the preset's `minigame_points`.
- **Avatars**:
  - An avatar rises again at Slayer level 100 after each death.
  - The avatar pens and spawns are placed from the base symmetry and the wiki's "tables north and south of the
    avatars".
  - The prayer drain is a third of each hit.
  - Their attack, block and death seqs are 575's beside their stand and walk (11197-11199, 11202-11204, ours
    12190-12195); which of the first two is the attack is read from Jagex's usual order, not a source.
- **Battlefield creatures**: twelve jellies and twelve pyrefiends (the wiki's count), and no other creature on the
  island. The pyrefiends' two ruins are where the world's NPC dump stood them; the jellies' areas, north and south of
  the obelisk, are placed from the wiki's map.
- **Starting rooms and dens**: the bandage, potion and barricade tables stand where 575's map has them, beside each
  avatar's den (the wiki's "tables north and south of the avatars"); the starting rooms have none. The obelisk has
  no click option, as in 575's defs: fragments are used on it.
- **Tunable values**:
  - The capture meter is 10 ticks.
  - The activity bar empties in five minutes of idling on every world (it drains by real time, not ticks); a tick in combat puts back three ticks' worth, an act 30 seconds, a death 90.
  - Running a game is 20 minutes with a 3-minute lobby.
- **Joining**:
  - A person may pick a side unless it already has more people than the other; bots never count, and they fill
    the short side (DESIGN M4).
  - A person waiting while a game runs goes in on the side with fewer people.
  - A game ends 30 seconds after its last person leaves.
  - A player's own AI characters (played by their account's AI with no client) join under three more rules
    (`content/minigame/TeamSeats.kt`): a person turned away by the balance rule takes the waiting place of that side's
    last AI character to arrive (one already playing plays on, and people join a running game before AI characters);
    all of one account's characters play for one side, the first picking or given it and the rest following, and one
    that would put that side ahead by more than the account's characters on it is refused with a message; and a game
    takes at most 10 of one account's characters. Server bots are not AI characters, and a person at the client is
    never refused by these rules.
- **Bots**: while a person is near the camp, bots wait in both rooms (two fifths of the population to each), so the
  rooms are full before anyone joins; a game starts only with a person waiting. Defenders stay home and fight the
  enemy who comes into the base for their avatar, which never leaves its pen.
- **Nomad** stands beside Zimberfizz (1892, 3177): no source places him in the 2010 camp.
- **Bots and the Group Finder**: both stay off on a cache without the island (`SoulWars.ported()`).
