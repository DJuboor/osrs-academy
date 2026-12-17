package content.quest.legends

import content.data.skill.SkillingTool
import content.skill.magic.SpellListener
import content.skill.magic.ChargeOrbData
import content.quest.legends.LegendsQuest.Companion as L
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Message boxes, then (when [yes] is given) a two-way choice. Objects have no NPC, so this is not a DialogueLabeller. */
class Ask(pages: List<String>, private val title: String = "", private val yes: String? = null, private val no: String = "",
          private val onNo: (Player) -> Unit = {}, private val onYes: (Player) -> Unit = {}) : DialogueFile() {
    // a box holds four lines: splitLines hangs a fifth below the fourth, under "Click here to continue", so a longer
    // page is shown as two
    private val pages = pages.flatMap { page -> splitLines(page).flatMap { it.split("<br>") }.chunked(4).map { it.joinToString(" ") } }
    private var step = 0
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when {
            step < pages.size -> interpreter!!.sendDialogue(*splitLines(pages[step]))
            step == pages.size && yes != null -> interpreter!!.sendOptions(title, yes, no)
            else -> {
                end()
                if (yes == null || buttonID == 1) onYes(p) else onNo(p)
                return
            }
        }
        step++
    }
}

/** Ungadulu and Echned Zekin entered at one of the script's other labels (an item used on them, the fire wall). */
class UngaduluAt(private val start: String) : UngaduluDialogue() {
    override fun addConversation() { label("at"); goto(start); super.addConversation() }
}
class EchnedAt(private val start: String) : EchnedZekinDialogue() {
    override fun addConversation() { label("at"); goto(start); super.addConversation() }
}

/**
 * Legends' Quest below the jungle and the jungle's own objects, from the 2004 script (`quest_legends.rs2`,
 * `legends_boulder.rs2`, `viyeldi.rs2`, `book_of_binding.rs2`, `strange_barrel.rs2`). Coordinates are the script's;
 * object ids are the cache's (the three rocks, the cave exit, the magic gate and the jungle totem have 530 ids).
 */
class LegendsCaves : InteractionListener {

