package content.quest.legends

import content.data.Quests
import content.quest.legends.LegendsQuest.Companion as L
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** What the generated dialogues share: the script's text_gender, its small string procs and the last menu choice. */
abstract class LegendsDialogue : DialogueLabeller() {
    var choice = 0
    fun g(male: String, female: String) = if (player!!.isMale) male else female
    fun gender() = if (npc!!.id == NPCs.JUNGLE_FORESTER_402) "She" else "He"
    fun qpNeeded(): String {
        val needed = 107 - player!!.questRepository.points
        return if (needed == 1) "one more quest point" else "$needed more quest points"
    }
    fun remaining(): String {
        val left = (L.RADIMUS_TRAINING_4 - L.stage(player!!)) / 5
        return if (left > 1) "$left areas" else "1 area"
    }
    fun missingQuests(): String {
        val missing = listOf(Quests.HEROES_QUEST to "Heroes' Quest", Quests.FAMILY_CREST to "Family Crest", Quests.SHILO_VILLAGE to "Shilo Village",
            Quests.UNDERGROUND_PASS to "Underground Pass", Quests.WATERFALL_QUEST to "Waterfall Quest").filter { !isQuestComplete(player!!, it.first) }.map { it.second }
        // every line's text is built on every pass of the dialogue, shown or not: with all five done there is no last()
        if (missing.isEmpty()) return ""
        return if (missing.size == 1) "Just one: ${missing[0]}."
        else "Well, you'll need to complete the following quests: ${missing.dropLast(1).joinToString(", ")} and ${missing.last()}."
    }
    fun leaving() = LEAVING[RandomFunction.random(LEAVING.size)]

    companion object {
        val LEAVING = arrayOf("I must go and hunt now Bwana...", "I am tired Bwana, I must go and rest...", "The mosquitos bite me bwana! I must go for a swim...",
            "I must visit my people now...", "I have work to do Bwana, I may see you again...", "I have to collect herbs now Bwana...")
    }
}

/** The forester shown the finished map: the same conversation, entered at the script's use-item label. */
class JungleForesterShownMapDialogue : JungleForesterLegendsDialogue() {
    override fun addConversation() {
        label("shown")
        goto("jungle_forester_show_item")
        super.addConversation()
    }
}

/** Siegfried Erkle keeps the guild's shop of useful items on the top floor. */
class SiegfriedErkleDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Hello there and welcome to the shop of useful items. Can I help you at all?")
        options(DialogueOption("wares", "Yes please. What are you selling?"), DialogueOption("no", "No thanks."))
        label("wares")
        exec { player, npc -> openNpcShop(player, npc.id) }
        goto("end")
        label("no")
        npc("Ok, well, if you change your mind, do pop back.")
        goto("end")
        label("end")
    }
}

/**
 * Legends' Quest above ground, from the 2004 script: the guild gate and doors, the cupboard, Radimus notes, the
 * bull roarer, and the talk-to listeners for the guards, Radimus, the foresters and Gujuo. Also the guild's
 * basement stairs, which had no handler.
 */
class LegendsListeners : InteractionListener {

