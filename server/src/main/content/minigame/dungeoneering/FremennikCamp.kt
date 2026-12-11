package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.update.flag.context.Graphics

/**
 * Fremennik camp: a Fremennik scout setting up a camp; cook his crate of raw fish, smith his crate of bars into
 * battleaxes and fletch his crate of logs into bows, and he unlocks the doors (wiki, Dungeoneering/puzzles; the
 * template has the three crates, a fire, a furnace and anvils). Ours (a fan server's): the scout stands at template
 * tile (8, 5); each crate takes the room's level in its skill (and a hammer or a knife), turns into its full crate and
 * gives the room's xp; his talk and lines are the fan server's, and he hands out the knife and, as the wiki has it, the
 * hammer too.
 */
class FremennikCamp(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The Fremennik scout unlocks the doors."
    var done = 0; private set
    lateinit var scout: NPC

    override fun start() {
        scout = NPC(Dg.npc(SCOUT), tile(8, 5))
        scout.isWalks = false
        scout.init()
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val job = JOBS.firstOrNull { it.crate == Dg.loc601(s.id) } ?: return
        val need = level(job.skill)
        if (getStatLevel(p, job.skill) < need) {
            sendMessage(p, "You need a ${Skills.SKILL_NAME[job.skill].lowercase()} level of $need to ${job.verb}."); return
        }
        job.tool?.let { tool ->
            if (!inInventory(p, Supplies.byName.getValue(tool))) { sendMessage(p, "You need a ${tool.lowercase()} to ${job.verb}."); return }
        }
        animate(p, job.anim)
        job.spot?.let { p.graphics(Graphics(it)) }
        xp(p, job.skill)
        SceneryBuilder.replace(s, Scenery(loc(job.full), s.location, s.type, s.rotation))
        if (++done == JOBS.size) {
            solve()
            talk(p)
        }
    }

    /** The scout's talk: the tools while the camp is unready, his thanks once it is. */
    fun talk(p: Player) {
        if (solved) {
            sendNPCDialogue(p, Dg.npc(SCOUT), "Wonderful! That was the last of them. As promised, I'll unlock the door for you.", FacialExpression.HAPPY)
            return
        }
        sendNPCDialogue(p, Dg.npc(SCOUT), "Need some tools?", FacialExpression.HALF_ASKING)
        for (tool in listOf("Knife", "Hammer")) {
            val id = Supplies.byName.getValue(tool)
            if (!inInventory(p, id)) { addItemOrDrop(p, id); sendMessage(p, "The scout hands you a ${tool.lowercase()}.") }
        }
    }

    /** A crate's job: the crate, the full one it becomes, its skill, tool, animation and spot. */
    class Job(val crate: Int, val full: Int, val skill: Int, val verb: String, val tool: String?, val anim: Int, val spot: Int?)

    companion object {
        const val SCOUT = 11001
        val JOBS = listOf(
            Job(49522, 49525, Skills.COOKING, "cook these fish", null, 897, null),
            Job(49528, 49531, Skills.SMITHING, "smith these battleaxes", "Hammer", 898, 2123),
            Job(49534, 49537, Skills.FLETCHING, "fletch these bows", "Knife", 1248, null),
        )
    }
}
