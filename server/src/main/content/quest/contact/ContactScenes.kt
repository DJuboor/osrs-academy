package content.quest.contact

import content.quest.contact.Contact.Companion.FIND_OSMAN
import content.quest.contact.Contact.Companion.HEARD
import content.quest.contact.Contact.Companion.KERIS
import content.quest.contact.Contact.Companion.SCARAB
import content.quest.contact.Contact.Companion.SCARAB_DEAD
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/*
 * Contact!'s three cutscenes (their lines are the transcript's; their staging is from the OSRS quest page's account of
 * each), the cavern beyond the tunnels, and the scabarites' behaviour: the giant scarab and the mages that put lights out.
 */

/** The High Priest's delegation is turned back at the bridge to Menaphos. Region 12843: the bridge west of the gate. */
class BridgeCutscene(player: Player) : Cutscene(player) {
    private val priest = 3078
    private val coenus = 5278
    private val guard = 5277
    override fun setup() {
        setExit(player.location)
        loadRegion(12843)
        addNPC(priest, 62, 32, Direction.WEST)
        addNPC(coenus, 56, 32, Direction.EAST)
        addNPC(guard, 55, 32, Direction.EAST)
        addNPC(guard, 55, 33, Direction.EAST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> {
                teleport(player, 63, 33)
                moveCamera(59, 27, 450)
                rotateCamera(58, 32, 150)
                fadeFromBlack()
                timedUpdate(3)
            }
            2 -> { move(getNPC(priest)!!, 59, 32); timedUpdate(4) }
            3 -> dialogueUpdate(coenus, FacialExpression.ANGRY, "Halt! Don't take another step!")
            4 -> dialogueUpdate(priest, FacialExpression.ANNOYED, "That is an improper greeting. You address the High Priest of Icthlarin!")
            5 -> dialogueUpdate(coenus, FacialExpression.ANGRY, "Don't try my patience! I have been ordered to stop anyone attempting to cross this bridge!")
            6 -> dialogueUpdate(priest, FacialExpression.NEUTRAL, "We have discovered that we are not contagious. You must let us pass!")
            7 -> dialogueUpdate(coenus, FacialExpression.ANGRY, "Step back or we will open fire.")
            8 -> dialogueUpdate(priest, FacialExpression.ANGRY, "You wouldn't dare!")
            9 -> {
                getNPCs(guard).forEach { it.animate(Animation(426)) }
                dialogueUpdate(coenus, FacialExpression.FURIOUS, "Archers, take your mark!")
            }
            10 -> dialogueUpdate(priest, FacialExpression.WORRIED, "You wouldn't?")
            11 -> dialogueUpdate(coenus, FacialExpression.FURIOUS, "Take aim!")
            12 -> {
                move(getNPC(priest)!!, 63, 32)
                dialogueUpdate(priest, FacialExpression.SCARED, "Run!")
            }
            13 -> {
                getNPCs(guard).forEach {
                    it.animate(Animation(426))
                    Projectile.create(it, getNPC(priest), 10, 40, 36, 30, 50, 15, 11).send()
                }
                dialogueUpdate(coenus, FacialExpression.FURIOUS, "Fire!")
            }
            14 -> end {
                resetCamera()
                Contact.setStage(player, HEARD)
                DialogueLabeller.open(player, ContactHighPriestDialogue("after_bridge"), NPC(ContactListeners.HIGH_PRIEST))
            }
        }
    }
}

/** Osman gets past Jex into the cellar of the Temple of the Lesser Gods. Region 13099: Sophanem. */
class SneakCutscene(player: Player) : Cutscene(player) {
    private val osman = 5287
    private val jex = ContactListeners.JEX
    override fun setup() {
        setExit(player.location)
        loadRegion(13099)
        addNPC(jex, 42, 48, Direction.SOUTH)
        addNPC(osman, 47, 49, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> {
                teleport(player, 40, 56)
                moveCamera(44, 42, 500)
                rotateCamera(43, 48, 150)
                fadeFromBlack()
                timedUpdate(3)
            }
            2 -> dialogueUpdate(osman, FacialExpression.SUSPICIOUS, "Psst!")
            3 -> {
                getNPC(jex)!!.faceLocation(getNPC(osman)!!.location)
                dialogueUpdate(jex, FacialExpression.HALF_ASKING, "Huh?")
            }
            4 -> { move(getNPC(osman)!!, 43, 48); timedUpdate(4) }
            5 -> {
                getNPC(osman)!!.faceLocation(getNPC(jex)!!.location)
                getNPC(osman)!!.animate(Animation(401))
                timedUpdate(1)
            }
            6 -> { getNPC(jex)!!.animate(Animation(836)); timedUpdate(4) }
            7 -> { move(getNPC(osman)!!, 50, 45); timedUpdate(8) }
            8 -> { getNPC(osman)!!.animate(Animation(827)); timedUpdate(2) }
            9 -> end {
                resetCamera()
                Contact.setStage(player, FIND_OSMAN)
                player.animate(Animation(2111))
                sendPlayerDialogue(player, "Osman's been gone for hours. I think I should have a look for him.", FacialExpression.SLEEPING)
            }
        }
    }
}

