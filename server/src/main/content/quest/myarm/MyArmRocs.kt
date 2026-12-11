package content.quest.myarm

import content.quest.myarm.MyArmsBigAdventure.Companion.BABY_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.BABY_ROC_NPC
import content.quest.myarm.MyArmsBigAdventure.Companion.GIANT_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.GIANT_ROC_NPC
import content.quest.myarm.MyArmsBigAdventure.Companion.HARVEST
import content.quest.myarm.MyArmsBigAdventure.Companion.MUSIC_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.MY_ARM
import content.quest.myarm.MyArmsBigAdventure.Companion.Patch
import content.quest.myarm.MyArmsBigAdventure.Companion.ROC_SHADOW
import content.quest.myarm.MyArmsBigAdventure.Companion.ROOF
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_FIRSTROC
import content.quest.myarm.MyArmsBigAdventure.Companion.setPatch
import content.quest.myarm.MyArmsBigAdventure.Companion.setStage
import content.quest.myarm.MyArmsBigAdventure.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The two rocs on the Troll Stronghold roof. Each is the quest player's own: only they can fight it and it fights
 * only them; it leaves if they do. The baby pecks (level 75). The giant (level 172, 285 hitpoints) pecks for up to 12
 * and the peck blasts you backwards unless your back is to a rock; a wing buffet also stuns you; and it throws rocks
 * for up to 20 that land on the tile you stood on, so a rock can be dodged (2009 wiki). My Arm joins in for 1-3.
 * Animations and spot animations are the cache's MYARM_ROC_* (5021-5036, 855-857).
 */
object MyArmRocs {
    const val ATTR_OWNER = "myarm:owner"
    private const val ATTR_ROC = "myarm:roc"

    // Animations
    const val ROC_FLAP = 5023
    const val ROC_PECK = 5024
    const val ROC_ROCK = 5025
    const val ROC_ENTRANCE = 5028
    const val BABY_ATTACK = 5031
    const val MY_ARM_ATTACK = 4987
    // Spot animations
    const val ROCK_BREAK = 855
    const val ROCK_TRAVEL = 856
    const val ROCK_LIFT = 857

    fun owner(npc: NPC): Player? = Repository.getPlayerByName(getAttribute(npc, ATTR_OWNER, ""))

    /** Brings back the roc this stage is fighting if it is not out (after a logout, a death or a walk away). */
    fun ensure(player: Player) {
        val id = when (stage(player)) { BABY_ROC -> BABY_ROC_NPC; GIANT_ROC -> GIANT_ROC_NPC; else -> return }
        val current = getAttribute<NPC?>(player, ATTR_ROC, null)
        if (current != null && current.isActive && !current.isInvisible && current.id == id) return
        if (!ROOF.insideBorder(player.location)) return
        if (id == BABY_ROC_NPC) spawn(player, id, MyArmsBigAdventure.PATCH_LOC.transform(1, -1, 0))
        else {
            // the giant's shadow falls on you first
            val shadow = NPC.create(ROC_SHADOW, player.location)
            shadow.isRespawn = false
            shadow.isWalks = false
            shadow.init()
            player.musicPlayer.unlock(MUSIC_ROC)
            runTask(player, 3) {
                shadow.clear()
                spawn(player, id, player.location.transform(2, 2, 0))
            }
        }
    }

    private fun spawn(player: Player, id: Int, at: Location) {
        val loc = if (RegionManager.isTeleportPermitted(at)) at else player.location
        val roc = NPC.create(id, loc)
        roc.isRespawn = false
        setAttribute(roc, ATTR_OWNER, player.username)
        roc.init()
        setAttribute(player, ATTR_ROC, roc)
        if (id == GIANT_ROC_NPC) animate(roc, ROC_ENTRANCE)
        roc.attack(player)
    }

    /** The baby is dead: My Arm thanks you, and its mother comes. */
    fun babyDied(player: Player) {
        setVarbit(player, VB_FIRSTROC, 1, true)
        setStage(player, GIANT_ROC)
        removeAttribute(player, ATTR_ROC)
        val arm = findLocalNPC(player, MY_ARM) ?: return ensure(player)
        DialogueLabeller.open(player, MyArmDialogue("baby_dead"), arm)
    }

