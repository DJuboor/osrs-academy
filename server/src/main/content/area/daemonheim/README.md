# Daemonheim (the surface)

The peninsula and castle hall from Dungeoneering's launch, and the Fremennik ferry from Al Kharid.

## Sources

- **Map**: 601's (OpenRS2 cache 263, 14 April 2010), squares 13625-13627 and 13881-13883, ported whole, with the open
  sea east of the jetty (14137, 14138); server/tools/cache `Daemonheim601.kt`. The world map draws them from our map.
- **Al Kharid's jetty**: 601's tiles and locs in 3249-3261, 3163-3177 of our Al Kharid square (the Fremennik ship
  48579, the jetty 48577-48584 on a bridge over the water, the shore 601 dug back for it), merged by the same port.
- **NPCs**: 601's, at 601's id + 289 as Dungeoneering's (the ids are listed in `Daemonheim.kt`). Their places are the
  current wiki's NPC maps:
  - Al Kharid: the shipmaster at 3254,3170 and the warrior at 3273,3179.
  - Daemonheim: the shipmaster at 3513,3694, the banker at 3448,3727 (by 601's cart and its bank marker, loc 2738 at 3446,3727: the current wiki's 3448,3720 is the later castle's, outside the 2010 wall), Wiglaf at 3431,3697, Estrith at 3433,3680 and
    Sonje at 3501,3696.
  - The chickens are at 3426,3687, 3429,3678 and 3474,3678.
  - The rooks, gulls and cormorants follow their pages' pins on the ported squares; the wiki's pins south of 3648 lie on
    ground 2010 did not have and are left out.
- **Dialogue and examines**:
  - The examines are the 2010 wiki's pages.
  - The dialogue is from the wiki's transcripts. The shipmaster speaks with 2010's two moods: Daemonheim's lines
    without the later Taverley and Shadow Reef routes, and Al Kharid's "historical" lines.
  - Estrith's rounds and Wiglaf's replies are the wiki's overhead lines.

## Academy choices

- **What 2010 had**: there are no shops on the surface. The Smuggler's shop is inside the dungeon, and the tutor, the
  Rewards trader and Thok belong to content.skill.dungeoneering.
- **The banker**: BankerNPC's generic banker, with Bank and Collect.
- **The entrance (57000) and the hall's barriers (57001-57006)**: these call `DaemonheimEntrance.enter` and
  `.barrier`, which Dungeoneering sets. While they are unset, the entrance says the dungeon is sealed.
- **The castle's staircases (57996-57999)**: each climbs to the far side of its twin on the other floor, without an
  animation, as 530's stairs do.
- **The world map**: a "Daemonheim" label over the peninsula, in Rellekka's style (server/tools/cache `WorldMap.kt`);
  601's labels are in a later format, so the text and place are ours.
- **The ferry**: a fade between the two jetties. The ship-journey film of 530's other ferries has no Daemonheim route.
