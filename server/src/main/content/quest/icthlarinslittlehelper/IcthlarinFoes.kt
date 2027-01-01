package content.quest.icthlarinslittlehelper

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/** The four guardians of the jars and the Possessed Priest: each is one player's, and the quest moves on when it dies. */
object IcthlarinFoes {
    private const val ATTR_OWNER = "icthlarin:owner"
    val GUARDIAN_TILE: Location = Location.create(3284, 9193, 0)
    val PRIEST_TILE: Location = Location.create(3303, 9195, 0)
    /** A white puff, for whoever comes and goes by magic. */
    const val APPARITION = 409
    private const val BONES = 526

    fun owner(foe: NPC): Player? = getAttribute<String?>(foe, ATTR_OWNER, null)?.let { Repository.getPlayerByName(it) }

    fun foe(player: Player): NPC? = PyramidMemory.visit(player)?.foe?.takeIf { it.isActive }

    private fun summon(player: Player, id: Int, tile: Location): NPC? {
        val visit = PyramidMemory.visit(player) ?: return null
        val foe = NPC.create(id, PyramidMemory.inst(player, tile))
        foe.isRespawn = false
        setAttribute(foe, ATTR_OWNER, player.name)
        foe.init()
        foe.faceLocation(player.location)
        visit.foe = foe
        foe.attack(player)
        return foe
    }

    /** Your jar is touched: its god's likeness comes for you. */
    fun guardian(player: Player, index: Int) {
        foe(player)?.let { it.attack(player); return }
        val foe = summon(player, IcthlarinListeners.GUARDIANS[index], GUARDIAN_TILE) ?: return
        sendChat(foe, "You will not defile this place!")
        foe.graphics(Graphics(APPARITION))
        playAudio(player, IcthlarinSounds.QUICK_TELEPORT)
    }

    fun possessedPriest(player: Player) {
        foe(player)?.let { it.attack(player); return }
        summon(player, IcthlarinListeners.POSSESSED_PRIEST, PRIEST_TILE)
    }

    /** Out of the room the priest is left to himself, and is as good as new when the player is back. */
    fun leavePriest(player: Player) {
        val visit = PyramidMemory.visit(player) ?: return
        if (visit.foe?.id == IcthlarinListeners.POSSESSED_PRIEST) { visit.foe?.clear(); visit.foe = null }
    }

    /** What the priest carries goes by the jar that was stolen: defence for Het's, then agility, attack and magic. */
    fun potion(player: Player): Int = when (I.jar(player)) { 4680 -> 3032; 4679 -> 2428; 4681 -> 3040; else -> 2432 }
    fun bones() = Item(BONES)
}

/** One of a caster's spells. Its damage runs to [max] whatever the caster's level. */
private class FoeSpell(max: Int, cast: Int, flight: Int, hit: Int, val castSound: Int, val hitSound: Int) :
    SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(711), Graphics(cast, 96), Graphics(hit, 96),
        Projectile.create(null as Entity?, null, flight, 40, 36, 52, 75, 15, 11)) {
    init { maximumHit = max }
}

/** Casts its spells at random from up to [range] tiles, each with its own sounds. */
private class FoeCaster(private val range: Int, vararg spells: FoeSpell) : MultiSwingHandler(false, *spells) {
    override fun getCombatDistance(e: Entity, v: Entity, rawDistance: Int): Int = range
    override fun canSwing(entity: Entity, victim: Entity) =
        if (victim.location.withinDistance(entity.location, range)) super.canSwing(entity, victim) else core.game.node.entity.combat.InteractionType.NO_INTERACT
    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        super.visualize(entity, victim, state)
        (victim as? Player)?.let { playAudio(it, (current as FoeSpell).castSound) }
    }
    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        super.visualizeImpact(entity, victim, state)
        (victim as? Player)?.let { playAudio(it, if ((state?.estimatedHit ?: 0) > 0) (current as FoeSpell).hitSound else SPLASH) }
    }
    private companion object { const val SPLASH = 227 }
}

/** Het and Scabaras beat with their staves, Apmeken and Crondis cast; the priest has four spells, as his bestiary says. */
class IcthlarinFoeBehavior : NPCBehavior(2007, 2008, 2009, 2010, IcthlarinListeners.POSSESSED_PRIEST) {
    private val handler = "icthlarin:handler"
    private val since = "icthlarin:since"
    private val patience = 1000 // ten minutes

