package academy.cache

/*
 * Korasi's sword as The Void Stares Back gave it in October 2010 (content.item.KorasiSword), from build 634 (OpenRS2
 * cache 283, 9 December 2010; 612's of June 2010 has the sword but not its special's animation). The models are 634's
 * (its item 19784: inventory 60831, worn 57780 and 57784), converted by the archive's 2009-2013 model reader: 634's
 * quarter units over 4, face colours kept, its textures left off as 530's client draws them; the worn ones on the right
 * hand (label 50) and drawn over the body. Disrupt's animation is 634's seq 14788 on the player's own framebase, ported
 * by Rs575.kt from rs634/ (`RS634=1 rs575_cache.py seq 14788`). Its lightning is 634's spots 1729 and 1730, of October 2010
 * too: 530's own spots of those ids are another effect altogether, purple clouds (Jagex gave the ids away again).
 * Ids: objs 16590-16599, models 70000-70099 (the ports from 70010), seqs 11880-11899, spots 3800-3809, framesets 3440-3449, framebases 3340-3344,
 * BAS 1582 (634's own id, which 530 has not).
 */
private val KORASI_IDS = Rs575Ids(models = 70010..70099, objs = 16590..16599, seqs = 11880..11899, spots = 3800..3809, framesets = 3440..3449, bases = 3340..3344, keepFaceColour = true)

val KORASI_634: List<Rs575Port> = listOf(
    Rs575Seq(14788, KORASI_IDS, id = 11880, note = "Korasi's sword: Disrupt"),
    Rs575Spot(1729, KORASI_IDS, id = 3800, note = "Disrupt: the bolt on the raised sword"),
    Rs575Spot(1730, KORASI_IDS, id = 3801, note = "Disrupt: the lightning on each one struck"),
) + listOf(12021, 12023, 12024, 12025, 12026, 12027).mapIndexed { i, s -> Rs575Seq(s, KORASI_IDS, id = 11883 + i, note = "a fine sword's stand and moves") }

val KORASI_MODELS = listOf(
    NewModel(70000, file = "korasi_sword_inv.dat"),
    NewModel(70001, file = "korasi_sword_male.dat"),
    NewModel(70002, file = "korasi_sword_female.dat"),
)

/**
 * 634's view of its item 19784 (x 330, y 1505, zoom 1744), which 530's client draws 28 x 29 with its outline: the size and
 * the shape of the wiki's icon of October 2010. The dragon longsword's wield and kit otherwise.
 */
val KORASI_OBJS = listOf(
    NewObj(16590, from = 1305, name = "Korasi's sword", options = listOf("Wield", null, null, null, "Drop"), wearable = true,
        osrs = OsrsLook(70000, 70001, 70002, zoom = 1744, xan = 330, yan = 1505, zan = 0, xoff = 0, yoff = 0), value = 245000),
)

/**
 * 634's BAS 1582, which its item 19784 stands and moves by (its param 644), for the sword's worn models were made for it: the
 * arm further out and the blade leaning away. Its seqs 12021 and 12023-12027 are 11883-11888 here.
 */
val KORASI_BAS = listOf(NewBas(1582, stand = 11883, walk = 11885, run = 11884, turns = listOf(11885, 11885, 11886, 11887, 11888)))
