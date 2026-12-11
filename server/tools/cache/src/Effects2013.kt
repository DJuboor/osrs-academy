package academy.cache

/**
 * The Kalphite King's and Rise of the Six's attack effects as RuneScape 2013 drew them (OpenRS2's cache 465, build 788):
 * each 2013 spot animation's model and seq, converted for 530. Models 54700 on, seqs 11451 on (frame groups 3051 on,
 * framebases 3002 on), spots 2257 on.
 *
 * 530 has no textures on these, no sprites that face the camera and no particle emitters, so each model is 2013's
 * geometry with what 530 can draw of the rest: a textured face is cut up and coloured and thinned from its texture, a
 * camera-facing sprite is a see-through ball, ring or bunch of puffs on a label of its own (the seq's sprite sizes are
 * scales on it), and an effect that was emitters alone (the dust, the stance glows, the two bleeds) is a burst of puffs
 * in the emitter's colours with a seq written for it. A model the seq throws wider than the software renderer draws
 * (a depth span of 1,600) is pulled in for those frames by one more transform on the end of its base.
 *
 * Every spot is lit flat (ambient 30, contrast 255): 2013 drew these unlit.
 */
val FX_MODELS = listOf(
    NewModel(54700, file = "fx2013_82794.dat"), // the King's magic orb: forming, flying, bursting
    NewModel(54701, file = "fx2013_82902.dat"), // his blue Impact ball
    NewModel(54702, file = "fx2013_82793.dat"), // Beetlejuice's goo
    NewModel(54703, file = "fx2013_82799.dat"), // his red aura
    NewModel(54704, file = "fx2013_82850.dat"), // his green aura
    NewModel(54705, file = "fx2013_82795.dat"), // the Quake's cracks and dust ring
    NewModel(54706, file = "fx2013_82797.dat"), // the rush and impale's dust
    NewModel(54707, file = "fx2013_82790.dat"), // the dust of his dig, his emerging and a marauder's arrival
    NewModel(54708, file = "fx2013_82787.dat"), // the stance switch's glow, yellow
    NewModel(54709, file = "fx2013_82789.dat"), // blue
    NewModel(54710, file = "fx2013_82791.dat"), // green
    NewModel(54711, file = "fx2013_82863.dat"), // his ranged spine
    NewModel(54712, file = "fx2013_78964.dat"), // Fragmentation Shot's bleed
    NewModel(54713, file = "fx2013_78983.dat"), // Incendiary Shot's blast
    NewModel(54714, file = "fx2013_79494.dat"), // Dismember's bleed
    NewModel(54715, file = "fx2013_78965.dat"), // the Six's surge cloud
    NewModel(54716, file = "fx2013_shadow.dat"), // the Six's shadow: near-black purple smoke (2013's 4413 is sprites)
    NewModel(54717, file = "fx2013_91541.dat"), // Dharok's "Give me everything"
    NewModel(54718, file = "fx2013_91530.dat"), // Guthan's thrown spear
    NewModel(54719, file = "fx2013_79068.dat"), // the spin's slashes
    NewModel(54720, file = "fx2013_91548.dat"), // Verac's soul bind: the marked ground
    NewModel(54721, file = "fx2013_91540.dat"), // Ahrim's shadow pits: a purple pillar
    NewModel(54722, file = "fx2013_91465.dat"), // the energy blast's purple lightning
)

/** Seq [seq] from rs2013/[dir]: 2013's seq [rs2013] converted, or one written by hand in its place. */
private fun fx(seq: Int, base: Int, rs2013: Int, dir: String = "seq$rs2013") =
    OsrsAnim(seq, osrs = rs2013, frameset = 3051 + seq - 11451, base = base, dir = "../rs2013/$dir")

