package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Unhappy ghost: the ghost's tomb has been ransacked; return the antique ring on the floor to the jewellery box, mend the
 * broken pot and the damaged pillar (Construction), unlock the coffin (Thieving) and bless the remains (Prayer), and
 * the ghost is cheered (wiki). The template has the coffin, box, pot and pillar; the ring, the ghost (634's) and where
 * they lie, the ghost's moan and its crying are a fan server's; the levels and XP the room's.
 */
class UnhappyGhost(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The ghost looks happier, and you hear a click. All the doors in the room are now unlocked."
    var done = 0; private set
    lateinit var ghost: NPC
    override val once get() = listOf(Dg.obj634(RING))

    override fun start() {
        DungeonDrops.place(Dg.obj634(RING), 1, tile(5, 9))
        ghost = NPC(Dg.npc634(GHOST), tile(6, 9))
        ghost.isWalks = false
        ghost.init()
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (solved || !ghost.isActive) return true
                if (rnd.nextInt(5) == 0) animate(ghost, CRY)
                return false
            }
        })
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            PILLAR -> mend(p, s, PILLAR_MENDED, "pillar")
            POT -> mend(p, s, POT_MENDED, "pot")
            BOX -> {
                if (!removeItem(p, Dg.obj634(RING))) { sendMessage(p, "You don't have any jewellery to put in here."); return }
                animate(p, HANDS)
                task(s, BOX_FULL)
            }
            COFFIN -> {
                if (!can(p, Skills.THIEVING, "unlock this coffin")) return
                animate(p, HANDS)
                xp(p, Skills.THIEVING)
                task(s, COFFIN_OPEN)
            }
            COFFIN_OPEN -> {
                if (!can(p, Skills.PRAYER, "bless these remains")) return
                animate(p, HANDS)
                xp(p, Skills.PRAYER)
                task(s, COFFIN_BLESSED)
            }
        }
    }

    private fun mend(p: Player, s: Scenery, to: Int, what: String) {
        if (!can(p, Skills.CONSTRUCTION, "repair this $what")) return
        animate(p, MEND)
        xp(p, Skills.CONSTRUCTION)
        task(s, to)
    }

    private fun task(s: Scenery, to: Int) {
        SceneryBuilder.replace(s, s.transform(loc(to)))
        if (++done == TASKS) solve()
    }

    fun talk(p: Player) = sendNPCDialogue(p, ghost.id, "Woooo wooooo woooooooo wooo", if (solved) FacialExpression.HAPPY else FacialExpression.SAD)

    companion object {
        /** Frozen's (634's ids): the damaged pillar, broken pot, empty jewellery box, coffin; what each becomes. */
        const val PILLAR = 54591; const val PILLAR_MENDED = 54592
        const val POT = 54588; const val POT_MENDED = 54589
        const val BOX = 54587; const val BOX_FULL = 40173
        const val COFFIN = 54582; const val COFFIN_OPEN = 54583; const val COFFIN_BLESSED = 40172
        const val RING = 19879
        const val GHOST = 11246
        const val TASKS = 5
        private const val CRY = 860
        private const val MEND = 898
        private const val HANDS = 833
    }
}
