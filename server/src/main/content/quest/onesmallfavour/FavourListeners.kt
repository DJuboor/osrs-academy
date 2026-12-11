package content.quest.onesmallfavour

import content.data.Quests
import content.quest.onesmallfavour.OneSmallFavour as F
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * One Small Favour's people, items and objects. Every person in the chain had a life before the quest, so talk-to is
 * routed: [intercept] opens the quest's conversation when the quest has business with that person at the player's
 * stage and otherwise leaves them to their everyday dialogue. The jungle foresters (Legends' Quest), Sanfew (Eadgar's
 * Ruse) and Rantz (Recipe for Disaster) already have a talk-to listener, which calls [intercept] first.
 */
class FavourListeners : InteractionListener {

    companion object {
        const val YANNI = 515
        const val SHANKS = 518
        const val BRIAN = 559
        const val AGGIE = 922
        const val JOHANHUS = 1709
        const val FRED = 758
        const val SETH = 452
        const val HORVIK = 549
        const val APOTHECARY = 638
        const val TASSIE = 1793
        const val HAMMERSPIKE = 1794
        val GANG = intArrayOf(1795, 1796, 1797)
        const val SANFEW = 454
        const val BLEEMADGE = 3810
        const val ARHEIN = 563
        const val PHANTUWTI = 1798
        const val CROMPERTY = 2328
        const val CROMPERTY_ARDOUGNE = 844   // the id he is spawned under in Ardougne (2328 stands nowhere)
        const val TINDEL = 1799
        const val RANTZ = 1010
        const val GNORMADIUM = 1800
        const val PETRA = 1801
        const val SLAGILITH = 1802
        val FORESTERS = intArrayOf(401, 402)

        const val BLUNT_AXE = 4415
        const val SHARP_AXE = 4444
        const val RED_MAHOGANY = 4445
        const val TINCTURE = 4416
        const val SALTS = 4442
        const val AIRTIGHT_POT = 4436
        const val POT_LID = 4440
        const val POT = 1931
        const val CHICKEN_CAGE = 4443
        const val PIGEON_CAGE = 424
        const val STEEL_BAR = 2353
        const val IRON_BAR = 2351
        const val BRONZE_BAR = 2349
        const val HAMMER = 2347
        const val STODGY_MATTRESS = 4425
        const val COMFY_MATTRESS = 4426
        const val IRON_OXIDE = 4427
        const val SCROLL = 4428
        const val WEATHER_REPORT = 4435
        const val EMPTY_CUP = 1980
        const val KEY_RING = 4446
        const val LAMP = 4447
        val GUTHIX_REST = intArrayOf(4417, 4419)

        const val UNCUT_SAPPHIRE = 1623
        const val UNCUT_OPAL = 1625
        const val UNCUT_JADE = 1627
        const val UNCUT_TOPAZ = 1629
        /** The lights from west to east (x 2545, 2548, 2551, 2554): the uncut gem found in each and the cut gem it takes. */
        val LIGHT_UNCUT = intArrayOf(UNCUT_SAPPHIRE, UNCUT_OPAL, UNCUT_TOPAZ, UNCUT_JADE)
        val LIGHT_CUT = intArrayOf(1607, 1609, 1613, 1611)
        /** The cache's landing lights: 5820 to 5823 are drawn from varbit 256 and show 5815 until all are mended. */
        val LIGHTS = intArrayOf(5815, 5820, 5821, 5822, 5823)

        /** The weathervane (5811 on the roof shows 5809 broken, 5810 mended): each part broken, mended, its bar and its varbit. */
        val VANE = intArrayOf(5809, 5811)
        val VANE_PARTS = listOf(
            VanePart(4431, 4432, BRONZE_BAR, F.VB_ORNAMENT, "ornament"),
            VanePart(4429, 4430, STEEL_BAR, F.VB_DIRECTIONALS, "directionals"),
            VanePart(4433, 4434, IRON_BAR, F.VB_PILLAR, "weathervane pillar"),
        )
        val ANVILS = intArrayOf(2783, 4306, 6150)
        const val SCULPTURE = 5808
        val SCULPTURE_AT: Location = Location.create(2621, 9835, 0)
        /** One of the two rock piles (NPC 1803) beside the sculpture: the one that stands up, and where Petra steps out. */
        const val ROCK_PILE = 1803
        val ROCK_PILE_AT: Location = Location.create(2620, 9836, 0)
        val PETRA_AT: Location = Location.create(2620, 9835, 0)
        const val ANIM_SLAGILITH_ASSEMBLE = 1753
        const val ANIM_FIX_VANE = 1755
        const val SOUND_ANIMATE_ROCK = 1724
        const val SOUND_SLAGILITH_APPEAR = 780
        const val SOUND_FIX_VANE = 1725
        const val SOUND_SHATTER = 2541
        val RUSTY_SWORDS = intArrayOf(686, 7758)
        const val RUSTY_SCIMITAR = 6721
        const val ROOF_LADDER = 26118
        const val ROOF_TRAPDOOR = 26119
        val ROOF: Location = Location.create(2715, 3471, 3)
        val BELOW_ROOF: Location = Location.create(2715, 3471, 1)

        /** Guthix rest: the cup of hot water and what it becomes, keyed by guam, marrentill and harralander steeped so far. */
        const val HOT_CUP = 4460
        const val RUINED_TEA = 4462
        val GUAM = 249
        val MARRENTILL = 251
        val HARRALANDER = 255
        val TEA: Map<Triple<Int, Int, Int>, Int> = mapOf(
            Triple(0, 0, 0) to HOT_CUP,
            Triple(0, 0, 1) to 4464,
            Triple(1, 0, 0) to 4466,
            Triple(0, 1, 0) to 4468,
            Triple(0, 1, 1) to 4470,
            Triple(1, 0, 1) to 4472,
            Triple(2, 0, 0) to 4474,
            Triple(1, 1, 0) to 4476,
            Triple(1, 1, 1) to 4478,
            Triple(2, 1, 0) to 4480,
            Triple(2, 0, 1) to 4482,
            Triple(2, 1, 1) to 4419,
        )
        val CUPS: IntArray = TEA.values.filter { it != 4419 }.toIntArray()

        val PICKAXES = intArrayOf(1265, 1267, 1269, 1271, 1273, 1275, 13661, 14107, 15259)

        class VanePart(val broken: Int, val mended: Int, val bar: Int, val varbit: Int, val named: String)

        fun meetsRequirements(player: Player): Boolean =
            isQuestComplete(player, Quests.RUNE_MYSTERIES) && isQuestComplete(player, Quests.SHILO_VILLAGE) && isQuestComplete(player, Quests.DRUIDIC_RITUAL) &&
                getStatLevel(player, Skills.AGILITY) >= 36 && getStatLevel(player, Skills.CRAFTING) >= 25 &&
                getStatLevel(player, Skills.HERBLORE) >= 18 && getStatLevel(player, Skills.SMITHING) >= 30

        /** Pot lids are Tassie's lesson. */
        @JvmStatic
        fun canMakeLids(player: Player) = F.stage(player) >= F.MAKE_POT

        /** The conversation the quest has with this person at the player's stage, or null to leave them to their own. */
        fun topic(player: Player, id: Int): String? {
            val s = F.stage(player)
            return when (id) {
                YANNI -> when {
                    s == 0 -> "yanni_start"
                    s >= F.COMPLETE -> if (inInventory(player, KEY_RING) || inBank(player, KEY_RING)) "yanni_done" else "yanni_ring"
                    s == F.RETURN_YANNI && inInventory(player, RED_MAHOGANY) -> "yanni_finish"
                    else -> "yanni_waiting"
                }
                401, 402 -> when {
                    s == F.STARTED -> "forester_start"
                    s in F.GOT_AXE..F.SHANKS_TOLD && !inInventory(player, BLUNT_AXE) -> "forester_axe_again"
                    s == F.RETURN_FORESTER && inInventory(player, SHARP_AXE) -> "forester_return"
                    s == F.RETURN_YANNI && !inInventory(player, RED_MAHOGANY) -> "forester_log_again"
                    else -> null
                }
                SHANKS -> if (s == F.GOT_AXE) "shanks" else null
                BRIAN -> when {
                    s in F.GOT_AXE..F.SHANKS_TOLD -> if (inInventory(player, BLUNT_AXE)) "brian_start" else "brian_no_axe"
                    s in F.SEE_AGGIE until F.RETURN_BRIAN -> "brian_waiting"
                    s == F.RETURN_BRIAN -> "brian_return"
                    s == F.RETURN_FORESTER && !inInventory(player, SHARP_AXE) -> "brian_axe_again"
                    else -> null
                }
                AGGIE -> when {
                    s == F.SEE_AGGIE -> "aggie_start"
                    s in F.FIND_JIMMY until F.RETURN_AGGIE -> "aggie_waiting"
                    s == F.RETURN_AGGIE -> "aggie_return"
                    else -> null
                }
                JOHANHUS -> when {
                    s == F.FIND_JIMMY -> "johanhus_start"
                    s in F.SEE_FRED until F.RETURN_JOHANHUS -> "johanhus_waiting"
                    s == F.RETURN_JOHANHUS -> "johanhus_return"
                    else -> "johanhus_idle"
                }
                FRED -> when (s) {
                    F.SEE_FRED -> "fred"
                    F.SEE_SETH -> "fred_again"
                    else -> null
                }
                SETH -> when {
                    s == F.SEE_SETH -> "seth_start"
                    s in F.SEE_HORVIK until F.RETURN_SETH -> "seth_waiting"
                    s == F.RETURN_SETH -> "seth_return"
                    else -> null
                }
                HORVIK -> when {
                    s == F.SEE_HORVIK -> "horvik_start"
                    s in F.SEE_APOTHECARY until F.RETURN_HORVIK -> "horvik_waiting"
                    s == F.RETURN_HORVIK -> "horvik_medicine"
                    s == F.PIGEON_CAGES -> "horvik_cages"
                    s == F.RETURN_SETH && amountInInventory(player, CHICKEN_CAGE) < 5 -> "horvik_cages_again"
                    else -> null
                }
                APOTHECARY -> when {
                    s == F.SEE_APOTHECARY -> "apothecary_start"
                    s in F.SEE_TASSIE until F.MAKE_POT -> "apothecary_waiting"
                    s == F.MAKE_POT -> "apothecary_pot"
                    s == F.RETURN_HORVIK && !(inInventory(player, SALTS) && inInventory(player, TINCTURE)) -> "apothecary_salts_again"
                    else -> null
                }
                TASSIE -> when {
                    s == F.SEE_TASSIE -> "tassie_start"
                    s in F.SEE_HAMMERSPIKE until F.RETURN_TASSIE -> "tassie_waiting"
                    s == F.RETURN_TASSIE -> "tassie_return"
                    else -> "tassie_idle"
                }
                HAMMERSPIKE -> when {
                    s == F.SEE_HAMMERSPIKE -> "hammerspike_start"
                    s in F.SEE_SANFEW until F.RETURN_HAMMERSPIKE -> "hammerspike_waiting"
                    s == F.RETURN_HAMMERSPIKE -> "hammerspike_return"
                    s == F.KILL_GANG -> "hammerspike_fight"
                    s == F.GANG_DEAD -> "hammerspike_beaten"
                    else -> "hammerspike_idle"
                }
                1795, 1796, 1797 -> "gang"
                SANFEW -> when {
                    s == F.SEE_SANFEW -> "sanfew_start"
                    s in F.MAKE_TEA until F.RETURN_SANFEW -> "sanfew_waiting"
                    s == F.RETURN_SANFEW -> "sanfew_return"
                    else -> null
                }
                BLEEMADGE -> when {
                    s == F.MAKE_TEA -> if (GUTHIX_REST.any { inInventory(player, it) }) "bleemadge_tea" else "bleemadge_no_tea"
                    s == F.ASK_TEA -> "bleemadge_ask"
                    s in F.SEE_ARHEIN until F.RETURN_BLEEMADGE -> "bleemadge_waiting"
                    s == F.RETURN_BLEEMADGE -> "bleemadge_return"
                    else -> null
                }
                ARHEIN -> when {
                    s == F.SEE_ARHEIN -> "arhein_start"
                    s in F.SEE_PHANTUWTI until F.RETURN_ARHEIN -> "arhein_waiting"
                    s == F.RETURN_ARHEIN && inInventory(player, WEATHER_REPORT) -> "arhein_return"
                    s == F.RETURN_ARHEIN -> "arhein_waiting"
                    else -> null
                }
                PHANTUWTI -> when {
                    s == F.SEE_PHANTUWTI -> "phantuwti_start"
                    s in F.SEARCH_SCULPTURE until F.PETRA_FREED -> "phantuwti_waiting"
                    s == F.PETRA_FREED -> "phantuwti_freed"
                    s == F.MEND_VANE && vaneWhole(player) -> "phantuwti_fixed"
                    s in F.SEARCH_VANE..F.MEND_VANE -> "phantuwti_vane"
                    s == F.VANE_FIXED -> "phantuwti_fixed"
                    s == F.RETURN_ARHEIN && !inInventory(player, WEATHER_REPORT) -> "phantuwti_report_again"
                    else -> null
                }
                CROMPERTY, CROMPERTY_ARDOUGNE -> when {
                    s == F.SEE_CROMPERTY -> "cromperty_start"
                    s in F.SEE_TINDEL until F.RETURN_CROMPERTY -> "cromperty_waiting"
                    s == F.RETURN_CROMPERTY -> if (inInventory(player, IRON_OXIDE)) "cromperty_return" else "cromperty_waiting"
                    s in F.FREE_PETRA..F.SLAGILITH_DEAD && !inInventory(player, SCROLL) -> "cromperty_scroll_again"
                    else -> null
                }
                TINDEL -> when {
                    s == F.SEE_TINDEL -> "tindel_start"
                    s in F.SEE_RANTZ until F.RETURN_TINDEL -> "tindel_waiting"
                    s == F.RETURN_TINDEL -> if (inInventory(player, COMFY_MATTRESS)) "tindel_return" else "tindel_waiting"
                    s == F.RETURN_CROMPERTY && !inInventory(player, IRON_OXIDE) -> "tindel_oxide_again"
                    else -> "tindel_idle"
                }
                RANTZ -> when {
                    s == F.SEE_RANTZ -> "rantz_start"
                    s in F.SEE_GNORMADIUM until F.RETURN_RANTZ -> "rantz_waiting"
                    s == F.RETURN_RANTZ -> "rantz_return"
                    s == F.RETURN_TINDEL && !inInventory(player, COMFY_MATTRESS) -> "rantz_again"
                    else -> null
                }
                GNORMADIUM -> when {
                    s == F.SEE_GNORMADIUM -> "gnormadium_start"
                    s == F.FIX_LIGHTS && getVarbit(player, F.VB_LIGHTS) == 255 -> "gnormadium_fixed"
                    s == F.FIX_LIGHTS -> "gnormadium_lights"
                    s == F.LIGHTS_FIXED -> "gnormadium_fixed"
                    F.unlocked(player) && isQuestComplete(player, Quests.THE_GRAND_TREE) -> "gnormadium_glider"
                    else -> "gnormadium_idle"
                }
                PETRA -> if (s == F.SLAGILITH_DEAD) "petra" else "petra_idle"
                else -> null
            }
        }

        /**
         * Opens the quest's conversation with [npc] if it has one for this player now. [ordinary] is the person's own
         * dialogue, offered beside the quest's line; null for people who have none.
         */
        fun intercept(player: Player, npc: NPC, ordinary: ((Player, NPC) -> Unit)?): Boolean {
            val topic = topic(player, npc.id) ?: return false
            DialogueLabeller.open(player, FavourDialogue(topic, ordinary), npc)
            return true
        }

        /** The everyday dialogue of someone whose talk-to this quest took over. */
        private val everyday: (Player, NPC) -> Unit = { player, npc ->
            runTask(player, 1) {
                if (!player.dialogueInterpreter.open(npc.id, npc)) sendMessage(player, "${npc.name} has nothing more to say.")
            }
        }

        // ---- the landing lights

        /** Which of the eight lights stands on this tile: 0 to 3 the north row from the west, 4 to 7 the south row. */
        fun lightAt(location: Location): Int = (if (location.y >= 2972) 0 else 4) + ((location.x - 2545) / 3).coerceIn(0, 3)

        fun searchLight(player: Player, light: Int) {
            val stage = F.stage(player)
            when {
                stage < F.FIX_LIGHTS -> sendMessage(player, "It's a gnome landing light. It doesn't seem to be working.")
                stage > F.FIX_LIGHTS || getVarbit(player, F.VB_LIGHT_FIXED + light) == 1 -> sendMessage(player, "The gem in this landing light is cut and catching the sun nicely.")
                getVarbit(player, F.VB_LIGHT_TAKEN + light) == 1 -> sendMessage(player, "The housing is empty. It needs a cut ${gemName(light)}.")
                freeSlots(player) < 1 -> sendMessage(player, "You need a free inventory space to take the gem out.")
                else -> {
                    setVarbit(player, F.VB_LIGHT_TAKEN + light, 1, true)
                    addItem(player, LIGHT_UNCUT[light % 4])
                    sendItemDialogue(player, LIGHT_UNCUT[light % 4], "You prise an ${getItemName(LIGHT_UNCUT[light % 4]).lowercase()} out of the landing light. It needs cutting before it will catch the light.")
                }
            }
        }

        /** Fits a cut gem; true when that was the eighth and the strip is ready to light ([lightsDone]). */
        fun fitGem(player: Player, gem: Int, light: Int): Boolean {
            if (F.stage(player) != F.FIX_LIGHTS || getVarbit(player, F.VB_LIGHT_FIXED + light) == 1) {
                sendMessage(player, "Nothing interesting happens.")
                return false
            }
            if (getVarbit(player, F.VB_LIGHT_TAKEN + light) == 0) {
                sendMessage(player, "There is already a gem in this light. Search it to take the gem out.")
                return false
            }
            if (gem != LIGHT_CUT[light % 4]) {
                sendMessage(player, "This light takes a cut ${gemName(light)}.")
                return false
            }
            if (!removeItem(player, Item(gem))) return false
            setVarbit(player, F.VB_LIGHT_FIXED + light, 1, true)
            sendMessage(player, "You fit the ${gemName(light)} into the landing light. It begins to glow.")
            return getVarbit(player, F.VB_LIGHTS) == 255
        }

        fun lightsDone(player: Player) = F.setStage(player, F.LIGHTS_FIXED)

        private fun gemName(light: Int) = getItemName(LIGHT_CUT[light % 4]).lowercase()

        fun buySpare(player: Player, gem: Int) {
            if (!removeItem(player, Item(995, 500))) {
                sendNPCDialogue(player, GNORMADIUM, "That's 500 coins, and you haven't got them.")
                return
            }
            addItemOrDrop(player, gem, 1)
            sendNPCDialogue(player, GNORMADIUM, "There you are. Gently with the chisel this time.")
        }

        fun openGlider(player: Player, npc: NPC) {
            player.interfaceManager.open(Component(138))
            setVarp(player, 153, 10) // the map drawn from the Feldip Hills strip (Lemantolly Undri)
        }

        // ---- the weathervane

        fun missingVaneParts(player: Player): List<Int> =
            VANE_PARTS.filter { getVarbit(player, it.varbit) == 0 && !inInventory(player, it.broken) && !inInventory(player, it.mended) }.map { it.broken }

        fun searchVane(player: Player) {
            when (F.stage(player)) {
                F.SEARCH_VANE -> {
                    F.setStage(player, F.HIT_VANE)
                    sendDialogue(player, "The weathervane is rusted solid and bent out of true. Nothing on it will come loose by hand. A sharp knock with a hammer might free it.")
                }
                F.HIT_VANE -> sendMessage(player, "It is rusted solid. A hammer might loosen it.")
                F.TAKE_VANE -> {
                    if (freeSlots(player) < 3) {
                        sendMessage(player, "You need three free inventory spaces to take the weathervane apart.")
                        return
                    }
                    for (part in VANE_PARTS) addItem(player, part.broken)
                    F.setStage(player, F.MEND_VANE)
                    sendDialogue(player, "You lift off the three loose parts: the ornament, the directionals and the rotating pillar. All three are broken. An anvil, a hammer and a bar of bronze, steel and iron should mend them.")
                }
                F.MEND_VANE -> sendMessage(player, "The weathervane is waiting for its ornament, directionals and pillar.")
                else -> sendMessage(player, "A weathervane. It hasn't turned in a long while.")
            }
        }

        fun hammerVane(player: Player) {
            if (F.stage(player) != F.HIT_VANE) {
                sendMessage(player, "Hitting it would do no good.")
                return
            }
            F.setStage(player, F.TAKE_VANE)
            animate(player, core.game.world.update.flag.context.Animation(ANIM_FIX_VANE))
            playAudio(player, SOUND_FIX_VANE)
            sendMessage(player, "You give the weathervane a sharp knock. Flakes of rust fall away and its parts rattle loose.")
        }

        fun mendPart(player: Player, broken: Int) {
            val part = VANE_PARTS.first { it.broken == broken }
            when {
                !inInventory(player, HAMMER) -> sendMessage(player, "You need a hammer to work the metal.")
                getDynLevel(player, Skills.SMITHING) < 30 -> sendMessage(player, "You need a Smithing level of 30 to mend this.")
                !inInventory(player, part.bar) -> sendMessage(player, "You need a ${getItemName(part.bar).lowercase()} to mend the ${part.named}.")
                removeItem(player, Item(part.bar)) && removeItem(player, Item(broken)) -> {
                    addItem(player, part.mended)
                    sendMessage(player, "You hammer the bar into shape and mend the ${part.named}.")
                }
            }
        }

        /** Puts a mended part back; true when that was the third and the vane is whole ([vaneDone]). */
        fun fitPart(player: Player, mended: Int): Boolean {
            val part = VANE_PARTS.first { it.mended == mended }
            if (F.stage(player) != F.MEND_VANE || getVarbit(player, part.varbit) == 1) {
                sendMessage(player, "Nothing interesting happens.")
                return false
            }
            if (!removeItem(player, Item(mended))) return false
            setVarbit(player, part.varbit, 1, true)
            animate(player, core.game.world.update.flag.context.Animation(ANIM_FIX_VANE))
            playAudio(player, SOUND_FIX_VANE)
            sendMessage(player, "You fit the ${part.named} back onto the weathervane.")
            return vaneWhole(player)
        }

        fun vaneWhole(player: Player) = VANE_PARTS.all { getVarbit(player, it.varbit) == 1 }

        fun vaneDone(player: Player) = F.setStage(player, F.VANE_FIXED)

        // ---- Guthix rest

        /** What [cup] becomes when [herb] is steeped in it: the next mix, the finished tea, or ruined tea. */
        fun steep(cup: Int, herb: Int): Int {
            val (g, m, h) = TEA.entries.first { it.value == cup }.key
            val next = when (herb) {
                GUAM -> Triple(g + 1, m, h)
                MARRENTILL -> Triple(g, m + 1, h)
                else -> Triple(g, m, h + 1)
            }
            return TEA[next] ?: RUINED_TEA
        }

        fun makeTea(player: Player, herb: Item, cup: Item) {
            if (F.stage(player) < F.MAKE_TEA) {
                sendMessage(player, "You don't know what to steep in hot water. A druid might.")
                return
            }
            if (getDynLevel(player, Skills.HERBLORE) < 18) {
                sendMessage(player, "You need a Herblore level of 18 to make herb tea.")
                return
            }
            val result = steep(cup.id, herb.id)
            if (!removeItem(player, Item(herb.id)) || !removeItem(player, Item(cup.id))) return
            addItem(player, result)
            when (result) {
                RUINED_TEA -> sendMessage(player, "That was one herb too many. The tea is ruined.")
                4419 -> {
                    player.skills.addExperience(Skills.HERBLORE, 59.5, true)
                    sendMessage(player, "You steep the last herb. The tea turns a deep green: Guthix rest.")
                }
                else -> sendMessage(player, "You steep the ${herb.name.lowercase()} in the hot water.")
            }
        }

        // ---- the sculpture, the Slagilith and Petra

        fun readScroll(player: Player) {
            val stage = F.stage(player)
            if (player.location.z != 0 || !player.location.withinDistance(SCULPTURE_AT, 6)) {
                sendDialogue(player, "The scroll reads 'Animate Rock'. There is no rock here it could mean.")
                return
            }
            when (stage) {
                F.FREE_PETRA -> {
                    val old = getAttribute<NPC?>(player, "favour:slagilith", null)
                    if (old != null && old.isActive) {
                        sendMessage(player, "The rock is already awake, and angry.")
                        return
                    }
                    sendMessage(player, "You read the scroll aloud.")
                    SlagilithScene(player).start()
                }
                F.SLAGILITH_DEAD -> {
                    playAudio(player, SOUND_ANIMATE_ROCK)
                    val petra = NPC.create(PETRA, PETRA_AT)
                    petra.isRespawn = false
                    petra.init()
                    petra.faceLocation(player.location)
                    sendMessage(player, "You read the scroll again. The last of the rock crumbles and a girl steps out of the wall.")
                    DialogueLabeller.open(player, FavourDialogue("petra", null), petra)
                    submitWorldPulse(object : core.game.system.task.Pulse(100) {
                        override fun pulse(): Boolean {
                            if (petra.isActive) petra.clear()
                            return true
                        }
                    })
                }
                else -> sendMessage(player, "You read the scroll. Nothing happens.")
            }
        }

        /** The rock pile beside the sculpture stands up as the Slagilith; the pile itself is hidden while its Slagilith lives. */
        fun wakeSlagilith(player: Player): NPC {
            val slagilith = NPC.create(SLAGILITH, ROCK_PILE_AT)
            slagilith.isRespawn = false
            setAttribute(slagilith, "favour:owner", player)
            slagilith.init()
            slagilith.lock(8)
            animate(slagilith, core.game.world.update.flag.context.Animation(ANIM_SLAGILITH_ASSEMBLE))
            playAudio(player, SOUND_SLAGILITH_APPEAR)
            setAttribute(player, "favour:slagilith", slagilith)
            pile(slagilith)?.setInvisible(true)
            return slagilith
        }

        private fun pile(near: NPC): NPC? =
            core.game.world.map.RegionManager.getLocalNPCs(near.location, 6).firstOrNull { it.id == ROCK_PILE && it.location == ROCK_PILE_AT }

        fun restorePile(slagilith: NPC) {
            pile(slagilith)?.setInvisible(false)
        }

        fun dismiss(npc: NPC) {
            if (npc.id == PETRA && npc.isActive) npc.clear()
        }

        /** Hammerspike turns on the player: the fight stage, then the scene that ends with his three attacking. */
        fun startGang(player: Player, hammerspike: NPC) {
            F.setStage(player, F.KILL_GANG)
            runTask(player, 1) { GangScene(player, hammerspike).start() }
        }

        /** Hammerspike's three set on the player. */
        fun gangAttack(player: Player, hammerspike: NPC) {
            for (id in GANG) {
                val member = findLocalNPC(player, id) ?: continue
                if (!member.inCombat()) member.attack(player)
            }
            sendMessage(player, "Hammerspike's gang close in on you.")
        }

        /**
         * Tindel Marchant's antique service: 100 coins to clean a rusty sword (a sword from bronze to rune) or a rusty
         * scimitar (bronze to mithril), with a chance it falls apart. The 2009 wiki gives the price and the ranges; the
         * odds within them are this world's.
         */
        val SWORDS = intArrayOf(1277, 1279, 1281, 1283, 1285, 1287, 1289)
        val SCIMITARS = intArrayOf(1321, 1323, 1325, 1327, 1329)
        private val SWORD_WEIGHTS = intArrayOf(30, 25, 18, 10, 8, 4, 1)
        private val SCIMITAR_WEIGHTS = intArrayOf(34, 28, 20, 10, 4)
        const val BREAK_CHANCE = 20 // in 100

        /** What a rusty weapon cleans up as for a roll of 0 to 99 twice over: null if it breaks. */
        fun cleaned(rusty: Int, breakRoll: Int, kindRoll: Int): Int? {
            if (breakRoll < BREAK_CHANCE) return null
            val (kinds, weights) = if (rusty == RUSTY_SCIMITAR) SCIMITARS to SCIMITAR_WEIGHTS else SWORDS to SWORD_WEIGHTS
            var left = kindRoll * weights.sum() / 100
            for (i in kinds.indices) {
                if (left < weights[i]) return kinds[i]
                left -= weights[i]
            }
            return kinds[0]
        }

        fun giveSword(player: Player, rusty: Int?) {
            val sword = rusty ?: (RUSTY_SWORDS + RUSTY_SCIMITAR).firstOrNull { inInventory(player, it) }
            if (sword == null) {
                sendNPCDialogue(player, TINDEL, "You've no rusty sword or scimitar on you. Bring me one and 100 coins and I'll see what's under the rust.")
                return
            }
            when {
                !inInventory(player, 995, 100) -> sendNPCDialogue(player, TINDEL, "It's 100 coins to clean one up, and you haven't got them.")
                removeItem(player, Item(sword)) && removeItem(player, Item(995, 100)) -> {
                    val result = cleaned(sword, core.tools.RandomFunction.random(100), core.tools.RandomFunction.random(100))
                    if (result == null) {
                        sendNPCDialogue(player, TINDEL, "Oh dear. It was more rust than blade: it has come apart in my hands. Sorry about that.", core.game.dialogue.FacialExpression.HALF_GUILTY)
                    } else {
                        addItemOrDrop(player, result, 1)
                        sendItemDialogue(player, result, "Tindel scrapes and polishes, and hands you ${if (getItemName(result).lowercase()[0] in "aeiou") "an" else "a"} ${getItemName(result).lowercase()}.")
                    }
                }
            }
        }
    }