    companion object {
        const val GATE_W = 2391
        const val GATE_E = 2392
        const val CUPBOARD = 2885
        const val CUPBOARD_OPEN = 2886
        const val STAIRS_DOWN = 41425
        const val STAIRS_UP = 32048
        val INSIDE_GATE: Location = Location.create(2728, 3350, 0)
        val BASEMENT: Location = Location.create(2719, 9774, 0)
        val HALL: Location = Location.create(2727, 3375, 0)

        /** 0 west, 1 middle, 2 east (the script's legends_jungle_*_mapped bits), or -1 outside the Kharazi Jungle. */
        fun jungleSection(loc: Location): Int = when {
            loc.y !in 2882..2935 || loc.z != 0 -> -1
            loc.x in 2757..2815 -> L.B_JUNGLE_WEST_MAPPED
            loc.x in 2816..2879 -> L.B_JUNGLE_MIDDLE_MAPPED
            loc.x in 2880..2974 -> L.B_JUNGLE_EAST_MAPPED
            else -> -1
        }

        /** The guard lets a questing candidate through to Radimus's study. */
        fun guardOpensGate(player: Player) {
            teleport(player, INSIDE_GATE)
        }

        private fun mapped(player: Player) = intArrayOf(L.B_JUNGLE_WEST_MAPPED, L.B_JUNGLE_MIDDLE_MAPPED, L.B_JUNGLE_EAST_MAPPED).count { L.bit(player, it) }

        /** "Complete" on Radimus notes: draw the section of jungle the player stands in. */
        fun mapJungle(player: Player) {
            val section = jungleSection(player.location)
            when {
                section == -1 -> sendDialogue(player, "You're not even in the Kharazi Jungle yet. You need to get to the Southern end of Karamja before you can start mapping.")
                L.bit(player, section) -> sendItemDialogue(player, L.NOTES, "You have already completed this part of the map.")
                !inInventory(player, Items.PAPYRUS_970) && !inInventory(player, Items.CHARCOAL_973) -> sendDoubleItemDialogue(player, Items.PAPYRUS_970, Items.CHARCOAL_973, "You'll need some papyrus and charcoal to complete this map.")
                !inInventory(player, Items.PAPYRUS_970) -> sendItemDialogue(player, Items.PAPYRUS_970, "You'll need some additional papyrus to complete this map.")
                !inInventory(player, Items.CHARCOAL_973) -> sendItemDialogue(player, Items.CHARCOAL_973, "You'll need some additional charcoal to complete this map.")
                getDynLevel(player, core.game.node.entity.skill.Skills.CRAFTING) < 50 -> sendDialogue(player, "Mapping the Kharazi jungle is a difficult task. You need a Crafting level of at least 50 to complete the map.")
                !L.statRandom(player, core.game.node.entity.skill.Skills.CRAFTING, 100, 250) -> {
                    val roll = RandomFunction.random(128)
                    when {
                        roll < 40 -> sendItemDialogue(player, L.NOTES, "You make a mess but are able to rescue the paper.")
                        roll < 65 -> { removeItem(player, Items.CHARCOAL_973); sendItemDialogue(player, Items.CHARCOAL_973, "You snap your stick of charcoal.") }
                        roll < 90 -> { removeItem(player, Items.PAPYRUS_970); sendItemDialogue(player, Items.PAPYRUS_970, "You make a mess of the map, the paper is totally ruined.") }
                        else -> {
                            removeItem(player, Items.PAPYRUS_970); removeItem(player, Items.CHARCOAL_973)
                            sendDoubleItemDialogue(player, Items.PAPYRUS_970, Items.CHARCOAL_973, "You fall over, landing on your charcoal and papyrus, destroying them both.")
                        }
                    }
                }
                removeItem(player, Items.PAPYRUS_970) -> {
                    L.setBit(player, section)
                    if (mapped(player) < 3) {
                        sendItemDialogue(player, L.NOTES, "You use your crafting skill to neatly add a new section to your map.")
                        sendMessage(player, "You still have some sections of the map to complete.")
                    } else if (removeItem(player, L.NOTES)) {
                        addItemOrDrop(player, L.NOTES_COMPLETE)
                        L.setStage(player, L.MAPPED_JUNGLE)
                        intArrayOf(L.B_JUNGLE_WEST_MAPPED, L.B_JUNGLE_MIDDLE_MAPPED, L.B_JUNGLE_EAST_MAPPED).forEach { L.clearBit(player, it) }
                        sendItemDialogue(player, L.NOTES_COMPLETE, "Well done! You have completed mapping the Kharazi Jungle. Grand Vizier Erkle will be pleased.")
                    }
                }
            }
        }

        /** Gujuo steps out of the trees beside the player and speaks. */
        fun gujuoComes(player: Player) {
            val gujuo = findLocalNPC(player, NPCs.GUJUO_928) ?: LegendsCombat.spawn(NPCs.GUJUO_928, player.location.transform(1, 0, 0), player)
            sendMessage(player, "Gujuo approaches.")
            DialogueLabeller.open(player, GujuoDialogue(), gujuo)
        }

        /** Swinging the bull roarer in the jungle: five times in six Gujuo comes out of the trees. */
        fun swingBullroarer(player: Player) {
            sendMessage(player, "You start to swing the bullroarer above your head.")
            lock(player, 2)
            queueScript(player, 2) {
                sendMessage(player, "You feel a bit silly at first, but soon it makes an interesting sound.")
                if (jungleSection(player.location) == -1) {
                    sendMessage(player, "Nothing much seems to happen though.")
                } else if (RandomFunction.random(6) == 5) {
                    sendMessage(player, "But nothing much seems to happen.")
                } else {
                    sendMessage(player, "You see some movement in the trees...")
                    sendMessage(player, "...and a tall, dark, charismatic looking native approaches you.")
                    if (L.stage(player) == L.GOT_BULLROARER) L.setStage(player, L.SWUNG_BULLROARER)
                    gujuoComes(player)
                }
                return@queueScript stopExecuting(player)
            }
        }
    }

