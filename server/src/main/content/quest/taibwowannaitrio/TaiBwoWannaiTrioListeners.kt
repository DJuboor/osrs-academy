package content.quest.taibwowannaitrio

import content.skill.cooking.CookingRewrite
import content.quest.taibwowannaitrio.TaiBwoWannaiTrio.Companion as Q
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery

/**
 * Tai Bwo Wannai Trio's people, items and objects, translated from the 2004 script: the talk-to and use-item hooks
 * of Timfraku, his sons and Lubufu (their lines are in [TaiBwoWannaiTrioDialogues.kt]), Tinsay's three recipes, the
 * karambwan vessel and its poison, the huts' bamboo doors and the rule at Lubufu's fishing spot.
 */
class TaiBwoWannaiTrioListeners : InteractionListener {

    companion object {
        /** Agility potions by dose: index + 1 doses. */
        val AGILITY_POTIONS = intArrayOf(3038, 3036, 3034, 3032)
        const val BAMBOO_DOOR = 779
        val TAMAYUS = intArrayOf(Q.TAMAYU, Q.TAMAYU_VILLAGE, 2487, 2488)
        val TIADECHES = intArrayOf(Q.TIADECHE, Q.TIADECHE_VILLAGE, 2483, 2484)
        val TINSAYS = intArrayOf(Q.TINSAY, Q.TINSAY_VILLAGE, 2486)
        private val VILLAGE = core.game.world.map.zone.ZoneBorders(2770, 3040, 2820, 3100)

        fun inVillage(player: Player) = VILLAGE.insideBorder(player)
        /** The man the player sees, so the dialogue shows his head and not the wrapper's. */
        fun shown(player: Player, node: core.game.node.Node): NPC = (node as NPC).getShownNPC(player)
        const val BLACK_SPEAR = 4580
        const val BLACK_SPEAR_KP = 4584

        /** Plain spear to its karambwan-poisoned form: bronze to dragon are 1237..1249 to 3170..3176. */
        val KP_SPEARS: Map<Int, Int> = (0..6).associate { (1237 + it * 2) to (3170 + it) } + (BLACK_SPEAR to BLACK_SPEAR_KP)

        /** Paste on bones: (bones, paste) to the pasty bones it makes. */
        val PASTY = mapOf(
            (Q.JOGRE_BONES to Q.RAW_KARAMBWANJI_PASTE) to Q.BONES_RAW_PASTE,
            (Q.JOGRE_BONES to Q.COOKED_KARAMBWANJI_PASTE) to Q.BONES_COOKED_PASTE,
            (Q.BURNT_JOGRE_BONES to Q.RAW_KARAMBWANJI_PASTE) to Q.BURNT_BONES_RAW_PASTE,
            (Q.BURNT_JOGRE_BONES to Q.COOKED_KARAMBWANJI_PASTE) to Q.BURNT_BONES_COOKED_PASTE
        )

        /**
         * The rule at a karambwan fishing spot, asked by the fishing listener before a cast. Lubufu guards his own spot
         * until the player is his apprentice, and again once the quest has ruined him; anywhere, the vessel is useless
         * to someone he has not taught. A vessel already loaded for Tiadeche is tipped out to fish with.
         */
        @JvmStatic
        fun mayFishKarambwan(player: Player, spot: NPC): Boolean {
            if (spot.id == Q.LUBUFU_SPOT) {
                val line = when {
                    Q.stage(player) >= Q.COMPLETE -> "You deceived me you confoundering dolt! Because of you, my entire business is ruined! Don't you dare touch my fishing spot!"
                    Q.lubufu(player) < Q.LUBUFU_COMPLETE -> "Keep off my fishing spot, whippersnapper!"
                    else -> null
                }
                if (line != null) {
                    sendNPCDialogue(player, Q.LUBUFU, line, FacialExpression.ANGRY)
                    return false
                }
            }
            if (!Q.knowsVessel(player)) {
                sendDialogue(player, "You don't even know how to use the vessel!")
                return false
            }
            if (!inInventory(player, Q.VESSEL) && inInventory(player, Q.LOADED_VESSEL) && removeItem(player, Q.LOADED_VESSEL)) {
                addItemOrDrop(player, Q.VESSEL)
                addItemOrDrop(player, Q.RAW_KARAMBWANJI)
            }
            return true
        }

        /** Combining two inventory items into one, with the script's message. */
        fun combine(player: Player, a: Int, b: Int, product: Int, message: String): Boolean {
            if (!inInventory(player, a) || !inInventory(player, b)) return false
            removeItem(player, a)
            removeItem(player, b)
            addItemOrDrop(player, product)
            sendMessage(player, message)
            return true
        }

        /** Pasty bones on a fire or range: raw paste marinates, cooked paste explodes, marinated bones are done. */
        fun cookBones(player: Player, bones: Int): Boolean {
            when (bones) {
                Q.BURNT_BONES_MARINATED, Q.BONES_MARINATED ->
                    sendDialogue(player, "The jogre bones are already marinated! They don't need any more cooking.")
                Q.BURNT_BONES_COOKED_PASTE, Q.BONES_COOKED_PASTE -> {
                    if (getStatLevel(player, Skills.COOKING) < 30) {
                        sendDialogue(player, "You need a Cooking level of 30 to cook jogre bones covered in cooked karambwanji paste.")
                    } else if (removeItem(player, bones)) {
                        animate(player, 883)
                        sendMessage(player, "The cooked karambwanji paste catches fire and explodes.")
                        addItemOrDrop(player, 592)
                        impact(player, 2)
                    }
                }
                else -> {
                    if (getStatLevel(player, Skills.COOKING) < 30) {
                        sendDialogue(player, "You need a Cooking level of 30 to cook jogre bones covered in raw karambwanji paste.")
                    } else if (removeItem(player, bones)) {
                        animate(player, 883)
                        addItemOrDrop(player, if (bones == Q.BURNT_BONES_RAW_PASTE) Q.BURNT_BONES_MARINATED else Q.BONES_MARINATED)
                        sendMessage(player, "You cook the bones in the karambwanji paste until they are marinated.")
                    }
                }
            }
            return true
        }
    }

