package content.quest.generalsshadow

import content.quest.generalsshadow.GeneralsShadow as GS
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Scout order 5567-5570 = jungle, gnomes, Falador, desert, from OSRS's matching 3511-3514 order under the same
 *   varbit 393 (5574 and 5576 were already spawned at the Tai Bwo Wannai and Falador tiles, which agrees).
 * - Bouncer's cavern tiles in region 6985: arrival 1759,4711, Bouncer 1761,4704, guardian 1761,4708 (OSRS wiki map);
 *   the Goblin Cave exit 2617,9828.
 * - Cutscene positions (Surok, giants, wolves, Dakh in the copies) and camera points are placed from tiles in the
 *   spawn list and the RS route map, not from footage.
 * - Animations/graphics: Surok's cast 711, confusion graphic 104 on the player, player flinch 424, fire-giant hit
 *   graphic 78, portal graphic 110.
 * - Surok 7136's combat stats copy the Dagon'hai Elite's.
 * - Lines with no transcript (marked in code): Sin Seer before Khazard sends you ("Uh, no. I was just leaving.");
 *   scouts before you carry the message; scouts and guardian without a ghostspeak amulet (Khazard's "woo" line);
 *   "Nothing interesting happens." at the crack before the leg; the safe-death messages; completion messages; the
 *   refusal for Dagon'hai robes; "Surok is not interested in talking."
 */

class GeneralsShadowListeners : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(GS.KHAZARD, GS.KHAZARD_WRAPPER), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KhazardGhostDialogue(), node as NPC)
            return@on true
        }
        for (i in GS.SCOUTS.indices) {
            on(intArrayOf(GS.SCOUTS[i], GS.SCOUT_WRAPPERS[i]), IntType.NPC, "talk-to") { player, node ->
                DialogueLabeller.open(player, ScoutDialogue(i), node as NPC)
                return@on true
            }
        }
        on(GS.SIN_SEER, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SinSeerDialogue(), node as NPC)
            return@on true
        }
        on(GS.GUARDIAN_GHOST, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GuardianGhostDialogue(), node as NPC)
            return@on true
        }
        // One crack id in two places: the Goblin Cave's east branch in, the cavern (a private copy) out.
        on(GS.CRACK, IntType.SCENERY, "enter") { player, _ ->
            BouncerCavern.crack(player)
            return@on true
        }
    }
}

/**
 * The cavern behind the crack (region 6985), a private copy per visit: Bouncer's ghost before the miniquest is done, the
 * guardian ghost after. Prayer is not heard here; a death here is safe (the miniquest's own instance).
 */
object BouncerCavern {
    const val REGION = 6985
    private const val REGION_X = (REGION shr 8) shl 6   // 1728
    private const val REGION_Y = (REGION and 0xFF) shl 6 // 4672
    const val GOBLIN_CAVE_REGION = 10393
    /** In front of the crack in the Goblin Cave's southern wall. */
    val OUTSIDE: Location = Location.create(2617, 9828, 0)
    /** In front of the cavern's own crack (1759,4712). */
    private val ARRIVE = Location.create(1759, 4711, 0)
    private val BOUNCER_AT = Location.create(1761, 4704, 0)
    /** The guardian ghost's tile, from the OSRS wiki's map of the same room. */
    private val GHOST_AT = Location.create(1761, 4708, 0)

    const val ATTR_BASE = "generals-shadow:cavern-base"
    private const val ATTR_NPCS = "generals-shadow:cavern-npcs"
    const val PRAYER_MESSAGE = "An evil presence in the cave prevents your prayers from being heard."
    private var zoneConfigured = false

    private fun at(base: Location, l: Location) = base.transform(l.x - REGION_X, l.y - REGION_Y, l.z)

    fun crack(player: Player) {
        if (player.location.regionId != GOBLIN_CAVE_REGION) {
            leave(player)
            return
        }
        val stage = GS.stage(player)
        when {
            stage == GS.COMPLETE -> openDialogue(player, CrackDialogue())
            stage == GS.GOT_LEG && !inInventory(player, GS.SEVERED_LEG) ->
                sendPlayerDialogue(player, "Hmm, I'd better not go in without the leg, I mean key. Khazard said I wouldn't get my reward without it.", FacialExpression.THINKING)
            stage == GS.GOT_LEG -> openDialogue(player, CrackDialogue())
            else -> sendMessage(player, "Nothing interesting happens.")
        }
    }

    fun enter(player: Player) {
        if (getAttribute<Location?>(player, ATTR_BASE, null) != null) return
        val region = DynamicRegion.create(REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(CavernZone); zoneConfigured = true }
        CavernZone.registerRegion(region.id)
        val base = region.baseLocation
        setAttribute(player, ATTR_BASE, base)
        registerLogoutListener(player, ATTR_BASE) { p -> cleanup(p); p.location = OUTSIDE }
        lock(player, 8)
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        runWorldTask(4) {
            teleport(player, at(base, ARRIVE))
            face(player, at(base, BOUNCER_AT))
        }
        runWorldTask(6) {
            player.interfaceManager.closeOverlay()
            player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
            val npcs = ArrayList<NPC>()
            setAttribute(player, ATTR_NPCS, npcs)
            if (GS.stage(player) == GS.COMPLETE) {
                npcs.add(spawn(GS.GUARDIAN_GHOST, at(base, GHOST_AT), player))
                return@runWorldTask
            }
            val bouncer = spawn(GS.BOUNCER, at(base, BOUNCER_AT), player)
            npcs.add(bouncer)
            silencePrayers(player)
            openDialogue(player, BouncerSighted())
        }
        runWorldTask(9) {
            val bouncer = getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.firstOrNull { it.id == GS.BOUNCER } ?: return@runWorldTask
            bouncer.attack(player)
        }
    }

