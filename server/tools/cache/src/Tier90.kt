package academy.cache

/*
 * The Kalphite King's and the Barrows brothers' 2013 rewards (content.item.tier90.Tier90 mirrors the ids): the drygore
 * rapier, longsword and mace and their off-hands, the Malevolent, Merciless and Vengeful kiteshields, the malevolent
 * helm, cuirass and greaves, malevolent energy (stable and unstable), the Barrows totem, chitin scraps, the reinforcing
 * plate, and each worn piece's broken form. The models are 2013's own (RuneScape build 788, OpenRS2 cache 465), in
 * 530's format (server/tools/cache/models): coordinates over 4, face colours, alpha and priorities kept; 530 has none
 * of 2013's textures, so a face keeps its colour, tinted where the texture clearly changed it (the energies' swirl
 * darker, the totem's stone lighter). Their vertex labels are 530's: a main hand's 51 is 530's right hand (50), a
 * shield's 162 the shield's (161), an off-hand's 162 the left hand's grip (194, which follows the hand in every pose
 * without a shield's extra turns); the helm, cuirass and greaves take the label of the nearest 530 default-kit vertex
 * (a 2013 bone whose vertices mostly agree goes whole). Held models draw over the body (face priority 10), as 530's
 * own weapons do. The helm, cuirass and greaves drop 2013's priorities (4 throughout, which put a cape's 5 and 6 over
 * the helm and armour wherever they overlapped, an amulet's 4 behind the cuirass, and the body's centre depth, where
 * the client weaves a held weapon in, at the armour's): each face takes the priority of the 530 default kit nearest
 * it, as 530's own armour does: head 6, torso 3, arms and hands 10, legs 1, feet 0. Icon views are 2013's. The armour's eyes and seams and the kiteshields' eye sockets glow: those
 * faces (picked by 2013 material and colour) are one bright amber or deep red. A broken drygore has 2013's broken
 * model; 2013 drew a broken shield or armour piece as the whole one, so ours are the whole ones dulled and darkened,
 * the glow out and a piece split off or gone (54039-54044). The energies are built orbs (2013's are textured planes
 * 530 cannot draw). The dual-wield attack is OSRS's dual macuahuitl crush (seq 10989), the rapier's
 * stab OSRS's ghrazi rapier's (8145), both on OSRS's player framebase 0. The staff of light (RS's of 2010, an ice
 * strykewyrm's drop) has 2013's models and OSRS's special; Power of Light's ring is 2013's see-through sphere
 * (54045, from spot 2320) stretched tall, pale gold, which the server keeps up for the minute.
 * Ids: objs 16300-16329, models 54000-54045, seqs 11360-11364, spots 2200-2201, framesets 2900-2903, framebases
 * 2600-2601 (framesets 2900-2999 and framebases 2600-2699 are this work's block).
 */

