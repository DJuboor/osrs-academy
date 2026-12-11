# Boss instances

A private copy of a shared boss room, bought at its door. `BossInstances.kt` holds the rooms, their
fees and the instance's life; each room's own door handler calls `BossInstances.door(player, room, pass, public)` once its
own checks pass (God Wars' killcount, the Kalphite tunnel's rope, the Corporeal Beast's warning).

| Room | Door | Fee | Source |
|---|---|---|---|
| The four God Wars generals | chamber door (GodwarsMapzone) | 150,000 | OSRS, before Combat Achievement discounts |
| Kalphite Queen | tunnel 23610 (KalphiteEntranceHandler) | 50,000 | none in OSRS: the KBD's |
| Dagannoth Kings | ladder 10230 (WaterBirthDungeonZone) | 50,000 | none in OSRS: the KBD's |
| King Black Dragon | lever 1816 (WildernessPlugin) | 50,000 | OSRS |
| Corporeal Beast | passage warning 650 (CorporealBeastWarningInterface) | 200,000 | OSRS |
| Giant Mole | mole hill warning 568 (GiantMoleNPC) | 25,000 | OSRS |

OSRS's prices: oldschool.runescape.wiki/w/Instance, read 2026-12-08.

- The copy is DynamicRegion's, as `platform/rl/PlayArea` copies the same rooms: the room's regions copied, the NPCs the
  copy brought along removed, the room's spawns made fresh, multi-combat and GodwarsMapzone registered on the copy's
  room, and `BossInstances.Fence` on its regions: no step off the room's floor, and the room's exits (`Room.exits`, whose
  own handlers read the real room's tiles) lead out to `Room.outside`.
- A new room is one `Room` line and one call in its door's handler. Its rectangles must hold every spawn of its fight;
  a boss that reads fixed tiles must move them by its region's copy offset (GodwarsBossNPC and GiantMoleNPC do).
- Agents and scripted bots never see the question (`automatic`): their team's instance, else the public room, so travel,
  the fight server's door click and the bots' scripts go through doors as before. The Group Finder's RL members follow
  their people in (`RlMembers.followInstance`); `platform.rl.Boss.inChamber` and `anchorOf` seat a fight in a copy.
- Not instanced: the Chaos Elemental (it roams open Wilderness ground, whose risk Q3 keeps), Nex (her fight is one
  object, `NexFight`, for one chamber; one fight at a time already), and the rooms that are private already (Zulrah,
  Bork, the Fight Caves, the Inferno, Dungeoneering) or a team's already (the Kalphite King, Rise of the Six).