    companion object {
        val ROCKS = intArrayOf(2902, 24300, 25665)
        const val CAVE_EXIT = 32494
        val FIRE_WALLS = intArrayOf(2908, 2909)
        val MAGIC_GATE = intArrayOf(31833, 31834, 2930)
        val TOTEMS = intArrayOf(2144, 2936, 2937, 2938)
        val YOMMI = intArrayOf(2945, 2946, 2947, 2948, 2949, 2950, 2951, 2952, 2953, 2954, 2955)
        const val SOIL = 2956
        val ANVILS = intArrayOf(2782, 2783, 4306, 6150, 22725, 26817, 37622)
        val AXES = intArrayOf(Items.RUNE_AXE_1359, Items.DRAGON_AXE_6739)
        val WEAK_AXES = intArrayOf(Items.BRONZE_AXE_1351, Items.IRON_AXE_1349, Items.STEEL_AXE_1353, Items.BLACK_AXE_1361, Items.MITHRIL_AXE_1355, Items.ADAMANT_AXE_1357)
        val BOWLS_WITH_WATER = intArrayOf(723, 724, 725, 726)
        const val BOWL = 721
        const val BLESSED_BOWL = 722
        const val BLESSED_PURE = 726
        const val ATTR_YOMMI = "legends:yommi"

        val IN_CAVE: Location = Location.create(2773, 9341, 0)
        val OUT_OF_CAVE: Location = Location.create(2781, 2934, 0)
        val BOOK_TILE: Location = Location.create(2765, 9297, 0)
        val LOWER_CAVE: Location = Location.create(2377, 4712, 0)
        val WINCH_ROOM: Location = Location.create(2760, 9328, 0)
        val LEDGES = intArrayOf(2959, 2960, 2961, 2962, 2963, 2964)

        /** The tile beside a lower-cave ledge on the side the player stands: the cache lets most be used from one side only, so
         *  a click from the other answers "I can't reach that" (2961 from the north, which shuts the main cave). */
        fun ledgeSide(id: Int, at: Location, here: Location): Location = when (id) {
            2959 -> if (here.x < at.x) at.transform(-1, 0, 0) else at.transform(1, 0, 0)
            2960, 2962 -> if (here.x > at.x) at.transform(1, 0, 0) else at.transform(0, -1, 0)
            else -> if (here.y < at.y) at.transform(0, -1, 0) else at.transform(0, 1, 0)
        }

        /** Each carved rock's gem and its flag. */
        val GEMS: Map<Location, Pair<Int, Int>> = mapOf(
            Location.create(2764, 9309, 0) to (Items.OPAL_1609 to L.B_OPAL_USED), Location.create(2771, 9303, 0) to (Items.JADE_1611 to L.B_JADE_USED),
            Location.create(2772, 9295, 0) to (Items.RED_TOPAZ_1613 to L.B_TOPAZ_USED), Location.create(2781, 9291, 0) to (Items.SAPPHIRE_1607 to L.B_SAPPHIRE_USED),
            Location.create(2774, 9287, 0) to (Items.DIAMOND_1601 to L.B_DIAMOND_USED), Location.create(2767, 9289, 0) to (Items.RUBY_1603 to L.B_RUBY_USED),
            Location.create(2757, 9297, 0) to (Items.EMERALD_1605 to L.B_EMERALD_USED))
        val WALL_RUNES = listOf(Items.SOUL_RUNE_566 to L.B_SOUL_RUNE_USED, Items.MIND_RUNE_558 to L.B_MIND_RUNE_USED, Items.EARTH_RUNE_557 to L.B_EARTH_RUNE_USED,
            Items.LAW_RUNE_563 to L.B_LAW_RUNE_1_USED, Items.LAW_RUNE_563 to L.B_LAW_RUNE_2_USED)
        val CRYSTALS = mapOf(741 to L.B_SMELTING_CHUNK, 742 to L.B_SMELTING_HUNK, 743 to L.B_SMELTING_LUMP)

        const val RIDDLE = "'Place the five in order to pass or your life will dwindle until the last. All five are stones of magical power, Place them wrong and your fate will sour.'"
        const val RIDDLE_2 = "'First is the spirit of man or beast, Second is the place where thoughts are born, Third is the soil from which good things grow, Four and five are the rules all men should know.'"
        const val RIDDLE_3 = "'All put together make the word of a basic sense. And from perspective help make maps from indifference.'"

        fun inOctagram(l: Location) = l.z == 0 && ((l.x in 2788..2797 && l.y in 9328..9329) || (l.x in 2792..2793 && l.y in 9324..9333) || (l.x in 2789..2796 && l.y in 9325..9332))

        /** Through the fire wall: to the first tile on the other side that is not itself a wall. */
        fun crossFireWall(player: Player, wall: Location) {
            val entering = !inOctagram(player.location)
            fun sign(d: Int) = if (d >= 2) 1 else if (d <= -2) -1 else 0
            var dx = sign(2792 - wall.x); var dy = sign(9328 - wall.y)
            if (dx == 0 && dy == 0) dx = 1
            if (!entering) { dx = -dx; dy = -dy }
            for (k in 1..5) {
                val to = wall.transform(dx * k, dy * k, 0)
                val isWall = (getScenery(to)?.id ?: -1) in FIRE_WALLS
                if (!isWall && inOctagram(to) == entering) { teleport(player, to); return }
            }
        }

        fun useBowlDose(player: Player) {
            val uses = getAttribute(player, "/save:legends:bowl-uses", 0) + 1
            if (uses >= 10) {
                setAttribute(player, "/save:legends:bowl-uses", 0)
                if (removeItem(player, BLESSED_PURE)) addItemOrDrop(player, BLESSED_BOWL)
                sendMessage(player, "The pure water in the golden bowl has run out...")
            } else setAttribute(player, "/save:legends:bowl-uses", uses)
        }

        private fun drain(player: Player, skill: Int, by: Int) = player.skills.setLevel(skill, maxOf(0, player.skills.getLevel(skill) - by))
        private fun box(player: Player, vararg pages: String) = openDialogue(player, Ask(pages.toList()))

        fun enterCave(player: Player) {
            if (getDynLevel(player, Skills.AGILITY) < 50) { sendDialogue(player, "You need an agility level of at least 50 to even attempt this feat."); return }
            sendMessage(player, "You try to crawl through...")
            sendMessage(player, "You contort your body to fit the crevice.")
            if (!L.statRandom(player, Skills.AGILITY, 125, 250)) {
                sendMessage(player, "You get cramped in the tiny space and start to suffocate.")
                sendMessage(player, "Eventually you manage to break free. But you scrape yourself very badly as you force your way out.")
                impact(player, 5)
                return
            }
            sendMessage(player, "You adroitely squeeze serpent like into the crevice.")
            L.setBit(player, L.B_ENTERED_CAVERN)
            teleport(player, IN_CAVE)
            sendMessage(player, "You find a small narrow tunnel that goes for some distance.")
            sendMessage(player, "After some time, you find a small cave opening... and walk through.")
        }

        fun gemsPlaced(player: Player) = GEMS.values.count { L.bit(player, it.second) }

        fun placeGem(player: Player, gem: Int, rock: Location) {
            val (wanted, bit) = GEMS[rock] ?: return
            sendMessage(player, "You carefully move the gem closer to the rock.")
            when {
                L.total(player, Items.BINDING_BOOK_730) > 0 -> {
                    sendMessage(player, "Nothing seems to happen...")
                    sendMessage(player, "The 'Book of Binding' seems to vibrate in your inventory.")
                }
                gem != wanted -> sendMessage(player, "But nothing happens.")
                L.bit(player, bit) -> sendMessage(player, "You have already placed a ${getItemName(gem).lowercase()} above this rock.")
                removeItem(player, gem) -> {
                    L.setBit(player, bit)
                    sendMessage(player, "The ${getItemName(gem).lowercase()} glows and starts spinning as it hovers above the rock.")
                    sendMessage(player, "The gem soon begins to fade.")
                    if (gemsPlaced(player) == GEMS.size) {
                        GEMS.values.forEach { L.clearBit(player, it.second) }
                        sendMessage(player, "You feel a powerful force picking you up....")
                        sendMessage(player, "All the gems suddenly appear again...")
                        sendMessage(player, "Suddenly the room is lit up with a brilliant light...")
                        sendMessage(player, "...Strangely a book appears near the middle of the room.")
                        teleport(player, BOOK_TILE.transform(-1, -1, 0))
                        GroundItemManager.create(Item(Items.BINDING_BOOK_730), BOOK_TILE, player)
                    }
                }
            }
        }

        fun enterMarkedWall(player: Player, wall: Location) {
            if (wall.x == 2776) {
                teleport(player, Location.create(2780, 9306, 0))
                sendMessage(player, "You appear in a small walled cavern.")
                sendMessage(player, "There seems to be an exit to the south east.")
            } else {
                teleport(player, Location.create(2774, 9301, 0))
                sendMessage(player, "You appear in a large cavern like room filled with pools of water.")
            }
        }

        fun useRuneOnWall(player: Player, rune: Int, wall: Location) {
            if (L.bit(player, L.B_LAW_RUNE_2_USED)) { enterMarkedWall(player, wall); return }
            val next = WALL_RUNES.firstOrNull { !L.bit(player, it.second) } ?: return
            if (next.first != rune) {
                sendMessage(player, "The rune burns red hot in your hand!")
                impact(player, 5)
                if (removeItem(player, rune)) GroundItemManager.create(Item(rune), player.location, player)
                sendMessage(player, "You drop the ${getItemName(rune).lowercase()} to the floor.")
                return
            }
            if (!removeItem(player, rune)) return
            L.setBit(player, next.second)
            val n = WALL_RUNES.indexOf(next)
            val letter = "SMELL"[n]
            val ordinal = arrayOf("first", "second", "third", "fourth", "fifth")[n]
            val text = "You slide the ${getItemName(rune)} into the $ordinal depression... It glows slightly and then merges with the wall. The letter '$letter' appears where the ${getItemName(rune)} merged with the wall."
            if (n < 4) box(player, text)
            else openDialogue(player, Ask(listOf(text, "You see a small door outline starting to form in the wall. Slowly a well formed door handle starts to emerge, suddenly, the door cracks open. Would you like to go through?"),
                "Go through?", "Yes, I'll go through!", "No, I'll stay here.", { sendMessage(it, "You decide to stay where you are.") }) { enterMarkedWall(it, wall) })
        }

        /** The underground pool's water (and the jungle pool's, with a reed) into whatever the player carries. */
        fun fillFromSacredWater(player: Player, reed: Boolean): Boolean {
            val how = if (reed) "You use the cut reed plant to syphon some water from the pool into your" else "You get some sacred water into your"
            when {
                inInventory(player, BLESSED_BOWL) && removeItem(player, BLESSED_BOWL) -> {
                    addItemOrDrop(player, BLESSED_PURE)
                    setAttribute(player, "/save:legends:bowl-uses", 0)
                    if (L.stage(player) == L.DEFEATED_NEZIKCHENED_WATER) L.setStage(player, L.SACRED_WATER_COLLECTED)
                    if (L.stage(player) == L.ASKED_GUJUO_HOLY_WATER) L.setStage(player, L.FILLED_BOWL)
                    sendItemDialogue(player, BLESSED_PURE, "$how blessed golden bowl. The water seems to bubble and sparkle as if alive.")
                }
                inInventory(player, Items.ENCHANTED_VIAL_731) && removeItem(player, Items.ENCHANTED_VIAL_731) -> {
                    addItemOrDrop(player, Items.HOLY_WATER_732)
                    sendItemDialogue(player, Items.HOLY_WATER_732, "$how enchanted vial. The water seems to bubble and sparkle as if alive.")
                }
                inInventory(player, BOWL) && removeItem(player, BOWL) -> {
                    addItemOrDrop(player, 724)
                    sendItemDialogue(player, 724, "$how golden bowl. The water doesn't seem as sparkly as it looked in the pool...")
                }
                inInventory(player, Items.VIAL_229) && removeItem(player, Items.VIAL_229) -> {
                    addItemOrDrop(player, Items.VIAL_OF_WATER_227)
                    sendItemDialogue(player, Items.VIAL_OF_WATER_227, "$how vial. The water doesn't seem as sparkly as it looked in the pool.")
                }
                else -> {
                    sendMessage(player, "You start to syphon some of the water up the tube...")
                    sendMessage(player, "But you have nothing to put the water in.")
                    return false
                }
            }
            return true
        }

        private fun yommiMine(player: Player, node: Scenery): Boolean {
            if (getAttribute(player, ATTR_YOMMI, "") == node.location.toString()) return true
            sendMessage(player, "This is not your Yommi tree.")
            return false
        }

        /** The tree's next shape; whatever is left when the time runs out goes back to fertile soil. */
        private fun yommiBecome(node: Scenery, id: Int) = replaceScenery(node, id, -1)

        fun plantYommi(player: Player, soil: Scenery) {
            when {
                inInventory(player, Items.YOMMI_TOTEM_749) -> sendDialogue(player, "You have already made the Yommi tree Totem Pole. You don't need to grow another tree.")
                getDynLevel(player, Skills.HERBLORE) < 45 -> sendDialogue(player, "You need a herblore skill of at least 45 to attempt to grow the Yommi tree.")
                getDynLevel(player, Skills.WOODCUTTING) < 50 -> sendDialogue(player, "You need a woodcutting skill of at least 50 to attempt to fell a Yommi tree.")
                !inInventory(player, BLESSED_PURE) -> sendDialogue(player, "You'll need some pure sacred water to feed the tree when it starts growing.")
                !removeItem(player, Items.YOMMI_TREE_SEEDS_736) -> {}
                L.stage(player) < L.SACRED_WATER_COLLECTED || !L.statRandom(player, Skills.HERBLORE, 40, 243) ->
                    sendDialogue(player, "You planted the seed incorrectly in the fertile soil. The plant withers and dies.")
                else -> {
                    sendMessage(player, "You plant the Yommi tree seed in the soil.")
                    sendMessage(player, "It starts to grow at a remarkable rate.")
                    sendMessage(player, "It looks as if this Yommi tree needs to be watered.")
                    setAttribute(player, ATTR_YOMMI, soil.location.toString())
                    val at = soil.location
                    yommiBecome(soil, 2946)
                    GameWorld.Pulser.submit(object : Pulse(400) {
                        override fun pulse(): Boolean {
                            getScenery(at)?.let { if (it.id in YOMMI) replaceScenery(it, SOIL, -1) }
                            return true
                        }
                    })
                }
            }
        }

        fun replaceTotem(player: Player) {
            val stage = L.stage(player)
            when {
                stage < L.COLLECTED_TOTEM -> sendMessage(player, "Nothing interesting happens.")
                stage < L.DEFEATED_NEZIKCHENED_FINAL -> openDialogue(player, Ask(listOf("You attempt to replace the evil totem pole. A black cloud emanates from the evil totem pole and it slowly forms into the dread demon Nezikchened.")) { LegendsCombat.summonFinal(it) })
                stage == L.DEFEATED_NEZIKCHENED_FINAL -> {
                    if (!removeItem(player, Items.YOMMI_TOTEM_749)) return
                    L.setStage(player, L.REPLACED_TOTEM)
                    openDialogue(player, Ask(listOf("You remove the evil totem pole and replace it with the one you carved yourself. As you do so, you feel a lightness in the air, almost as if the Kharazi Jungle were sighing.")) {
                        LegendsListeners.gujuoComes(it)
                    })
                }
                else -> sendDialogue(player, "You have already replaced the evil totem pole with your own. You feel a great sense of accomplishment.")
            }
        }
    }

