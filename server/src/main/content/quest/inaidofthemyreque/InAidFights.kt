package content.quest.inaidofthemyreque

import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * One of the quest's enemies: Gadderanks or a vampyre juvinate, spawned for one player. Only that player can attack
 * it, and a juvinate shrugs off anything that is not silver (Silverlight, Darklight, a silver sickle, the wolfbane
 * dagger, the blessed axe, the rod of Ivandis, the Gadderhammer).
 */
class InAidFoe(id: Int, location: Location, val owner: Player, private val vampyre: Boolean,
               private val hitpoints: Int, private val combat: Int, private val onDeath: (InAidFoe) -> Unit) : NPC(id, location) {
    /** The cache's juvinates have no combat definitions of their own here: the levels are set after the spawn's defaults. */
    override fun init() {
        super.init()
        isRespawn = false
        isWalks = true
        isAggressive = true
        skills.setStaticLevel(Skills.HITPOINTS, hitpoints)
        skills.setLevel(Skills.HITPOINTS, hitpoints)
        skills.lifepoints = hitpoints
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) {
            skills.setStaticLevel(skill, combat)
            skills.setLevel(skill, combat)
        }
    }

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        if (entity is Player && entity != owner) {
            if (message) sendMessage(entity, "That is someone else's fight.")
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        val attacker = state.attacker
        if (vampyre && attacker is Player && !InAidFights.silverArmed(attacker)) {
            state.neutralizeHits()
            sendMessage(attacker, "Your weapon seems to have no effect on the vampyre: silver is what they fear.")
        }
    }

    override fun finalizeDeath(killer: Entity?) {
        super.finalizeDeath(killer)
        if (vampyre) {
            sendChat(this, "Ha, ha, ha, time to disappear and re-juvinate!")
            val mist = NPC.create(InAidFights.MIST, location)
            mist.isRespawn = false
            mist.init()
            runTask(owner, 4) { mist.clear() }
        }
        onDeath(this)
    }
}

/** Gadderanks's blood tithe in the general store, and the fight that ends it. */
object InAidFights {
    const val GADDERANKS_FIGHTING = 3518
    const val GADDERANKS_WOUNDED = 3519
    const val STORE_JUVINATE_A = 3521
    const val STORE_JUVINATE_B = 3522
    const val VELIAF_FIGHTING = 3539
    const val MIST = 3530
    const val TREK_JUVINATE_SHORT = 3537   // level 75, two of them
    const val TREK_JUVINATE_LONG = 3538    // level 50, four of them
    val SILVER = intArrayOf(2402, 6745, 6746, 2961, 2963, 13155, 2952, 10491, InAidListeners.GADDERHAMMER) + InAidListeners.RODS_OF_IVANDIS

    const val ATTR_FIGHT = "inaid:store-fight"
    /** Bits: 1 Gadderanks, 2 a juvinate, 4 Wiskit have been spoken to. */
    const val ATTR_TITHE_TALKS = "/save:inaid:tithe-talks"

    fun silverArmed(player: Player) = SILVER.any { inEquipment(player, it) }
    fun inStore(player: Player) = player.location.z == 0 && player.location.x in 3512..3518 && player.location.y in 3239..3243

    class StoreFight(val player: Player) {
        val foes = ArrayList<InAidFoe>()
        var veliaf: NPC? = null
        var wounded: NPC? = null
        var kills = 0
    }

    fun fight(player: Player): StoreFight? = getAttribute<StoreFight?>(player, ATTR_FIGHT, null)

    /** The screen goes black and the three of them attack. The townspeople's tithe queue is hidden while it lasts. */
    fun start(player: Player) {
        if (fight(player) != null) return
        InAidOfTheMyreque.setStage(player, InAidOfTheMyreque.FIGHT)
        val fight = StoreFight(player)
        setAttribute(player, ATTR_FIGHT, fight)
        lock(player, 5)
        openOverlay(player, 120)
        queueScript(player, 4) {
            setVarbit(player, InAidOfTheMyreque.VB_TITHE, 0)
            openOverlay(player, 170)
            spawn(fight, STORE_JUVINATE_A, Location.create(3513, 3241, 0), true, 60, 45)
            spawn(fight, STORE_JUVINATE_B, Location.create(3513, 3242, 0), true, 60, 45)
            spawn(fight, GADDERANKS_FIGHTING, Location.create(3514, 3241, 0), false, 40, 30)
            registerLogoutListener(player, ATTR_FIGHT) { reset(it) }
            GameWorldPulse.watch(fight)
            return@queueScript stopExecuting(player)
        }
    }