/** Osman and Maisa talk across the chasm; the cavern shakes and the swarms gather into the giant scarab. Region 12944. */
class ScarabCutscene(player: Player) : Cutscene(player) {
    private val osman = 5286
    private val maisa = 5281
    private val swarm = ContactTunnels.SCARAB_SWARM
    private val scarab = 5292
    override fun setup() {
        setExit(ContactListeners.CAVERN)
        loadRegion(ContactChasm.REGION)
        addNPC(osman, 23, 30, Direction.WEST)
        addNPC(maisa, 18, 30, Direction.EAST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { Contact.setStage(player, SCARAB); fadeToBlack(); timedUpdate(5) }
            1 -> {
                teleport(player, 36, 27)
                moveCamera(27, 24, 520)
                rotateCamera(22, 30, 150)
                fadeFromBlack()
                timedUpdate(3)
            }
            2 -> dialogueUpdate(osman, FacialExpression.NEUTRAL, "... and whatever you do, don't risk giving yourself away when you help the citizens return.")
            3 -> dialogueUpdate(maisa, FacialExpression.ANNOYED, "I know what I'm doing Osman.")
            4 -> {
                shakeCamera(CameraShakeType.TILT, 2, 6, 128, 2)
                dialogueUpdate(maisa, FacialExpression.AFRAID, "Hang on... What's going on? What's that shaking?")
            }
            5 -> dialogueUpdate(osman, FacialExpression.PANICKED, "Get out of here quick! Before the cave collapses!")
            6 -> {
                move(getNPC(maisa)!!, 12, 30)
                addNPC(swarm, 25, 32, Direction.WEST)
                addNPC(swarm, 25, 28, Direction.WEST)
                addNPC(swarm, 27, 30, Direction.WEST)
                getNPCs(swarm).forEach { move(it, 24, 30) }
                timedUpdate(5)
            }
            7 -> {
                moveCamera(33, 26, 480, 3)
                rotateCamera(25, 30, 200, 3)
                playerDialogueUpdate(FacialExpression.SCARED, "Osman!")
            }
            8 -> {
                getNPCs(swarm).forEach { it.clear() }
                getNPC(osman)?.clear()
                getNPC(maisa)?.clear()
                addNPC(scarab, 25, 32, Direction.EAST)
                getNPC(scarab)!!.animate(Animation(5458))
                timedUpdate(4)
            }
            9 -> playerDialogueUpdate(FacialExpression.AFRAID, "Uh oh...")
            10 -> end {
                resetCamera()
                shakeCamera(CameraShakeType.TILT, 0, 0, 0, 0)
                runTask(player, 2) { if (player.location.regionId == ContactChasm.REGION) ContactChasm.spawnScarab(player) }
            }
        }
    }
}

/**
 * The cavern beyond the tunnels (region 12944): Kaleef's body, the chasm with Maisa beyond it, and the giant scarab.
 * The scarab, the scabarites it calls and Osman afterwards belong to one player and go when that player does.
 */
class ContactChasm : MapZone("Sophanem cavern", true) {
    companion object {
        val INSTANCE = ContactChasm()
        const val REGION = 12944
        const val GIANT_SCARAB = 5253
        val SCARAB_SPAWN: Location = Location.create(3227, 9251, 0)
        const val ATTR_OWNER = "contact:owner"
        private const val ATTR_NPCS = "contact:cavern-npcs"

        @Suppress("UNCHECKED_CAST")
        fun mine(player: Player) = getAttribute(player, ATTR_NPCS, ArrayList<NPC>()) as ArrayList<NPC>

        fun add(player: Player, id: Int, at: Location): NPC {
            val npc = NPC.create(id, at)
            npc.isRespawn = false
            setAttribute(npc, ATTR_OWNER, player)
            npc.init()
            val list = mine(player); list.add(npc); setAttribute(player, ATTR_NPCS, list)
            return npc
        }

        fun clear(player: Player) {
            mine(player).forEach { if (it.isActive) it.clear() }
            removeAttribute(player, ATTR_NPCS)
        }

        fun spawnScarab(player: Player) {
            if (Contact.stage(player) != SCARAB || mine(player).any { it.id == GIANT_SCARAB && it.isActive }) return
            val scarab = add(player, GIANT_SCARAB, SCARAB_SPAWN)
            scarab.isAggressive = true
            scarab.attack(player)
            player.musicPlayer.unlock(615, true)
            sendMessage(player, "The Giant Scarab forms out of several scarab swarms and attacks!")
        }

        fun spawnOsman(player: Player, at: Location = Location.create(3236, 9245, 0)) {
            if (Contact.stage(player) != SCARAB_DEAD || mine(player).any { it.id == ContactListeners.OSMAN_CAVERN && it.isActive }) return
            val osman = add(player, ContactListeners.OSMAN_CAVERN, at)
            osman.isWalks = false
            osman.isAggressive = false
            osman.face(player)
        }

        fun osmanLeaves(player: Player) {
            mine(player).filter { it.id == ContactListeners.OSMAN_CAVERN }.forEach { poofClear(it) }
        }

        fun owner(npc: NPC): Player? = getAttribute<Player?>(npc, ATTR_OWNER, null)
    }