    override fun defineDestinationOverrides() {
        setDest(IntType.SCENERY, LEDGES, "climb-over") { player, node -> ledgeSide(node.id, node.location, player.location) }
    }

    override fun defineListeners() {
        // The three rocks in the north-west of the jungle, and the way back out
        on(ROCKS, IntType.SCENERY, "search") { player, _ ->
            if (L.stage(player) < L.ACCEPTED_RESCUE_UNGADULU) { sendMessage(player, "You search the rocks but you see nothing significant..."); return@on true }
            if (L.stage(player) == L.ACCEPTED_RESCUE_UNGADULU) {
                sendMessage(player, "You search the rocks but you see nothing significant... ...at first.")
                L.setStage(player, L.FOUND_ENTRANCE)
            }
            openDialogue(player, Ask(listOf("You see that there is a small crevice that you may be able to crawl though. Would you like to try to crawl through, it looks quite an enclosed area?"),
                "Crawl into hole?", "Yes, I'll crawl through, I'm very athletic.", "No, I'm pretty scared of enclosed areas.") { enterCave(it) })
            return@on true
        }
        on(CAVE_EXIT, IntType.SCENERY, "exit") { player, node ->
            if (content.quest.watchtower.WatchtowerListeners.enclaveExit(player, node)) return@on true
            sendMessage(player, "You crawl back out from the cavern...")
            teleport(player, OUT_OF_CAVE)
            return@on true
        }

        // Ungadulu's cave: his scraps of paper and tome
        on(2905, IntType.SCENERY, "look") { player, _ -> sendDialogue(player, "It looks like a rickety old crate, perhaps placed in this recess to hide it from prying eyes."); return@on true }
        on(2905, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the crate.")
            if (!inInventory(player, Items.SCRAWLED_NOTE_717) && L.stage(player) < L.COMPLETE) {
                addItemOrDrop(player, Items.SCRAWLED_NOTE_717)
                sendItemDialogue(player, Items.SCRAWLED_NOTE_717, "After some time you find a scrumpled up piece of paper. It looks like rubbish.")
            } else sendMessage(player, "You can't find anything else here.")
            return@on true
        }
        on(2906, IntType.SCENERY, "look-at") { player, _ -> sendDialogue(player, "A crudely constructed makeshift table made from various pieces of wood. You see a piece of screwed up paper on the table top."); return@on true }
        on(2906, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You start searching the table...")
            if (!inInventory(player, 718) && L.stage(player) < L.COMPLETE) {
                addItemOrDrop(player, 718)
                sendItemDialogue(player, 718, "You find a scrap of paper with what looks like nonsense written on it.")
            } else sendMessage(player, "You cannot find anything else in here.")
            return@on true
        }
        on(2907, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the flea infested rags...")
            if (!inInventory(player, Items.SCRUMPLED_NOTE_719) && L.stage(player) < L.COMPLETE) {
                addItemOrDrop(player, Items.SCRUMPLED_NOTE_719)
                sendMessage(player, "You find a scrap of paper with spidery writing on it.")
            } else sendMessage(player, "You cannot find anything else in here.")
            return@on true
        }
        on(2910, IntType.SCENERY, "look") { player, _ -> sendMessage(player, "It's a very old rickety desk made of bamboo."); return@on true }
        on(2910, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You give the desk a good search.")
            if (!inInventory(player, Items.SHAMANS_TOME_729) && L.stage(player) < L.COMPLETE) {
                addItemOrDrop(player, Items.SHAMANS_TOME_729)
                sendDialogue(player, "You find an interesting tome. It looks heavy and very unique.")
            } else sendMessage(player, "You find nothing else of interest here.")
            return@on true
        }
        on(Items.SCRAWLED_NOTE_717, IntType.ITEM, "read") { player, _ ->
            box(player, "Daily notes of Ungadulu... Day 1... I have prepared the incantations and will invoke the spirits of my ancestors and pay them homage.",
                "Though I feel a strange presence in these caves, it is with the heart of the lion that I fight my fears and mark the magical octagram.",
                "Day 2... What have I done? My spirit is overthrown by feelings of fear and evil, I am not myself these days and feel helpless and weak. From my teachings...")
            return@on true
        }
        on(718, IntType.ITEM, "read") { player, _ ->
            box(player, "I fear that the spirit of an ancient one resides within me and uses me... I am too weak to cast the curse myself and fight the beast within.",
                "Day 3 ...my last hope is that someone will read this and aid me... I am undone and I fear....")
            return@on true
        }
        on(Items.SCRUMPLED_NOTE_719, IntType.ITEM, "read") { player, _ ->
            box(player, "Day 4 ... These days come so fleetingly, I have no idea how long I have been here now... Day 5... A wizened charm will release me, but never magic that would harm...")
            return@on true
        }
        // the Shaman's tome is read through its own book (content.area.kandarin.ShamansTomeBook)

        // The flaming octagram
        on(FIRE_WALLS, IntType.SCENERY, "touch", "investigate") { player, node ->
            val wall = node.location
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_FIRE) {
                sendMessage(player, "You feel completely fine to walk through these flames.")
                sendMessage(player, "The magic of Ungadulu's spell protects you from the flames.")
                crossFireWall(player, wall)
                return@on true
            }
            if (getUsedOption(player) == "touch") {
                sendMessage(player, "You approach the supernatural flames.")
                sendMessage(player, "They give off an incredibly intense heat.")
                if (RandomFunction.random(9) < 3) {
                    sendMessage(player, "You get too close and the intense heat burns you!")
                    sendChat(player, "Owwwww!")
                    impact(player, 4)
                } else {
                    sendChat(player, "Whew!")
                    sendMessage(player, "The heat is intense and just before you burn yourself you pull yourself away from the flames.")
                }
                return@on true
            }
            if (inOctagram(player.location)) {
                openDialogue(player, Ask(listOf("You look closely at the flames. They seem to form a straight wall. Something about them looks very strange: they look completely supernatural."),
                    "What would you like to do?", "Leap out of the flaming octagram.", "Stay where you are.") {
                    sendMessage(it, "You take a run up...")
                    crossFireWall(it, wall)
                    if (L.statRandom(it, Skills.AGILITY, 50, 250)) {
                        impact(it, it.skills.lifepoints / 10)
                        sendMessage(it, "You sail over the top of the flame wall... Getting only slightly singed as you go.")
                    } else {
                        impact(it, it.skills.lifepoints / 2)
                        sendMessage(it, "But get severely burned as you jump across the flames...")
                    }
                })
                return@on true
            }
            val ungadulu = findLocalNPC(player, NPCs.UNGADULU_929)
            openDialogue(player, Ask(listOf("You look closely at the flames. They seem to form a straight wall. Something about them looks very strange: they look completely supernatural. For example, they seem to come from straight out of the ground.",
                "You see a white clad figure in the midst of the flames...", "You see the white robed figure inside the flaming octagram gesturing to you.")) {
                if (ungadulu != null) DialogueLabeller.open(it, UngaduluAt("ungadulu_no_closer"), ungadulu)
                else sendMessage(it, "The shaman isn't interested in you at the moment.")
            })
            return@on true
        }
        onUseWith(IntType.SCENERY, BLESSED_PURE, *FIRE_WALLS) { player, _, with ->
            sendMessage(player, "You splash some pure water on the flames.")
            useBowlDose(player)
            crossFireWall(player, with.location)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(723, 724, 725, Items.BUCKET_OF_WATER_1929, Items.VIAL_OF_WATER_227, Items.JUG_OF_WATER_1937, Items.BOWL_OF_WATER_1921), *FIRE_WALLS) { player, _, _ ->
            sendMessage(player, "The water evaporates in a cloud of steam... ...before it gets anywhere near the flames.")
            return@onUseWith true
        }