    override fun defineListeners() {
        // The guild's mithril gate: a guard vets anyone who has not started the quest
        on(intArrayOf(GATE_W, GATE_E), IntType.SCENERY, "open") { player, node ->
            val guard = findLocalNPCs(player, intArrayOf(NPCs.LEGENDS_GUARD_398, NPCs.LEGENDS_GUARD_399), 14).firstOrNull()
            val stage = L.stage(player)
            if (stage == 0 && player.location.y < INSIDE_GATE.y) {
                if (guard == null) return@on true
                sendMessage(player, "A nearby guard approaches you...")
                DialogueLabeller.open(player, LegendsGuardDialogue(), guard)
                return@on true
            }
            if (guard != null && stage >= L.COMPLETE) {
                sendChat(guard, "! ! ! Attention ! ! !")
                sendChat(guard, "Legends Guild Member Approaching", 2)
                sendMessage(player, "The guards salute you as you walk past.")
            } else if (guard != null && stage > 0) {
                sendMessage(player, "A guard nods at you as you walk past.")
                sendChat(guard, "Hope the quest is going well ${if (player.isMale) "Sir" else "Madam"}!")
            }
            handleAutowalkDoor(player, node.asScenery())
            return@on true
        }
        on(intArrayOf(GATE_W, GATE_E), IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "These gates seem to be made of pure mithril!")
            return@on true
        }
        // The main hall's doors open once Radimus has the totem pole
        on(intArrayOf(2896, 2897), IntType.SCENERY, "open") { player, node ->
            if (L.stage(player) >= L.RETURNED_TO_RADIMUS) {
                sendMessage(player, "You approach the Legends Guild main doors.")
                sendMessage(player, "You push the huge Legends Guild doors open.")
                handleAutowalkDoor(player, node.asScenery())
            } else sendDialogue(player, "You need to complete the Legends Guild Quest before you can enter the Legends Guild.")
            return@on true
        }
        // The basement stairs (the dungeon of shadow warriors is the guild's, so it keeps the hall's rule)
        on(STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            teleport(player, BASEMENT)
            return@on true
        }
        on(STAIRS_UP, IntType.SCENERY, "climb-up") { player, node ->
            // academy: the same staircase id leads out of the Wilderness pirates' hideout dungeon (3043,10328): those climb as stairs do
            if (node.location.x > 2800) return@on core.game.global.action.ClimbActionHandler.climbLadder(player, node as core.game.node.scenery.Scenery, "climb-up")
            teleport(player, HALL)
            return@on true
        }

        // Radimus's cupboard of machetes
        on(CUPBOARD, IntType.SCENERY, "open") { _, node ->
            replaceScenery(node.asScenery(), CUPBOARD_OPEN, 100)
            return@on true
        }
        on(CUPBOARD_OPEN, IntType.SCENERY, "shut") { _, node ->
            replaceScenery(node.asScenery(), CUPBOARD, -1)
            return@on true
        }
        on(CUPBOARD_OPEN, IntType.SCENERY, "search") { player, _ ->
            val radimus = NPCs.RADIMUS_ERKLE_400
            when {
                findLocalNPC(player, radimus) == null -> {}
                L.stage(player) >= L.COMPLETE -> sendNPCDialogue(player, radimus, "Hey, I think it's about time you started buying your own machetes. I'm sure there must be some jungle native down in Karamja who can sell you one.")
                inInventory(player, Items.MACHETE_975) || inEquipment(player, Items.MACHETE_975) -> sendNPCDialogue(player, radimus, "Hey, you've already got one machete, you don't need two do you?")
                amountInBank(player, Items.MACHETE_975) > 0 -> sendNPCDialogue(player, radimus, "Hey, I hear that you have enough machetes in your bank to start your own store. Please don't take my generosity for granted.")
                else -> {
                    addItemOrDrop(player, Items.MACHETE_975)
                    sendItemDialogue(player, Items.MACHETE_975, "You find a machete in the cupboard.")
                }
            }
            return@on true
        }

