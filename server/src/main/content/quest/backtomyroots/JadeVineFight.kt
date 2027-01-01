package content.quest.backtomyroots

import content.quest.backtomyroots.BackToMyRoots.Companion as Q
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation

/**
 * The fight with the wild jade vine in Horacio's patch, in the player's own copy of Handelmort's garden: the guard dog
 * Odif is struck and runs, the vine binds Horacio, and only a wielded hatchet hurts it. Leaving the garden, teleporting
 * or logging out ends the fight and it starts again from the beginning (the transcript's warning); dying here is safe.
 * Once it is dead what is left of it is cut with secateurs. The vine's own definitions are npc_configs' 3409 (level 167,
 * 185 hitpoints, melee 7246, death 7249); 2009's wiki: melee and magic, max hit 15, weak to axes.
 */
object JadeVineFight {
    const val REGION = 10547
    private const val REGION_X = (REGION shr 8) shl 6   // 2624
    private const val REGION_Y = (REGION and 0xFF) shl 6 // 3264
    const val QUEST_VINE = 3409
    const val GUARD_DOG = 6374
    const val REMAINS = 27078
    /** Horacio's patch (wrapper 27196): the vine's tile. */
    val PATCH: Location = Location.create(2638, 3314, 0)
    private val STAND = Location.create(2636, 3313, 0)
    private val HORACIO_AT = Location.create(2635, 3315, 0)
    private val DOG_AT = Location.create(2641, 3312, 0)
    val OUTSIDE: Location = Location.create(2635, 3312, 0)

    const val ATTR_BASE = "backtomyroots:fight-base"
    private const val ATTR_NPCS = "backtomyroots:fight-npcs"
    private const val ATTR_LEAVING = "backtomyroots:fight-leaving"

    /** The magic attack's animation: the cache's id next to the vine's melee (7246) and death (7249); not confirmed. */
    const val MAGIC_ANIM = 7247

    private val SHOUTS = arrayOf("Overgrown weed!", "Get it off me!", "Ow! That stings!", "Where's my weedkiller?")
    private var zoneConfigured = false

    fun inFight(player: Player) = getAttribute<Location?>(player, ATTR_BASE, null) != null

    /** The step before the fight: the warning when ready, Horacio's complaint when no hatchet is wielded. */
    fun offer(f: DialogueFile, player: Player) {
        if (Q.stage(player) >= Q.VINE_KILLED || Q.wieldsHatchet(player)) {
            f.dialogue("Warning: If you leave the fight with the vine without completing it, you will need to start from the beginning again.")
            f.stage = 451
        } else {
            f.npcl(FacialExpression.WORRIED, "It doesn't look like you're prepared properly. You'll need to be wielding a hatchet to fight the vine!")
            f.stage = 453
        }
    }

    private fun at(base: Location, l: Location) = base.transform(l.x - REGION_X, l.y - REGION_Y, l.z)

    /** The real garden tile the player stands over in the copy. */
    private fun real(base: Location, l: Location) = Location.create(REGION_X + (l.x - base.x), REGION_Y + (l.y - base.y), l.z)

    fun enter(player: Player) {
        if (inFight(player)) return
        val region = DynamicRegion.create(REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(FightZone); zoneConfigured = true }
        FightZone.registerRegion(region.id)
        val base = region.baseLocation
        setAttribute(player, ATTR_BASE, base)
        registerLogoutListener(player, ATTR_BASE) { p -> cleanup(p); p.location = OUTSIDE }
        // The patch's own wrapper shows the wild vine by the quest's varbit; the NPC takes its place in the copy.
        RegionManager.getObject(at(base, PATCH))?.let { removeScenery(it) }
        teleport(player, at(base, STAND))
        val npcs = ArrayList<NPC>()
        val horacio = region.NPCs.firstOrNull { it.id == Q.HORACIO } ?: NPC.create(Q.HORACIO, at(base, HORACIO_AT)).also { it.init() }
        horacio.isWalks = false
        horacio.properties.teleportLocation = at(base, HORACIO_AT)
        npcs.add(horacio)
        setAttribute(player, ATTR_NPCS, npcs)
        if (Q.stage(player) >= Q.VINE_KILLED) {
            addScenery(REMAINS, at(base, PATCH), 0, 10)
            return
        }
        val vine = NPC.create(QUEST_VINE, at(base, PATCH), Direction.SOUTH)
        vine.isRespawn = false
        vine.isWalks = false
        setAttribute(vine, VineBehavior.ATTR_OWNER, player.username)
        setAttribute(vine, "backtomyroots:ready", false)
        vine.init()
        npcs.add(vine)
        val dog = NPC.create(GUARD_DOG, at(base, DOG_AT))
        dog.isRespawn = false
        dog.isWalks = false
        dog.init()
        npcs.add(dog)
        lock(player, 8)
        // Odif barks at the vine, takes a lash and runs; then the vine binds Horacio.
        runWorldTask(2) {
            sendChat(horacio, "No! Odif, back!")
            dog.faceTemporary(vine, 2)
            vine.faceTemporary(dog, 2)
            animate(vine, 7246)
        }
        runWorldTask(4) {
            dog.walkingQueue.reset()
            dog.walkingQueue.addPath(dog.location.x + 6, dog.location.y)
        }
        runWorldTask(6) {
            vine.faceTemporary(horacio, 2)
            animate(vine, 7246)
            horacio.lock()
            sendNPCDialogue(player, Q.HORACIO, "ARG! It's tangled me! Kill it! You're my only hope!", FacialExpression.PANICKED)
        }
        runWorldTask(8) {
            dog.clear()
            setAttribute(vine, "backtomyroots:ready", true)
            vine.attack(player)
        }
    }

