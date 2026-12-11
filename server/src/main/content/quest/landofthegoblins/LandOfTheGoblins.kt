package content.quest.landofthegoblins

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Goblin forms: interface 625 buttons 70-85 map to NPCs 6490-6495. The models match script 558's (confirmed). The
 *   Confirm button is 106.
 * - Interface 624: buttons 21/22, 23/24 and 25/26 add and subtract for varbits 4109 (outer, 9), 4110 (second, 4) and
 *   4111 (inner, 1); 69 confirms. The ring order is guessed from OSRS CONNECTORS_1..3 = 9/4/1.
 * - Tribe mapping from spawn positions in the cache-derived enclave rooms (the priest 6482 config's examine
 *   "Ekeleshuun" agrees). Six tribes, each as priest/guard/key, colour, room:
 *   - Ekeleshuun 6482/6498/11795, blue, east
 *   - Narogoshuun 6483/6499/11796, orange, south-east
 *   - Huzamogaarb 6484/6500/11797, black, north-east
 *   - Saragorgak 6485/6501/11798, white, west
 *   - Horogothgar 6486/6502/11799, purple, south-west
 *   - Yurkolgokh 6487/6503/11800, yellow, north-west
 * - Enclave borders come from the OSRS helper's rooms shifted by (-960,-64). That offset is confirmed by the prison
 *   door, the crate and the tables.
 * - Tiles and spawns:
 *   - Arrival tiles:
 *     - goblin cave (2619,9797)
 *     - temple (2784,4241)
 *     - crypt (2462,4254)
 *     - outside the crypt door (2783,4267)
 *     - Yu'biusk (2227,4244,1)
 *   - Exit tiles:
 *     - guards (2581,9850)
 *     - after the box (2737,5221)
 *   - New spawn tiles: Oldak and Zanik at the machine, the goblin guards.
 * - Temple door 27332 is treated as the exit and 27333 as the crypt door.
 * - Item ids are by cache name: pharmakos 11807, whitefish 11808, potions 11809-11812, spheres 10972/11060/11794,
 *   keys 11795-11800, bones 11802-11806.
 * - Visual effects: sphere break anim 7095 and gfx 1284, box push anim 2572, Zanik's light gfx 1284.
 * - Numbers:
 *   - goblin potion Herblore level 37 with 0 XP
 *   - pickpocket chance and whitefish catch chance
 *   - whitefish gives no Fishing XP
 *   - sphere price = 2 laws + 1 molten glass
 * - Lines with no transcript source, written by me:
 *   - "The door is locked by six locks."
 *   - "You find nothing of interest."
 *   - "There is no one in the cell."
 *   - the sunlight, armour and follower refusals on drinking
 *   - "You need a Fishing level of 40…"
 *   - "You fail to pick the priest's pocket."
 *   - "Only Aggie knows how to strip the dye…"
 *   - "You turn into a goblin."
 *   - "You break the sphere."
 *   - the journal text (no journal transcript exists locally)
 */

/**
 * Land of the Goblins (2007). Grubfoot dreams of Yu'biusk; Zanik, Oldak and the player look for it through the secret
 * goblin temple under the Plain of Mud (reached from the goblin cave by the Fishing Guild), where the player goes in
 * disguised by a goblin transmogrification potion, rescues Zanik from the Huzamogaarb enclave, passes the high
 * priest's test, steals the six tribal keys to the crypt and questions five dead high priests. Oldak's machine at the
 * fungus ring south of Dorgesh-Kaan opens a portal to Yu'biusk, and Zanik is lost there.
 *
 * Sources: the RuneScape transcript (`archive/online/rs/transcripts-quests`, the 2007 quest's dialogue word for word),
 * the OSRS quest helper for structure, and this cache for everything placed: the temple (2752-2815, 4224-4287), the
 * crypt (2458, 4253-4266), Yu'biusk (plane 1 around 2200, 4250), the priests', guards' and goblins' spawns, and the
 * quest's varbits on varp 1094 (4105 the stage, 0-18: Oldak leaves his workshop at 16-17, the fungus ring and the
 * machine appear from 16, the imprisoned Zanik shows at 7-8). The stage numbers below are 4105's values.
 */
@Initializable
class LandOfTheGoblins : Quest(Quests.LAND_OF_THE_GOBLINS, 144, 143, 1, VARP, VB_STAGE, 0, STARTED, VB_COMPLETE) {

