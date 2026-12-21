package content.item

import core.api.sendMessage
import core.api.sendNPCDialogue
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The Cyclops warlords (NPCs 8610-8612, new in server/tools/cache Edits.kt: the guild's cyclopes half again as big, in
 * dark iron), the only source of the avernic defender. They live in a pen walled off the east end of the cyclopes room
 * (object_overrides.json: a guild wall along x 2867 with a double door at 3545-3546), which only a player showing a
 * dragon defender may enter (CyclopesRoom's door handler), and where tokens crumble twice as fast (CyclopesRoom's
 * pulse). Their configs, spawns and drop table (big bones, a rune-tier table) are in data/configs.
 *
 * Each is 250 hitpoints of slow crush hits up to 30, a fifth harder below half health; every [STOMP_EVERY]th attack is a
 * stomp instead: dust on the target's tile, then [STOMP_DELAY] ticks later up to [STOMP_MAX] to anyone still in the
 * 3x3 around it. The avernic comes to a killer showing a dragon defender, 1 in the preset's avernic_one_in, boosted by
 * its drop dials as every rare is (platform.scaling.Drops) and doubled by the Attack cape as every defender is.
 */
object Warlords {
    @JvmField val IDS = intArrayOf(8610, 8611, 8612)
    const val STOMP_EVERY = 4
    // Allow a reaction tick and two walking steps before the impact, even with run off.
    const val STOMP_DELAY = 4
    const val STOMP_MAX = 30
    /** The normal hit's max below half health. */
    const val ENRAGED = 1.2

    /** The Giant Mole's dust cloud. */
    private val DUST = Graphics(571)
    private const val SWINGS = "academy:warlord-swings"

    /** Inside the pen, plane 2 (the walls and doors stand on x 2867's west edge). */
    @JvmField val PEN = ZoneBorders(2867, 3537, 2875, 3555, 2)
    private const val DOOR_X = 2867
    private val DOOR_YS = 3545..3546
    /** Just west of the pen's door, in the cyclopes room. */
    private val OUTSIDE = Location.create(2866, 3546, 2)

    /** The avernic's rate before the drop dials: the preset's avernic_one_in. */
    @JvmStatic fun avernicOneIn(): Int = platform.scaling.Preset.long("avernic_one_in").toInt()

    @JvmStatic fun inPen(player: Player): Boolean = PEN.insideBorder(player)

    /** Whether [player] may go into the pen: a dragon defender worn or carried (or the avernic, which needed one). */
    @JvmStatic fun mayEnter(player: Player): Boolean = Defenders.shown(player) >= Defenders.DRAGON_INDEX

    @JvmStatic fun isPenDoor(node: Node): Boolean = node.location.x == DOOR_X && node.location.y in DOOR_YS && node.location.z == 2

    /** The pen's door, from either side: in for a player showing a dragon defender, else Kamfreena says why not. */
    @JvmStatic fun openPenDoor(player: Player, door: Scenery): Boolean {
        if (player.location.x < DOOR_X && !mayEnter(player)) {
            sendNPCDialogue(player, 4289, "Only a warrior who has earned a dragon defender may face the warlords. Show me one and I'll let you in.")
            return true
        }
        core.api.handleAutowalkDoor(player, door)
        return true
    }

    /** Out of the pen, for a player whose tokens can't pay for it. */
    @JvmStatic fun eject(player: Player) {
        player.pulseManager.clear()
        player.properties.teleportLocation = OUTSIDE
        sendMessage(player, "You haven't the tokens to stay with the warlords, so Kamfreena calls you out of the pen.")
    }

    /** The avernic, for [player] if they show a dragon defender and win the roll; none where the preset's power is off. */
    @JvmStatic fun rollAvernic(player: Player): Boolean = platform.scaling.Power.on && mayEnter(player) &&
        platform.scaling.Drops.roll(content.skill.skillcapes.SkillcapeFunctions.defenderOneIn(player, avernicOneIn()))

    /** The cyclopes' melee, slow and heavy, with the stomp and the enrage. */
    object Swing : MeleeSwingHandler() {
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val npc = entity as NPC
            val swings = npc.getAttribute(SWINGS, 0) + 1
            npc.setAttribute(SWINGS, swings)
            if (swings % STOMP_EVERY != 0 || victim == null) return super.swing(entity, victim, state)
            if (victim is Player) sendMessage(victim, "The warlord raises its foot. Move two tiles away from the dust!")
            stomp(npc, victim.location)
            state!!.estimatedHit = -1 // no hit now: the stomp lands later, on whoever stayed
            return 1
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int =
            super.calculateHit(entity, victim, if (entity is NPC && enraged(entity)) modifier * ENRAGED else modifier)

        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            if (state != null && state.estimatedHit >= 0) super.visualizeImpact(entity, victim, state)
        }
    }

    @JvmStatic fun enraged(npc: NPC): Boolean = npc.skills.lifepoints * 2 < npc.skills.maximumLifepoints

    /** Dust on [tile] now; [STOMP_DELAY] ticks later up to [STOMP_MAX] to each player still within one tile of it. */
    fun stomp(npc: NPC, tile: Location) {
        // Mark the actual danger area. The target can move after the wind-up.
        for (dx in -1..1) for (dy in -1..1) {
            val at = tile.transform(dx, dy, 0)
            if (PEN.insideBorder(at)) Graphics.send(DUST, at)
        }
        GameWorld.Pulser.submit(object : Pulse(STOMP_DELAY) {
            override fun pulse(): Boolean {
                if (!npc.isActive || npc.skills.lifepoints <= 0) return true
                for (p in RegionManager.getLocalPlayers(tile, 1)) {
                    if (inPen(p) && p.location.withinMaxnormDistance(tile, 1)) {
                        p.impactHandler.manualHit(npc, RandomFunction.random(STOMP_MAX + 1), HitsplatType.NORMAL)
                    }
                }
                return true
            }
        })
    }

    class Behavior : NPCBehavior(*IDS) {
        override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = Swing

        override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
            if (killer is Player && rollAvernic(killer)) drops.add(Item(Defenders.AVERNIC))
        }
    }
}
