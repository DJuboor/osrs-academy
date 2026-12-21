package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.RegionManager

/**
 * Follow the leader: statues before pressure pads; with every pad in use, the statues make an emote and those on the
 * pads copy it (wiki). One pad and statue a party member, the rest broken. Ours: [ROUNDS] copied in a row solve the
 * room; each round gives [TIME] ticks, and a wrong or late emote hurts those on the pads (a tenth of life points, a
 * fifth alone) and starts the count again. The emotes are the five every player has from the start.
 */
class FollowTheLeader(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The statues fall still, and you hear a click. All the doors in the room are now unlocked."
    val statues = ArrayList<NPC>()
    var active = 0; private set
    /** The emote asked this round (null between rounds), when it was asked, and who has copied it. */
    var asked: Emotes? = null; private set
    private var askedAt = 0
    private val copied = HashSet<Player>()
    var streak = 0; private set

    override fun start() {
        active = dungeon.players.size.coerceIn(1, 5)
        for ((i, at) in STATUES.withIndex()) {
            val n = NPC(Dg.npc(if (i < active) STATUE else BROKEN, dungeon.theme), tile(at.first, at.second))
            n.isWalks = false; n.isNeverWalks = true
            n.init()
            RegionManager.addClippingFlag(n.location, false, BLOCKED)
            statues += n
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { tick(); return solved }
        })
    }

    /** The statues' emote this round, which those on the pads copy. */
    override fun seen(): Map<String, Any?>? = asked?.let { mapOf("statuesEmote" to it.name.lowercase().replace('_', ' ')) }

    /** Those standing on the pads in use. */
    fun onPads(): List<Player> = party().filter { p -> PADS.take(active).any { tile(it.first, it.second) == p.location } }

    /** Reserve the human players' pads first. Companions take the other pads in party order. */
    internal fun companionPad(p: Player): core.game.world.map.Location? {
        if (solved || !p.isArtificial || p !in party()) return null
        val people = onPads().filterNot { it.isArtificial }.map { it.location }.toSet()
        if (people.isEmpty()) return null
        val index = dungeon.players.filter { it.isArtificial }.indexOf(p)
        return PADS.take(active).map { tile(it.first, it.second) }.filterNot { it in people }.getOrNull(index)
    }

    internal fun prompt(p: Player) = asked?.takeIf { p !in copied && p in onPads() }

    fun tick() {
        // a member gone from the floor: their statue breaks, and the rest can still fill the pads
        while (active > dungeon.players.size.coerceAtLeast(1)) statues[--active].transform(Dg.npc(BROKEN, dungeon.theme))
        val on = onPads()
        val e = asked
        if (e == null) {
            if (on.map { it.location }.distinct().size < active) return
            val next = EMOTES[rnd.nextInt(EMOTES.size)]
            asked = next
            askedAt = GameWorld.ticks
            copied.clear()
            statues.take(active).forEach { animate(it, next.animation.id) }
            return
        }
        if (on.map { it.location }.distinct().size < active || GameWorld.ticks - askedAt > TIME) fail(on)
    }

    fun emoted(p: Player, e: Emotes) {
        val want = asked ?: return
        val on = onPads()
        if (p !in on || on.map { it.location }.distinct().size < active) return
        if (e != want) { fail(on); return }
        copied += p
        if (!on.all { it in copied }) return
        asked = null
        if (++streak >= ROUNDS) solve()
        else on.forEach { sendMessage(it, "Well done. Keep following the leader.") }
    }

    private fun fail(on: List<Player>) {
        asked = null
        streak = 0
        for (p in on) {
            sendMessage(p, "The statues are displeased with your performance.")
            impact(p, p.skills.maximumLifepoints / (if (active == 1) 5 else 10))
        }
    }

    companion object {
        /** The statues (601's whole and broken) and the pad before each, the leader's first. */
        val STATUES = listOf(7 to 11, 3 to 7, 11 to 7, 3 to 4, 11 to 4)
        val PADS = listOf(7 to 8, 6 to 7, 8 to 7, 6 to 4, 8 to 4)
        const val STATUE = 10966
        const val BROKEN = 10972
        val EMOTES = listOf(Emotes.YES, Emotes.NO, Emotes.WAVE, Emotes.LAUGH, Emotes.CRY)
        const val ROUNDS = 3
        const val TIME = 10
        private const val BLOCKED = 0x100

        /** The emotes hook: [p]'s emote, for the follow the leader room they stand in. */
        @JvmStatic fun onEmote(p: Player, e: Emotes) { (Dungeon.of(p)?.puzzleAt(p.location) as? FollowTheLeader)?.emoted(p, e) }
    }
}