    private fun style(id: Int): CombatSwingHandler = when (id) {
        2007 -> staff(9)
        2009 -> staff(8)
        2008, 2010 -> FoeCaster(10, FoeSpell(6, 99, 100, 101, 160, 161))
        else -> FoeCaster(5,
            FoeSpell(1, 90, 91, 92, 220, 221),
            FoeSpell(2, 93, 94, 95, 211, 212),
            FoeSpell(4, 99, 100, 101, 160, 161),
            FoeSpell(6, 102, 103, 104, 119, 121))
    }
    private fun staff(max: Int) = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(419)).also { it.maximumHit = max })

    /** Its own each: a handler remembers the swing it is at. */
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler =
        getAttribute<CombatSwingHandler?>(self, handler, null) ?: style(self.id).also { setAttribute(self, handler, it) }

    override fun onCreation(self: NPC) { setAttribute(self, since, getWorldTicks()) }

    override fun tick(self: NPC): Boolean {
        val owner = IcthlarinFoes.owner(self) ?: return true
        if (!owner.isActive || !PyramidMemory.inPyramid(owner)) { self.clear(); return true }
        if (getWorldTicks() - getAttribute(self, since, 0) >= patience) {
            if (self.id == IcthlarinListeners.POSSESSED_PRIEST) sendMessage(owner, "The priest seems to recover from the Devourer's spell.")
            self.clear()
            return false
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = IcthlarinFoes.owner(self) ?: return true
        if (attacker !is Player || attacker == owner) return true
        if (shouldSendMessage) sendMessage(attacker, "It isn't interested in you.")
        return false
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        if (drops.none { it.id == 526 }) drops.add(IcthlarinFoes.bones())
        if (self.id != IcthlarinListeners.POSSESSED_PRIEST) return
        val player = IcthlarinFoes.owner(self) ?: killer as? Player ?: return
        drops.add(Item(IcthlarinFoes.potion(player)))
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = IcthlarinFoes.owner(self) ?: (killer as? Player) ?: return
        val stage = I.stage(player)
        if (self.id == IcthlarinListeners.POSSESSED_PRIEST) { if (stage in I.POSSESSED until I.PRIEST_DEAD) I.setStage(player, I.PRIEST_DEAD) }
        else if (stage in I.FLASHBACK_2 until I.GUARDIAN_DEAD) I.setStage(player, I.GUARDIAN_DEAD)
    }
}

/**
 * Klenter's ghost outside his pyramid: he shouts, and whoever hangs about by him with his jar is set upon in the end,
 * for a little blood or a little gold.
 */
class KlenterBehavior : NPCBehavior(2013, 2014) {
    private val shouts = arrayOf("Agghhh!", "Aieee!", "Waghhhh!", "Wooo!")
    private val near = "icthlarin:near-klenter"

    override fun tick(self: NPC): Boolean {
        if (core.tools.RandomFunction.random(25) == 0) sendChat(self, shouts.random())
        for (player in core.game.world.map.RegionManager.getLocalPlayers(self.location, 5)) {
            if (I.stage(player) !in I.AWOKE until I.JAR_RETURNED || player.locks.isMovementLocked || player.properties.combatPulse.isAttacking) continue
            val ticks = getAttribute(player, near, 0) + 1
            setAttribute(player, near, ticks)
            if (ticks < PATIENCE || player.interfaceManager.isOpened || player.dialogueInterpreter.dialogue != null) continue
            removeAttribute(player, near)
            lash(self, player)
        }
        return true
    }

    private fun lash(self: NPC, player: Player) {
        self.faceTemporary(player, 2)
        playAudio(player, IcthlarinSounds.SPECTRE_ATTACK)
        sendMessage(player, "The spectre seems to lose patience with you and attacks.")
        val coins = amountInInventory(player, I.COINS)
        if (coins > 0 && core.tools.RandomFunction.random(2) == 0) removeItem(player, Item(I.COINS, minOf(coins, core.tools.RandomFunction.random(1, 11))))
        else impact(player, core.tools.RandomFunction.random(1, 4))
    }

    private companion object { const val PATIENCE = 100 }
}
