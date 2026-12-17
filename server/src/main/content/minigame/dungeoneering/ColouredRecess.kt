package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.map.RegionManager

/**
 * Coloured recess: four coloured recesses, four plain blocks about the room and a wall of vials; push or pull a block
 * onto each recess and use its colour's vial on it (wiki, Dungeoneering/puzzles: Strength and Herblore; build 634's).
 * Ours (a fan server's): the blocks start on random free tiles of the floor between template 4 and 11; a push moves a
 * block a tile away from you and a pull a tile toward you, you following, never off that floor, onto a blocked tile,
 * another block or a party member; the shelves give the vial asked for, or one in five go off in your hands for a
 * quarter of your life points; each colour colours one plain block, and the room is solved once every block stands on
 * its colour's recess. The skills are the room's levels: Strength to move a block, Herblore to colour one.
 */
class ColouredRecess(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click. All the doors in the room are now unlocked."
    /** The blocks and their colours (-1 plain, else an index into [RECESSES]). */
    val blocks = ArrayList<NPC>()
    val colour = IntArray(4) { -1 }
    private val used = BooleanArray(4)

    override fun start() {
        while (blocks.size < 4) {
            val x = 4 + rnd.nextInt(8); val y = 4 + rnd.nextInt(8)
            val l = tile(x, y)
            if (RegionManager.isClipped(l) || blocks.any { it.location == l }) continue
            val n = NPC(Dg.npc634(BLOCK), l)
            n.isWalks = false
            n.isNeverWalks = true
            n.init()
            RegionManager.addClippingFlag(l, false, BLOCKED)
            blocks += n
        }
    }

    /** [p] pushes (or pulls) the block [n] a tile. */
    fun move(p: Player, n: NPC, push: Boolean) {
        if (n !in blocks) return
        val need = level(Skills.STRENGTH)
        if (getStatLevel(p, Skills.STRENGTH) < need) { sendMessage(p, "You need a Strength level of $need to move the block."); return }
        val ax = n.location.x - p.location.x; val ay = n.location.y - p.location.y
        if (kotlin.math.abs(ax) + kotlin.math.abs(ay) != 1) { sendMessage(p, "You need to stand beside the block to move it."); return }
        val dx = if (push) ax else -ax; val dy = if (push) ay else -ay
        val to = n.location.transform(dx, dy, 0)
        val stand = p.location.transform(dx, dy, 0)
        if ((4..11).none { x -> (4..11).any { y -> tile(x, y) == to } }) { sendMessage(p, "You cannot push the block there."); return }
        val clear = { l: core.game.world.map.Location -> blocks.none { it.location == l } }
        if (!clear(to) || (!push && !clear(stand))) { sendMessage(p, "A block is blocking the way."); return }
        if (RegionManager.isClipped(to) || (!push && RegionManager.isClipped(stand))) { sendMessage(p, "Something is blocking the way."); return }
        if (dungeon.players.any { it != p && it.location == to }) { sendMessage(p, "A party member is blocking the way."); return }
        RegionManager.removeClippingFlag(n.location, false, BLOCKED)
        n.walkingQueue.reset()
        n.walkingQueue.addPath(to.x, to.y)
        runTask(n, 1) { RegionManager.addClippingFlag(to, false, BLOCKED) }
        submitWorldPulse(object : Pulse(2) { override fun pulse(): Boolean { check(); return true } }) // once the block has stepped onto its new tile
        forceMove(p, p.location, stand, 0, 30, null, Dg.seq(MOVE))
        xp(p, Skills.STRENGTH)
    }

    /** [p] takes a vial from the shelves: one of the four colours, asked. */
    override fun use(p: Player, s: core.game.node.scenery.Scenery, option: String) {
        sendDialogueOptions(p, "Choose an option:", "Blue vial.", "Green vial.", "Yellow vial.", "Violet vial.")
        addDialogueAction(p) { _, button -> if (button in 2..5) takeVial(p, button - 2) }
    }

    fun takeVial(p: Player, c: Int) {
        animate(p, TAKE)
        if (rnd.nextInt(5) == 0) {
            sendMessage(p, "The vial reacts explosively as you pick it up.")
            impact(p, p.skills.maximumLifepoints / 4)
            return
        }
        addItemOrDrop(p, Dg.obj634(VIALS[c]))
    }

    /** [p] uses the vial of colour [c] on the block [n]: a plain block takes the colour, once a colour. */
    fun colour(p: Player, n: NPC, c: Int) {
        val b = blocks.indexOf(n)
        if (b < 0 || colour[b] != -1 || used[c]) { sendMessage(p, "Nothing interesting happens."); return }
        val need = level(Skills.HERBLORE)
        if (getStatLevel(p, Skills.HERBLORE) < need) { sendMessage(p, "You need a Herblore level of $need to colour the block."); return }
        if (!removeItem(p, Dg.obj634(VIALS[c]))) return
        used[c] = true
        colour[b] = c
        animate(p, TAKE)
        n.transform(Dg.npc634(BLOCK + 1 + c))
        xp(p, Skills.HERBLORE)
        check()
    }

    private fun check() {
        if (blocks.indices.all { b -> colour[b] != -1 && blocks[b].location.let { at -> RECESSES[colour[b]].let { (x, y) -> tile(x, y) == at } } }) solve()
    }

    companion object {
        /** Frozen's plain block (634's id); its blue, green, yellow and violet ones follow it. */
        const val BLOCK = 13024
        /** The vials, blue, green, yellow and violet (634's objs), and the recesses of those colours. */
        val VIALS = listOf(19869, 19871, 19873, 19875)
        val RECESSES = listOf(5 to 10, 10 to 10, 10 to 5, 5 to 5)
        /** The shelves of vials (634's, ported for the template: 601's id is a door). */
        const val SHELVES = 35243
        private const val BLOCKED = 0x100
        private const val MOVE = 3065
        private const val TAKE = 832
    }
}