    companion object {
        const val VARP = 1094
        const val VB_STAGE = 4105
        const val VB_COMPLETE = 18
        const val VB_GRUBFOOT_WAITING = 4106   // Grubfoot (6480 -> 6479) waits by Mistag in the mines
        const val VB_ZANIK_IN_LAB = 4107       // Zanik (6394 -> 6393) in Oldak's workshop
        const val VB_KNOW_FISH = 4108          // Aggie told of the Hemenster whitefish
        val VB_POWER = intArrayOf(4109, 4110, 4111)  // the power relay's outer, middle and inner rings (interface 624)
        const val VB_FOUND_SPHERE = 4112
        const val VB_PORTAL = 4117             // the portal by the fungus ring and in Yu'biusk: 1 open
        const val VB_IS_GOBLIN = 4118
        const val VB_NAME_A = 4120
        const val VB_NAME_B = 4121
        const val VB_TYPE = 4122

        const val STARTED = 1        // Mistag let Grubfoot in: take him to Zanik in Oldak's workshop
        const val DREAM = 2          // Grubfoot told his dream: promise to keep the temple secret
        const val PROMISED = 3       // Grubfoot went home: tell Zanik you're ready
        const val IN_CAVE = 4        // Oldak's sphere took you and Zanik to the goblin cave
        const val REFUSED = 5        // the guards let Zanik in but not you: back to Oldak
        const val SEE_MAGE = 6       // Oldak: the Makeover Mage may help
        const val RECIPE = 7         // the mage gave the berries and the recipe
        const val IN_TEMPLE = 8      // inside the temple as a goblin: find Zanik
        const val ZANIK_FREE = 9     // Zanik took the sphere home: the crypt's six keys
        const val CRYPT = 10         // the crypt door is open: raise Snothead
        const val SNOTHEAD = 11      // Snothead named Snailfeet
        const val SNAILFEET = 12
        const val MOSSCHIN = 13
        const val REDEYES = 14
        const val STRONGBONES = 15   // Strongbones told how to reach Yu'biusk: tell Zanik and Oldak
        const val MACHINE = 16       // meet them by the fungus ring south of the city
        const val PORTAL = 17        // the portal is open: explore Yu'biusk
        const val COMPLETE = 100

        const val ATTR_TEST = "/save:lotg:test-passed"
        const val ATTR_ASKED_CRYPT = "/save:lotg:asked-crypt"
        const val ATTR_MAGE_GENDER = "/save:lotg:mage-said"
        const val ATTR_DOOR_OPEN = "/save:lotg:crypt-open"

        // Items (this cache's ids, confirmed by name in the item definitions)
        const val PHARMAKOS_BERRIES = 11807
        const val WHITEFISH = 11808
        val GOBLIN_POTION = intArrayOf(11809, 11810, 11811, 11812)   // (4) .. (1)
        const val GOBLIN_MAIL = 288
        val COLOURED_MAIL = intArrayOf(286, 287, 9054, 9055, 9056, 9057, 9058, 9059, 11791)
        const val BLACK_MAIL = 9055
        const val WHITE_MAIL = 11791
        const val PLAIN_OF_MUD_SPHERE = 11794
        const val DORGESH_KAAN_SPHERE = 10972
        const val GOBLIN_VILLAGE_SPHERE = 11060
        const val TOADFLAX_UNF = 3002
        const val LAW_RUNE = 563
        const val MOLTEN_GLASS = 1775
        const val COINS = 995
        const val SLIMY_EEL = 3379
        const val TINDERBOX = 590

        // NPCs
        const val GRUBFOOT = 6479
        const val GRUBFOOT_WAITING = 6480
        const val MISTAG = 2084
        const val ZANIK = 6393
        const val ZANIK_LAB = 6394
        const val ZANIK_PRISON = 6396
        const val ZANIK_MACHINE = 6398
        const val OLDAK = 6392
        const val OLDAK_LAB = 5787
        const val OLDAK_MACHINE = 6400
        const val GOBLIN_GUARD_1 = 6496
        const val GOBLIN_GUARD_2 = 6497
        const val HIGH_PRIEST = 6489
        const val PREACHER = 6488
        const val SKOBLIN = 6468
        val TEMPLE_GOBLINS = (6402..6467).toList().toIntArray() // academy: x-areas, 6402-6439 walk the temple too and share the same talk
        val GOBLIN_FORMS = intArrayOf(6490, 6491, 6492, 6493, 6494, 6495)   // interface 625's six goblins, in order

        /** The six tribes: their mail, priest, doorway guard, key and enclave (interior; the guard stands in the way in). */
        enum class Tribe(val tribe: String, val mail: Int, val priest: Int, val guard: Int, val key: Int, val room: ZoneBorders, val outside: Location) {
            EKELESHUUN("Ekeleshuun", 287, 6482, 6498, 11795, ZoneBorders(2797, 4249, 2804, 4263), Location(2795, 4256, 0)),        // blue, east
            NAROGOSHUUN("Narogoshuun", 286, 6483, 6499, 11796, ZoneBorders(2793, 4242, 2806, 4246), Location(2793, 4248, 0)),     // orange, south-east
            HUZAMOGAARB("Huzamogaarb", 9055, 6484, 6500, 11797, ZoneBorders(2782, 4266, 2797, 4288), Location(2793, 4264, 0)),    // black, north-east
            SARAGORGAK("Saragorgak", 11791, 6485, 6501, 11798, ZoneBorders(2763, 4248, 2771, 4259), Location(2773, 4256, 0)),     // white, west
            HOROGOTHGAR("Horogothgar", 9058, 6486, 6502, 11799, ZoneBorders(2768, 4234, 2774, 4246), Location(2776, 4247, 0)),    // purple, south-west
            YURKOLGOKH("Yurkolgokh", 9056, 6487, 6503, 11800, ZoneBorders(2761, 4264, 2774, 4269), Location(2776, 4265, 0));      // yellow, north-west

            companion object {
                fun forPriest(id: Int) = values().firstOrNull { it.priest == id }
                fun forGuard(id: Int) = values().firstOrNull { it.guard == id }
                fun at(loc: Location) = values().firstOrNull { it.room.insideBorder(loc) && !(it == HUZAMOGAARB && loc.x in 2782..2789 && loc.y < 4273) }
            }
        }
        val KEYS = Tribe.values().map { it.key }.toIntArray()

        // Places
        val GOBLIN_CAVE_ARRIVAL: Location = Location(2619, 9797, 0)      // where Oldak's sphere and the plain of mud sphere land
        val GUARDS_TILE: Location = Location(2581, 9850, 0)              // before the temple stairs
        val TEMPLE_ARRIVAL: Location = Location(2784, 4241, 0)           // inside the south door
        val CRYPT_ARRIVAL: Location = Location(2462, 4254, 0)            // inside the crypt gate
        val CRYPT_DOOR_OUTSIDE: Location = Location(2783, 4267, 0)
        val LAB: Location = Location(2702, 5364, 0)                      // Oldak's workshop
        val FUNGUS_RING: Location = Location(2736, 5222, 0)
        val YUBIUSK_ARRIVAL: Location = Location(2227, 4244, 1)
        val STRANGE_BOX: Location = Location(2192, 4260, 1)
        val GOBLIN_VILLAGE: Location = Location(2956, 3505, 0)
        val DORGESH_KAAN: Location = Location(2720, 5350, 0)
        val TEMPLE = ZoneBorders(2752, 4224, 2815, 4287)
        val CRYPT_AREA = ZoneBorders(2448, 4240, 2479, 4275)
        val DORGESH_KAAN_CITY = ZoneBorders(2688, 5248, 2750, 5375)
        val DORGESH_MINES = ZoneBorders(3264, 9536, 3391, 9663)          // the mines outside the city's gate, where Grubfoot waits

        /** Goblin names the guards guess: one of 32 beginnings and one of 31 body parts (the RS wiki's list). */
        val NAME_A = arrayOf("Beetle", "Bent", "Blob", "Bone", "Dirt", "Drip", "Earth", "Fat", "Foul", "Frog", "Grass", "Grub", "Lump", "Maggot", "Moss", "Mud", "Roach", "Slime", "Slug", "Small", "Smelly", "Snail", "Snow", "Snot", "Stupid", "Thick", "Thin", "Toad", "Ugly", "Wart", "Wood", "Worm")
        val NAME_B = arrayOf("arms", "beard", "blood", "bones", "bottom", "brain", "brains", "chin", "ears", "eye", "eyes", "face", "feet", "finger", "fingers", "fists", "foot", "hair", "hands", "head", "knees", "knuckles", "legs", "nails", "neck", "nose", "teeth", "thighs", "thumb", "toes", "tongue")

        fun stage(player: Player) = getQuestStage(player, Quests.LAND_OF_THE_GOBLINS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.LAND_OF_THE_GOBLINS, stage) }
        fun quest(player: Player) = player.questRepository.getQuest(Quests.LAND_OF_THE_GOBLINS)

