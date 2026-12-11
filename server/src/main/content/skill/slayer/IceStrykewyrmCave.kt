package content.skill.slayer

import content.quest.taleofthemuspah.MuspahCave
import content.quest.taleofthemuspah.MuspahIds
import core.api.addScenery
import core.api.getScenery
import core.api.removeScenery
import core.api.sendMessage
import core.api.teleport
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * The ice strykewyrms' cave, 601's square 53_88. In 2010, once The Tale of the Muspah was done, the Muspah's entry cave
 * showed a cave mouth by its waterfall (575's walls in front of it gone, the waterfall a tile north); with the pool's
 * east stream dammed the water stopped and Enter took the player in. The archway at the cave's south end led back.
 *
 * The Muspah's caves are a copy per player (MuspahCave), so the copy places the mouth ([open]) and the archway builds a
 * fresh copy with the player outside the mouth. The streams are open on every new copy, as the quest's are.
 */
class IceStrykewyrmCave : InteractionListener {
    override fun defineListeners() {
        on(CAVE, IntType.SCENERY, "enter") { player, _ ->
            val run = MuspahCave.current(player)
            if (run != null && MuspahCave.Stream.EAST !in run.blocked) {
                sendMessage(player, "Water pours over the cave mouth. Damming the stream east of the frozen pool would stop it.")
            } else {
                teleport(player, INSIDE)
            }
            true
        }
        on(ARCHWAY, IntType.SCENERY, "enter") { player, _ -> MuspahCave.enter(player, at = OUTSIDE); true }
    }

    companion object {
        const val CAVE = 63600
        const val ARCHWAY = 63601
        /** Inside the archway, at the cave's south end: a tile in from it, as the archway's wall bounds the tile against it. */
        val INSIDE: Location = Location.create(3435, 5647, 0)

        // in the Muspah caves' frame (575's square 13654; the bridged copy is the same caves)
        val MOUTH: Location = Location.create(3446, 5514, 0)
        val WALLS = (5514..5517).map { Location.create(3446, it, 0) }
        private const val WALL = 84
        private val WATERFALL = Location.create(3443, 5516, 0)
        /** Before the mouth, where the archway brings the player back. */
        val OUTSIDE: Location = Location.create(3445, 5515, 0)

        /** The copy's cave mouth as 601 has it: [local] places a Muspah-cave tile in the copy. */
        fun open(local: (Location) -> Location) {
            // 575's wall (84) has no options, so the copy flags it without storing it (LandscapeParser.flagScenery):
            // placed as a stored one, it can be taken away, flags and all
            for (w in WALLS) local(w).let { removeScenery(RegionManager.getObject(it.x, it.y, it.z, -1, 0) ?: addScenery(WALL, it, 0, 0)) }
            getScenery(local(MOUTH))?.let(::removeScenery)
            addScenery(CAVE, local(MOUTH), 1, 10)
            // the waterfall is flagged the same way; its tile is the way to the mouth past the stream's rock
            local(WATERFALL).let { at ->
                removeScenery(getScenery(at) ?: addScenery(MuspahIds.WATERFALL, at, 3, 10))
                addScenery(MuspahIds.WATERFALL, at.transform(0, 1, 0), 3, 10)
            }
        }
    }
}