    private fun spawn(fight: StoreFight, id: Int, at: Location, vampyre: Boolean, hp: Int, combat: Int) {
        val foe = InAidFoe(id, at, fight.player, vampyre, hp, combat) { died(fight, it) }
        foe.init()
        foe.attack(fight.player)
        fight.foes.add(foe)
    }

    private fun died(fight: StoreFight, foe: InAidFoe) {
        val player = fight.player
        fight.foes.remove(foe)
        fight.kills++
        if (fight.veliaf == null && foe.id != GADDERANKS_FIGHTING) {
            val veliaf = NPC.create(VELIAF_FIGHTING, Location.create(3515, 3239, 0))
            veliaf.isRespawn = false
            veliaf.init()
            sendChat(veliaf, "Fear not my friend! I will come to your aid!")
            fight.veliaf = veliaf
        }
        if (foe.id == GADDERANKS_FIGHTING) {
            val wounded = NPC.create(GADDERANKS_WOUNDED, foe.location)
            wounded.isRespawn = false
            wounded.init()
            sendChat(wounded, "*cough*")
            fight.wounded = wounded
        }
        if (fight.foes.isEmpty() && fight.wounded != null) InAidOfTheMyreque.setStage(player, InAidOfTheMyreque.FIGHT + 4) // 260: all three are down
    }

    /** Leaving the store, dying or logging out puts the tithe back as it was: the fight starts over. */
    fun reset(player: Player) {
        val fight = fight(player) ?: return
        fight.foes.forEach { it.clear() }
        fight.veliaf?.clear()
        fight.wounded?.clear()
        removeAttribute(player, ATTR_FIGHT)
        clearLogoutListener(player, ATTR_FIGHT)
        if (InAidOfTheMyreque.stage(player) < InAidOfTheMyreque.GADDERANKS_DEAD) setVarbit(player, InAidOfTheMyreque.VB_TITHE, 1, true)
    }

    /** Gadderanks has died of his wounds: Veliaf stays in the store to be spoken to. */
    fun gadderanksDied(player: Player) {
        val fight = fight(player)
        fight?.foes?.forEach { it.clear() }
        fight?.veliaf?.clear()
        fight?.wounded?.clear()
        removeAttribute(player, ATTR_FIGHT)
        clearLogoutListener(player, ATTR_FIGHT)
        setVarbit(player, InAidOfTheMyreque.VB_TITHE, 2, true)
        InAidOfTheMyreque.setStage(player, InAidOfTheMyreque.GADDERANKS_DEAD)
    }

    /** Watches a store fight: Veliaf's blows, and the reset when its player walks out. */
    object GameWorldPulse {
        fun watch(fight: StoreFight) {
            submitWorldPulse(object : Pulse(3) {
                override fun pulse(): Boolean {
                    val player = fight.player
                    if (fight(player) !== fight) return true
                    if (!player.isActive || !inStore(player)) { reset(player); return true }
                    val veliaf = fight.veliaf ?: return false
                    val target = fight.foes.firstOrNull { !it.skills.let { s -> s.lifepoints <= 0 } } ?: return false
                    face(veliaf, target)
                    animate(veliaf, 390)
                    impact(target, RandomFunction.random(0, 7))
                    return false
                }
            })
        }
    }
}

/**
 * The escort: Ivan follows you along one of two swamp paths, two level 75 juvinates on the short one and four level
 * 50 on the long. Juvinates that are not fighting you go for Ivan; his armour, sickle and food (given beforehand in
 * the hideout) decide how long he lasts. If he is beaten he goes back to the hideout and the path's exit is the way out.
 */
object InAidTrek {
    const val IVAN = 3535
    const val ATTR_TREK = "inaid:trek"
    const val ATTR_HELM = "/save:inaid:ivan-helm"
    const val ATTR_BODY = "/save:inaid:ivan-body"
    const val ATTR_LEGS = "/save:inaid:ivan-legs"
    const val ATTR_SICKLE = "/save:inaid:ivan-sickle"
    const val ATTR_FOOD = "/save:inaid:ivan-food"     // pieces he carries, at most 15
    const val MAX_FOOD = 15
    val OUTSIDE_TEMPLE: Location = Location.create(3409, 3485, 0)
    val BY_CANIFIS: Location = Location.create(3495, 3466, 0)

