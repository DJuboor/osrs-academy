package content.quest.deviousminds

import content.quest.deviousminds.DeviousMinds.Companion.HAVE_ORB
import content.quest.deviousminds.DeviousMinds.Companion.STARTED
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * Devious Minds' objects and items: the monk and his body at Paterdomus (both spawns are varbit 1467's), Doric's
 * whetstone, stringing the slender blade, hiding the orb in an essence pouch, and the Entrana altar that starts the
 * theft. Box texts are the transcript's; where the transcript is silent (a level too low, a decayed pouch, a pouch
 * still holding essence, Fill on the orb pouch) the line is this world's and says so in the report.
 */
class DeviousMindsListeners : InteractionListener {

    companion object {
        const val ANIM_GRIND = 2999          // DEVIOUS_HUMAN_WHETSTONE
        const val ANIM_WHETSTONE = 2998      // DEVIOUS_WHETSTONE_SPIN_SPARKS, the stone itself

        /**
         * Doric's whetstone, after the transcript's Yes: the two-hander becomes the slender blade. Smithing 65,
         * boostable; the stone and the player animate and the grinding sound plays.
         */
        fun grind(player: Player) {
            if (!inInventory(player, Items.MITHRIL_2H_SWORD_1315)) return
            lock(player, 4)
            animate(player, ANIM_GRIND)
            playAudio(player, Sounds.DEVIOUS_GRIND_1485)
            core.game.world.map.RegionManager.getObject(WHETSTONE_AT)?.let { animateScenery(player, it, ANIM_WHETSTONE) }
            runTask(player, 3) {
                if (!removeItem(player, Items.MITHRIL_2H_SWORD_1315)) return@runTask
                addItemOrDrop(player, DeviousMinds.SLENDER_BLADE)
                sendItemDialogue(player, DeviousMinds.SLENDER_BLADE, "You grind the blade until it's slender and flexible.")
            }
        }

        val WHETSTONE_AT: core.game.world.map.Location = core.game.world.map.Location.create(2953, 3451, 0)

        // essence pouches by what they say to the orb
        private const val SMALL = Items.SMALL_POUCH_5509
        private val MEDIUM = intArrayOf(Items.MEDIUM_POUCH_5510, 5511)
        private const val LARGE_DECAYED = 5513
        private val GIANT = intArrayOf(Items.GIANT_POUCH_5514, 5515)
    }

