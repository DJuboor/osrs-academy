package content.quest.thefeud

import content.quest.thefeud.TheFeud.Companion as F
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items

/**
 * The Feud's two fights. The Menaphite Leader calls his Tough Guy (level 75) inside his tent; the Bandit Leader calls
 * his champion (level 70) by the northern carpet. Each is the caller's own: it attacks them, and its death moves their
 * quest on (the Leader's "You haven't seen the last of me!", the champion's adamant scimitar).
 */
object FeudFights {
    const val ATTR_OWNER = "feud:owner"
    private val TOUGH_GUY_AT: Location = Location.create(3335, 2957, 0)
    private val CHAMPION_AT: Location = Location.create(3355, 3001, 0)

    fun alive(p: Player, id: Int): Boolean {
        val npc = getAttribute<NPC?>(p, FeudHooks.ATTR_FIGHTER, null) ?: return false
        return npc.isActive && npc.id == id && !npc.isInvisible
    }

    private fun spawn(p: Player, id: Int, at: Location): NPC {
        getAttribute<NPC?>(p, FeudHooks.ATTR_FIGHTER, null)?.takeIf { it.isActive }?.clear()
        val npc = NPC.create(id, at)
        npc.isRespawn = false
        setAttribute(npc, ATTR_OWNER, p)
        npc.init()
        npc.isAggressive = true
        npc.attack(p)
        setAttribute(p, FeudHooks.ATTR_FIGHTER, npc)
        return npc
    }

    fun toughGuy(p: Player) {
        if (F.stage(p) != F.LEADER || alive(p, FeudHooks.TOUGH_GUY)) return
        setVarbit(p, F.VB_MENABOSS, 1, true)
        spawn(p, FeudHooks.TOUGH_GUY, TOUGH_GUY_AT)
    }

    fun champion(p: Player) {
        if (F.stage(p) != F.TOUGH_GUY_DEAD || alive(p, FeudHooks.CHAMPION)) return
        setVarbit(p, F.VB_BANDITBOSS, 1, true)
        spawn(p, FeudHooks.CHAMPION, CHAMPION_AT)
    }

    /** The Menaphite Leader vanishes once his man is down (the cache's second leader, 1900, shows for that moment). */
    fun leaderLeaves(p: Player) {
        val leader = FeudHooks.nearest(p, "Menaphite Leader") ?: return
        leader.graphics(Graphics(111, 92)) // teleport_casting
        animate(leader, 714) // human_castteleport
        playAudio(p, 200) // teleport_all
        runWorldTask(3) { if (leader.isActive) animate(leader, -1) } // the next player's leader stands there
    }

    fun owner(npc: NPC): Player? = getAttribute<Player?>(npc, ATTR_OWNER, null)
}

class FeudFighterBehavior : NPCBehavior(FeudHooks.TOUGH_GUY, FeudHooks.CHAMPION) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = FeudFights.owner(self) ?: return
        removeAttribute(owner, FeudHooks.ATTR_FIGHTER)
        produceGroundItem(owner, Items.BONES_526, 1, self.location)
        if (self.id == FeudHooks.TOUGH_GUY && F.stage(owner) == F.LEADER) {
            produceGroundItem(owner, F.WILLOW_BLACKJACK, 1, self.location)
            FeudHooks.play(owner, "s89", NPC(FeudHooks.MENAPHITE_LEADER))
        }
        if (self.id == FeudHooks.CHAMPION && F.stage(owner) == F.TOUGH_GUY_DEAD) {
            produceGroundItem(owner, Items.ADAMANT_SCIMITAR_1331, 1, self.location)
            FeudHooks.play(owner, "s102", NPC(FeudHooks.BANDIT_LEADER))
        }
    }
}