    class Trek(val player: Player, val ivan: NPC) {
        val foes = ArrayList<InAidFoe>()
        var ivanHp = 40
        var ivanGone = false
    }

    fun trek(player: Player): Trek? = getAttribute<Trek?>(player, ATTR_TREK, null)

    fun begin(player: Player, short: Boolean) {
        if (trek(player) != null) return
        val start = if (short) Location.create(2858, 4562, 0) else Location.create(2838, 4587, 0)
        lock(player, 5)
        openOverlay(player, 120)
        queueScript(player, 3) {
            teleport(player, start)
            openOverlay(player, 170)
            if (short) sendMessage(player, "You decide to take the route through Canifis.") else sendMessage(player, "You decide to take the route through the swamp.")
            val ivan = NPC.create(IVAN, start.transform(0, -1, 0))
            ivan.isRespawn = false
            ivan.isWalks = false
            ivan.init()
            val trek = Trek(player, ivan)
            setAttribute(player, ATTR_TREK, trek)
            val spots = if (short) listOf(3 to 2, -3 to 3) else listOf(3 to 2, -3 to 2, 2 to 4, -2 to 4)
            for ((dx, dy) in spots) {
                val foe = if (short) InAidFoe(InAidFights.TREK_JUVINATE_SHORT, start.transform(dx, dy, 0), player, true, 90, 65) { died(trek, it) }
                else InAidFoe(InAidFights.TREK_JUVINATE_LONG, start.transform(dx, dy, 0), player, true, 60, 42) { died(trek, it) }
                foe.init()
                trek.foes.add(foe)
            }
            sendChat(trek.foes[0], "There's that tasty morsel Ivan! Time for some food...")
            trek.foes[0].attack(player)
            registerLogoutListener(player, ATTR_TREK) { p -> end(p); p.location = BY_CANIFIS }
            watch(trek)
            return@queueScript stopExecuting(player)
        }
    }

    private fun armour(player: Player) = listOf(ATTR_HELM, ATTR_BODY, ATTR_LEGS).count { getAttribute(player, it, false) }

    private fun watch(trek: Trek) {
        submitWorldPulse(object : Pulse(2) {
            var tick = 0
            override fun pulse(): Boolean {
                val player = trek.player
                if (trek(player) !== trek) return true
                if (!player.isActive || player.location.x !in 2816..2879 || player.location.y !in 4544..4607) { end(player); return true }
                tick++
                val ivan = trek.ivan
                if (!trek.ivanGone) {
                    if (ivan.location.getDistance(player.location) > 2) forceWalk(ivan, player.location, "smart")
                    for (foe in trek.foes) {
                        if (foe.properties.combatPulse.isAttacking || foe.inCombat()) continue
                        if (foe.location.getDistance(ivan.location) > 1.5) { forceWalk(foe, ivan.location, "smart"); continue }
                        if (tick % 2 != 0) continue
                        face(foe, ivan); animate(foe, 422)
                        val hit = maxOf(0, RandomFunction.random(0, 9) - 2 * armour(player))
                        trek.ivanHp -= hit
                        if (getAttribute(player, ATTR_SICKLE, false)) { face(ivan, foe); animate(ivan, 390); impact(foe, RandomFunction.random(0, 4)) }
                        if (trek.ivanHp <= 15) {
                            val food = getAttribute(player, ATTR_FOOD, 0)
                            if (food > 0) {
                                setAttribute(player, ATTR_FOOD, food - 1)
                                trek.ivanHp += 12
                                animate(ivan, 829)
                                sendMessage(player, "Ivan : Urgh, just had too eat some food, I only have ${food - 1} left.")
                            } else {
                                trek.ivanGone = true
                                sendNPCDialogue(player, IVAN, "I'm getting badly beaten up here, I'm going to die here if I stay...see you back at the old base.", FacialExpression.AFRAID)
                                poofClear(ivan)
                                break
                            }
                        }
                    }
                }
                return false
            }
        })
    }

    private fun died(trek: Trek, foe: InAidFoe) {
        trek.foes.remove(foe)
        val player = trek.player
        if (trek.foes.isEmpty() && !trek.ivanGone) arrive(player)
        else trek.foes.firstOrNull { !it.inCombat() }?.let { if (trek.ivanGone) it.attack(player) }
    }

