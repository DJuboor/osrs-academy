package content.quest.lunardiplomacy

import content.data.Quests
import content.data.skill.SkillingTool
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ARRIVED
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_METEORA
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_SELENE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_SYMBOLS
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.AT_COVE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.COMPLETE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ENTER_DREAM
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.GET_CLOTHES
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.GOT_SEAL
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.IN_DREAM
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.MAKE_POTION
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.MAKE_STAFF
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.SET_SAIL
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.SYMBOLS
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_YAGA
import core.api.*
import core.cache.def.impl.SceneryDefinition
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketRepository
import core.net.packet.context.MinimapStateContext
import core.net.packet.out.MinimapState
import core.tools.RandomFunction

/**
 * Lunar Diplomacy outside the Dream World: Lokar and the seal, the Lady Zay's crew and her five jinxes, the Moon
 * Clan's errands, the waking sleep potion, the lunar staff, the lunar ore and the brazier. Lines are in
 * [LunarDiplomacyDialogues.kt]; the Dream World is [LunarDreamWorld].
 */
class LunarDiplomacyListeners : InteractionListener {

    companion object {
        val RELLEKKA: Location = Location.create(2663, 3644, 0)
        val COVE_DECK: Location = Location.create(2216, 3797, 2)
        val ISLE_DECK: Location = Location.create(2131, 3900, 2)
        const val ISLE_SHIP_REGION = 8508
        val BRAZIER_TILE: Location = Location.create(2073, 3912, 0)
        val RING_TILE: Location = Location.create(2078, 3863, 0)
        val MINE_BOTTOM: Location = Location.create(2330, 10353, 2)
        val MINE_TOP: Location = Location.create(2142, 3944, 0)

        const val BRAZIER = 17025
        const val ATTR_BRAZIER_LIT = "lunar:brazier-lit"
        const val MINE_LADDER_DOWN = 36306
        const val MINE_LADDER_UP = 16640
        val STALAGMITES = intArrayOf(16679, 16680)
        val SINKS = intArrayOf(16704, 16705)
        val FURNACES = intArrayOf(4304, 6189, 11010, 11666, 12100, 12809, 14921, 18497, 26814, 30021, 30510, 36956, 37651)
        val ANVILS = intArrayOf(2782, 2783, 4306, 6150, 22725, 26817, 37622)
        const val AIR_ALTAR = 2478
        const val WATER_ALTAR = 2480
        const val EARTH_ALTAR = 2481
        const val FIRE_ALTAR = 2482

        /** One of the five jinxed objects: the varbit object, the two things it shows, and where it stands. */
        class Symbol(val bit: Int, val loc: Int, val plain: Int, val marked: Int, val tile: Location, val what: String)

        val SYMBOL_LIST = arrayOf(
            Symbol(0, 17015, 16938, 16953, Location.create(2227, 3785, 3), "cannon"),
            Symbol(1, 17017, 16975, 16955, Location.create(2222, 3790, 2), "wallchart"),
            Symbol(2, 17018, 16891, 16956, Location.create(2223, 3811, 0), "chest"),
            Symbol(3, 15587, 16951, 16952, Location.create(2224, 3793, 0), "support"),
            Symbol(4, 17016, 16862, 16954, Location.create(2226, 3790, 0), "crate")
        )

        /** The tile itself if a player may stand there, else the first neighbour that allows it. */
        fun near(tile: Location): Location {
            if (RegionManager.isTeleportPermitted(tile)) return tile
            for (dy in intArrayOf(-1, 1, 0)) for (dx in intArrayOf(0, -1, 1)) {
                val l = tile.transform(dx, dy, 0)
                if (RegionManager.isTeleportPermitted(l)) return l
            }
            return tile
        }

        /** Sets the varbit a multi-form object is drawn from, read off the object's own definition. */
        fun setLocVarbit(player: Player, sceneryId: Int, value: Int) {
            val varbit = SceneryDefinition.forId(sceneryId).configFileId
            if (varbit > 0) setVarbit(player, varbit, value)
        }

        fun owns(player: Player, item: Int) = inInventory(player, item) || inEquipment(player, item) || inBank(player, item)
        fun carries(player: Player, item: Int) = inInventory(player, item) || inEquipment(player, item)

        /**
         * The Moon Clan does not talk to a Fremennik without a seal of passage: during the quest, anyone who tries
         * is sent back to Rellekka. True if the player was sent away.
         */
        fun banished(player: Player, npc: NPC): Boolean {
            if (!LunarDiplomacy.inProgress(player) || hasSealOfPassage(player)) return false
            sendNPCDialogue(player, npc.id, "What are you doing here, Fremennik?! Begone!", FacialExpression.ANNOYED)
            lock(player, 4)
            queueScript(player, 2, QueueStrength.SOFT) { _ ->
                closeDialogue(player)
                teleport(player, RELLEKKA, TeleportManager.TeleportType.LUNAR)
                sendMessage(player, "You need a seal of passage with you on Lunar Isle.")
                return@queueScript stopExecuting(player)
            }
            return true
        }

        /** The Lady Zay under sail: a fade, the crossing, and the deck at the other end. */
        fun sail(player: Player, to: Location, arrival: String) {
            lock(player, 6)
            player.interfaceManager.openOverlay(Component(115))
            PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 2))
            queueScript(player, 4, QueueStrength.SOFT) { _ ->
                teleport(player, to)
                PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 0))
                player.interfaceManager.closeOverlay()
                sendMessage(player, arrival)
                return@queueScript stopExecuting(player)
            }
        }

        fun symbolAt(tile: Location): Symbol? = SYMBOL_LIST.firstOrNull { it.tile.z == tile.z && it.tile.withinDistance(tile, 1) }

        /** A lit emerald lantern on one of the five: the symbol shows in the green light and is rubbed away. */
        fun shineOn(player: Player, tile: Location) {
            val symbol = symbolAt(tile)
            val gone = getAttribute(player, ATTR_SYMBOLS, 0)
            when {
                LunarDiplomacy.stage(player) != SYMBOLS || symbol == null -> sendMessage(player, "The green light shows nothing unusual.")
                gone and (1 shl symbol.bit) != 0 -> sendMessage(player, "You have already rubbed the symbol off this ${symbol.what}.")
                else -> {
                    setLocVarbit(player, symbol.loc, 1)
                    sendMessage(player, "The emerald light reveals a strange symbol on the ${symbol.what}. You rub it away.")
                    animate(player, 2572)
                    val now = gone or (1 shl symbol.bit)
                    setAttribute(player, ATTR_SYMBOLS, now)
                    queueScript(player, 2, QueueStrength.SOFT) { _ ->
                        setLocVarbit(player, symbol.loc, 0)
                        return@queueScript stopExecuting(player)
                    }
                    if (Integer.bitCount(now) >= 5) {
                        LunarDiplomacy.setStage(player, SET_SAIL)
                        sendPlayerDialogue(player, "That's all five. Captain Bentley should be able to sail now.")
                    } else {
                        player.questRepository.getQuest(Quests.LUNAR_DIPLOMACY).updateVarps(player)
                    }
                }
            }
        }

        fun fitLens(player: Player) {
            if (removeItem(player, LunarItems.EMERALD_LENS) && removeItem(player, LunarItems.BULLSEYE_LANTERN)) {
                addItemOrDrop(player, LunarItems.EMERALD_LANTERN)
                sendMessage(player, "You swap the lantern's lens for the emerald one.")
            }
        }

        /** The three steps of the waking sleep potion, in Baba Yaga's vial. */
        fun mix(player: Player, vial: Int, ingredient: Int) {
            val product = when {
                vial == LunarItems.VIAL_OF_WATER && ingredient == LunarItems.GUAM -> LunarItems.GUAM_VIAL
                vial == LunarItems.VIAL_OF_WATER && ingredient == LunarItems.MARRENTILL -> LunarItems.MARR_VIAL
                vial == LunarItems.GUAM_VIAL && ingredient == LunarItems.MARRENTILL -> LunarItems.GUAM_MARR_VIAL
                vial == LunarItems.MARR_VIAL && ingredient == LunarItems.GUAM -> LunarItems.GUAM_MARR_VIAL
                vial == LunarItems.GUAM_MARR_VIAL && ingredient == LunarItems.GROUND_TOOTH -> LunarItems.WAKING_SLEEP_VIAL
                else -> return sendMessage(player, "Nothing interesting happens.")
            }
            if (getStatLevel(player, Skills.HERBLORE) < 5) return sendMessage(player, "You need a Herblore level of 5 to make this potion.")
            if (removeItem(player, vial) && removeItem(player, ingredient)) {
                animate(player, 363)
                addItemOrDrop(player, product)
                sendMessage(player, if (product == LunarItems.WAKING_SLEEP_VIAL) "You add the ground tooth. The potion of waking sleep is ready." else "You add the herb to the vial.")
            }
        }

        /** A dramen staff takes one element from each altar in turn: air, fire, water, earth. */
        fun imbueStaff(player: Player, staff: Int, altar: Int) {
            val (wanted, product, element) = when (altar) {
                AIR_ALTAR -> Triple(LunarItems.DRAMEN_STAFF, LunarItems.STAFF_PT1, "air")
                FIRE_ALTAR -> Triple(LunarItems.STAFF_PT1, LunarItems.STAFF_PT2, "fire")
                WATER_ALTAR -> Triple(LunarItems.STAFF_PT2, LunarItems.STAFF_PT3, "water")
                else -> Triple(LunarItems.STAFF_PT3, LunarItems.LUNAR_STAFF, "earth")
            }
            when {
                LunarDiplomacy.stage(player) !in MAKE_STAFF until COMPLETE -> sendMessage(player, "Nothing interesting happens.")
                staff != wanted -> sendMessage(player, "The staff must take the elements in order: air, fire, water, then earth.")
                removeItem(player, staff) -> {
                    addItemOrDrop(player, product)
                    sendItemDialogue(player, product, "The power of $element flows into the staff.")
                }
            }
        }

        fun mineStalagmite(player: Player) {
            when {
                SkillingTool.getPickaxe(player) == null -> sendMessage(player, "You need a pickaxe to mine this.")
                getStatLevel(player, Skills.MINING) < 60 -> sendMessage(player, "You need a Mining level of 60 to mine this.")
                freeSlots(player) == 0 -> sendMessage(player, "Your inventory is too full to hold any more ore.")
                else -> {
                    animate(player, 625)
                    sendMessage(player, "You swing your pick at the stalagmite.")
                    lock(player, 3)
                    queueScript(player, 3, QueueStrength.SOFT) { _ ->
                        addItem(player, LunarItems.LUNAR_ORE)
                        rewardXP(player, Skills.MINING, 15.0)
                        sendMessage(player, "You manage to mine some lunar ore.")
                        return@queueScript stopExecuting(player)
                    }
                }
            }
        }

        fun smeltOre(player: Player) {
            if (removeItem(player, LunarItems.LUNAR_ORE)) {
                animate(player, 3243)
                addItemOrDrop(player, LunarItems.LUNAR_BAR)
                sendMessage(player, "You smelt the lunar ore into a bar.")
            }
        }

        fun smithHelm(player: Player) {
            when {
                !inInventory(player, LunarItems.HAMMER) -> sendMessage(player, "You need a hammer to work the bar.")
                removeItem(player, LunarItems.LUNAR_BAR) -> {
                    animate(player, 898)
                    addItemOrDrop(player, LunarItems.LUNAR_HELM)
                    sendMessage(player, "You hammer the lunar bar into a helm.")
                }
            }
        }

        /** Suqah leather sewn into the next piece of the four the player does not own. */
        fun sew(player: Player) {
            val piece = LunarItems.SEWN.firstOrNull { !owns(player, it) }
            when {
                piece == null -> sendMessage(player, "You have already made all four pieces.")
                getStatLevel(player, Skills.CRAFTING) < 61 -> sendMessage(player, "You need a Crafting level of 61 to work suqah leather.")
                !inInventory(player, LunarItems.THREAD) -> sendMessage(player, "You need some thread to sew the leather.")
                removeItem(player, LunarItems.SUQAH_LEATHER) && removeItem(player, LunarItems.THREAD) -> {
                    animate(player, 1249)
                    addItemOrDrop(player, piece)
                    sendMessage(player, "You sew the suqah leather into ${getItemName(piece).lowercase()}.")
                }
            }
        }

        fun digForRing(player: Player) {
            if (getAttribute(player, ATTR_SELENE, false) && LunarDiplomacy.stage(player) >= GET_CLOTHES && !owns(player, LunarItems.LUNAR_RING)) {
                addItemOrDrop(player, LunarItems.LUNAR_RING)
                sendItemDialogue(player, LunarItems.LUNAR_RING, "Under the blue flowers you dig up a ring.")
            } else {
                sendMessage(player, "You dig a hole, but find nothing.")
            }
        }

        fun soakKindling(player: Player) {
            if (removeItem(player, LunarItems.WAKING_SLEEP_VIAL) && removeItem(player, LunarItems.KINDLING)) {
                addItemOrDrop(player, LunarItems.SOAKED_KINDLING)
                addItemOrDrop(player, LunarItems.EMPTY_VIAL)
                sendMessage(player, "You pour the potion of waking sleep over the kindling.")
            }
        }

        fun lightBrazier(player: Player) {
            if (getStatLevel(player, Skills.FIREMAKING) < 49) return sendMessage(player, "You need a Firemaking level of 49 to light the brazier.")
            setAttribute(player, ATTR_BRAZIER_LIT, true)
            setLocVarbit(player, BRAZIER, 1)
            animate(player, 733)
            sendMessage(player, "You light the ceremonial brazier.")
        }

        /** What is still missing to enter the Dream World, or null when the player is dressed for it. */
        fun missingForDream(player: Player): String? {
            val unworn = LunarItems.CLOTHES.indices.filter { !inEquipment(player, LunarItems.CLOTHES[it]) }.map { LunarItems.CLOTHES_NAMES[it] }
            return when {
                unworn.isNotEmpty() -> "You must be wearing all the ceremonial clothes. Missing: the lunar ${unworn.joinToString(", ")}."
                !inEquipment(player, LunarItems.LUNAR_STAFF) -> "You must be wielding the lunar staff."
                !hasSealOfPassage(player) -> "You should keep your seal of passage with you."
                else -> null
            }
        }

        /** Soaked kindling on the lit brazier: the smoke carries a properly dressed player into the Dream World. */
        fun burnKindling(player: Player) {
            val stage = LunarDiplomacy.stage(player)
            val missing = missingForDream(player)
            when {
                stage !in ENTER_DREAM until COMPLETE -> sendMessage(player, "Nothing interesting happens.")
                !getAttribute(player, ATTR_BRAZIER_LIT, false) -> sendMessage(player, "The brazier needs to be lit first.")
                missing != null -> sendMessage(player, missing)
                removeItem(player, LunarItems.SOAKED_KINDLING) -> {
                    removeAttribute(player, ATTR_BRAZIER_LIT)
                    setLocVarbit(player, BRAZIER, 0)
                    sendMessage(player, "You breathe in the smoke and feel yourself drift away...")
                    LunarDiplomacy.setStage(player, IN_DREAM)
                    teleport(player, near(LunarDreamWorld.CENTRE), TeleportManager.TeleportType.LUNAR)
                }
            }
        }
    }

    override fun defineListeners() {
        // Lokar on the Rellekka dock: the quest's start, then the boat to Pirates' Cove
        on(LunarNpcs.LOKAR_RELLEKKA, IntType.NPC, "talk-to") { player, node ->
            val stage = LunarDiplomacy.stage(player)
            if (stage < AT_COVE) DialogueLabeller.open(player, LokarDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }

        // The Lady Zay
        on(LunarNpcs.BENTLEY, IntType.NPC, "talk-to") { player, node ->
            val stage = LunarDiplomacy.stage(player)
            val atCove = node.location.regionId != ISLE_SHIP_REGION
            when {
                atCove && stage in AT_COVE..SET_SAIL -> DialogueLabeller.open(player, BentleyDialogue(), node as NPC)
                stage < AT_COVE && !hasRequirement(player, Quests.LUNAR_DIPLOMACY, false) ->
                    sendNPCDialogue(player, node.id, "I don't sail for the Moon Clan's isle with strangers. Speak to Lokar Searunner in Rellekka.")
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(intArrayOf(LunarNpcs.JACK, LunarNpcs.SHULTZ, LunarNpcs.BURNS, LunarNpcs.LEE, LunarNpcs.DAVEY), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CrewDialogue(), node as NPC)
            return@on true
        }
        on(LunarNpcs.CABIN_BOY, IntType.NPC, "talk-to") { player, node ->
            // the same boy stands on the Lady Zay's top deck and, in upstream's spawn, on the isle
            if (node.location.z == 3 && LunarDiplomacy.inProgress(player)) DialogueLabeller.open(player, CabinBoyQuestDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        onUseWith(IntType.ITEM, LunarItems.EMERALD_LENS, LunarItems.BULLSEYE_LANTERN) { player, _, _ ->
            fitLens(player)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, LunarItems.EMERALD_LENS, LunarItems.BULLSEYE_LANTERN_LIT) { player, _, _ ->
            sendMessage(player, "You should extinguish the lantern before changing its lens.")
            return@onUseWith true
        }
        val symbolIds = SYMBOL_LIST.flatMap { listOf(it.loc, it.plain, it.marked) }.toIntArray()
        onUseWith(IntType.SCENERY, LunarItems.EMERALD_LANTERN_LIT, *symbolIds) { player, _, with ->
            shineOn(player, with.location)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LunarItems.EMERALD_LANTERN, *symbolIds) { player, _, _ ->
            sendMessage(player, "The lantern needs to be lit to show anything.")
            return@onUseWith true
        }

        // The Moon Clan. Each keeps the dialogue it had outside its part in the quest.
        on(LunarNpcs.ONEIROMANCER, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.dreammentor.DreamOneiromancer.answer(player, node as NPC)) return@on true // academy: Dream Mentor
            if (!banished(player, node as NPC)) DialogueLabeller.open(player, OneiromancerDialogue(), node)
            return@on true
        }
        on(LunarNpcs.METEORA, IntType.NPC, "talk-to") { player, node ->
            if (!banished(player, node as NPC)) DialogueLabeller.open(player, MeteoraDialogue(), node)
            return@on true
        }
        on(LunarNpcs.BABA_YAGA, IntType.NPC, "talk-to") { player, node ->
            val stage = LunarDiplomacy.stage(player)
            val wantsVial = stage == TALK_YAGA || (stage in MAKE_POTION until COMPLETE && !hasAnyVial(player))
            when {
                banished(player, node as NPC) -> {}
                wantsVial -> DialogueLabeller.open(player, BabaYagaQuestDialogue(), node)
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(LunarNpcs.PAULINE, IntType.NPC, "talk-to") { player, node ->
            when {
                banished(player, node as NPC) -> {}
                LunarDiplomacy.stage(player) in GET_CLOTHES until COMPLETE && !owns(player, LunarItems.LUNAR_CAPE) -> DialogueLabeller.open(player, PaulineQuestDialogue(), node)
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(LunarNpcs.SELENE, IntType.NPC, "talk-to") { player, node ->
            when {
                banished(player, node as NPC) -> {}
                LunarDiplomacy.stage(player) in GET_CLOTHES until COMPLETE && !owns(player, LunarItems.LUNAR_RING) -> DialogueLabeller.open(player, SeleneQuestDialogue(), node)
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(LunarNpcs.RIMAE, IntType.NPC, "talk-to") { player, node ->
            when {
                banished(player, node as NPC) -> {}
                LunarDiplomacy.stage(player) >= GET_CLOTHES && (inInventory(player, LunarItems.SUQAH_HIDE) || LunarItems.SEWN.any { !owns(player, it) }) ->
                    DialogueLabeller.open(player, RimaeQuestDialogue(), node)
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }

        // The waking sleep potion
        onUseWith(IntType.SCENERY, LunarItems.EMPTY_VIAL, *SINKS) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                addItemOrDrop(player, LunarItems.VIAL_OF_WATER)
                sendMessage(player, "You fill the vial with water.")
            }
            return@onUseWith true
        }
        for (vial in intArrayOf(LunarItems.VIAL_OF_WATER, LunarItems.GUAM_VIAL, LunarItems.MARR_VIAL, LunarItems.GUAM_MARR_VIAL)) {
            onUseWith(IntType.ITEM, vial, LunarItems.GUAM, LunarItems.MARRENTILL, LunarItems.GROUND_TOOTH, LunarItems.SUQAH_TOOTH) { player, used, with ->
                val other = if (used.id == vial) with.id else used.id
                if (other == LunarItems.SUQAH_TOOTH) sendMessage(player, "The tooth needs to be ground first.") else mix(player, vial, other)
                return@onUseWith true
            }
        }
        // grinding the tooth is content.item.GrindToothListener
        onUseWith(IntType.ITEM, LunarItems.WAKING_SLEEP_VIAL, LunarItems.KINDLING) { player, _, _ ->
            soakKindling(player)
            return@onUseWith true
        }

        // The lunar staff
        onUseWith(IntType.SCENERY, intArrayOf(LunarItems.DRAMEN_STAFF, LunarItems.STAFF_PT1, LunarItems.STAFF_PT2, LunarItems.STAFF_PT3), AIR_ALTAR, FIRE_ALTAR, WATER_ALTAR, EARTH_ALTAR) { player, used, with ->
            imbueStaff(player, used.id, with.id)
            return@onUseWith true
        }

        // The lunar helm: the mine under the isle, any furnace, any anvil
        on(MINE_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            teleport(player, near(MINE_BOTTOM))
            return@on true
        }
        on(MINE_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, near(MINE_TOP))
            return@on true
        }
        on(STALAGMITES, IntType.SCENERY, "mine") { player, _ ->
            mineStalagmite(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, LunarItems.LUNAR_ORE, *FURNACES) { player, _, _ ->
            smeltOre(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LunarItems.LUNAR_BAR, *ANVILS) { player, _, _ ->
            smithHelm(player)
            return@onUseWith true
        }

        // The clothes and the ring
        onUseWith(IntType.ITEM, LunarItems.NEEDLE, LunarItems.SUQAH_LEATHER) { player, _, _ ->
            sew(player)
            return@onUseWith true
        }
        onDig(RING_TILE) { player -> digForRing(player) }

        // The brazier
        val brazierIds = intArrayOf(BRAZIER, 16810, 16811)
        onUseWith(IntType.SCENERY, LunarItems.TINDERBOX, *brazierIds) { player, _, _ ->
            lightBrazier(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LunarItems.SOAKED_KINDLING, *brazierIds) { player, _, _ ->
            burnKindling(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LunarItems.KINDLING, *brazierIds) { player, _, _ ->
            sendMessage(player, "The kindling should be soaked in the potion of waking sleep first.")
            return@onUseWith true
        }
    }

    private fun hasAnyVial(player: Player) = intArrayOf(LunarItems.EMPTY_VIAL, LunarItems.VIAL_OF_WATER, LunarItems.GUAM_VIAL,
        LunarItems.MARR_VIAL, LunarItems.GUAM_MARR_VIAL, LunarItems.WAKING_SLEEP_VIAL, LunarItems.SOAKED_KINDLING).any { inInventory(player, it) || inBank(player, it) }
}

/** A suqah killed by someone Meteora has asked drops her tiara, until they have it. */
class SuqahTiaraBehavior : NPCBehavior(*LunarNpcs.SUQAH) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player ?: return
        if (getAttribute(player, ATTR_METEORA, false) && LunarDiplomacy.stage(player) in GET_CLOTHES until COMPLETE &&
            !LunarDiplomacyListeners.owns(player, LunarItems.SPECIAL_TIARA) && !LunarDiplomacyListeners.owns(player, LunarItems.LUNAR_AMULET) &&
            RandomFunction.random(3) == 0) {
            drops.add(Item(LunarItems.SPECIAL_TIARA))
        }
    }
}