    override fun defineListeners() {
        // People. The cache wraps the sons in NPCs that show them by the quest's config (2483 and 2487 in the jungle
        // until the quest is done, 2484, 2486 and 2488 in the village afterwards; 2488 shows the jungle Tamayu's id), so
        // each listener takes every id of its man and tells jungle from village by where the player stands.
        on(Q.TIMFRAKU, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TimfrakuDialogue(), node as NPC)
            return@on true
        }
        on(TAMAYUS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (inVillage(player)) TamayuVillageDialogue() else TamayuDialogue(), shown(player, node))
            return@on true
        }
        on(TIADECHES, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (inVillage(player)) TiadecheVillageDialogue() else TiadecheDialogue(), shown(player, node))
            return@on true
        }
        on(TINSAYS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (inVillage(player)) TinsayVillageDialogue() else TinsayDialogue(), shown(player, node))
            return@on true
        }
        on(Q.LUBUFU, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LubufuDialogue(), node as NPC)
            return@on true
        }
        // A son's stall trades once he has paid his reward; before that Trade is Talk-to, as in the script
        on(TAMAYUS + TIADECHES, IntType.NPC, "trade") { player, node ->
            val tamayu = node.id in TAMAYUS
            val stall = if (tamayu) Q.TAMAYU_VILLAGE else Q.TIADECHE_VILLAGE
            if (Q.trades(player, stall)) openNpcShop(player, stall)
            else DialogueLabeller.open(player, if (tamayu) TamayuVillageDialogue() else TiadecheVillageDialogue(), shown(player, node))
            return@on true
        }

        // Items used on Tamayu: a monkey to skin, agility potion and a spear for the hunt
        onUseAnyWith(IntType.NPC, *TAMAYUS) { player, used, with ->
            if (Q.stage(player) < Q.STARTED || inVillage(player)) return@onUseAnyWith false
            val name = used.name.lowercase()
            val tamayu = Q.tamayu(player)
            val entry = when {
                used.id == Q.MONKEY_CORPSE || used.id == Q.STUFFED_MONKEY -> if (tamayu < Q.TAMAYU_COMPLETE) "no_skin" else "skin"
                used.id in AGILITY_POTIONS -> when {
                    tamayu != Q.TAMAYU_WATCHED -> "no_potion"
                    Q.agility(player) >= 4 -> "agile_enough"
                    else -> "potion"
                }
                name.contains("spear") -> if (tamayu != Q.TAMAYU_WATCHED) "no_weapon" else "spear"
                tamayu == Q.TAMAYU_COMPLETE -> "no_need"
                else -> return@onUseAnyWith false
            }
            DialogueLabeller.open(player, TamayuDialogue(entry, used.id), shown(player, with))
            return@onUseAnyWith true
        }

        // Items used on Tiadeche: bait, the vessel, and the crafting manual
        onUseWith(IntType.NPC, intArrayOf(Q.RAW_KARAMBWAN, Q.COOKED_KARAMBWAN, Q.POISON_KARAMBWAN, Q.RAW_KARAMBWANJI, Q.VESSEL, Q.LOADED_VESSEL, Q.CRAFTING_MANUAL), *TIADECHES) { player, used, with ->
            if (inVillage(player)) return@onUseWith false
            val tiadeche = Q.tiadeche(player)
            val entry = when {
                tiadeche == Q.TIADECHE_MANUAL_IN_HAND && used.id == Q.CRAFTING_MANUAL -> "give_manual"
                tiadeche != Q.TIADECHE_WANTS_KARAMBWAN -> return@onUseWith false
                used.id == Q.RAW_KARAMBWANJI -> "karambwanji"
                used.id == Q.VESSEL -> "empty_vessel"
                used.id == Q.LOADED_VESSEL -> "loaded_vessel"
                used.id == Q.CRAFTING_MANUAL -> return@onUseWith false
                else -> "refuse_karambwan"
            }
            DialogueLabeller.open(player, TiadecheDialogue(entry), shown(player, with))
            return@onUseWith true
        }

        // Items used on Tinsay: his three orders, right or wrong, and a vessel to study
        onUseWith(IntType.NPC, intArrayOf(Q.VESSEL, Q.LOADED_VESSEL, Q.RUM_SLICED_BANANA, Q.RUM_WHOLE_BANANA, Q.SEAWEED_SANDWICH, Q.STUFFED_MONKEY, Q.BURNT_BONES_MARINATED) +
            TinsayDialogue.WRONG_BONES.keys.toIntArray(), *TINSAYS) { player, used, with ->
            if (inVillage(player)) return@onUseWith false
            val tinsay = Q.tinsay(player)
            val entry = when (used.id) {
                Q.VESSEL, Q.LOADED_VESSEL -> "vessel"
                Q.RUM_SLICED_BANANA -> if (tinsay == Q.TINSAY_WANTS_RUM) "give_rum" else null
                Q.RUM_WHOLE_BANANA -> if (tinsay == Q.TINSAY_WANTS_RUM) "whole_banana" else null
                Q.SEAWEED_SANDWICH -> if (tinsay == Q.TINSAY_WANTS_SANDWICH) "give_sandwich" else null
                Q.STUFFED_MONKEY -> if (tinsay == Q.TINSAY_WANTS_SANDWICH) "stuffed_monkey" else null
                Q.BURNT_BONES_MARINATED -> if (tinsay == Q.TINSAY_WANTS_BONES) "give_bones" else null
                else -> if (tinsay == Q.TINSAY_WANTS_BONES) "wrong_${used.id}" else null
            } ?: return@onUseWith false
            DialogueLabeller.open(player, TinsayDialogue(entry, used.id), shown(player, with))
            return@onUseWith true
        }

        // Karambwanji used on Lubufu while he is owed bait
        onUseWith(IntType.NPC, Q.RAW_KARAMBWANJI, Q.LUBUFU) { player, _, with ->
            if (Q.lubufu(player) !in Q.LUBUFU_FETCH until Q.LUBUFU_GIVEN) return@onUseWith false
            DialogueLabeller.open(player, LubufuDialogue("give"), with as NPC)
            return@onUseWith true
        }

        // Tinsay's banana in Karamjan rum: sliced with a knife goes in, a whole one only blocks the neck
        // (knife on banana is FruitCuttingListener's, which already makes the sliced banana)
        onUseWith(IntType.ITEM, Q.KARAMJAN_RUM, Q.SLICED_BANANA) { player, _, _ ->
            combine(player, Q.KARAMJAN_RUM, Q.SLICED_BANANA, Q.RUM_SLICED_BANANA, "You add the banana slices to the Karamjan rum.")
        }
        onUseWith(IntType.ITEM, Q.KARAMJAN_RUM, Q.BANANA) { player, _, _ ->
            animate(player, 1195)
            combine(player, Q.KARAMJAN_RUM, Q.BANANA, Q.RUM_WHOLE_BANANA, "You stuff the banana into the neck of the bottle. You begin to wonder why.")
        }

        // His seaweed in monkey skin sandwich: Tamayu skins the monkey; seaweed in the corpse only stuffs it
        onUseWith(IntType.ITEM, Q.SEAWEED, Q.MONKEY_CORPSE) { player, _, _ ->
            combine(player, Q.SEAWEED, Q.MONKEY_CORPSE, Q.STUFFED_MONKEY, "You stuff the seaweed into the monkey corpse, creating a stuffed monkey.")
        }
        onUseWith(IntType.ITEM, Q.SEAWEED, Q.MONKEY_SKIN) { player, _, _ ->
            combine(player, Q.SEAWEED, Q.MONKEY_SKIN, Q.SEAWEED_SANDWICH, "You sandwich the seaweed into the monkey skin.")
        }
        onUseWith(IntType.ITEM, Q.KNIFE, Q.MONKEY_CORPSE) { player, _, _ ->
            sendMessage(player, "You don't know how to skin a monkey ... yet.")
            return@onUseWith true
        }
        on(Q.SEAWEED_SANDWICH, IntType.ITEM, "eat") { player, _ ->
            sendMessage(player, "You really, really do not want to eat that.")
            return@on true
        }

        // His burnt jogre bones marinated in karambwanji: paste on the bones, then the bones on a fire
        onUseWith(IntType.ITEM, intArrayOf(Q.RAW_KARAMBWANJI_PASTE, Q.COOKED_KARAMBWANJI_PASTE), Q.JOGRE_BONES, Q.BURNT_JOGRE_BONES) { player, used, with ->
            val product = PASTY[with.id to used.id] ?: return@onUseWith false
            val paste = if (used.id == Q.RAW_KARAMBWANJI_PASTE) "raw" else "cooked"
            val bones = if (with.id == Q.JOGRE_BONES) "Jogre bones" else "burnt Jogre bones"
            combine(player, used.id, with.id, product, "You smother the $paste Karambwanji paste over the $bones.")
        }
        onUseWith(IntType.SCENERY, intArrayOf(Q.BURNT_BONES_RAW_PASTE, Q.BURNT_BONES_COOKED_PASTE, Q.BURNT_BONES_MARINATED, Q.BONES_RAW_PASTE, Q.BONES_COOKED_PASTE, Q.BONES_MARINATED),
            *CookingRewrite.COOKING_OBJs.distinct().toIntArray()) { player, used, _ ->
            cookBones(player, used.id)
        }

        // The karambwan vessel is loaded with a raw karambwanji
        onUseWith(IntType.ITEM, Q.RAW_KARAMBWANJI, Q.VESSEL) { player, _, _ ->
            if (removeItem(player, Item(Q.RAW_KARAMBWANJI, 1)) && removeItem(player, Q.VESSEL)) {
                addItemOrDrop(player, Q.LOADED_VESSEL)
                sendMessage(player, "You load the Karambwan vessel with the raw Karambwanji.")
            }
            return@onUseWith true
        }

        // Karambwan poison: the paste of a poorly cooked karambwan on a spear, and the cleaning cloth to take it off
        onUseWith(IntType.ITEM, Q.POISON_KARAMBWAN_PASTE, *KP_SPEARS.keys.toIntArray()) { player, used, with ->
            if (removeItem(player, used.id) && removeItem(player, with.id)) {
                addItemOrDrop(player, KP_SPEARS.getValue(with.id))
                sendMessage(player, "You smear the Karambwan paste over the ${with.name.lowercase()}.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, 3188, *KP_SPEARS.values.toIntArray()) { player, _, with ->
            val plain = KP_SPEARS.entries.first { it.value == with.id }.key
            if (removeItem(player, with.id)) {
                addItemOrDrop(player, plain)
                sendMessage(player, "You wipe the Karambwan paste off the spear.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, intArrayOf(Q.RAW_KARAMBWAN, Q.COOKED_KARAMBWAN, Q.POISON_KARAMBWAN), *KP_SPEARS.keys.toIntArray()) { player, _, _ ->
            sendPlayerDialogue(player, "This blasted Karambwan just falls off the spear! My life is becoming such a grind...")
            return@onUseWith true
        }

        // The sons' huts in the village
        on(BAMBOO_DOOR, IntType.SCENERY, "open") { player, node ->
            if (!Q.villageFriend(player)) sendMessage(player, "You do not have permission to enter here")
            else handleAutowalkDoor(player, node as Scenery)
            return@on true
        }
    }
}
