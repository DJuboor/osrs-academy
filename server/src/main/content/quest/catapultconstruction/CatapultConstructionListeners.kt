package content.quest.catapultconstruction

import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.quest.catapultconstruction.CatapultConstruction.Companion.BUILT
import content.quest.catapultconstruction.CatapultConstruction.Companion.METAL_PARTS
import content.quest.catapultconstruction.CatapultConstruction.Companion.PARTS_MADE
import content.quest.catapultconstruction.CatapultConstruction.Companion.SPOKEN_ROLAD
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Catapult Construction's talk-to, search and read options. General Hining (Regicide) and Rolad (Between a Rock) are
 * owned by their quests' listeners, which ask [CatapultConstructionDialogues] first; the builder and the firing range
 * are [CatapultBuilder] and [CatapultTesting].
 */
class CatapultConstructionListeners : InteractionListener {
    companion object {
        const val GUARD = NPCs.TYRAS_GUARD_7120
        val ENGINEER = intArrayOf(NPCs.CATAPULT_ENGINEER_7119, NPCs.CATAPULT_ENGINEER_7118)
        /** The sailor outside the Rusty Anchor: 1205 shows 7116 (asleep) at stage 20, 1207 shows 7117 (searchable) at 25 to 55. */
        val SAILOR_ASLEEP = intArrayOf(1205, NPCs.DRUNKEN_SAILOR_7116)
        val SAILOR = intArrayOf(1207, NPCs.DRUNKEN_SAILOR_7117)
        val NAILS = intArrayOf(Items.MITHRIL_NAILS_4822, Items.ADAMANTITE_NAILS_4823, Items.RUNE_NAILS_4824)
        const val PLANKS = 10
        const val NAILS_NEEDED = 90

        private val LETTER_TEXT = arrayOf(
            ScrollLine("To: Engineer Claus Mousetrap", 2),
            ScrollLine("This morning I received a complaint about your inability", 4),
            ScrollLine("to repair the Camp Tyras catapult, arriving without the", 5),
            ScrollLine("tools and materials required. To avoid further delay, I'll", 6),
            ScrollLine("repeat your instructions:", 7),
            ScrollLine("*The replacement must be made from MAHOGANY planks and at", 8),
            ScrollLine("least MITHRIL nails.", 9),
            ScrollLine("*You will need METAL PARTS, which have been ordered from", 10),
            ScrollLine("Roland, the dwarf scholar.", 11),
            ScrollLine("The pride of the King's Engineers is at stake, Claus.", 12),
            ScrollLine("SORT THIS MESS OUT!", 13),
            ScrollLine("Chief Engineer, Commander Measures", 15),
        )

        /** The chief engineer's letter (RuneScape wiki, Transcript:Engineer's letter). */
        fun readLetter(player: Player) = ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, LETTER_TEXT)

        fun nails(player: Player) = NAILS.sumOf { amountInInventory(player, it) }

        /** The schematics' third option: ten mahogany planks and ninety mithril-or-better nails become the ten parts. */
        fun makeParts(player: Player) {
            if (CatapultConstruction.hasAllWoodenParts(player)) {
                sendDialogue(player, "From the schematics, it looks like you already have all the wooden parts to repair the catapult.")
                return
            }
            if (!inInventory(player, Items.HAMMER_2347) || !inInventory(player, Items.SAW_8794) || !inInventory(player, Items.KNIFE_946)) {
                sendDialogue(player, "You do not have the tools needed to make the catapult parts.")
                return
            }
            if (amountInInventory(player, Items.MAHOGANY_PLANK_8782) < PLANKS || nails(player) < NAILS_NEEDED) {
                sendDialogue(player, "You need 10 mahogany planks and 90 mithril nails, or better, to make the catapult parts.")
                return
            }
            if (!removeItem(player, Item(Items.MAHOGANY_PLANK_8782, PLANKS))) return
            var owed = NAILS_NEEDED
            for (nail in NAILS) {
                val take = minOf(owed, amountInInventory(player, nail))
                if (take > 0 && removeItem(player, Item(nail, take))) owed -= take
            }
            CatapultConstruction.MAHOGANY_PARTS.filterNot { inInventory(player, it) }.forEach { addItemOrDrop(player, it) }
            animate(player, 898)
            CatapultConstruction.setStage(player, PARTS_MADE)
            sendDialogue(player, "You carefully make the wooden parts to repair the catapult.")
        }
    }

    override fun defineListeners() {
        on(GUARD, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CatapultGuardQuestDialogue(), node as NPC)
            return@on true
        }
        on(ENGINEER, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, EngineerDialogue(), node as NPC)
            return@on true
        }
        // Thaki keeps his old lines (TakiDwarfDialogue) outside the quest
        on(NPCs.THAKI_THE_DELIVERY_DWARF_7115, IntType.NPC, "talk-to") { player, node ->
            val stage = CatapultConstruction.stage(player)
            val owed = stage in SPOKEN_ROLAD until METAL_PARTS ||
                (stage in METAL_PARTS until BUILT && !inInventory(player, Items.METAL_CATAPULT_PARTS_12596))
            if (owed) DialogueLabeller.open(player, ThakiDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(SAILOR_ASLEEP + SAILOR, IntType.NPC, "talk-to") { player, _ ->
            sendDialogue(player, "You shake the snoring sailor by the shoulder. It doesn't look like he's going to wake up any time soon.")
            return@on true
        }
        on(SAILOR, IntType.NPC, "search") { player, _ ->
            when {
                inEquipmentOrInventory(player, Items.SAILORS_HAT_12595) -> sendDialogue(player, "You search the sailor's pockets but find nothing.")
                freeSlots(player) < 1 -> sendDialogue(player, "You find the sailor's hat in one of his pockets. You don't have room in your inventory for it.")
                else -> {
                    addItem(player, Items.SAILORS_HAT_12595)
                    sendItemDialogue(player, Items.SAILORS_HAT_12595, "You find the sailor's hat in one of his pockets. You put it in your inventory.")
                }
            }
            return@on true
        }
        on(Items.ENGINEERS_LETTER_12594, IntType.ITEM, "read") { player, _ ->
            readLetter(player)
            return@on true
        }
        on(Items.CATAPULT_SCHEMATICS_12593, IntType.ITEM, "read") { player, _ ->
            sendDialogueOptions(player, "What would you like to do?", "Study the required planks.", "Study the required nails.", "Make the repair parts.")
            addDialogueAction(player) { p, button ->
                when (button) {
                    2 -> sendDialogue(p, "It looks like you will need 10 planks to make the parts. It's unclear what type of wood these should be made from.")
                    3 -> sendDialogue(p, "It looks like you will need 90 nails to make the parts. It's unclear what type of metal these should be made from.")
                    4 -> makeParts(p)
                }
                return@addDialogueAction
            }
            return@on true
        }
    }
}