val TIER90_MODELS = listOf(
    NewModel(54000, file = "drygore_rapier_inv.dat"),
    NewModel(54001, file = "drygore_rapier_worn.dat"),
    NewModel(54002, file = "drygore_rapier_offhand_inv.dat"),
    NewModel(54003, file = "drygore_rapier_offhand_worn.dat"),
    NewModel(54004, file = "drygore_longsword_inv.dat"),
    NewModel(54005, file = "drygore_longsword_worn.dat"),
    NewModel(54006, file = "drygore_longsword_offhand_inv.dat"),
    NewModel(54007, file = "drygore_longsword_offhand_worn.dat"),
    NewModel(54008, file = "drygore_mace_inv.dat"),
    NewModel(54009, file = "drygore_mace_worn.dat"),
    NewModel(54010, file = "drygore_mace_offhand_inv.dat"),
    NewModel(54011, file = "drygore_mace_offhand_worn.dat"),
    NewModel(54012, file = "malevolent_kiteshield_inv.dat"),
    NewModel(54013, file = "malevolent_kiteshield_worn.dat"),
    NewModel(54014, file = "merciless_kiteshield_inv.dat"),
    NewModel(54015, file = "merciless_kiteshield_worn.dat"),
    NewModel(54016, file = "vengeful_kiteshield_inv.dat"),
    NewModel(54017, file = "vengeful_kiteshield_worn.dat"),
    NewModel(54018, file = "malevolent_helm_inv.dat"),
    NewModel(54019, file = "malevolent_helm_male.dat"),
    NewModel(54020, file = "malevolent_helm_female.dat"),
    NewModel(54021, file = "malevolent_cuirass_inv.dat"),
    NewModel(54022, file = "malevolent_cuirass_male.dat"),
    NewModel(54023, file = "malevolent_cuirass_female.dat"),
    NewModel(54024, file = "malevolent_greaves_inv.dat"),
    NewModel(54025, file = "malevolent_greaves_male.dat"),
    NewModel(54026, file = "malevolent_greaves_female.dat"),
    NewModel(54027, file = "small_energy.dat"),
    NewModel(54028, file = "small_energy_unstable.dat"),
    NewModel(54029, file = "small_totem.dat"),
    NewModel(54030, file = "small_scraps.dat"),
    NewModel(54031, file = "small_plate.dat"),
    NewModel(54032, file = "staff_of_light_inv.dat"), NewModel(54033, file = "staff_of_light_worn.dat"), // the staff of light (2013's item 15486)
    NewModel(54034, file = "staff_of_light_worn.dat"), // its female worn: the same model, as 2013's
    NewModel(54035, file = "malevolent_helm_head.dat"), // the helm in dialogue, both (2013's 91328, whose labels are 530's heads')
    NewModel(54036, file = "drygore_rapier_broken_inv.dat"), // the broken drygores' own inventory models (2013's)
    NewModel(54037, file = "drygore_longsword_broken_inv.dat"),
    NewModel(54038, file = "drygore_mace_broken_inv.dat"),
    NewModel(54039, file = "malevolent_kiteshield_broken_inv.dat"), // the broken shields and armour (ours: 2013 reused the whole)
    NewModel(54040, file = "merciless_kiteshield_broken_inv.dat"),
    NewModel(54041, file = "vengeful_kiteshield_broken_inv.dat"),
    NewModel(54042, file = "malevolent_helm_broken_inv.dat"),
    NewModel(54043, file = "malevolent_cuirass_broken_inv.dat"),
    NewModel(54044, file = "malevolent_greaves_broken_inv.dat"),
    NewModel(54045, file = "staff_of_light_ring.dat"), // Power of Light's ring
)

/**
 * OSRS's player framebase turns a held weapon about its wrist point, label 27 (origins 46 and 155), which 530's body
 * kits lack: with no vertex there the turn pivots on the model's origin and the rapier's stab swung it round the feet.
 * Those origins take 207, the one label of OSRS's own hand origin (33: 207, 27, 203) that 530's kits have, at the wrist.
 */
private val WRIST = mapOf(46 to listOf(207), 155 to listOf(207))

val TIER90_ANIMS = listOf(
    OsrsAnim(11360, osrs = 10989, frameset = 2900, base = 2600, labels = WRIST), // the dual-wield attack: OSRS's dual macuahuitl crush
    OsrsAnim(11361, osrs = 8145, frameset = 2901, base = 2600, labels = WRIST), // the drygore rapier's stab: OSRS's ghrazi rapier's
    OsrsAnim(12189, osrs = 12342, frameset = 4659, base = 2600, labels = WRIST), // a pair of rapiers' stab, a hand after the other: OSRS's earthbound tecpatl's
    OsrsAnim(11362, osrs = 7967, frameset = 2902, base = 2600, labels = WRIST), // the staff of light's special: OSRS's Power of Light
    OsrsAnim(11363, osrs = 7084, frameset = 2903, base = 2601), // its glow rising (OSRS spot 1516's)
    OsrsAnim(11364, osrs = 7085, frameset = 2903, base = 2601), // its glow lingering (OSRS spot 1517's)
)

/**
 * Power of Light's ring: 2013's sphere (54045) stretched into a tall ellipse round the player (the wiki's
 * Power_of_Light.gif), its white made pale gold; its seq only times it (no vertex of it moves). 2201 is the ring's
 * flash, lit brighter, when it turns a melee hit.
 */
val TIER90_SPOTS = listOf(
    NewSpot(2200, model = 54045, anim = 11363, scaleX = 150, scaleY = 230, recolour = mapOf(31871 to 8804)),
    NewSpot(2201, model = 54045, anim = 11364, scaleX = 150, scaleY = 230, ambient = 60, recolour = mapOf(31871 to 8804)),
)

