package content.minigame.dungeoneering

import core.cache.def.impl.AnimationDefinition
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.link.audio.Audio
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Sounds as S

/**
 * Daemonheim's monsters' and bosses' sounds as they attack, are hit and die. Daemonheim's own creatures and bosses make
 * 2010's own, which their animations carry (Synths634.kt of the cache tool); [voiced] tells such an animation, and nothing
 * is played over it. For the rest: 601's floor npcs carry no "combat_audio" in npc_configs.json; each kind takes the 530
 * cache's sounds of its surface kind from that kind's npc configs (giant rat, ice warrior, dragons, demons, ...), and where
 * a creature of Daemonheim's has an animation with no sound, the nearest surface creature's (a hydra a big sea snake's, a
 * brute's hit a zogre's; open-notes.md).
 * In npc_configs' order: attack, hit, death (NPC.getAudio's 0, 1, 2).
 */
object MonsterSounds {
    private fun s(attack: Int, hit: Int, death: Int) = intArrayOf(attack, hit, death)

    private val HUMAN = s(S.HUMAN_BLOCK_1_511, S.HUMAN_HIT_513, S.HUMAN_DEATH_512) // the surface's guards, men, wizards
    private val RAT = s(S.RAT_ATTACK_710, S.RAT_HIT_713, S.RAT_DEATH_711)
    private val INSECT = s(S.INSECT_ATTACK_537, S.INSECT_HIT_539, S.INSECT_DEATH_538) // the surface's giant and ice spiders
    private val GIANT = s(S.GIANT_ATTACK_448, S.GIANT_HIT_451, S.GIANT_DEATH_450)
    private val TROLL = s(S.TROLL_ATTACK_861, S.ICE_TROLL_HIT_849, S.TROLL_DEATH_866)
    private val DRAGON = s(S.DRAGON_ATTACK_408, S.DRAGON_HIT_410, S.DRAGON_DEATH_409)
    private val SKELETON = s(S.SKELETON_ATTACK_776, S.ARMED_SKELETON_HIT_774, S.SKELETON_DEATH_777) // the surface skeletons' own triple
    private val ZOMBIE = s(S.ZOMBIE_ATTACK_918, S.ZOMBIE_HIT_923, S.ZOMBIE_DEATH_922)
    private val BAT = s(S.BAT_ATTACK_292, S.BAT_HIT_294, S.BAT_DEATH_293)
    private val DOG = s(S.DOG_ATTACK_3717, S.DOG_HIT_3719, S.DOG_DEATH_3718)
    private val DEMON = s(S.DEMON_ATTACK_400, S.DEMON_HIT_404, S.DEMON_DEATH_403)
    private val BLACK_DEMON = s(S.BLACK_DEMON_ATTACK_397, S.BLACK_DEMON_HIT_399, S.BLACK_DEMON_DEATH_398)
    private val GHOST = s(S.GHOST_ATTACK_436, S.GHOST_HIT_439, S.GHOST_DEATH_438)
    private val OGRE = s(S.ZOGRE_ATTACK_914, S.ZOGRE_HIT_917, S.ZOGRE_DEATH_916)
    private val BEAST = s(S.BEAST_ATTACK_1262, S.BEAST_HIT_1264, S.BEAST_DEATH_1263)
    private val DARK_BEAST = s(S.DARK_BEAST_ATTACK_389, S.DARK_BEAST_HIT_391, S.DARK_BEAST_DEATH_390)
    private val ICEFIEND = s(S.ICEFIEND_ATTACK_531, S.ICEFIEND_HIT_533, S.ICEFIEND_DEATH_532)
    private val ANIMATED = s(S.STABSWORD_STAB_2549, S.BLADE4_1979, S.HUMAN_DEATH_512) // the surface's animated armour