    override fun enter(e: Entity): Boolean {
        val player = e as? Player ?: return super.enter(e)
        when (Contact.stage(player)) {
            FIND_OSMAN -> runTask(player, 2) { if (Contact.stage(player) == FIND_OSMAN && player.location.regionId == REGION) ScarabCutscene(player).start() }
            SCARAB -> runTask(player, 2) { if (player.location.regionId == REGION) spawnScarab(player) }
            SCARAB_DEAD -> runTask(player, 2) { if (player.location.regionId == REGION) spawnOsman(player) }
        }
        return super.enter(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) clear(e)
        return super.leave(e, logout)
    }
}

/**
 * The giant scarab (level 191): melee up close, a ranged attack that looks like an earth blast, both up to 20; it
 * poisons (starting at 9), can put the player's light out, and every so often calls a scarab mage or a locust rider
 * (level 66 and 68) to its side, three at most. Kaleef's Keris falls out of it when it dies.
 */
class GiantScarabBehavior : NPCBehavior(ContactChasm.GIANT_SCARAB) {
    private val attacks = MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(5457, Priority.HIGH)).setMaximumHit(20),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(5457, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 139, 40, 30, 50, 50, 14, 255)).setMaximumHit(20))
    private val minions = intArrayOf(5254, 5255, 5256)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = ContactChasm.owner(self) ?: return true
        if (attacker == owner) return true
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "It's not after you...")
        return false
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = ContactChasm.owner(self).let { it == null || it == target }

    override fun tick(self: NPC): Boolean {
        val owner = ContactChasm.owner(self) ?: return true
        if (!owner.isActive || owner.location.regionId != ContactChasm.REGION) { self.clear(); return true }
        if (!self.inCombat() && owner.skills.lifepoints > 0) self.attack(owner)
        val ticks = getAttribute(self, "contact:summon", 0) + 1
        setAttribute(self, "contact:summon", ticks)
        if (ticks % 40 == 20 && ContactChasm.mine(owner).count { it.id in minions && it.isActive } < 3) {
            self.animate(Animation(5458))
            val at = self.location.transform(RandomFunction.random(-2, 4), RandomFunction.random(-2, 4), 0)
            val minion = ContactChasm.add(owner, minions[RandomFunction.random(minions.size)], if (core.game.world.map.RegionManager.isTeleportPermitted(at)) at else self.location)
            minion.isAggressive = true
            minion.attack(owner)
        }
        return true
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        if (state.estimatedHit > 0 && RandomFunction.roll(4)) applyPoison(player, self, 45)
        if (RandomFunction.roll(10)) ContactListeners.extinguish(player)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = ContactChasm.owner(self) ?: return
        if (Contact.stage(owner) != SCARAB) return
        Contact.setStage(owner, SCARAB_DEAD)
        ContactChasm.mine(owner).filter { it !== self && it.isActive }.forEach { poofClear(it) }
        if (!Contact.ownsKeris(owner)) produceGroundItem(owner, KERIS, 1, self.location)
        ContactChasm.spawnOsman(owner, self.location.transform(2, 2, 0))
        sendMessage(owner, "The giant scarab collapses, and a dagger falls from between its plates.")
    }
}

/** Scarab mages, the tunnels' (level 93) and the giant scarab's (66): their swarm of beetles can put a light out. */
class ScarabMageBehavior : NPCBehavior(5250, 5254) {
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim is Player && RandomFunction.roll(8)) ContactListeners.extinguish(victim)
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = ContactChasm.owner(self).let { it == null || it == target }
}

/** The riders the giant scarab calls fight only the player it is fighting. */
class SummonedRiderBehavior : NPCBehavior(5255, 5256) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = ContactChasm.owner(self).let { it == null || it == target }
}