        // Radimus notes and the bull roarer
        on(intArrayOf(L.NOTES, L.NOTES_COMPLETE), IntType.ITEM, "read") { player, node ->
            if (node.id == L.NOTES_COMPLETE) sendMessage(player, "The map of the Kharazi Jungle is complete, Sir Radimus Erkle will be pleased.")
            sendDialogueLines(player, "*** Legends Guild Quest ***", "Map the Kharazi Jungle (Southern end of Karamja), there are three", "main areas that need to be mapped. Try to meet up with the local", "friendly natives and get a trophy from them to display in the Guild.")
            return@on true
        }
        on(L.NOTES, IntType.ITEM, "complete") { player, _ ->
            mapJungle(player)
            return@on true
        }
        on(L.BULLROARER, IntType.ITEM, "swing") { player, _ ->
            swingBullroarer(player)
            return@on true
        }

        // People
        on(intArrayOf(NPCs.LEGENDS_GUARD_398, NPCs.LEGENDS_GUARD_399), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LegendsGuardDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.RADIMUS_ERKLE_400, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.whileguthixsleeps.WgsTalk.answer(player, node as NPC)) return@on true // academy: While Guthix Sleeps
            DialogueLabeller.open(player, RadimusErkleDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.SIEGFRIED_ERKLE_933, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SiegfriedErkleDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.JUNGLE_FORESTER_401, NPCs.JUNGLE_FORESTER_402), IntType.NPC, "talk-to") { player, node ->
            // the Karamja hard tier's reward is the forester's (JungleForesterDialogue): Legends' conversation has none
            if (content.diary.DiaryClaimDialogue.due(player, core.game.node.entity.player.link.diary.DiaryType.KARAMJA, 2)) {
                openDialogue(player, node.id, node)
                return@on true
            }
            // academy: One Small Favour's red mahogany and axe come first when that quest has business with a forester
            if (content.quest.onesmallfavour.FavourListeners.intercept(player, node as NPC) { p, n -> runTask(p, 1) { DialogueLabeller.open(p, JungleForesterLegendsDialogue(), n) } }) return@on true
            DialogueLabeller.open(player, JungleForesterLegendsDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, L.NOTES_COMPLETE, NPCs.JUNGLE_FORESTER_401, NPCs.JUNGLE_FORESTER_402) { player, _, with ->
            DialogueLabeller.open(player, JungleForesterShownMapDialogue(), with as NPC)
            return@onUseWith true
        }
        on(NPCs.GUJUO_928, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GujuoDialogue(), node as NPC)
            return@on true
        }
    }
}

/** Viyeldi's clothes stand up when his hat is touched (`viyeldi.rs2`). */
class ViyeldiDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Beware adventurer lest thee lose thy head in search of source. Thee hast been tested for bravery and have not been found wanting.")
        line("The spirit wavers slightly and then stands proud.")
        npc("Perilous dangers await for thee, Tojalon, Senay and Devere make three, None hold malice but will test your might, pray you do not lose these fights.")
        npc("If, however, you win this day, Take heart that see the source you may, Through Dragon's eye will you gain new heart, To see the source and then depart.")
        exec { player, npc ->
            sendMessage(player, "The clothes slump to the floor again after he has finished.")
            if (!inInventory(player, org.rs09.consts.Items.DARK_DAGGER_746) && !inEquipment(player, org.rs09.consts.Items.DARK_DAGGER_746)) npc.clear()
        }
    }
}