    /** By the npc's name, as the cache names it. */
    val BY_NAME: Map<String, IntArray> = mapOf(
        // every floor
        "Forgotten warrior" to HUMAN, "Forgotten ranger" to HUMAN, "Forgotten mage" to HUMAN, "Giant rat" to RAT,
        "Mysterious shade" to s(S.SHADE_ATTACK_745, S.SHADE_HIT_747, S.SHADE_DEATH_746),
        // frozen
        "Ice warrior" to s(S.HACKSWORD_SLASH_2500, S.ICE_WARRIOR_HIT_530, S.ICE_WARRIOR_DEATH_529), "Ice spider" to INSECT,
        "Thrower troll" to TROLL, "Ice troll" to TROLL, "Ice giant" to GIANT,
        "Ice elemental" to s(S.WATER_ELEMENTAL_ATTACK_1543, S.WATER_ELEMENTAL_HIT_1546, S.WATER_ELEMENTAL_DEATH_1544),
        "Frost dragon" to DRAGON, "Icefiend" to ICEFIEND,
        "Hydra" to s(S.BIG_SEASNAKE_ATTACK_791, S.BIG_SEASNAKE_HIT_793, S.BIG_SEASNAKE_DEATH_792),
        // abandoned, furnished, occult, warped
        "Earth warrior" to s(S.WARHAMMER_CRUSH_2567, S.BLADE5_1972, S.HUMAN_DEATH_512), // the surface one's, who holds the same mace
        "Animated pickaxe" to ANIMATED, "Hobgoblin" to s(S.GOBLIN_ATTACK_469, S.GOBLIN_HIT_472, S.GOBLIN_DEATH_471),
        "Zombie" to ZOMBIE, "Giant skeleton" to SKELETON, "Skeleton" to SKELETON, "Dungeon spider" to INSECT, "Green dragon" to DRAGON,
        "Hill giant" to GIANT, "Bat" to BAT, "Giant bat" to BAT, "Guard dog" to DOG, "Brute" to OGRE, "Iron dragon" to DRAGON,
        "Animated book" to BAT, "Fire giant" to s(S.FIRE_GIANT_ATTACK_447, S.GIANT_HIT_451, S.GIANT_DEATH_450), "Hellhound" to DOG,
        "Lesser demon" to DEMON, "Greater demon" to DEMON, "Black demon" to BLACK_DEMON, "Necromancer" to HUMAN, "Red dragon" to DRAGON,
        "Ghost" to GHOST, "Black dragon" to DRAGON, "Reborn mage" to HUMAN, "Reborn warrior" to HUMAN,
        "Ankou" to s(S.ZOMBIE_PIRATE_ATTACK_924, S.ZOMBIE_PIRATE_HIT_926, S.ZOMBIE_PIRATE_DEATH_925),
        // Slayer creatures
        "Crawling hand" to s(S.HAND_ATTACK_377, S.HAND_HIT_379, S.HAND_DEATH_378),
        "Cave crawler" to s(S.CAVE_CRAWLER_ATTACK_341, S.CAVE_CRAWLER_HIT_343, S.CAVE_CRAWLER_DEATH_342),
        "Cave slime" to s(S.SLIME_ATTACK_784, S.SLIME_HIT_786, S.SLIME_DEATH_785),
        "Pyrefiend" to s(S.PYREFIEND_ATTACK_696, S.PYREFIEND_HIT_698, S.PYREFIEND_DEATH_697), "Night spider" to INSECT,
        "Spiritual guardian" to s(S.WARHAMMER_CRUSH_2567, S.HUMAN_HIT_513, S.HUMAN_DEATH_512), // he holds a hammer
        "Jelly" to s(S.JELLY_ATTACK_547, S.JELLY_HIT_550, S.JELLY_DEATH_549),
        "Seeker" to s(S.ABYSSAL_ATTACK_276, S.ABYSSAL_HIT_278, S.ABYSSAL_DEATH_277),
        "Nechryael" to s(S.NECHRAYEL_ATTACK_645, S.NECHRAYEL_HIT_647, S.NECHRAYEL_DEATH_646), "Edimmu" to GHOST, "Soulgazer" to DARK_BEAST,
        "Death spawn" to GHOST,
        // bosses
        "Gluttonous behemoth" to BEAST, "Astea Frostweb" to s(S.NEWSTAFF_2555, S.FEMALE_HIT_506, S.FEMALE_DEATH_505), // a staff she does not hold; the surface women's
        "Icy Bones" to s(8982, 8979, 8993), // his own, 634's: his swing's, and the two heard in a video of 2010-11 at each hit on him and as he died
        "To'Kash the Bloodchiller" to s(9089, 9108, 9094), // his own, 634's: his claw's, and the two in a video of 2010 at each hit on him and as he died
        "Luminescent icefiend" to ICEFIEND, "Plane-freezer Lakhrahnaz" to DARK_BEAST,
        "Divine skinweaver" to HUMAN,
        "Hobgoblin Geomancer" to s(7371, 7395, 7388), // his own, 634's: his staff's, and the likeliest in a video of 2010-11 at the hits on him and as he died
        "Bulwark beast" to BEAST,
        "Unholy cursebearer" to s(8961, 8966, 8965), // his own, 634's: his staff's, and the two of his block of ids no animation names, as long as his block and his fall (which is which: ours)
        "Shadow-Forger Ihlakhizan" to s(8872, 8869, 8864), // his own, 634's, which his animations carry: his sweep's, his block's and his fall's
        "Bal'lak the Pummeller" to s(9089, 9108, 9094), // To'Kash's, 634's: the two move alike, and share every sound their animations carry
        "Rammernaut" to s(9172, 9170, 9169), // his own, 634's, which his animations carry: his swing's, his block's and his fall's
        "Stomp" to s(8901, S.GOLEM_HIT_476, 8893), // his own, 634's, which his animations carry: his claw's and his fall's; his block has none, and nothing tells of one (the golem's, ours)
        "Har'Lakk the Riftsplitter" to s(9089, 9108, 9094), // To'Kash's, 634's: until 2010-11 the three demons moved alike, and share every sound their animations carry
        "Lexicus Runewright" to HUMAN, "Sagittare" to HUMAN,
        "Night-gazer Khighorahk" to s(8849, 8852, 8850), // his own, 634's: his shot's and his fall's, which his animations carry, and the one of his block of ids no animation names, as long as a cry (ours)
        "Skeletal warrior" to SKELETON, "Skeletal sorcerer" to SKELETON, "Skeletal archer" to SKELETON,
        "Gravecreeper" to s(9685, 9686, 9692), // his own, 634's: his axe's whoosh (ours, of his block of ids no animation names; his sword's animation carries its own), and his block's and his fall's, which his animations carry
        "Necrolord" to s(S.EARTHBLAST_CAST_AND_FIRE_128, S.VAMPIRE_HIT_884, S.VAMPIRE_DEATH_882), // a hiss at each hit on him, and he dies like a vampyre (the wiki, 2011-03 and 04)
        "Skeletal minion" to SKELETON, // its swing's animation carries its own
        "Runebound behemoth" to s(8901, 9587, 9586), // his own, 634's: his bite's and his fall's, which his animations carry, and the one after his fall's in his block of ids, which no animation names (ours)
        "Flesh-Spoiler Haasghenahk" to s(9635, 9617, 9634), // his own, 634's: his light's, his block's and his fall's, which his animations carry
        "Flesh-Spoiler spawn" to s(9620, 9614, 9616), // their own, 634's: their bite's and block's, which their animations carry, and the one of their block of ids no animation names, for the fall that has none (ours)
        "Yk'Lagor the Thunderous" to s(9671, 9661, 9648), // his own, 634's: his blow's, his block's and his fall's, which his animations carry
        "Blink" to HUMAN, "Warped Gulega" to BEAST,
        "Dreadnaut" to s(9172, 9170, 9169), // the Rammernaut's, 634's, whom he was: his own (2965, 2975 and 2957) are recordings, which our client can't play
        "Hope devourer" to s(10079, 10094, 10096), // its own, 634's, which its animations carry: its tusks', its block's and its fall's
        "World-gorger Shukarhazh" to s(10133, 10122, 10124), // his own, 634's, which his animations carry: his tail's, his block's and his fall's
        "Kal'Ger the Warmonger" to s(10061, 10058, 10055), // his own, 634's: his blow's, his block's and his fall's, which his animations carry
    )