    override fun defineListeners() {
        val own = intArrayOf(SHANKS, BRIAN, AGGIE, FRED, SETH, HORVIK, APOTHECARY, BLEEMADGE, ARHEIN, PHANTUWTI, CROMPERTY, CROMPERTY_ARDOUGNE)
        on(own, IntType.NPC, "talk-to") { player, node ->
            val cromperty = node.id == CROMPERTY || node.id == CROMPERTY_ARDOUGNE
            if (cromperty && content.quest.kingsransom.KingsRansomListeners.cromperty(player)) return@on true // King's Ransom's scroll
            if (node.id == APOTHECARY && content.quest.tailoftwocats.TwoCatsListeners.apothecary(player, node as NPC)) return@on true // A Tail of Two Cats
            if (node.id == APOTHECARY && content.quest.ratcatchers.RcTalk.apothecary(player, node as NPC)) return@on true // Ratcatchers
            if (node.id == HORVIK && content.quest.defenderofvarrock.DefenderListeners.answer(player, node as NPC)) return@on true // Defender of Varrock
            if (cromperty && content.quest.backtomyroots.BackToMyRootsListeners.cromperty(player, node as NPC)) return@on true // Back to my Roots
            if (!intercept(player, node as NPC, everyday)) player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        // People with no conversation of their own in this world
        on(intArrayOf(YANNI, JOHANHUS, TASSIE, HAMMERSPIKE, TINDEL, GNORMADIUM, PETRA, *GANG), IntType.NPC, "talk-to") { player, node ->
            if (node.id == JOHANHUS && content.quest.deathtothedorgeshuun.DttdZanik.johanhus(player, node as NPC)) return@on true // academy: Death to the Dorgeshuun
            intercept(player, node as NPC, null)
            return@on true
        }

        on(SCULPTURE, IntType.SCENERY, "look") { player, _ ->
            sendMessage(player, "A sculpture of a young woman, startlingly lifelike, half sunk in the cave wall.")
            return@on true
        }
        on(SCULPTURE, IntType.SCENERY, "search") { player, _ ->
            when (F.stage(player)) {
                F.SEARCH_SCULPTURE -> {
                    F.setStage(player, F.SEE_CROMPERTY)
                    sendDialogue(player, "This is no sculpture: it is a girl turned to rock, and she is warm. Beside her lies a torn parcel label: 'From the laboratory of Wizard Cromperty, Ardougne. Do not open.'")
                }
                in F.SEE_CROMPERTY..F.SLAGILITH_DEAD -> sendMessage(player, "Petra Fiyed, held in the rock. Wizard Cromperty's animate rock scroll should free her.")
                else -> sendMessage(player, "You find nothing but rock.")
            }
            return@on true
        }
        on(SCROLL, IntType.ITEM, "read") { player, _ ->
            readScroll(player)
            return@on true
        }
        on(WEATHER_REPORT, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "Seers' Village weather office. Fine and dry, light winds from the west veering south-west, no hail on high ground. Signed, P. F. Farsight.")
            return@on true
        }

        on(LIGHTS, IntType.SCENERY, "look") { player, _ ->
            sendMessage(player, if (F.stage(player) >= F.LIGHTS_FIXED) "A gnome landing light, flashing steadily." else "A gnome landing light with a gem set in its housing. It isn't lit.")
            return@on true
        }
        on(LIGHTS, IntType.SCENERY, "search") { player, node ->
            searchLight(player, lightAt(node.location))
            return@on true
        }
        onUseWith(IntType.SCENERY, LIGHT_CUT + LIGHT_UNCUT, *LIGHTS) { player, used, with ->
            if (used.id in LIGHT_UNCUT) sendMessage(player, "The gem needs cutting first.")
            else if (fitGem(player, used.id, lightAt(with.location))) LandingLightsScene(player).start()
            return@onUseWith true
        }

        on(VANE, IntType.SCENERY, "look") { player, _ ->
            sendMessage(player, "The seers' weathervane. It points firmly at nothing.")
            return@on true
        }
        on(VANE, IntType.SCENERY, "search") { player, _ ->
            searchVane(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, HAMMER, *VANE) { player, _, _ ->
            hammerVane(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, VANE_PARTS.map { it.mended }.toIntArray(), *VANE) { player, used, _ ->
            if (fitPart(player, used.id)) WeathervaneScene(player).start()
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, VANE_PARTS.map { it.broken }.toIntArray(), *VANE) { player, _, _ ->
            sendMessage(player, "The part is broken. It needs mending on an anvil first.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, VANE_PARTS.map { it.broken }.toIntArray(), *ANVILS) { player, used, _ ->
            mendPart(player, used.id)
            return@onUseWith true
        }

        // The roof of the seers' long house: a ladder on the upper floor and a trapdoor back down
        on(ROOF_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            if (getDynLevel(player, Skills.AGILITY) < 36) sendMessage(player, "You need an Agility level of 36 to climb out onto the roof.")
            else {
                teleport(player, ROOF)
                core.game.global.action.SpecialLadders.SEERS_VILLAGE_SPINNING_HOUSE_ROOFTOP_UP.checkAchievement(player) // Seers medium: the highest point (this handler takes the climb from the ladder's)
            }
            return@on true
        }
        on(ROOF_TRAPDOOR, IntType.SCENERY, "climb-down") { player, _ ->
            openDialogue(player, content.quest.legends.Ask(emptyList(), "Climb down through the trapdoor?", "Yes.", "No.", onYes = { teleport(it, BELOW_ROOF) }))
            return@on true
        }

        on(TINDEL, IntType.NPC, "give-sword") { player, _ ->
            giveSword(player, null)
            return@on true
        }
        onUseWith(IntType.NPC, RUSTY_SWORDS + RUSTY_SCIMITAR, TINDEL) { player, used, _ ->
            giveSword(player, used.id)
            return@onUseWith true
        }

        onUseWith(IntType.ITEM, intArrayOf(GUAM, MARRENTILL, HARRALANDER), *CUPS) { player, used, with ->
            makeTea(player, used as Item, with as Item)
            return@onUseWith true
        }

        onUseWith(IntType.ITEM, POT_LID, POT) { player, used, with ->
            if (removeItem(player, used as Item) && removeItem(player, with as Item)) {
                addItem(player, AIRTIGHT_POT)
                sendMessage(player, "You press the lid onto the pot. It fits tightly.")
            }
            return@onUseWith true
        }
        on(AIRTIGHT_POT, IntType.ITEM, "open") { player, node ->
            if (freeSlots(player) < 1) sendMessage(player, "You need a free inventory space to take the lid off.")
            else if (removeItem(player, node as Item)) {
                addItem(player, POT)
                addItem(player, POT_LID)
                sendMessage(player, "You prise the lid off the pot.")
            }
            return@on true
        }

        on(KEY_RING, IntType.ITEM, "check-keys") { player, _ ->
            if (content.quest.KeyRing.onRing(player).isEmpty()) sendMessage(player, "The key ring is empty. Use a key on it to thread the key on.")
            else openDialogue(player, KeyRingDialogue())
            return@on true
        }
        onUseWith(IntType.ITEM, content.quest.KeyRing.KEYS, KEY_RING) { player, used, _ ->
            if (removeItem(player, Item(used.id))) {
                content.quest.KeyRing.add(player, used.id)
                sendMessage(player, "You thread the ${used.name.lowercase()} onto the key ring.")
            }
            return@onUseWith true
        }
    }
}

/** Check-keys: the keys on the ring, three to a page; choosing one takes it off (a plain DialogueFile, as an item has no NPC). */
class KeyRingDialogue : core.game.dialogue.DialogueFile() {
    private var page = 0
    private var shown: List<Int> = emptyList()
    private var more = false

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        if (shown.isNotEmpty()) {
            val pick = buttonID - 1
            when {
                pick in shown.indices -> {
                    end()
                    val key = shown[pick]
                    if (freeSlots(p) < 1) sendMessage(p, "You need a free inventory space to take a key off the ring.")
                    else {
                        content.quest.KeyRing.remove(p, key)
                        addItem(p, key)
                        sendMessage(p, "You take the ${getItemName(key).lowercase()} off the key ring.")
                    }
                    return
                }
                more && pick == shown.size -> page++
                else -> { end(); return }
            }
        }
        val keys = content.quest.KeyRing.onRing(p)
        if (page * 3 >= keys.size) page = 0
        shown = keys.drop(page * 3).take(3)
        more = keys.size > 3
        val options = shown.map { "Take off: " + getItemName(it) } + (if (more) listOf("More keys...") else emptyList()) + "Leave them on the ring."
        interpreter!!.sendOptions("Keys on the ring (${keys.size} of ${content.quest.KeyRing.KEYS.size})", *options.toTypedArray())
    }
}

/** The rock that held Petra: it fights only whoever woke it, shrugs off most of any blow not struck with a pickaxe, and crumbles if left alone. */
class SlagilithBehavior : NPCBehavior(FavourListeners.SLAGILITH) {
    private fun owner(self: NPC) = getAttribute<Player?>(self, "favour:owner", null)

    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        if (!owner.isActive || owner.location.z != self.location.z || !owner.location.withinDistance(self.location, 24)) self.clear()
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self)
        if (owner != null && attacker is Player && attacker != owner) {
            if (shouldSendMessage) sendMessage(attacker, "This rock has a quarrel with someone else.")
            return false
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (attacker !is Player) return
        val weapon = attacker.equipment.get(3)
        if (weapon != null && weapon.id in FavourListeners.PICKAXES) return
        if (state.estimatedHit > 0) state.estimatedHit = state.estimatedHit / 3
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        // the 2009 wiki's drops: an uncut ruby, an uncut diamond and an adamantite ore
        for (id in intArrayOf(1619, 1617, 449)) if (drops.none { it.id == id }) drops.add(Item(id))
    }

    override fun onRemoval(self: NPC) = FavourListeners.restorePile(self)

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        removeAttribute(player, "favour:slagilith")
        FavourListeners.restorePile(self)
        if (F.stage(player) == F.FREE_PETRA) {
            F.setStage(player, F.SLAGILITH_DEAD)
            sendMessage(player, "The Slagilith falls apart. The girl is still held by the last of the rock: read the scroll again.")
        }
    }
}

/** Hammerspike's gang: three beaten by a player Hammerspike has set them on is enough for him. */
class DwarfGangBehavior : NPCBehavior(*FavourListeners.GANG) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && F.stage(attacker) != F.KILL_GANG) {
            if (shouldSendMessage) sendMessage(attacker, "Picking a fight with Hammerspike's gang would be a bad idea.")
            return false
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer !is Player || F.stage(killer) != F.KILL_GANG) return
        val beaten = getAttribute(killer, F.ATTR_GANG, 0) + 1
        setAttribute(killer, F.ATTR_GANG, beaten)
        if (beaten >= 3) {
            F.setStage(killer, F.GANG_DEAD)
            sendMessage(killer, "That is three of the gang down. Hammerspike is waving at you to stop.")
        } else {
            sendMessage(killer, "That is $beaten of Hammerspike's gang down.")
        }
    }
}