    /** Horacio's shouts while he is held, from the vine's tick. */
    fun shout(player: Player) {
        val horacio = getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.firstOrNull { it.id == Q.HORACIO } ?: return
        sendChat(horacio, SHOUTS.random())
    }

    fun vineDied(player: Player, at: Location) {
        if (Q.stage(player) in Q.PLANTED until Q.VINE_KILLED) Q.setStage(player, Q.VINE_KILLED)
        addScenery(REMAINS, at, 0, 10)
    }

    /** Cutting what is left of the vine: secateurs, as Horacio said. */
    fun cutRemains(player: Player, node: Node): Boolean {
        if (!Q.hasSecateurs(player)) {
            sendMessage(player, "You need a pair of secateurs to cut the vine.")
            return true
        }
        lock(player, 4)
        animate(player, 2279)
        runWorldTask(2) {
            removeScenery(node.asScenery())
            if (Q.stage(player) == Q.VINE_KILLED) Q.setStage(player, Q.VINE_CUT)
            sendMessage(player, "You cut away what is left of the wild jade vine.")
        }
        runWorldTask(4) { leave(player) }
        return true
    }

    /** Back to the real garden where the player stands in the copy. */
    fun leave(player: Player) {
        val base = getAttribute<Location?>(player, ATTR_BASE, null) ?: return
        setAttribute(player, ATTR_LEAVING, true)
        val dest = real(base, player.location)
        teleport(player, if (RegionManager.isTeleportPermitted(dest)) dest else OUTSIDE)
    }

    fun cleanup(player: Player) {
        getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.forEach { if (it.isActive) { it.unlock(); it.clear() } }
        removeAttributes(player, ATTR_NPCS, ATTR_BASE, ATTR_LEAVING)
        clearLogoutListener(player, ATTR_BASE)
    }

    /** The copied garden: safe death, and walking out of the garden is leaving the fight. */
    object FightZone : MapZone("Horacio's garden (jade vine)", true, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.RANDOM_EVENTS) {
        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player) {
                val wasFighting = Q.stage(e) < Q.VINE_KILLED && !getAttribute(e, ATTR_LEAVING, false)
                cleanup(e)
                if (wasFighting && !logout) sendMessage(e, "You leave the fight with the vine. You will need to start from the beginning again.")
            }
            return super.leave(e, logout)
        }

        override fun locationUpdate(e: Entity, last: Location?) {
            if (e !is Player) return
            val base = getAttribute<Location?>(e, ATTR_BASE, null) ?: return
            if (!e.location.withinDistance(at(base, PATCH), 12)) leave(e)
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            if (e !is Player) return false
            cleanup(e)
            e.properties.teleportLocation = OUTSIDE
            sendMessage(e, "The vine overpowers you. Horacio drags you clear of his garden.")
            return true
        }
    }
}

/**
 * Wild jade vines: the quest's (3409, in its copied garden) and a player's own farmed one (3410, in the jade vine
 * patch). Each fights only its owner, takes harm only from a wielded hatchet in melee, lashes in melee and casts a
 * poisoning spell; Horacio cries out while he is bound.
 */
class VineBehavior : NPCBehavior(JadeVineFight.QUEST_VINE, JadeVinePatch.FARMED_VINE) {
    companion object { const val ATTR_OWNER = "backtomyroots:vine-owner" }

    private val swing = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(7246)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(7246)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(JadeVineFight.MAGIC_ANIM)),
    )

    private fun owner(self: NPC): Player? = getAttribute<String?>(self, ATTR_OWNER, null)?.let { core.game.world.repository.Repository.getPlayerByName(it) }

    override fun tick(self: NPC): Boolean {
        val owner = owner(self)
        if (owner == null || !owner.isActive || !owner.location.withinDistance(self.location, 16)) { self.clear(); return true }
        if (!self.inCombat() && getAttribute(self, "backtomyroots:ready", true)) self.attack(owner)
        if (self.id == JadeVineFight.QUEST_VINE) {
            val t = getAttribute(self, "backtomyroots:ticks", 0) + 1
            setAttribute(self, "backtomyroots:ticks", t)
            if (t % 15 == 0) JadeVineFight.shout(owner)
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker !is Player || attacker != owner(self)) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "This vine is not yours to fight.")
            return false
        }
        if (style != CombatStyle.MELEE || !BackToMyRoots.wieldsHatchet(attacker)) {
            if (shouldSendMessage) sendMessage(attacker, "Only a hatchet will cut through this vine.")
            return false
        }
        return true
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target == owner(self)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = swing

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (state.style == CombatStyle.MAGIC) applyPoison(victim, self, 38)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        if (self.id == JadeVineFight.QUEST_VINE) JadeVineFight.vineDied(owner, self.location)
        else JadeVinePatch.vineKilled(owner)
    }
}