/** Worn by both: 530's weapons and shields shift the female's (opcode 126), the shields the other way. */
val TIER90_OBJS = listOf(
    NewObj(16300, from = 1289, name = "Drygore rapier", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54000, 54001, 54001, zoom = 1053, xan = 228, yan = 458, zan = 0, xoff = -1, yoff = -47, femaleShift = Triple(3, -11, 6)), value = 2000000, stockMarket = true),
    NewObj(16301, from = 1303, name = "Drygore longsword", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54004, 54005, 54005, zoom = 1645, xan = 377, yan = 444, zan = 0, xoff = 3, yoff = 0, femaleShift = Triple(3, -11, 6)), value = 2000000, stockMarket = true),
    NewObj(16302, from = 1432, name = "Drygore mace", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54008, 54009, 54009, zoom = 1118, xan = 228, yan = 485, zan = 0, xoff = -1, yoff = -47, femaleShift = Triple(3, -11, 6)), value = 2000000, stockMarket = true),
    NewObj(16303, from = 1289, name = "Off-hand drygore rapier", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54002, 54003, 54003, zoom = 946, xan = 194, yan = 1437, zan = 0, xoff = 4, yoff = -20, femaleShift = Triple(-3, -11, 6)), value = 1000000, stockMarket = true),
    NewObj(16304, from = 1303, name = "Off-hand drygore longsword", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54006, 54007, 54007, zoom = 1645, xan = 377, yan = 1466, zan = 0, xoff = -1, yoff = 12, femaleShift = Triple(-3, -11, 6)), value = 1000000, stockMarket = true),
    NewObj(16305, from = 1432, name = "Off-hand drygore mace", options = listOf("Wield", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54010, 54011, 54011, zoom = 1118, xan = 304, yan = 1508, zan = 0, xoff = 3, yoff = 11, femaleShift = Triple(-3, -11, 6)), value = 1000000, stockMarket = true),
    NewObj(16306, from = 1201, name = "Malevolent kiteshield", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54012, 54013, 54013, zoom = 2136, xan = 515, yan = 6, zan = 0, xoff = 3, yoff = 3, femaleShift = Triple(-3, -11, 6)), value = 1200000, stockMarket = true),
    NewObj(16307, from = 1201, name = "Merciless kiteshield", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54014, 54015, 54015, zoom = 1880, xan = 515, yan = 6, zan = 0, xoff = 5, yoff = 0, femaleShift = Triple(-3, -11, 6)), value = 1200000, stockMarket = true),
    NewObj(16308, from = 1201, name = "Vengeful kiteshield", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54016, 54017, 54017, zoom = 1752, xan = 515, yan = 6, zan = 0, xoff = 1, yoff = -1, femaleShift = Triple(-3, -11, 6)), value = 1200000, stockMarket = true),
    NewObj(16309, from = 1163, name = "Malevolent helm", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54018, 54019, 54020, zoom = 868, xan = 127, yan = 172, zan = 1, xoff = 0, yoff = -9, maleHead = 54035), value = 400000, stockMarket = true),
    NewObj(16310, from = 1127, name = "Malevolent cuirass", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54021, 54022, 54023, zoom = 1782, xan = 523, yan = 7, zan = 1, xoff = 3, yoff = 1), value = 1100000, stockMarket = true),
    NewObj(16311, from = 1079, name = "Malevolent greaves", options = listOf("Wear", null, "Check", null, "Drop"), wearable = true, params = worn("Check"), osrs = OsrsLook(54024, 54025, 54026, zoom = 1782, xan = 463, yan = 0, zan = 1, xoff = 0, yoff = 1), value = 800000, stockMarket = true),
    NewObj(16312, from = 1590, name = "Malevolent energy", options = listOf(null, null, null, null, "Drop"), wearable = false, osrs = OsrsLook(54027, -1, -1, zoom = 855, xan = 422, yan = 1778, zan = 0, xoff = 1, yoff = 3), value = 150000, stockMarket = true, stackable = true),
    NewObj(16313, from = 1590, name = "Unstable malevolent energy", options = listOf(null, null, null, null, "Drop"), wearable = false, osrs = OsrsLook(54028, -1, -1, zoom = 855, xan = 422, yan = 1778, zan = 0, xoff = 1, yoff = 3), value = 10, stockMarket = false, stackable = true),
    NewObj(16314, from = 1590, name = "Barrows totem", options = listOf(null, null, null, null, "Drop"), wearable = false, osrs = OsrsLook(54029, -1, -1, zoom = 1111, xan = 422, yan = 1778, zan = 0, xoff = 1, yoff = 3), value = 50000, stockMarket = true),
    NewObj(16315, from = 1590, name = "Chitin scraps", options = listOf(null, null, null, null, "Drop"), wearable = false, osrs = OsrsLook(54030, -1, -1, zoom = 1908, xan = 404, yan = 498, zan = 202, xoff = -3, yoff = 9), value = 5000, stockMarket = true, stackable = true),
    NewObj(16316, from = 1590, name = "Reinforcing plate", options = listOf(null, null, null, null, "Drop"), wearable = false, osrs = OsrsLook(54031, -1, -1, zoom = 855, xan = 422, yan = 1778, zan = 0, xoff = 1, yoff = 3), value = 500000, stockMarket = true),
    NewObj(16329, from = 1405, name = "Staff of light", options = listOf("Wield", null, null, null, "Drop"), wearable = true, osrs = OsrsLook(54032, 54033, 54034, zoom = 2256, xan = 456, yan = 513, zan = 0, xoff = 0, yoff = 0), value = 1000005, stockMarket = true),
    // the broken forms: a drygore's own broken model (2013's); a shield or armour piece its own broken one (ours)
    NewObj(16317, from = 1289, name = "Drygore rapier (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54036, -1, -1, zoom = 1053, xan = 228, yan = 458, zan = 0, xoff = -1, yoff = -47), value = 200000, stockMarket = true),
    NewObj(16318, from = 1303, name = "Drygore longsword (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54037, -1, -1, zoom = 1645, xan = 619, yan = 121, zan = 0, xoff = 0, yoff = 8), value = 200000, stockMarket = true),
    NewObj(16319, from = 1432, name = "Drygore mace (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54038, -1, -1, zoom = 1250, xan = 228, yan = 525, zan = 0, xoff = -4, yoff = -43), value = 200000, stockMarket = true),
    NewObj(16320, from = 1289, name = "Off-hand drygore rapier (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54036, -1, -1, zoom = 1053, xan = 228, yan = 458, zan = 0, xoff = -1, yoff = -47), value = 100000, stockMarket = true),
    NewObj(16321, from = 1303, name = "Off-hand drygore longsword (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54037, -1, -1, zoom = 1645, xan = 619, yan = 121, zan = 0, xoff = 0, yoff = 8), value = 100000, stockMarket = true),
    NewObj(16322, from = 1432, name = "Off-hand drygore mace (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54038, -1, -1, zoom = 1250, xan = 228, yan = 525, zan = 0, xoff = -4, yoff = -43), value = 100000, stockMarket = true),
    NewObj(16323, from = 1201, name = "Malevolent kiteshield (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54039, -1, -1, zoom = 2136, xan = 515, yan = 6, zan = 0, xoff = 3, yoff = 3), value = 120000, stockMarket = true),
    NewObj(16324, from = 1201, name = "Merciless kiteshield (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54040, -1, -1, zoom = 1880, xan = 515, yan = 6, zan = 0, xoff = 5, yoff = 0), value = 120000, stockMarket = true),
    NewObj(16325, from = 1201, name = "Vengeful kiteshield (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54041, -1, -1, zoom = 1752, xan = 515, yan = 6, zan = 0, xoff = 1, yoff = -1), value = 120000, stockMarket = true),
    NewObj(16326, from = 1163, name = "Malevolent helm (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54042, -1, -1, zoom = 868, xan = 127, yan = 172, zan = 1, xoff = 0, yoff = -9), value = 40000, stockMarket = true),
    NewObj(16327, from = 1127, name = "Malevolent cuirass (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54043, -1, -1, zoom = 1782, xan = 523, yan = 7, zan = 1, xoff = 3, yoff = 1), value = 110000, stockMarket = true),
    NewObj(16328, from = 1079, name = "Malevolent greaves (broken)", options = listOf(null, null, null, null, "Drop"), osrs = OsrsLook(54044, -1, -1, zoom = 1782, xan = 463, yan = 0, zan = 1, xoff = 0, yoff = 1), value = 80000, stockMarket = true),
)