    private fun arrive(player: Player) {
        end(player)
        lock(player, 4)
        openOverlay(player, 120)
        queueScript(player, 3) {
            teleport(player, OUTSIDE_TEMPLE)
            openOverlay(player, 170)
            InAidOfTheMyreque.setStage(player, InAidOfTheMyreque.DELIVERED)
            for (attr in arrayOf(ATTR_HELM, ATTR_BODY, ATTR_LEGS, ATTR_SICKLE, ATTR_FOOD)) removeAttribute(player, attr)
            openDialogue(player, IvanArrivesDialogue(), NPC(InAidDialogues.IVAN))
            return@queueScript stopExecuting(player)
        }
    }

    /** The exit path: back to Canifis. Ivan keeps his armour; what food he has left goes back with him. */
    fun escape(player: Player) {
        val trek = trek(player)
        if (trek != null && trek.ivanGone) setAttribute(player, ATTR_FOOD, 0)
        end(player)
        teleport(player, BY_CANIFIS)
        if (trek != null) sendDialogue(player, "You manage to escape from the rest of the vampyre juvinates and continue on your journey.")
    }

    fun end(player: Player) {
        val trek = trek(player) ?: return
        trek.foes.forEach { it.clear() }
        trek.ivan.clear()
        removeAttribute(player, ATTR_TREK)
        clearLogoutListener(player, ATTR_TREK)
    }
}

/**
 * Lighting the furnace: its smoke is seen from Castle Drakan. The 2009 scene rose from the burning furnace and drew
 * back to Vanstrom and Gadderanks; the lines are the transcript's.
 */
class CastleDrakanCutscene(player: Player) : Cutscene(player) {
    companion object {
        const val VANSTROM = 1577
        const val GADDERANKS = 3517
        const val GABRIELA = 3557
    }

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(14130) // Burgh de Rott's east side: the furnace is at 3527,3209 (local 7,9)
        addNPC(VANSTROM, 3, 14, Direction.EAST)
        addNPC(GADDERANKS, 5, 14, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        val v = FacialExpression.NEUTRAL
        fun vanstrom(text: String) = dialogueUpdate(VANSTROM, v, text)
        fun gadderanks(text: String) = dialogueUpdate(GADDERANKS, FacialExpression.AFRAID, text)
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> { teleport(player, 6, 6); moveCamera(7, 6, 250); rotateCamera(7, 9, 150); fadeFromBlack(); timedUpdate(4) }
            2 -> { moveCamera(7, 6, 900, 4); rotateCamera(7, 9, 600, 4); timedUpdate(5) }
            3 -> { moveCamera(4, 9, 500, 6); rotateCamera(4, 14, 150, 6); timedUpdate(5) }
            4 -> vanstrom("Gadderanks.")
            5 -> gadderanks("My lord... We've finished our latest round of tithing. I'm afraid we haven't been able to collect the desired amount.")
            6 -> vanstrom("I saw your wife today, Gadderanks. She's well.")
            7 -> vanstrom("I hope she stays that way.")
            8 -> gadderanks("My lord Vanstrom, there are precious few human settlements left worth collecting tithes from.")
            9 -> gadderanks("Mort'ton is just a dead town, full of afflicted. Lord Malak was so ill when he drank of them last time.")
            10 -> gadderanks("Canifis is delivering more than expected but that still isn't sufficient.")
            11 -> gadderanks("Please, where should I get the remainder from?")
            12 -> vanstrom("I couldn't care less for your problems Gadderanks. Just do the job you've been appointed to do.")
            13 -> vanstrom("Wait... Do you smell that? Smoke. It's coming from Burgh de Rott.")
            14 -> gadderanks("But Burgh de Rott is abandoned.")
            15 -> vanstrom("No. Burgh de Rott was abandoned. That is clearly no longer the case.")
            16 -> vanstrom("It seems you have a fresh appointment, Gadderanks. I hope there will be no more delay.")
            17 -> { fadeToBlack(); timedUpdate(4) }
            18 -> dialogueUpdate(GABRIELA, FacialExpression.AFRAID, "It's Gadderanks! He's found us!")
            19 -> end { }
        }
    }
}

/** Outside Paterdomus, the swamp behind you. */
class IvanArrivesDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("You manage to slay the rest of the vampyre juvinates and continue on your journey.")
        npc("Many thanks for bringing me safely to the temple. I'm going to rush on ahead as I'm eager to get out of these muddy clothes.")
        player("Not a problem. I need to chat to Drezel about some things. I'll see you later.")
    }
}