    /** The giant is dead: the goutweed finishes growing in peace. */
    fun giantDied(player: Player) {
        removeAttribute(player, ATTR_ROC)
        setPatch(player, Patch.GROWN)
        setStage(player, HARVEST)
        sendMessage(player, "The goutweed has finished growing.")
    }

    /** My Arm swings at whatever roc is on the roof, for 1-3. */
    fun myArmHelps(roc: NPC) {
        val arm = findLocalNPC(roc, MY_ARM) ?: return
        if (arm.location.getDistance(roc.location) > 8) return
        face(arm, roc, 2)
        animate(arm, MY_ARM_ATTACK)
        impact(roc, RandomFunction.random(1, 4))
    }
}

/** Shared rules for both rocs: one owner, leave without them, My Arm's help. */
abstract class RocBehavior(id: Int) : NPCBehavior(id) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && attacker.username != getAttribute(self, MyArmRocs.ATTR_OWNER, "")) {
            if (shouldSendMessage) sendMessage(attacker, "It's not after you...")
            return false
        }
        return true
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        target is Player && target.username == getAttribute(self, MyArmRocs.ATTR_OWNER, "")

    override fun tick(self: NPC): Boolean {
        val owner = MyArmRocs.owner(self)
        if (owner == null || !owner.isActive || !ROOF.insideBorder(owner.location) || owner.location.getDistance(self.location) > 20) {
            poofClear(self)
            return true
        }
        val t = getAttribute(self, "myarm:tick", 0) + 1
        setAttribute(self, "myarm:tick", t)
        if (t % 5 == 0 && !DeathTask.isDead(self)) MyArmRocs.myArmHelps(self)
        return true
    }
}

class BabyRocBehavior : RocBehavior(BABY_ROC_NPC) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = MyArmRocs.owner(self) ?: return
        if (stage(owner) == BABY_ROC) MyArmRocs.babyDied(owner)
    }
}

class GiantRocBehavior : RocBehavior(GIANT_ROC_NPC) {
    private val PECK = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(MyArmRocs.ROC_PECK)).setMaximumHit(12))
    private val ROCK = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(MyArmRocs.ROC_ROCK), Graphics(MyArmRocs.ROCK_LIFT)).setMaximumHit(20))

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val victim = self.properties.combatPulse.getVictim() ?: return original
        val far = victim.location.getDistance(self.location) > 2
        return if (far || RandomFunction.random(3) == 0) ROCK else PECK
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim !is Player) return
        if (state.style == CombatStyle.RANGE) {
            // The rock lands where you stood when it was thrown: step aside and it misses.
            val rolled = state.estimatedHit
            state.estimatedHit = 0
            val tile = victim.location
            spawnProjectile(self.location, tile, MyArmRocs.ROCK_TRAVEL, 60, 0, 30, 70, 16)
            runTask(self, 3) {
                sendGraphics(MyArmRocs.ROCK_BREAK, tile)
                if (victim.location == tile && !victim.prayer.get(PrayerType.PROTECT_FROM_MISSILES)) impact(victim, rolled.coerceAtLeast(0))
            }
            return
        }
        if (RandomFunction.random(4) == 0) {
            // the wing buffet: it stuns, and blows you back
            animate(self, MyArmRocs.ROC_FLAP, true)
            stun(victim, 4)
        }
        knockBack(self, victim)
    }

    /** Up to two tiles straight away from the roc, unless rock or wall is at your back. */
    private fun knockBack(self: NPC, player: Player) {
        val dx = (player.location.x - self.location.x).coerceIn(-1, 1)
        val dy = (player.location.y - self.location.y).coerceIn(-1, 1)
        if (dx == 0 && dy == 0) return
        var to = player.location
        for (i in 1..2) {
            val next = player.location.transform(dx * i, dy * i, 0)
            if (!RegionManager.isTeleportPermitted(next) || !ROOF.insideBorder(next)) break
            to = next
        }
        if (to == player.location) return
        player.walkingQueue.reset()
        forceMove(player, player.location, to, 0, 20, null, 1157)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = MyArmRocs.owner(self) ?: return
        if (stage(owner) == GIANT_ROC) MyArmRocs.giantDied(owner)
    }
}