    private fun spawn(id: Int, loc: Location, owner: Player): NPC {
        val npc = NPC.create(id, loc, Direction.NORTH)
        npc.isRespawn = false
        setAttribute(npc, BouncerBehavior.ATTR_OWNER, owner.username)
        npc.init()
        return npc
    }

    /** Active prayers go out on the way in, and the prayer book stays dark here (the duel arena's no-prayer reset). */
    fun silencePrayers(player: Player) {
        if (player.prayer.active.isNotEmpty()) sendMessage(player, PRAYER_MESSAGE)
        player.prayer.reset()
    }

    /** The guardian appears once Bouncer is gone. */
    fun bouncerDown(player: Player, at: Location) {
        val base = getAttribute<Location?>(player, ATTR_BASE, null) ?: return
        getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.add(spawn(GS.GUARDIAN_GHOST, at(base, GHOST_AT), player))
    }

    fun leave(player: Player) {
        teleport(player, OUTSIDE)
    }

    fun cleanup(player: Player) {
        getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.forEach { if (it.isActive) it.clear() }
        removeAttributes(player, ATTR_NPCS, ATTR_BASE)
        clearLogoutListener(player, ATTR_BASE)
    }

    object CavernZone : MapZone("Bouncer's cavern", true, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.RANDOM_EVENTS) {
        override fun actionButton(player: Player, interfaceId: Int, buttonId: Int, slot: Int, itemId: Int, opcode: Int): Boolean {
            // 271 the prayer book, 749 the quick-prayer orb
            if (interfaceId == 271 || interfaceId == 749) {
                player.prayer.reset()
                sendMessage(player, PRAYER_MESSAGE)
                return true
            }
            return super.actionButton(player, interfaceId, buttonId, slot, itemId, opcode)
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player) cleanup(e)
            return super.leave(e, logout)
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            if (e !is Player) return false
            cleanup(e)
            e.properties.teleportLocation = OUTSIDE
            sendMessage(e, "You crawl back out through the crack, battered but alive.")
            return true
        }
    }
}

/** "You have a bad feeling about crawling into the next cavern." */
class CrackDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> dialogue("You have a bad feeling about crawling into the next cavern.").also { stage++ }
            1 -> options("Yes", "No", title = "Do you want to enter the cavern?").also { stage++ }
            2 -> {
                end()
                if (buttonID == 1) BouncerCavern.enter(player!!)
            }
        }
    }
}

class BouncerSighted : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> player(FacialExpression.EXTREMELY_SHOCKED, "What the...! It's Bouncer, Khazard's hell hound.").also { stage++ }
            1 -> player(FacialExpression.FURIOUS, "Khazard tricked me! This is no reward, he's trying to get", "me killed...AGAIN!").also { stage++ }
            else -> end()
        }
    }
}

/**
 * Bouncer's ghost (level 160, 120 hitpoints, stab, max hit 15, aggressive: the OSRS wiki's infobox): fights only the
 * one who came in. He cannot be finished by blows alone: at 10 hitpoints the player throws the severed leg to distract
 * him ("Away, darn spot!") and the next blow is the last. Without the leg he stays at 10.
 */
class BouncerBehavior : NPCBehavior(GS.BOUNCER, GS.GUARDIAN_GHOST) {
    companion object {
        const val ATTR_OWNER = "generals-shadow:owner"
        const val LEG_HP = 10
    }

    private fun owner(self: NPC): Player? = getAttribute<String?>(self, ATTR_OWNER, null)?.let { Repository.getPlayerByName(it) }

    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        if (!owner.isActive || !owner.location.withinDistance(self.location, 20)) { self.clear(); return true }
        if (self.id == GS.BOUNCER && !self.inCombat() && !getAttribute(self, "generals-shadow:thrown", false)) self.attack(owner)
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self.id != GS.BOUNCER) return false
        return attacker is Player && attacker == owner(self)
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target == owner(self)

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id != GS.BOUNCER || getAttribute(self, "generals-shadow:thrown", false)) return
        val hp = self.skills.lifepoints
        val hit = maxOf(0, state.estimatedHit) + maxOf(0, state.secondaryHit)
        if (hp - hit < LEG_HP) {
            state.estimatedHit = maxOf(0, hp - LEG_HP)
            if (state.secondaryHit > 0) state.secondaryHit = 0
        }
    }

    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id != GS.BOUNCER || getAttribute(self, "generals-shadow:thrown", false)) return
        val owner = owner(self) ?: return
        if (self.skills.lifepoints > LEG_HP || !inInventory(owner, GS.SEVERED_LEG)) return
        setAttribute(self, "generals-shadow:thrown", true)
        removeItem(owner, GS.SEVERED_LEG)
        sendMessage(owner, "You grab the severed leg and throw it to distract the hound.")
        sendChat(owner, "Away, darn spot!")
        self.properties.combatPulse.stop()
        runTask(owner, 2) { if (self.isActive) impact(self, self.skills.lifepoints) }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (self.id != GS.BOUNCER) return
        val owner = owner(self) ?: return
        GS.complete(owner)
        BouncerCavern.bouncerDown(owner, self.location)
    }
}