val FX_ANIMS = listOf(
    fx(11451, 3002, 19481), // an orb forming in front of the King, 2.3 s
    fx(11452, 3002, 19482), // an orb in flight or hanging over a tile, 1.2 s (2013's 0.6 s twice)
    fx(11453, 3002, 19496), // the orb's burst, 1 s
    fx(11454, 3002, 19518), // the Impact ball landing, 0.5 s
    fx(11455, 3003, 19465), // goo gathering at the King, 2.1 s
    fx(11456, 3003, 19466), // goo in flight, 0.8 s
    fx(11457, 3003, 19467), // goo splashing on its target, 1.2 s
    fx(11458, 3004, 19463), // an aura swelling and going, 1.2 s
    fx(11459, 3005, 19436), // the Quake, 1.9 s (nothing shows for the first 1 s: the King's leap)
    fx(11460, 3006, 19468), // the rush and impale's dust, 2.4 s
    fx(11461, 3007, 19454, "dust82790"), // a burst of dust, 1.6 s
    fx(11462, 3008, 19495, "stance19495"), // the stance switch's glow, 1.2 s
    fx(11463, 3009, 0, "still"), // nothing moves (the spine: 2013's has no seq)
    fx(11464, 3010, 18456, "frag18456"), // Fragmentation Shot's bleed, 1.2 s
    fx(11465, 3011, 18499), // Incendiary Shot's blast, 1.8 s
    fx(11466, 3012, 18214, "bleed18214"), // Dismember's bleed, 0.6 s
    fx(11467, 3013, 18359), // the Six's surge cloud, 1.2 s
    fx(11468, 3014, 0, "shadow"), // the shadow's smoke rising, 1.2 s
    fx(11469, 3015, 21952), // "Give me everything": lightning round Dharok, 10 s
    fx(11470, 3016, 21900), // the spear in flight
    fx(11471, 3017, 21953), // the spin's slashes, 0.6 s
    fx(11472, 3018, 21974), // the marked ground, 15 s
    // the Six's shadow portal (loc 44811, model 54565): its swirl turning and its fire licking round the rim, 2.56 s.
    // 2013's (loc 87994) is particles on an unseen quad; this is written by hand (scratch portal.py) for our model
    fx(11473, 3019, 0, "portal"),
    fx(11474, 3020, 8749), // a pit's pillar
    fx(11475, 3021, 21908), // the energy blast
)

private fun spot(id: Int, model: Int, anim: Int, scale: Int = 128) = NewSpot(id, model, anim, scaleX = scale, scaleY = scale, ambient = 30, contrast = 255)

val FX_SPOTS = listOf(
    // the Kalphite King's, by 2013's spot
    spot(2257, 54700, 11451), // 3742 an orb forming, on the King
    spot(2258, 54700, 11452), // 3743 the orb: the projectile and the mark over a tile
    spot(2259, 54700, 11453), // 3752 the orb's burst on its tile
    spot(2260, 54701, 11451), // 3757 the Impact ball forming, on the King
    spot(2261, 54701, 11452), // 3758 the Impact ball in flight
    spot(2262, 54701, 11454), // 3759 the Impact ball landing
    spot(2263, 54702, 11455), // 3738 goo gathering, on the King
    spot(2264, 54702, 11456), // 3739 goo in flight
    spot(2265, 54702, 11457), // 3740 goo splashing on its target
    spot(2266, 54703, 11458), // 3736 the red aura
    spot(2267, 54704, 11458), // 3737 the green aura
    spot(2268, 54705, 11459), // 3734 the Quake, on the King
    spot(2269, 54706, 11460), // 3735 the rush and impale's dust, on the King
    spot(2270, 54707, 11461), // 3745, 3746, 3748 a burst of dust the size of the King
    spot(2271, 54707, 11461, scale = 40), // the same on one tile (the charge lane, the dig's cracks)
    spot(2272, 54708, 11462), // 3750 the stance switch's glow, yellow
    spot(2273, 54709, 11462), // 3749 blue
    spot(2274, 54710, 11462), // 3751 green
    spot(2275, 54711, 11463), // 3747 his ranged spine, the projectile
    spot(2276, 54712, 11464), // 3574 Fragmentation Shot's bleed, on its target
    spot(2277, 54713, 11465), // 3522 Incendiary Shot's blast, on its target
    spot(2278, 54714, 11466), // 3464 Dismember's and Slaughter's bleed, on its target
    // Rise of the Six's
    spot(2279, 54715, 11467), // 3537 the surge cloud
    spot(2280, 54716, 11468), // the shadow: a brother rising, a realm shift, a player crossing
    spot(2281, 54716, 11468, scale = 96), // the same on a marked tile (pits, meteors, spins, Verac's trail)
    spot(2282, 54717, 11469), // 4406 "Give me everything", on Dharok
    spot(2283, 54718, 11470), // 4411 Guthan's spear, the projectile
    spot(2284, 54719, 11471), // 4415 the spin, on the brother
    spot(2285, 54720, 11472), // 4421 the marked ground of a soul bind
    spot(2286, 54721, 11474), // 4416 a shadow pit's pillar
    spot(2287, 54722, 11475), // 4410 the energy blast, on Ahrim or Karil
)