    override fun defineListeners() {
        // The monk outside Paterdomus, and the body that replaces him (each spawn morphs by varbit 1467)
        on(intArrayOf(DeviousMinds.MONK, DeviousMinds.MONK_SHOWN), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, DeviousMonkDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(DeviousMinds.DEAD_MONK, DeviousMinds.DEAD_MONK_SHOWN), IntType.NPC, "search") { player, node ->
            DialogueLabeller.open(player, DeadMonkDialogue(), node as NPC)
            return@on true
        }

        // Doric's whetstone
        onUseWith(IntType.SCENERY, Items.MITHRIL_2H_SWORD_1315, org.rs09.consts.Scenery.DORIC_S_WHETSTONE_10641) { player, _, _ ->
            if (DeviousMinds.stage(player) != STARTED) return@onUseWith false
            if (!hasLevelDyn(player, Skills.SMITHING, 65)) {
                sendMessage(player, "You need a Smithing level of 65 to grind this blade.")
                return@onUseWith true
            }
            openDialogue(player, WhetstoneDialogue())
            return@onUseWith true
        }

        // Stringing the slender blade into the bow-sword (Fletching 50, boostable)
        onUseWith(IntType.ITEM, Items.BOW_STRING_1777, DeviousMinds.SLENDER_BLADE) { player, _, _ ->
            if (!hasLevelDyn(player, Skills.FLETCHING, 50)) {
                sendMessage(player, "You need a Fletching level of 50 to string this blade.")
                return@onUseWith true
            }
            if (!removeItem(player, Items.BOW_STRING_1777) || !removeItem(player, DeviousMinds.SLENDER_BLADE)) return@onUseWith true
            addItemOrDrop(player, DeviousMinds.BOW_SWORD)
            sendItemDialogue(player, DeviousMinds.BOW_SWORD, "You add a string to the slender blade, turning it into a bow-sword.")
            return@onUseWith true
        }

        // The orb into an essence pouch: only a whole large pouch takes it
        onUseWith(IntType.ITEM, DeviousMinds.ORB, SMALL, *MEDIUM, DeviousMinds.LARGE_POUCH, LARGE_DECAYED, *GIANT) { player, _, with ->
            when (with.id) {
                SMALL -> sendDialogue(player, "That's far too small to fit the orb in!")
                in MEDIUM -> sendDialogue(player, "That's too small to fit the orb in!")
                in GIANT -> sendDialogue(player, "That's too big to safely carry the orb in!")
                LARGE_DECAYED -> sendDialogue(player, "Your pouch has decayed too much to keep the orb safe.")
                DeviousMinds.LARGE_POUCH -> hideOrb(player)
            }
            return@onUseWith true
        }

        // The pouch with the orb in it
        on(DeviousMinds.ORB_POUCH, IntType.ITEM, "check") { player, _ ->
            sendDoubleItemDialogue(player, DeviousMinds.ORB_POUCH, DeviousMinds.ORB, "There is a glowing orb in the pouch.")
            return@on true
        }
        on(DeviousMinds.ORB_POUCH, IntType.ITEM, "empty") { player, _ ->
            if (freeSlots(player) < 1) {
                sendMessage(player, "You don't have enough inventory space.")
                return@on true
            }
            if (!removeItem(player, DeviousMinds.ORB_POUCH)) return@on true
            addItemOrDrop(player, DeviousMinds.LARGE_POUCH)
            addItemOrDrop(player, DeviousMinds.ORB)
            sendDoubleItemDialogue(player, DeviousMinds.LARGE_POUCH, DeviousMinds.ORB, "You remove the orb from the pouch.")
            return@on true
        }
        on(DeviousMinds.ORB_POUCH, IntType.ITEM, "fill") { player, _ ->
            sendMessage(player, "The orb leaves no room in the pouch for essence.")
            return@on true
        }

        // Entrana's altar: the bare orb is refused, the pouch starts the theft
        onUseWith(IntType.SCENERY, DeviousMinds.ORB, *DeviousMinds.ALTAR_IDS) { player, _, with ->
            if (with.location != DeviousMinds.ALTAR_AT) return@onUseWith false
            sendDialogue(player, "You should probably put that in a pouch or it might get damaged!")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, DeviousMinds.ORB_POUCH, *DeviousMinds.ALTAR_IDS) { player, _, with ->
            if (with.location != DeviousMinds.ALTAR_AT || DeviousMinds.stage(player) != HAVE_ORB) return@onUseWith false
            if (!removeItem(player, DeviousMinds.ORB_POUCH)) return@onUseWith true
            DeviousMinds.setStage(player, DeviousMinds.CUTSCENE)
            RelicTheftCutscene(player).start()
            return@onUseWith true
        }
    }

    /**
     * The orb goes into the large pouch, which becomes the glowing one. The pouch must be empty of essence (its store
     * is kept per pouch type and would be lost with the pouch) and usable at the player's Runecrafting level.
     */
    private fun hideOrb(player: Player) {
        val pouches = player.pouchManager
        if (!pouches.checkRequirement(DeviousMinds.LARGE_POUCH)) {
            sendMessage(player, "You need level 50 Runecrafting to use this pouch.")
            return
        }
        if ((pouches.pouches[DeviousMinds.LARGE_POUCH]?.container?.itemCount() ?: 0) > 0) {
            sendMessage(player, "You need to empty the essence out of the pouch first.")
            return
        }
        if (!removeItem(player, DeviousMinds.ORB) || !removeItem(player, DeviousMinds.LARGE_POUCH)) return
        addItemOrDrop(player, DeviousMinds.ORB_POUCH)
        sendItemDialogue(player, DeviousMinds.ORB_POUCH, "You hide the orb in the pouch.")
    }
}
