package content.quest.enlightenedjourney

import content.data.Quests
import content.quest.enlightenedjourney.BalloonConstructionCutscene
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.STAGE_WILLOW_BASKET
import core.api.MapArea
import core.api.addItem
import core.api.amountInInventory
import core.api.animate
import core.api.freeSlots
import core.api.getQuestStage
import core.api.hasLevelStat
import core.api.lock
import core.api.visualize
import core.api.openDialogue
import core.api.playAudio
import core.api.removeItem
import core.api.rewardXP
import core.api.sendMessage
import core.api.setAttribute
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Listeners for the Enlightened Journey quest.
 * @author Edith
 */

class EnlightenedJourneyListeners : InteractionListener, MapArea {
    companion object {
        private const val SOUND_CONSTRUCT_3248 = 3248
        private const val SOUND_RELEASE_BALLOON_3245 = 3245
        private const val ANIMATION_RELEASE_ORIGAMI_BALLOON_5142 = 5142
        private const val GRAPHIC_RELEASE_ORIGAMI_BALLOON_880 = 880
        private const val GRAPHIC_FLYING_ORIGAMI_BALLOON_882 = 882

        /** Dye -> coloured origami balloon (2009 item page; the black one takes black mushroom ink, there being no black dye). */
        val DYED_BALLOONS = linkedMapOf(
            Items.YELLOW_DYE_1765 to Items.YELLOW_BALLOON_9935,
            Items.BLUE_DYE_1767 to Items.BLUE_BALLOON_9936,
            Items.RED_DYE_1763 to Items.RED_BALLOON_9937,
            Items.ORANGE_DYE_1769 to Items.ORANGE_BALLOON_9938,
            Items.GREEN_DYE_1771 to Items.GREEN_BALLOON_9939,
            Items.PURPLE_DYE_1773 to Items.PURPLE_BALLOON_9940,
            Items.PINK_DYE_6955 to Items.PINK_BALLOON_9941,
            Items.BLACK_MUSHROOM_INK_4622 to Items.BLACK_BALLOON_9942,
        )
    }