    /** The kinds whose shot is a bow's (a humanoid's own attack sound is a grunt meant for its melee swing). */
    private val BOW_KINDS = setOf(HUMAN, SKELETON, ZOMBIE)

    /**
     * The sound of npc [name]'s swing of [style]: a spell plays its own cast sound (MagicSpell.visualize), so a cast adds
     * none of the kind's; a humanoid's arrow or bolt is the surface bow's shot (item_configs' shortbow and longbow) in
     * place of its melee grunt; any other swing is the kind's attack sound.
     */
    @JvmStatic fun attack(name: String?, style: CombatStyle?): Audio? {
        val kind = BY_NAME[name?.trim()] ?: return null
        return when {
            style == CombatStyle.MAGIC -> null
            style == CombatStyle.RANGE && kind in BOW_KINDS -> Audio(BOW_SHOT)
            else -> audio(name, 0)
        }
    }
    const val BOW_SHOT = 2700

    /** Whether [animation] makes its own sounds, frame by frame: the client plays them with it. */
    @JvmStatic fun voiced(animation: Animation?): Boolean =
        animation != null && AnimationDefinition.forId(animation.id)?.handledSounds?.any { it != null } == true

    /** Npc [name]'s sound [index] (0 attack, 1 hit, 2 death), or null for a name not listed. */
    @JvmStatic fun audio(name: String?, index: Int): Audio? = BY_NAME[name?.trim()]?.getOrNull(index)?.takeIf { it > 0 }?.let { Audio(it) }
}