        // Ungadulu
        on(intArrayOf(NPCs.UNGADULU_929, NPCs.UNGADULU_930), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, UngaduluDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.UNGADULU_929, NPCs.UNGADULU_930), IntType.NPC, "attack") { player, _ ->
            sendDialogue(player, "You feel certain that your weapon would melt if you tried to attack through these magical flames.")
            return@on true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.BINDING_BOOK_730, Items.DARK_DAGGER_746, Items.GLOWING_DAGGER_747), NPCs.UNGADULU_929) { player, used, with ->
            if (L.stage(player) >= L.RETURNED_TO_RADIMUS) { sendMessage(player, "You have no further business with Ungadulu."); return@onUseWith true }
            val label = when (used.id) { Items.BINDING_BOOK_730 -> "use_book"; Items.DARK_DAGGER_746 -> "use_dagger"; else -> "use_glowing" }
            DialogueLabeller.open(player, UngaduluAt(label), with as NPC)
            return@onUseWith true
        }

        // The bookcase's crevice and the way back
        on(2911, IntType.SCENERY, "look") { player, _ -> sendDialogue(player, "This bamboo book shelf doesn't house many books, it doesn't look as if the Shaman has much opportunity to read at the moment in any case."); return@on true }
        on(2911, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, Ask(listOf("You search the bookcase, it looks fairly old... After a while you notice that there is a small crevice in the back. You might just be able to force your way through if you were in any way athletic."),
                "Would you like to squeeze into this crevice?", "Yes please!", "No thanks!", { sendMessage(it, "You decide not to squeeze yourself into that ridiculously small crevice.") }) {
                if (L.statRandom(it, Skills.AGILITY, 60, 254)) {
                    sendMessage(it, "You successfully squeeze through the crevice into a small tunnel.")
                    teleport(it, Location.create(2800, 9340, 0))
                } else {
                    sendMessage(it, "You get stuck as you try to squeeze into the crevice.")
                    sendMessage(it, "It takes you a while to get back out again.")
                }
            })
            return@on true
        }
        on(2918, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "It looks like a crevice, you could possibly squeeze through."); return@on true }
        on(2918, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, Ask(listOf("You search the crevice. It looks as if you might be able to squeeze through, would you like to try?"),
                "Squeeze through incredibly tight crevice?", "Yes please!", "No thanks.", { sendMessage(it, "You decide not to try and squeeze your way through the crevice.") }) {
                sendMessage(it, "You squeeze your way through the crevice.")
                teleport(it, Location.create(2795, 9338, 0))
            })
            return@on true
        }

        // The ancient gates (a lockpick and 50 Thieving), the three boulders (52 Mining), the inner gates (50 Strength)
        on(intArrayOf(2912, 2913), IntType.SCENERY, "open", "search") { player, node ->
            val door = node.asScenery()
            if (player.location.y < door.location.y) {
                sendMessage(player, "You see a lever which you pull on to open the door.")
                handleAutowalkDoor(player, door)
            } else if (getUsedOption(player) == "open") {
                sendDialogue(player, "You push on the doors, they're really shut. It looks like the doors have a huge locking mechanism. Although ancient, it looks very sophisticated.")
            } else if (!inInventory(player, Items.LOCKPICK_1523)) {
                sendDialogue(player, "These doors are huge! They have a very sophisticated locking mechanism. You're definitely going to need a lockpick to get through these doors.")
            } else if (getDynLevel(player, Skills.THIEVING) < 50) {
                sendDialogue(player, "You need a Thieving skill of at least 50 to attempt this.")
            } else if (!L.statRandom(player, Skills.THIEVING, 60, 255)) {
                sendDialogue(player, "You attempt to pick the lock... But you fail to pick the lock.")
            } else {
                sendMessage(player, "CLICK! You tumble the lock mechanism and the door opens easily.")
                rewardXP(player, Skills.THIEVING, 10.0)
                handleAutowalkDoor(player, door)
            }
            return@on true
        }
        on(intArrayOf(2919, 2920, 2921, 2972, 2973, 2974), IntType.SCENERY, "smash-to-bits") { player, node ->
            val rock = node.location
            val stuck = { p: Player ->
                openDialogue(p, Ask(listOf("You seem to be stuck! You may be able to climb out, but it looks pretty dangerous. Would you like to try?"),
                    "Climb out of dangerous mining trial.", "Yes, I'll try to climb out.", "No thanks, I think there's something else I can do.") {
                    teleport(it, Location.create(2810, 9330, 0))
                    sendMessage(it, "You eventually manage to climb your way out, but you cut yourself to ribbons in the process.")
                    impact(it, 2)
                })
            }
            when {
                SkillingTool.getPickaxe(player) == null -> { sendMessage(player, "You need a pickaxe to mine this rock."); stuck(player) }
                getDynLevel(player, Skills.MINING) < 52 -> { sendMessage(player, "You need a Mining level of 52 to mine your way through this rock."); stuck(player) }
                !L.statRandom(player, Skills.MINING, 90, 255) -> {
                    sendMessage(player, "You only succeed in scratching the rock.")
                    sendMessage(player, "Your pickaxe clangs heavily against the rock face and the vibrations rattle your nerves.")
                }
                else -> {
                    sendMessage(player, "You manage to smash the rock to bits.")
                    rewardXP(player, Skills.MINING, 35.0)
                    teleport(player, if (player.location.y < rock.y) rock.transform(0, 2, 0) else rock.transform(0, -1, 0))
                    sendMessage(player, "Another boulder drops down behind you.")
                }
            }
            return@on true
        }
        on(intArrayOf(2922, 2923), IntType.SCENERY, "open") { player, node ->
            val door = node.asScenery()
            if (getDynLevel(player, Skills.STRENGTH) < 50) { sendDialogue(player, "You'll need a strength ability of 50 to attempt to move these huge metal doors."); return@on true }
            openDialogue(player, Ask(listOf("You push the doors... They're quite stiff... They won't budge with a normal push. Do you want to try to force them open with brute strength?"),
                "Use brute strength on the gates?", "Yes, I'm very strong, I'll force them open.", "No, I'm having second thoughts.", { sendMessage(it, "You decide against forcing the doors.") }) {
                if (L.statRandom(it, Skills.STRENGTH, 60, 255)) {
                    sendMessage(it, "...and you just manage to force the doors open slightly, just enough to force yourself through.")
                    handleAutowalkDoor(it, door)
                } else {
                    drain(it, Skills.STRENGTH, 2)
                    sendMessage(it, "...but you run out of steam before you're able to force the doors open. You feel exhausted.")
                }
            })
            return@on true
        }
        on(intArrayOf(2926, 34917), IntType.SCENERY, "look") { player, _ -> sendDialogue(player, "It looks like this room was once sealed, but the top wall fell down. If you're feeling particularly agile, you could try jumping over it."); return@on true }
        on(intArrayOf(2926, 34917), IntType.SCENERY, "jump-over") { player, node ->
            if (getDynLevel(player, Skills.AGILITY) < 50) { sendMessage(player, "You need an Agility level of 50 to jump this wall."); return@on true }
            val wall = node.location
            teleport(player, if (player.location.y > wall.y) Location.create(player.location.x, wall.y - 1, 0) else Location.create(player.location.x, wall.y + 1, 0))
            if (L.statRandom(player, Skills.AGILITY, 50, 200)) sendMessage(player, "You take a good run up and sail majestically over the wall. You land perfectly and stand ready for action.")
            else { sendMessage(player, "You fail to jump the wall properly and clip the wall with your leg. The fall knocks the wind out of you."); impact(player, 5) }
            return@on true
        }

        // The marked wall (SMELL) and the seven carved rocks
        on(2927, IntType.SCENERY, "use") { player, node ->
            if (L.bit(player, L.B_LAW_RUNE_2_USED)) enterMarkedWall(player, node.location)
            else { sendMessage(player, "You see no way to use that...."); sendMessage(player, "Perhaps you should search it?") }
            return@on true
        }
        on(2927, IntType.SCENERY, "search") { player, node ->
            val wall = node.location
            if (L.bit(player, L.B_LAW_RUNE_2_USED)) openDialogue(player, Ask(listOf("You find the word 'SMELL' marked on the wall. The outline of a door appears on the wall. Would you like to go through?"),
                "Go through?", "Yes, I'll go through!", "No, I'll stay here.", { sendMessage(it, "You decide to stay where you are.") }) { enterMarkedWall(it, wall) })
            else box(player, "You find five slightly round depressions and some strange markings. There is a lot of dirt and mould growing over the markings, but you clear it out. After a while you manage to see that it is some form of message.", RIDDLE, RIDDLE_2, RIDDLE_3)
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.SOUL_RUNE_566, Items.MIND_RUNE_558, Items.EARTH_RUNE_557, Items.LAW_RUNE_563), 2927) { player, used, with ->
            useRuneOnWall(player, used.id, with.location)
            return@onUseWith true
        }
        on(2928, IntType.SCENERY, "look") { player, _ -> sendDialogue(player, "It's meant to look like a stalagmite, but there is something that looks slightly artificial about it. Looking at it more carefully, it seems to look carved."); return@on true }
        on(2928, IntType.SCENERY, "search") { player, node ->
            val bit = GEMS[node.location]?.second
            sendDialogue(player, "You see a delicate inscription on the rock, it says. 'Once there were crystals to make the pool shine. Ordered in stature to retrieve what's mine.'")
            if (bit != null && L.bit(player, bit)) sendMessage(player, "A barely visible gem becomes visible again, spinning above the rock.")
            return@on true
        }
        onUseWith(IntType.SCENERY, GEMS.values.map { it.first }.toIntArray(), 2928) { player, used, with ->
            placeGem(player, used.id, with.location)
            return@onUseWith true
        }
        on(2929, IntType.SCENERY, "search") { player, _ ->
            if (SkillingTool.getPickaxe(player) != null) { sendMessage(player, "There's nothing interesting about these remains."); return@on true }
            openDialogue(player, Ask(listOf("It looks as if some poor unfortunate soul died here.", "You see that there's a Bronze Pickaxe among the skeletal remains. Would you like to take it?"),
                "Take the pickaxe?", "Yes,I'll take the pickaxe.", "No, I don't need a pickaxe.", { sendMessage(it, "You decide not to take the pickaxe.") }) {
                addItemOrDrop(it, Items.BRONZE_PICKAXE_1265)
                sendItemDialogue(it, Items.BRONZE_PICKAXE_1265, "You carefully prise the pickaxe from the unfortunate dwarf's cold, dead hands.")
            })
            return@on true
        }

        // The magic gate: its riddle; the charge orb spells are in LegendsSpells
        on(MAGIC_GATE, IntType.SCENERY, "open") { player, node ->
            // from the winch room the walk ends on the gate's own tile (its wall is on the south edge), so >= not >
            if (player.location.y >= node.location.y) {
                sendMessage(player, "The gate shimmers and changes as you approach.")
                sendMessage(player, "You feel yourself being pulled through the portal.")
                teleport(player, Location.create(2763, 9312, 0))
            } else sendDialogue(player, "This door is fused with rock, it doesn't seem possible to open it. But it does look slightly strange in some way.")
            return@on true
        }
        on(MAGIC_GATE, IntType.SCENERY, "search") { player, _ ->
            box(player, "It just looks like a normal door... at first. And then you notice that some of the inscriptions make up letters. It looks like some sort of riddle:",
                "Doors of metal will not be kind, To those who care not for the way of mind. To all men of learning and supernatural powers, With book and rune spend the long dark hours.",
                "If passage further you would endure, Give me a taste of your power so pure.",
                "Something etched into the wall nearby catches your eye... It looks like a picture of four pillars! Over the first pillar is a picture of a cloud. Etched over the second pillar are flickering flames.",
                "Over the third pillar is the carved image of a dew drop or a tear. Over the fourth pillar is the likeness of a ploughed field. All of these images are contained within a sphere.")
            return@on true
        }

        // Barrels, the winch and the rope down to the Viyeldi caves
        on(2932, IntType.SCENERY, "smash") { player, node ->
            if (!L.statRandom(player, Skills.ATTACK, 65, 255)) { sendMessage(player, "You were unable to smash this barrel open."); return@on true }
            SceneryBuilder.remove(node.asScenery(), 60)
            sendMessage(player, "You smash the barrel open.")
            when (RandomFunction.random(4)) {
                0 -> sendMessage(player, "There's nothing in the barrel.")
                1 -> { sendMessage(player, "You're hit by splintering pieces of wood as the barrel explodes."); impact(player, RandomFunction.random(6, 12)) }
                else -> GroundItemManager.create(listOf(Item(Items.COINS_995, RandomFunction.random(5, 90)), Item(Items.ROPE_954), Item(Items.UNPOWERED_ORB_567), Item(Items.GOLD_BAR_2357),
                    Item(Items.EARTH_RUNE_557, RandomFunction.random(1, 12)), Item(Items.BREAD_2309)).random(), node.location, player)
            }
            return@on true
        }
        on(2934, IntType.SCENERY, "search") { player, node ->
            if (L.bit(player, L.B_TIED_ROPE_WINCH)) {
                sendMessage(player, "You search the wooden beams and find the rope you attached.")
                replaceScenery(node.asScenery(), 2935, 50)
            } else { sendMessage(player, "You see nothing special about this..."); sendMessage(player, "Perhaps with a rope, it might be a bit more functional.") }
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.ROPE_954, 2934) { player, _, with ->
            if (!L.bit(player, L.B_TIED_ROPE_WINCH)) {
                if (!removeItem(player, Items.ROPE_954)) return@onUseWith true
                sendMessage(player, "You throw a rope around the winch.")
                L.setBit(player, L.B_TIED_ROPE_WINCH)
            } else sendMessage(player, "You have already thrown a rope around this wooden beam.")
            replaceScenery(with.asScenery(), 2935, 50)
            return@onUseWith true
        }
        on(2935, IntType.SCENERY, "climb-down") { player, _ ->
            if (!L.bit(player, L.B_TIED_ROPE_WINCH)) { sendMessage(player, "The rope snaps as you're about to climb down it."); return@on true }
            openDialogue(player, Ask(listOf("The climb down looks pretty dangerous, it leads into a very dark hole. It's actually quite frightening. Are you sure you want to go down?"),
                "Climb down terrifying hole?", "Yes, I'll shimmy down the rope into possible doom.", "Err, no actually, I've had second thoughts about this.",
                { sendDialogue(it, "You decide not to shimmy down the rope into most likely oblivion.") }) {
                sendMessage(it, "You prepare to climb down the rope.")
                if (!L.bit(it, L.B_DRANK_BRAVERY_POTION)) {
                    sendChat(it, "Gulp!")
                    sendMessage(it, "But a terrible fear grips you... And you can go no further.")
                    sendPlayerDialogue(it, "No! It's too scary!")
                    return@Ask
                }
                if (L.statRandom(it, Skills.AGILITY, 60, 253)) sendMessage(it, "And although fear stabs at your heart. You shimmy down the rope and into the darkness.")
                else { sendMessage(it, "Fear stabs at your heart.... You slip off the rope and fall..."); impact(it, it.skills.lifepoints / 3) }
                sendMessage(it, "You find yourself on the top of a tall ledge... It's a long way down!")
                if (L.stage(it) == L.TALK_GUJUO_POOL) L.setStage(it, L.ENTER_LOWER_DUNGEON)
                teleport(it, LOWER_CAVE)
            })
            return@on true
        }
        on(2958, IntType.SCENERY, "climb") { player, _ ->
            sendMessage(player, "You climb back up the rope to the Shaman Caves..")
            teleport(player, WINCH_ROOM)
            return@on true
        }

        // The ledges and rocks of the lower cave: each is crossed from either side
        on(LEDGES, IntType.SCENERY, "climb-over") { player, node ->
            val at = node.location
            val here = player.location
            val easy: Boolean
            val to: Location
            when (node.id) {
                2959 -> { easy = here.x < at.x; to = if (easy) at.transform(1, 0, 0) else at.transform(-1, 0, 0) }
                2960, 2962 -> { easy = here.x > at.x; to = if (easy) at.transform(0, -1, 0) else at.transform(1, 0, 0) }
                else -> { easy = here.y < at.y; to = if (easy) at.transform(0, 1, 0) else at.transform(0, -1, 0) }
            }
            if (!easy && !L.statRandom(player, Skills.AGILITY, 110, 250)) {
                sendMessage(player, "You slip and fall!")
                sendMessage(player, "You wrench your arm as you grab for a handhold.")
                impact(player, RandomFunction.random(1, 10))
                return@on true
            }
            sendMessage(player, "You climb confidently over the rocks and hold your balance well.")
            teleport(player, to)
            return@on true
        }

        // The three crystal pieces, the furnace, the dragon's eye and the recess
        on(2966, IntType.SCENERY, "look") { player, _ -> sendDialogue(player, "This is an ancient looking furnace, it is partially molten and buried by years of rock debris. Inside the furnace there is a compartment with strangely shaped sections."); return@on true }
        on(2966, IntType.SCENERY, "search") { player, _ ->
            val placed = CRYSTALS.values.count { L.bit(player, it) }
            if (placed == 3 && L.total(player, Items.HEART_CRYSTAL_744) == 0 && L.total(player, Items.HEART_CRYSTAL_745) == 0 && L.stage(player) < L.HEART_IN_RECESS) {
                addItemOrDrop(player, Items.HEART_CRYSTAL_744)
                sendItemDialogue(player, Items.HEART_CRYSTAL_744, "You find the pieces of crystal fit perfectly into the strangely shaped compartments. The heat fuses the parts together. As soon as the item cools, you pick it up.")
            } else sendDialogue(player, "You search the lava furnace. You find a small compartment that you may be able to use. It looks like it needs ${3 - placed} more piece${if (placed == 2) "" else "s"}.")
            return@on true
        }
        onUseWith(IntType.SCENERY, CRYSTALS.keys.toIntArray(), 2966) { player, used, _ ->
            val bit = CRYSTALS[used.id]!!
            when {
                getDynLevel(player, Skills.CRAFTING) < 50 -> sendMessage(player, "You need a Crafting level of 50 to use this furnace.")
                L.bit(player, bit) -> sendDialogue(player, "You have already placed that chunk of crystal into the furnace.")
                removeItem(player, used.id) -> {
                    L.setBit(player, bit)
                    if (CRYSTALS.values.all { L.bit(player, it) }) {
                        if (L.stage(player) == L.ENTER_LOWER_DUNGEON) L.setStage(player, L.CRYSTAL_PIECES_SMELTED)
                        addItemOrDrop(player, Items.HEART_CRYSTAL_744)
                        box(player, "You place the final segment of the crystal into the strangely shaped compartment, all the pieces seem to fit. You use your crafting skill to control the furnace.",
                            "The heat in the furnace slowly rises and soon fuses the parts together. As soon as the item cools, you pick it up.",
                            "As the crystal touches your hands a voice inside of your head says.. Bring life to the dragons eye.")
                    } else sendItemDialogue(player, used.id, "You place the piece of crystal into a specially shaped compartment of the furnace.")
                }
            }
            return@onUseWith true
        }
        on(Items.HEART_CRYSTAL_744, IntType.ITEM, "look-at") { player, _ -> sendItemDialogue(player, Items.HEART_CRYSTAL_744, "As the crystal touches your hands a voice inside of your head says.. 'Bring life to the dragons eye.'"); return@on true }
        on(Items.HEART_CRYSTAL_745, IntType.ITEM, "look-at") { player, _ -> sendItemDialogue(player, Items.HEART_CRYSTAL_745, "This crystal seems to glow and has a very mystical aura about it. It seems to be vaguely heart shaped."); return@on true }
        on(2965, IntType.SCENERY, "search") { player, _ -> sendMessage(player, "These rocks look somehow manufactured."); return@on true }
        onUseWith(IntType.SCENERY, Items.HEART_CRYSTAL_744, 2965) { player, _, _ ->
            if (removeItem(player, Items.HEART_CRYSTAL_744)) {
                addItemOrDrop(player, Items.HEART_CRYSTAL_745)
                sendItemDialogue(player, Items.HEART_CRYSTAL_745, "You carefully place the dragon crystal on the rock. The rocks seem to vibrate and hum and the crystal starts to glow. The vibration in the area diminishes, but the crystal continues to glow.")
            }
            return@onUseWith true
        }
        on(2969, IntType.SCENERY, "search") { player, _ -> sendDialogue(player, "You see a heart-shaped depression in the wall. A message reads... All ye who stand 'ere the dragons teeth, Place your full true heart within, and proceed..."); return@on true }
        on(2970, IntType.SCENERY, "search") { player, _ -> sendDialogue(player, "You see a magical, glowing crystal shape in the wall. It grants access to the cavern."); return@on true }
        // the recess faces north: used from the west the walk ends beside it and the game says "I can't reach that"
        setDest(IntType.SCENERY, intArrayOf(2969, 2970), "use") { _, node -> node.location.transform(0, 1, 0) }
        onUseWith(IntType.SCENERY, intArrayOf(Items.HEART_CRYSTAL_744, Items.HEART_CRYSTAL_745), 2969, 2970) { player, used, with ->
            when {
                used.id == Items.HEART_CRYSTAL_744 -> sendDialogue(player, "The crystal seems to fit into the recess perfectly, but nothing interesting happens.")
                L.stage(player) >= L.HEART_IN_RECESS -> sendMessage(player, "The cave is already open to you.")
                removeItem(player, Items.HEART_CRYSTAL_745) -> {
                    L.setStage(player, L.HEART_IN_RECESS)
                    if (with.id == 2969) replaceScenery(with.asScenery(), 2970, 15)
                    sendDialogue(player, "You carefully place the glowing heart shaped crystal into the depression, it slots in perfectly and glows even brighter. You hear a snapping sound coming from in front of the cave.")
                }
            }
            return@onUseWith true
        }
        on(2971, IntType.SCENERY, "walk-through") { player, node ->
            if (L.stage(player) < L.HEART_IN_RECESS) {
                sendDialogue(player, "You walk into an invisible barrier... Some kind of magical force will not allow you to pass into the cavern. You notice something interesting on the wall to the left.")
            } else if (player.location.y > node.location.y) {
                sendMessage(player, "You walk carefully through the magical barrier and into the darkness of the cavern.")
                teleport(player, Location.create(2421, 4689, 0))
            } else teleport(player, Location.create(2421, 4691, 0))
            return@on true
        }
        on(2971, IntType.SCENERY, "look") { player, _ -> box(player, "You see a shimmering field right in front of your eyes. It seems to float in the air. You touch it with your hand and it seems to resist your movements. It will definitely bar you from getting into the next cave."); return@on true }

        // The boulder over the source, Echned Zekin, Viyeldi's hat
        on(NPCs.BOULDER_939, IntType.NPC, "push") { player, node ->
            val boulder = node as NPC
            if (findLocalNPCs(player, intArrayOf(NPCs.NEZIKCHENED_934), 6).isNotEmpty()) { sendMessage(player, "The rock is motionless and impossible to budge."); return@on true }
            sendMessage(player, "You attempt to push the boulder out of the way.")
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) {
                sendMessage(player, "You push the boulder out of the way.")
                openDialogue(player, Ask(listOf("You see some sparkling effervescent water, it looks somehow similar to the water above ground.")) { fillFromSacredWater(it, false) })
                return@on true
            }
            openDialogue(player, Ask(listOf("A thick green mist seems to emanate from the water... It slowly congeals into the shape of a body.")) {
                val echned = findLocalNPC(it, NPCs.ECHNED_ZEKIN_940) ?: LegendsCombat.spawn(NPCs.ECHNED_ZEKIN_940, boulder.location.transform(1, 1, 0), it)
                sendMessage(it, "The shapeless form slowly floats towards you.")
                DialogueLabeller.open(it, EchnedAt("echned_dialogue"), echned)
            })
            return@on true
        }
        onUseWith(IntType.NPC, intArrayOf(BLESSED_BOWL, BOWL, Items.ENCHANTED_VIAL_731, Items.VIAL_229), NPCs.BOULDER_939) { player, _, _ ->
            if (L.stage(player) < L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "Some magical force keeps you away from the water.")
            else fillFromSacredWater(player, false)
            return@onUseWith true
        }
        on(NPCs.ECHNED_ZEKIN_940, IntType.NPC, "talk-to") { player, node ->
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "You have no further business with the spirit.")
            else DialogueLabeller.open(player, EchnedAt("echned_dialogue"), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.DARK_DAGGER_746, Items.GLOWING_DAGGER_747), NPCs.ECHNED_ZEKIN_940) { player, used, with ->
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "You have no further business with the spirit.")
            else DialogueLabeller.open(player, EchnedAt(if (used.id == Items.DARK_DAGGER_746) "use_dagger" else "echned_glowing_dagger"), with as NPC)
            return@onUseWith true
        }
        on(Items.HOLY_FORCE_748, IntType.ITEM, "cast spell") { player, _ ->
            val echned = findLocalNPC(player, NPCs.ECHNED_ZEKIN_940)
            if (echned == null || L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) { sendMessage(player, "There is no suitable candidate to cast this spell on."); return@on true }
            sendMessage(player, "You thrust the Holy Force spell in front of the spirit.")
            sendMessage(player, "A bright, holy light streams out from the page.")
            sendMessage(player, "The Holy Force spell seems to weaken the demon.")
            LegendsCombat.revealAtSource(player, echned, "Perish, Vacu!")
            return@on true
        }
        on(740, IntType.GROUNDITEM, "take") { player, node ->
            if (!inBorders(player, 2368, 4672, 2431, 4735)) return@on false
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER || L.bit(player, L.B_KILLED_VIYELDI)) {
                sendDialogue(player, "Your hand passes straight through the hat as though it wasn't there at all. Nothing else seems to happen though.")
                return@on true
            }
            val viyeldi = findLocalNPC(player, NPCs.VIYELDI_935) ?: LegendsCombat.spawn(NPCs.VIYELDI_935, node.location, player, 100)
            openDialogue(player, Ask(listOf("Your hand passes through the hat as though it wasn't there at all. Instantly, the other clothes begin to animate and walk towards you!")) {
                DialogueLabeller.open(it, ViyeldiDialogue(), viyeldi)
            })
            return@on true
        }
        on(NPCs.VIYELDI_935, IntType.NPC, "talk-to") { player, node ->
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "Your eyes must be playing tricks on you. There is nothing interesting there!")
            else DialogueLabeller.open(player, ViyeldiDialogue(), node as NPC)
            return@on true
        }
        val stab = { player: Player, viyeldi: NPC ->
            L.setBit(player, L.B_KILLED_VIYELDI)
            sendMessage(player, "You thrust the Dark Dagger at Viyeldi...")
            sendMessage(player, "You hit Viyeldi squarely with the dagger.")
            sendChat(viyeldi, "So, you have fallen for the foul one's trick...")
            sendMessage(player, "You see a flash as something travels from Viyeldi into the dagger.")
            sendMessage(player, "The dagger glows brightly as Viyeldi crumples to the floor.")
            viyeldi.clear()
        }
        onUseWith(IntType.NPC, Items.DARK_DAGGER_746, NPCs.VIYELDI_935) { player, _, with ->
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "Your eyes must be playing tricks on you. There is nothing interesting there!")
            else if (removeItem(player, Items.DARK_DAGGER_746)) { addItemOrDrop(player, Items.GLOWING_DAGGER_747); stab(player, with as NPC) }
            return@onUseWith true
        }
        on(NPCs.VIYELDI_935, IntType.NPC, "attack") { player, node ->
            if (L.stage(player) >= L.DEFEATED_NEZIKCHENED_WATER) sendMessage(player, "You have no further business with him.")
            else if (inEquipment(player, Items.DARK_DAGGER_746) && player.equipment.remove(Item(Items.DARK_DAGGER_746))) { addItemOrDrop(player, Items.GLOWING_DAGGER_747); stab(player, node as NPC) }
            else {
                sendNPCDialogue(player, NPCs.VIYELDI_935, "Adventurer, I am already deceased, and therefore impervious to your attacks. Still, I can tell when I'm not wanted...")
                (node as NPC).clear()
            }
            return@on true
        }

        // The sacred pool in the middle of the jungle, its reeds, and the golden bowl
        on(intArrayOf(2942, 2943), IntType.SCENERY, "look", "investigate") { player, node ->
            sendDialogue(player, if (node.id == 2943 || L.stage(player) in L.WATER_POOL_DRIED_UP until L.DEFEATED_NEZIKCHENED_WATER)
                "It looks as if this pool has dried up. A thick black sludge has replaced the sparkling pure water. There is a disgusting stench of death that emanates from this area. Maybe Gujuo knows what's happened."
            else "It looks like you'll have problems getting some of the water as it's difficult to reach with all the rocks around it. There is a narrow gap that you simply won't be able to get a container into.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.HOLLOW_REED_727, 2942, 2943) { player, _, with ->
            val stage = L.stage(player)
            if (stage >= L.GERMINATED_SEEDS && stage < L.DEFEATED_NEZIKCHENED_WATER) {
                if (stage == L.GERMINATED_SEEDS) L.setStage(player, L.WATER_POOL_DRIED_UP)
                if (with.id == 2942) replaceScenery(with.asScenery(), 2943, 30)
                sendDialogue(player, "It looks as if this pool has dried up. A thick black sludge has replaced the sparkling pure water. There is a disgusting stench of death that emanates from this area. Maybe Gujuo knows what's happened.")
            } else if (fillFromSacredWater(player, true)) {
                removeItem(player, Items.HOLLOW_REED_727)
                sendMessage(player, "The hollow reed is soaked through with water and is now all soggy.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(BOWL, BLESSED_BOWL, Items.ENCHANTED_VIAL_731, Items.VIAL_229, Items.BUCKET_1925), 2942) { player, _, _ ->
            sendDialogue(player, "The water is too akward to get to, the gap to the water is too narrow to reach with this item.")
            return@onUseWith true
        }
        on(2944, IntType.SCENERY, "look", "search") { player, _ -> sendDialogue(player, "These tall reeds look nice and long with a long tube for a stem. They reach all the way down to the water."); return@on true }
        onUseWith(IntType.SCENERY, intArrayOf(Items.KNIFE_946, Items.MACHETE_975), 2944) { player, used, _ ->
            sendMessage(player, "You use your ${if (used.id == Items.KNIFE_946) "knife" else "machete"} to cut down a reed.")
            addItemOrDrop(player, Items.HOLLOW_REED_727)
            return@onUseWith true
        }
        on(Items.SKETCH_720, IntType.ITEM, "look") { player, _ ->
            sendItemDialogue(player, Items.SKETCH_720, "This is a crudely drawn picture of some kind of vessel, it looks vaguely bowl shaped - this is what Gujuo was referring to when he said that you needed to make a vessel made from the metal of the sun.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.GOLD_BAR_2357, *ANVILS) { player, used, with ->
            // academy: Between a Rock...'s gold helmet shares this pair, and asks which when the bowl can be made too
            if (getAttribute(player, "rock:bowl", false)) removeAttribute(player, "rock:bowl")
            else if (content.quest.betweenarock.BetweenARockListeners.goldOnAnvil(player, L.stage(player) >= L.ASKED_GUJUO_HOLY_WATER,
                    Runnable { setAttribute(player, "rock:bowl", true); core.game.interaction.InteractionListeners.run(used, with, IntType.SCENERY, player) })) return@onUseWith true
            when {
                L.stage(player) < L.ASKED_GUJUO_HOLY_WATER -> return@onUseWith false
                getDynLevel(player, Skills.SMITHING) < 50 -> sendDialogue(player, "You need a Smithing level of at least 50 to work Gold.")
                !inInventory(player, Items.HAMMER_2347) -> sendDialogue(player, "You need a hammer to work the metal with.")
                amountInInventory(player, Items.GOLD_BAR_2357) < 2 -> sendDialogue(player, "You need two Gold Bars to make a bowl.")
                !L.statRandom(player, Skills.SMITHING, 31, 256) -> { removeItem(player, Items.GOLD_BAR_2357); sendMessage(player, "You make a mistake forging the bowl.") }
                removeItem(player, Item(Items.GOLD_BAR_2357, 2)) -> {
                    addItemOrDrop(player, BOWL)
                    rewardXP(player, Skills.SMITHING, 30.0)
                    sendMessage(player, "You forge a beautiful bowl out of solid gold.")
                }
            }
            return@onUseWith true
        }
        on(BOWLS_WITH_WATER, IntType.ITEM, "empty") { player, node ->
            if (removeItem(player, node.id)) addItemOrDrop(player, if (node.id >= 725) BLESSED_BOWL else BOWL)
            sendMessage(player, "You empty the water out of the golden bowl.")
            return@on true
        }
        onUseWith(IntType.ITEM, Items.YOMMI_TREE_SEEDS_735, BLESSED_PURE) { player, _, _ ->
            val seeds = amountInInventory(player, Items.YOMMI_TREE_SEEDS_735)
            if (!removeItem(player, Item(Items.YOMMI_TREE_SEEDS_735, seeds)) || !removeItem(player, BLESSED_PURE)) return@onUseWith true
            addItemOrDrop(player, Items.YOMMI_TREE_SEEDS_736, seeds)
            addItemOrDrop(player, BLESSED_BOWL)
            if (L.stage(player) == L.DEFEATED_NEZIKCHENED_FIRE) L.setStage(player, L.GERMINATED_SEEDS)
            box(player, "You place the seeds into the golden bowl of pure sacred water.", "You start to see little shoots growing on the seeds. These seeds look as if they're germinated now.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.ENCHANTED_VIAL_731, BLESSED_PURE) { player, _, _ ->
            if (removeItem(player, Items.ENCHANTED_VIAL_731)) {
                addItemOrDrop(player, Items.HOLY_WATER_732)
                sendMessage(player, "You decant some water from the golden bowl into the enchanted vial.")
                useBowlDose(player)
            }
            return@onUseWith true
        }
        on(intArrayOf(Items.YOMMI_TREE_SEEDS_735, Items.YOMMI_TREE_SEEDS_736), IntType.ITEM, "look") { player, node ->
            sendItemDialogue(player, node.id, if (node.id == Items.YOMMI_TREE_SEEDS_735) "These seeds look magical. They need to be germinated in pure sacred water." else "These seeds have been germinated in pure sacred water and are ready to be planted in fertile soil.")
            return@on true
        }

        // The Book of Binding's enchantment, and the bravery potion
        // the Book of Binding is read through its own book (content.area.kandarin.BindingBook)
        on(Items.BINDING_BOOK_730, IntType.ITEM, "enchant-vials") { player, _ ->
            when {
                getDynLevel(player, Skills.MAGIC) < 10 -> sendDialogue(player, "You need a Magic level of at least 10 to cast this enchantment.")
                player.skills.prayerPoints < 10 -> sendDialogue(player, "You need a Prayer level of at least 10 to cast this enchantment.")
                !removeItem(player, Items.VIAL_229) -> sendDialogue(player, "However, you don't have the right components to cast this spell.")
                else -> {
                    player.skills.decrementPrayerPoints(5.0)
                    drain(player, Skills.MAGIC, 5)
                    addItemOrDrop(player, Items.ENCHANTED_VIAL_731)
                    sendItemDialogue(player, Items.ENCHANTED_VIAL_731, "You enchant a vial!")
                }
            }
            return@on true
        }
        val mix = { player: Player, a: Int, b: Int, out: Int ->
            if (out == Items.BRAVERY_POTION_739 && L.stage(player) < L.TALK_GUJUO_POOL) sendDialogue(player, "You're not sure what mixing these two things together would do. You decide against experimenting.")
            else if (getDynLevel(player, Skills.HERBLORE) < 45) sendMessage(player, "You need a Herblore level of 45 to make this.")
            else if (removeItem(player, a) && removeItem(player, b)) {
                addItemOrDrop(player, out)
                if (out == Items.BRAVERY_POTION_739) sendItemDialogue(player, out, "It makes a heady brew. This must be what Gujuo was talking about. You certainly would need to be brave to drink this!")
                else sendMessage(player, "You mix the herb into the vial of water.")
            }
        }
        onUseWith(IntType.ITEM, Items.CLEAN_SNAKE_WEED_1526, Items.VIAL_OF_WATER_227) { player, used, with -> mix(player, used.id, with.id, Items.SNAKEWEED_MIXTURE_737); return@onUseWith true }
        onUseWith(IntType.ITEM, Items.CLEAN_ARDRIGAL_1528, Items.VIAL_OF_WATER_227) { player, used, with -> mix(player, used.id, with.id, Items.ARDRIGAL_MIXTURE_738); return@onUseWith true }
        onUseWith(IntType.ITEM, Items.CLEAN_ARDRIGAL_1528, Items.SNAKEWEED_MIXTURE_737) { player, used, with -> mix(player, used.id, with.id, Items.BRAVERY_POTION_739); return@onUseWith true }
        onUseWith(IntType.ITEM, Items.CLEAN_SNAKE_WEED_1526, Items.ARDRIGAL_MIXTURE_738) { player, used, with -> mix(player, used.id, with.id, Items.BRAVERY_POTION_739); return@onUseWith true }
        on(Items.BRAVERY_POTION_739, IntType.ITEM, "drink") { player, _ ->
            openDialogue(player, Ask(listOf("This bravery potion bubbles with a strange effervescence, but it smells very strange, like oily burnt oranges. Are you sure you want to drink it?"),
                "Drink the so-called 'Bravery Potion'?", "Yes, I'll bravely drink the bravery potion.", "Actually, let me consider this a bit longer first; it smells a bit odd.") {
                if (removeItem(it, Items.BRAVERY_POTION_739)) {
                    addItemOrDrop(it, Items.VIAL_229)
                    L.setBit(it, L.B_DRANK_BRAVERY_POTION)
                    sendDialogue(it, "You bravely swig down the entire contents of the vial and then wait for some sort of internal explosion. After a few seconds, you realise that you actually feel quite okay.")
                }
            })
            return@on true
        }

        // The Yommi tree: seed, water, fell, trim, carve, lift
        onUseWith(IntType.SCENERY, Items.YOMMI_TREE_SEEDS_735, SOIL) { player, _, _ -> sendDialogue(player, "These seeds need to be germinated before you can plant them."); return@onUseWith true }
        onUseWith(IntType.SCENERY, Items.YOMMI_TREE_SEEDS_736, SOIL) { player, _, with -> plantYommi(player, with.asScenery()); return@onUseWith true }
        onUseWith(IntType.SCENERY, BLESSED_PURE, 2946) { player, _, with ->
            if (yommiMine(player, with.asScenery()) && removeItem(player, BLESSED_PURE)) {
                addItemOrDrop(player, BLESSED_BOWL)
                sendMessage(player, "You water the Yommi tree from the Golden Bowl... It grows at a remarkable rate...")
                sendMessage(player, "It looks tall enough now to make a good-sized totem pole.")
                yommiBecome(with.asScenery(), 2948)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, AXES, 2948, 2950, 2952) { player, _, with ->
            if (!yommiMine(player, with.asScenery())) return@onUseWith true
            when (with.id) {
                2948 -> { sendMessage(player, "You prepare to chop the Yommi tree. You chop the Yommi tree down."); yommiBecome(with.asScenery(), 2950) }
                2950 -> { sendMessage(player, "You professionally wield your axe... and trim the branches from the Yommi Tree."); yommiBecome(with.asScenery(), 2952) }
                else -> { sendMessage(player, "You professionally wield your axe... as you carve a wonderful totem pole from the Yommi tree trunk."); yommiBecome(with.asScenery(), 2954) }
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, WEAK_AXES, *YOMMI) { player, _, _ -> sendDialogue(player, "You need a better axe than that."); return@onUseWith true }
        onUseWith(IntType.SCENERY, AXES, 2947, 2949, 2951, 2953, 2955) { player, _, with ->
            sendMessage(player, "You use your axe on the rotten Yommi tree.")
            replaceScenery(with.asScenery(), SOIL, -1)
            return@onUseWith true
        }
        on(2954, IntType.SCENERY, "lift") { player, node ->
            if (!yommiMine(player, node.asScenery())) return@on true
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough space for this in your inventory."); return@on true }
            sendMessage(player, "This totem pole looks very heavy...")
            if (L.stage(player) < L.COLLECTED_TOTEM) {
                L.setStage(player, L.COLLECTED_TOTEM)
                intArrayOf(L.B_DEFEATED_SAN_FINAL, L.B_DEFEATED_IRVIG_FINAL, L.B_DEFEATED_RANALPH_FINAL).forEach { L.clearBit(player, it) }
            }
            replaceScenery(node.asScenery(), SOIL, -1)
            addItemOrDrop(player, Items.YOMMI_TOTEM_749)
            sendMessage(player, "But you manage to lift it.")
            return@on true
        }
        // the leafy palm's Shake (a palm leaf) is content.area.karamja.KaramjaListeners'

        // The corrupted totem pole
        on(TOTEMS, IntType.SCENERY, "look") { player, _ ->
            sendDialogue(player, if (L.stage(player) < L.REPLACED_TOTEM) "This totem pole looks corrupted. You don't like to look at it for too long."
            else "This totem pole is truly awe inspiring. It depicts powerful Karamja jungle animals. It is very well carved and brings a sense of power and spiritual fulfillment to anyone who looks at it.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.YOMMI_TOTEM_749, *TOTEMS) { player, _, _ -> replaceTotem(player); return@onUseWith true }
    }
}

/** The magic gate under the jungle opens to any charge orb spell: the orb shatters and the caster is carried through. */
class LegendsSpells : SpellListener("modern") {
    override fun defineListeners() {
        for (spell in ChargeOrbData.values()) {
            val id = content.skill.magic.Modern::class.java.getField(spell.name).getInt(null)
            onCast(id, OBJECT, *LegendsCaves.MAGIC_GATE, range = 6) { player, _ ->
                requires(player, spell.level, spell.requiredRunes)
                removeRunes(player)
                addXP(player, spell.experience)
                visualizeSpell(player, core.game.world.update.flag.context.Animation(726), spell.graphics, spell.sound)
                sendMessage(player, "The gate changes!")
                teleport(player, Location.create(2763, 9320, 0))
                openDialogue(player, Ask(listOf("The orb shatters with the power of the magic. The spell works and you magically appear in a different part of the cave system. It seems that the gate was a test of magical ability.",
                    "As soon as you enter the room, you are filled with dread. In the centre of the room is a large gaping hole. It goes down a long way...")))
            }
        }
    }
}