        fun goblinName(player: Player) = NAME_A[getVarbit(player, VB_NAME_A) % NAME_A.size] + NAME_B[getVarbit(player, VB_NAME_B) % NAME_B.size]
        fun rollName(player: Player) {
            setVarbit(player, VB_NAME_A, RandomFunction.random(NAME_A.size), true)
            setVarbit(player, VB_NAME_B, RandomFunction.random(NAME_B.size), true)
        }
        fun brotherSister(player: Player) = if (player.isMale) "brother" else "sister"
        fun himHer(player: Player) = if (player.isMale) "him" else "her"

        fun isGoblin(player: Player) = player.appearance.isNpc && player.appearance.npcId in GOBLIN_FORMS
        fun wearingOnlyGoblinMail(player: Player): Boolean =
            player.equipment.toArray().filterNotNull().all { it.id == GOBLIN_MAIL || it.id in COLOURED_MAIL }

        fun becomeGoblin(player: Player, type: Int) {
            player.appearance.transformNPC(GOBLIN_FORMS[(type - 1).coerceIn(0, 5)])
            setVarbit(player, VB_TYPE, type, true)
            setVarbit(player, VB_IS_GOBLIN, 1)
            player.appearance.sync()
        }

        fun revert(player: Player, message: String? = "You turn back into a human.") {
            if (!isGoblin(player)) return
            player.appearance.transformNPC(-1)
            setVarbit(player, VB_IS_GOBLIN, 0)
            player.appearance.sync()
            if (message != null) sendMessage(player, message)
        }

