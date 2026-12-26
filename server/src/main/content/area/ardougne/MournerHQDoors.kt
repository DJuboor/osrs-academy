package content.area.ardougne

// import core.api.hasAnItem
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
// import org.rs09.consts.Items
import org.rs09.consts.Scenery

class MournerHQDoors : InteractionListener {

    override fun defineListeners() {
        // Front door
        on(Scenery.DOOR_2036, IntType.SCENERY, "open"){ player, node->
            // academy: one rule for the three quests that use this door. Mourning's End Part I lets in the mourner's outfit
            // once Arianwyn has asked for it; Biohazard lets in its doctor and decides everyone else.
            if (!content.quest.mourningsendparti.MourningsEndListeners.frontDoor(player, node.asScenery()))
                content.quest.biohazard.BiohazardListeners.headquartersDoor(player, node.asScenery())
            return@on true
        }

        on(Scenery.TRAPDOOR_8783, IntType.SCENERY, "open"){ player, _->
            // https://youtu.be/P-ns2kyvIGs?si=_DfI-V8KCyNoRtss&t=560
            // academy: the basement is the mourners' (Mourning's End Part I): the outfit, once Arianwyn has asked for it
            content.quest.mourningsendparti.MourningsEndListeners.trapdoor(player)
            return@on true
        }
    }
}