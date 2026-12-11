package academy.cache

/*
 * Korasi's sword as The Void Stares Back gave it in October 2010 (content.item.KorasiSword), from build 634 (OpenRS2
 * cache 283, 9 December 2010; 612's of June 2010 has the sword but not its special's animation). The models are 634's
 * (its item 19784: inventory 60831, worn 57780 and 57784), converted by the archive's 2009-2013 model reader: 634's
 * quarter units over 4, face colours kept, its textures left off as 530's client draws them; the worn ones on the right
 * hand (label 50) and drawn over the body. Disrupt's animation is 634's seq 14788 on the player's own framebase, ported
 * by Rs575.kt from rs634/ (`RS634=1 rs575_cache.py seq 14788`); its two spots (1729 and 1730) are 530's own.
 * Ids: objs 16590-16599, models 70000-70099, seqs 11880-11899, framesets 3440-3449, framebases 3340-3344.
 */
private val KORASI_IDS = Rs575Ids(models = 70000..70099, objs = 16590..16599, seqs = 11880..11899, framesets = 3440..3449, bases = 3340..3344, keepFaceColour = true)

val KORASI_634: List<Rs575Port> = listOf(Rs575Seq(14788, KORASI_IDS, id = 11880, note = "Korasi's sword: Disrupt"))

val KORASI_MODELS = listOf(
    NewModel(70000, file = "korasi_sword_inv.dat"),
    NewModel(70001, file = "korasi_sword_male.dat"),
    NewModel(70002, file = "korasi_sword_female.dat"),
)

/**
 * 634's view of its item 19784 (x 330, y 1505) but zoom 2050 for its 1744: the wiki's icon of October 2010 (28 x 29 with
 * its outline) is the size 2050 draws in 530's client. The dragon longsword's wield and kit otherwise.
 */
val KORASI_OBJS = listOf(
    NewObj(16590, from = 1305, name = "Korasi's sword", options = listOf("Wield", null, null, null, "Drop"), wearable = true,
        osrs = OsrsLook(70000, 70001, 70002, zoom = 2050, xan = 330, yan = 1505, zan = 0, xoff = 0, yoff = 0), value = 245000),
)