        /** The north-east enclave's priest, or any tribe's, where the mail on the player's body lets them in. */
        fun admitted(player: Player, tribe: Tribe) = isGoblin(player) && inEquipment(player, tribe.mail)

        fun haveAllKeys(player: Player) = KEYS.all { inInventory(player, it) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = stage(player)
        if (s == 0) {
            line(player, "I can start this quest by speaking to !!Grubfoot?? in the !!Dorgeshuun??", ln++)
            line(player, "!!mines??, outside the city of Dorgesh-Kaan.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Another Slice of H.A.M.??", ln++, isQuestComplete(player, Quests.ANOTHER_SLICE_OF_HAM))
            line(player, "To have completed !!Fishing Contest??", ln++, isQuestComplete(player, Quests.FISHING_CONTEST))
            line(player, "Level 38 !!Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 38)
            line(player, "Level 40 !!Fishing??", ln++, getStatLevel(player, Skills.FISHING) >= 40)
            line(player, "Level 45 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 45)
            line(player, "Level 48 !!Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 48)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Grubfoot wanted to see Zanik in Dorgesh-Kaan, and I vouched", ln++, s > STARTED)
        line(player, "for him so that Mistag would let him into the city.", ln++, s > STARTED)
        if (s == STARTED) {
            line(player, "I should take !!Grubfoot?? to !!Zanik??, who is in !!Oldak's workshop??.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "Grubfoot dreamt of Yu'biusk, the Land of the Goblins. The goblin", ln++, s > DREAM)
        line(player, "priests in a secret temple may know the way there.", ln++, s > DREAM)
        if (s == DREAM) {
            line(player, "Grubfoot will only say where the temple is if I !!promise?? to keep", ln++)
            line(player, "it secret. I should talk to !!Zanik?? again.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (s == PROMISED) {
            line(player, "Oldak can teleport !!Zanik?? and me to the temple's cave. I should", ln++)
            line(player, "tell Zanik when I am ready.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (s == IN_CAVE) {
            line(player, "Oldak teleported Zanik and me to the cave west of the city. I", ln++)
            line(player, "should find the !!entrance?? to the secret goblin temple.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "The goblin guards let Zanik into the temple, but not me.", ln++, s > REFUSED)
        if (s == REFUSED) {
            line(player, "I should ask !!Oldak?? in Dorgesh-Kaan how I can get in.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (s == SEE_MAGE) {
            line(player, "Oldak says the !!Makeover Mage??, south-west of !!Falador??, may", ln++)
            line(player, "be able to turn me into a goblin.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "The Makeover Mage gave me pharmakos berries: with toadflax", ln++, s > RECIPE)
        line(player, "they make a goblin transmogrification potion.", ln++, s > RECIPE)
        if (s == RECIPE) {
            line(player, "I should make the !!goblin potion?? and drink it in front of the", ln++)
            line(player, "temple's !!guards??, wearing nothing a goblin wouldn't wear.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (getVarbit(player, VB_NAME_A) + getVarbit(player, VB_NAME_B) > 0)
            line(player, "In the temple I am known as !!${goblinName(player)}??.", ln++, s >= COMPLETE)
        if (s == IN_TEMPLE) {
            line(player, "I am inside the secret goblin temple. I should find !!Zanik??.", ln++)
            if (getVarbit(player, VB_FOUND_SPHERE) == 1) line(player, "I found Zanik's !!teleport sphere?? in a crate.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I found Zanik in the Huzamogaarb enclave's prison and gave", ln++, true)
        line(player, "her a sphere to teleport home.", ln++, true)
        val test = getAttribute(player, ATTR_TEST, false)
        if (s == ZANIK_FREE) {
            if (!test) {
                line(player, "The !!high priest?? will only talk about Yu'biusk to goblins who", ln++)
                line(player, "pass his !!test?? on the ways of the Big High War God.", ln++)
            } else {
                line(player, "I passed the high priest's test.", ln++, true)
                if (!getAttribute(player, ATTR_ASKED_CRYPT, false)) {
                    line(player, "I should ask the !!high priest?? where !!Yu'biusk?? is.", ln++)
                } else {
                    line(player, "The dead high priest !!Snothead?? may know where Yu'biusk is.", ln++)
                    line(player, "The !!crypt?? door is locked by !!six keys??, kept by the six", ln++)
                    line(player, "tribal priests. Each enclave admits only its own tribe's colour;", ln++)
                    line(player, "!!Aggie?? in Draynor can strip the dye from goblin mail.", ln++)
                }
            }
            limitScrolling(player, ln, false); return
        }
        line(player, "I opened the crypt with the six tribal keys.", ln++, s > CRYPT)
        val next = when (s) { CRYPT -> "Snothead"; SNOTHEAD -> "Snailfeet"; SNAILFEET -> "Mosschin"; MOSSCHIN -> "Redeyes"; REDEYES -> "Strongbones"; else -> null }
        if (next != null) {
            line(player, "I should say the name !!$next?? over the right grave in the", ln++)
            line(player, "crypt, defeat him, and ask him my questions.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Strongbones told me Yu'biusk is another plane: goblin blood", ln++, true)
        line(player, "could call a portal there if the barriers were breached.", ln++, true)
        if (s == STRONGBONES) {
            line(player, "I should tell !!Zanik?? and !!Oldak?? in Dorgesh-Kaan.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (s == MACHINE) {
            line(player, "Oldak and Zanik are waiting by the !!fungus ring?? in the caves", ln++)
            line(player, "south of Dorgesh-Kaan. I should help with the !!machine??.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (s == PORTAL) {
            line(player, "A portal to !!Yu'biusk?? is open. Zanik and I should explore it", ln++)
            line(player, "before it closes.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "We reached Yu'biusk, a barren land wasted by war. Zanik", ln++, true)
        line(player, "vanished into a strange box, and the portal closed.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Land of the Goblins!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, PLAIN_OF_MUD_SPHERE, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "3,000 Agility, Herblore, Thieving,", ln++)
        drawReward(player, "Fishing and Strength XP; 2,000 Prayer XP", ln++)
        drawReward(player, "Use of the Goblin Temple", ln++)
        drawReward(player, "Yu'biusk by fairy ring BLQ", ln++)
        drawReward(player, "Plain of mud spheres from Oldak", ln++)
        rewardXP(player, Skills.AGILITY, 3000.0)
        rewardXP(player, Skills.HERBLORE, 3000.0)
        rewardXP(player, Skills.THIEVING, 3000.0)
        rewardXP(player, Skills.FISHING, 3000.0)
        rewardXP(player, Skills.STRENGTH, 3000.0)
        rewardXP(player, Skills.PRAYER, 2000.0)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.ANOTHER_SLICE_OF_HAM) && isQuestComplete(player, Quests.FISHING_CONTEST) &&
            getStatLevel(player, Skills.AGILITY) >= 38 && getStatLevel(player, Skills.FISHING) >= 40 &&
            getStatLevel(player, Skills.THIEVING) >= 45 && getStatLevel(player, Skills.HERBLORE) >= 48

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** Stage 4105, and who is where: Grubfoot by Mistag until he follows the player in, Zanik in the workshop while she is there. */
    override fun updateVarps(player: Player) {
        val s = stage(player)
        setVarbit(player, VB_STAGE, if (s >= COMPLETE) VB_COMPLETE else s, true)
        val following = LotgCompanion.of(player, GRUBFOOT) != null
        setVarbit(player, VB_GRUBFOOT_WAITING, if (s <= STARTED && !following) 1 else 0, true)
        setVarbit(player, VB_ZANIK_IN_LAB, if (s in STARTED..PROMISED || s in ZANIK_FREE..STRONGBONES) 1 else 0, true)
        setVarbit(player, VB_PORTAL, if (s == PORTAL) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