    override fun defineListeners() {
        /** Make balloon structure. */
        onUseWith(IntType.ITEM, Items.PAPYRUS_970, Items.BALL_OF_WOOL_1759) { player, _, _ ->
            if (getQuestStage(player, Quests.ENLIGHTENED_JOURNEY) < EnlightenedJourney.STAGE_ORIGAMI_BALLOON) {
                return@onUseWith false
            }
            if (amountInInventory(player, Items.PAPYRUS_970) >= 1 &&
                amountInInventory(player, Items.BALL_OF_WOOL_1759) >= 1
            ) {
                removeItem(player, Item(Items.PAPYRUS_970, 1))
                removeItem(player, Item(Items.BALL_OF_WOOL_1759, 1))
                addItem(player, Items.BALLOON_STRUCTURE_9933, 1)
                playAudio(player, SOUND_CONSTRUCT_3248)
                sendMessage(player, "You create the origami balloon structure.")
            }
            return@onUseWith true
        }

        /** Make origami balloon. */
        onUseWith(IntType.ITEM, Items.CANDLE_36, Items.BALLOON_STRUCTURE_9933) { player, _, _ ->
            if (getQuestStage(player, Quests.ENLIGHTENED_JOURNEY) < EnlightenedJourney.STAGE_ORIGAMI_BALLOON) {
                return@onUseWith false
            }
            if (amountInInventory(player, Items.CANDLE_36) >= 1 &&
                amountInInventory(player, Items.BALLOON_STRUCTURE_9933) >= 1
            ) {
                removeItem(player, Item(Items.CANDLE_36, 1))
                removeItem(player, Item(Items.BALLOON_STRUCTURE_9933, 1))
                addItem(player, Items.ORIGAMI_BALLOON_9934, 1)
                playAudio(player, SOUND_CONSTRUCT_3248)
                rewardXP(player, Skills.CRAFTING, 35.0)
                sendMessage(player, "You create an origami balloon.")
            }
            return@onUseWith true
        }

        /** Make sandbag from sandpit. Entrana/Zanaris, Rellekka, Yanille, Dorgesh-Kaan. */
        onUseWith(IntType.SCENERY, Items.EMPTY_SACK_5418,
            Scenery.SAND_PIT_2645,
            Scenery.SAND_PIT_4373,
            Scenery.SANDPIT_10814,
            Scenery.SANDPIT_22726
        ) { player, _, _ ->
            if (removeItem(player, Item(Items.EMPTY_SACK_5418, 1))) {
                animate(player, 5155)
                addItem(player, Items.SANDBAG_9943, 1)
                sendMessage(player, "You fill the bag with sand.")
            }
            return@onUseWith true
        }

        /** Make sandbag from bucket of sand. */
        onUseWith(IntType.ITEM, Items.EMPTY_SACK_5418, Items.BUCKET_OF_SAND_1783) { player, _, _ ->
            if (amountInInventory(player, Items.EMPTY_SACK_5418) >= 1 && amountInInventory(player, Items.BUCKET_OF_SAND_1783) >= 1) {
                removeItem(player, Item(Items.EMPTY_SACK_5418, 1))
                removeItem(player, Item(Items.BUCKET_OF_SAND_1783, 1))
                addItem(player, Items.SANDBAG_9943, 1)
                addItem(player, Items.BUCKET_1925, 1)
                sendMessage(player, "You fill the bag with sand.")
            }
            return@onUseWith true
        }

        /** Using willow branches on the basket frame to construct the Entrana balloon. */
        onUseWith(IntType.SCENERY, Items.WILLOW_BRANCH_5933, Scenery.BASKET_19132) { player, _, _ ->
            if (getQuestStage(player, Quests.ENLIGHTENED_JOURNEY) != STAGE_WILLOW_BASKET) {
                return@onUseWith false
            }
            if (amountInInventory(player, Items.WILLOW_BRANCH_5933) < 12) {
                sendMessage(player, "You do not have enough willow branches.")
                return@onUseWith true
            }
            openDialogue(player, BalloonConstructionDialogue())
            return@onUseWith true
        }

        // academy: a black candle serves as the heat source as well (2009 item page: "an unlit candle or black candle")
        onUseWith(IntType.ITEM, Items.BLACK_CANDLE_38, Items.BALLOON_STRUCTURE_9933) { player, _, _ ->
            if (getQuestStage(player, Quests.ENLIGHTENED_JOURNEY) < EnlightenedJourney.STAGE_ORIGAMI_BALLOON) {
                return@onUseWith false
            }
            if (removeItem(player, Item(Items.BLACK_CANDLE_38, 1)) && removeItem(player, Item(Items.BALLOON_STRUCTURE_9933, 1))) {
                addItem(player, Items.ORIGAMI_BALLOON_9934, 1)
                playAudio(player, SOUND_CONSTRUCT_3248)
                rewardXP(player, Skills.CRAFTING, 35.0)
                sendMessage(player, "You create an origami balloon.")
            }
            return@onUseWith true
        }

        // academy: dye on an origami balloon colours it (Auguste: "If you use your origami balloon with any dye, you can
        // change the colour.")
        for ((dye, coloured) in DYED_BALLOONS) {
            onUseWith(IntType.ITEM, dye, Items.ORIGAMI_BALLOON_9934) { player, _, _ ->
                if (removeItem(player, Item(dye, 1)) && removeItem(player, Item(Items.ORIGAMI_BALLOON_9934, 1))) {
                    addItem(player, coloured, 1)
                    sendMessage(player, "You dye the origami balloon.")
                }
                return@onUseWith true
            }
        }

        // academy: a tinderbox on any origami balloon releases it: it floats up and burns, for 20 Firemaking xp (Auguste:
        // "You can release the balloon and watch it float in the air, just use a tinderbox on it.")
        onUseWith(IntType.ITEM, Items.TINDERBOX_590, Items.ORIGAMI_BALLOON_9934, *DYED_BALLOONS.values.toIntArray()) { player, _, with ->
            if (!hasLevelStat(player, Skills.FIREMAKING, 20)) {
                sendMessage(player, "You need a Firemaking level of 20 to release an origami balloon.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(with.id, 1))) return@onUseWith true
            lock(player, 3)
            visualize(player, ANIMATION_RELEASE_ORIGAMI_BALLOON_5142, GRAPHIC_RELEASE_ORIGAMI_BALLOON_880)
            playAudio(player, SOUND_RELEASE_BALLOON_3245)
            val from = player.location
            val to = from.transform(player.direction.stepX * 5, player.direction.stepY * 5, 0)
            Projectile.create(from, to, GRAPHIC_FLYING_ORIGAMI_BALLOON_882, 0, 50, 0, 250, 0, 0).send()
            rewardXP(player, Skills.FIREMAKING, 20.0)
            sendMessage(player, "You release the origami balloon. It floats up into the air and burns away.")
            return@onUseWith true
        }

        /** Split cap and goggles back into bomber cap and gnome goggles. */
        on(Items.CAP_AND_GOGGLES_9946, IntType.ITEM, "split") { player, _ ->
            if (freeSlots(player) < 1) {
                sendMessage(player, "You need some free inventory space to do that.")
                return@on true
            }

            if (removeItem(player, Item(Items.CAP_AND_GOGGLES_9946, 1))) {
                addItem(player, Items.BOMBER_CAP_9945, 1)
                addItem(player, Items.GNOME_GOGGLES_9472, 1)
            }
            return@on true
        }
    }

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(ZoneBorders(2909, 3388, 2973, 3452, 0))
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return

        if (getQuestStage(player, Quests.ENLIGHTENED_JOURNEY) >= EnlightenedJourney.STAGE_COMPLETE) {
            setAttribute(player, EnlightenedJourney.ATTRIBUTE_TAVERLEY_AUGUSTE_REPLACED, true)
        }
    }

}

class BalloonConstructionDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npc(NPCs.AUGUSTE_5049, "Great! Let me just put it all together and we'll be ready",
                "for lift off! Speak to me again in a moment.").also { stage++ }

            1 -> {
                if (amountInInventory(player!!, Items.WILLOW_BRANCH_5933) < 12) {
                    sendMessage(player!!, "You do not have enough willow branches.")
                    end()
                    return
                }
                if (removeItem(player!!, Item(Items.WILLOW_BRANCH_5933, 12))) {
                    end()
                    BalloonConstructionCutscene(player!!).start()
                }
            }
        }
    }
}