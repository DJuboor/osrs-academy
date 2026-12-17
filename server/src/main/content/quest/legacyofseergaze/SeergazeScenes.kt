package content.quest.legacyofseergaze

import content.quest.legacyofseergaze.LegacyOfSeergaze.Companion as Q
import core.api.*
import core.api.utils.PlayerCamera
import core.game.activity.Cutscene
import core.game.component.Component
import org.rs09.consts.Components
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/**
 * Legacy of Seergaze's scenes: the meeting on Paterdomus' top floor, the walk down to Burgh de Rott and Ivan's
 * reveal, the fright in the laboratory, the meeting in the blood altar's cavern, the Vyrewatch ambush and Safalaan's
 * power, and Drezel's blessing in the columbarium. People the quest puts in a scene belong to the player they were
 * spawned for ([OWNER]) and go when the scene or the player does.
 */
object SeergazeScenes {
    const val OWNER = "seergaze:owner"
    private const val ESCORT = "seergaze:escort"
    private const val GUARDS = "seergaze:guards"
    private const val EXPEDITION = "seergaze:expedition"

    val TEMPLE_TOP = ZoneBorders(3400, 3480, 3418, 3497, 2)
    val BURGH_DE_ROTT = ZoneBorders(3474, 3170, 3560, 3245)
    val LAB = ZoneBorders(3624, 9681, 3640, 9700)
    val CAVERN = ZoneBorders(3540, 9755, 3575, 9786)
    val HIDEOUT_ARRIVAL = Location(3627, 9644, 0)

    private val TELEPORT_ANIM = Animation(8939)
    private val TELEPORT_GFX = Graphics(1576)

    fun fadeOut(player: Player) {
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
    }

    fun fadeIn(player: Player) {
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
    }

    fun owned(npc: NPC, player: Player) = getAttribute<String?>(npc, OWNER, null) == player.username

    fun ownerOf(npc: NPC): Player? = getAttribute<String?>(npc, OWNER, null)?.let { core.game.world.repository.Repository.getPlayerByName(it) }

    fun spawnFor(player: Player, id: Int, loc: Location, walks: Boolean = false): NPC {
        val npc = NPC.create(id, loc)
        npc.isRespawn = false
        npc.isWalks = walks
        npc.isNeverWalks = !walks
        setAttribute(npc, OWNER, player.username)
        npc.init()
        return npc
    }

    // ---- The walk down to Burgh de Rott ----

    fun escorting(player: Player): Boolean = getAttribute<NPC?>(player, ESCORT, null)?.let { it.isActive } ?: false

    /** "I can take you to Burgh de Rott.": the mercenary follows the player down through Mort Myre. */
    fun startEscort(player: Player, at: NPC) {
        if (escorting(player)) return
        val merc = spawnFor(player, MERCENARY, at.location, walks = true)
        merc.isAggressive = false
        setAttribute(player, ESCORT, merc)
        Q.setStage(player, Q.ESCORTING)
        Q.sync(player)
        sendMessage(player, "You decide to escort the Mercenary Adventurer down to Burgh de Rott.")
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!merc.isActive) return true
                if (!player.isActive || merc.location.z != player.location.z || !merc.location.withinDistance(player.location, 16)) {
                    poofClear(merc)
                    removeAttribute(player, ESCORT)
                    if (player.isActive) {
                        sendMessage(player, "The Mercenary Adventurer has lost sight of you. He'll be waiting at Paterdomus.")
                        Q.sync(player)
                    }
                    return true
                }
                if (inBorders(player, BURGH_DE_ROTT) && merc.location.withinDistance(player.location, 10)) {
                    reveal(player, merc)
                    return true
                }
                if (!merc.pulseManager.hasPulseRunning() && !merc.location.withinDistance(player.location, 1)) {
                    merc.pulseManager.run(object : MovementPulse(merc, player, Pathfinder.SMART) {
                        override fun pulse(): Boolean { face(merc, player); return false }
                    }, PulseType.STANDARD)
                }
                return false
            }
        })
    }

    /** Hook for the Burgh de Rott Ramble (m-temple-trekking) to call when its route reaches the village. */
    @JvmStatic fun rambleArrived(player: Player) {
        val merc = getAttribute<NPC?>(player, ESCORT, null)
        if (merc != null && merc.isActive) reveal(player, merc)
    }

    private fun reveal(player: Player, merc: NPC) {
        merc.pulseManager.clear()
        merc.transform(IVAN)
        face(merc, player)
        sendMessage(player, "The stranger removes his helmet...")
        openDialogue(player, IvanRevealDialogue(seergazeName(player)), merc)
    }

    fun finishReveal(player: Player) {
        val merc = getAttribute<NPC?>(player, ESCORT, null)
        removeAttribute(player, ESCORT)
        Q.setStage(player, Q.ARRIVED)
        player.lock(12)
        fadeOut(player)
        runTask(player, 8) {
            if (merc != null && merc.isActive) poofClear(merc)
            fadeIn(player)
            sendMessage(player, "Ivan walks off towards the dilapidated inn.")
            Q.sync(player)
        }
    }

    // ---- Paterdomus' top floor ----

    fun climbedToTop(player: Player) {
        if (Q.stage(player) == Q.TALKED_DREZEL) {
            runTask(player, 2) { if (inBorders(player, TEMPLE_TOP)) ConspiracyScene(player).start() }
        } else if (Q.stage(player) == Q.AMBUSH) {
            runTask(player, 2) { if (inBorders(player, TEMPLE_TOP)) spawnGuards(player, true) }
        }
    }

    fun spawnGuards(player: Player, returning: Boolean) {
        clearGuards(player)
        // both come back at full strength if the player left mid-fight: the pair has to be beaten together
        setAttribute(player, Q.ATTR_GUARDS_DOWN, 0)
        val guards = arrayListOf(
            spawnFor(player, SeergazeCombat.FISTANDANTILUS, Location(3410, 3489, 2), walks = true),
            spawnFor(player, SeergazeCombat.ZAROMARK, Location(3411, 3487, 2), walks = true))
        setAttribute(player, GUARDS, guards)
        for (g in guards) {
            sendChat(g, if (g.id >= SeergazeCombat.FISTANDANTILUS) (if (returning) "Maim...death!" else "Kill! Kill!") else (if (returning) "Kill!" else "Prepare to die!"))
            g.attack(player)
        }
        if (!returning) player.musicPlayer.unlock(516, true)
    }

    fun clearGuards(player: Player) {
        getAttribute<ArrayList<NPC>?>(player, GUARDS, null)?.forEach { if (it.isActive) poofClear(it) }
        removeAttribute(player, GUARDS)
    }

    fun guardsFighting(player: Player): Boolean = getAttribute<ArrayList<NPC>?>(player, GUARDS, null)?.any { it.isActive } ?: false

    /** The quest helper's next blow: a bodyguard still in the fight, and the weapon of [styles] (melee, range) he does not pray against. */
    fun openGuard(player: Player, styles: Map<*, *>): Map<String, Any>? {
        val guard = getAttribute<ArrayList<NPC>?>(player, GUARDS, null)?.firstOrNull { it.isActive && !kneeling(it) } ?: return null
        val shut = SeergazeCombat.prayer(guard)
        val weapon = (if (shut == 0) styles["range"] else styles["melee"]) ?: return null
        return mapOf("npc" to guard.name, "wield" to weapon, "switch" to true)
    }

    /** A beaten bodyguard drops to one knee and stops fighting; when both are down they get up and teleport away. */
    val KNEEL = Animation(645) // guessed: the kneeling prayer pose, the cache names no kneel for these two

    fun kneeling(npc: NPC): Boolean = getAttribute(npc, "seergaze:kneeling", false)

    fun guardDefeated(player: Player, guard: NPC) {
        val bit = if (guard.id >= SeergazeCombat.FISTANDANTILUS) 1 else 2
        val down = getAttribute(player, Q.ATTR_GUARDS_DOWN, 0) or bit
        setAttribute(player, Q.ATTR_GUARDS_DOWN, down)
        setAttribute(guard, "seergaze:kneeling", true)
        guard.properties.combatPulse.stop()
        guard.walkingQueue.reset()
        guard.locks.lockMovement(1000)
        guard.animate(KNEEL)
        if (down != 3) {
            sendMessage(player, "I've defeated one of these body guards. He's out of the fight!")
            return
        }
        player.properties.combatPulse.stop()
        Q.setStage(player, Q.FOUGHT)
        val guards = getAttribute<ArrayList<NPC>?>(player, GUARDS, null).orEmpty().filter { it.isActive }
        guards.forEach { it.animate(Animation(-1)); it.visualize(TELEPORT_ANIM, TELEPORT_GFX) }
        sendPlayerDialogue(player, "Oh no! They're teleporting away! This isn't over! I'm going to rid the world of you for good!")
        runTask(player, 3) { guards.forEach { if (it.isActive) poofClear(it) } }
        addDialogueAction(player) { p, _ ->
            sendPlayerDialogue(p, "Okay, I'd better have a look for some clues so I can convince Drazel of what I saw. I can scarcely belive it myself!")
        }
    }

    // ---- The laboratory ----

    fun enteredLab(player: Player) {
        val at = Q.stage(player)
        if (at >= Q.EXPEDITION) player.musicPlayer.unlock(518, true) // The Terrible Tunnels
        if (at !in Q.EXPEDITION..Q.DOOR_SAWN || getAttribute<ArrayList<NPC>?>(player, EXPEDITION, null)?.any { it.isActive } == true) return
        val scared = getAttribute(player, Q.ATTR_SCARED, false)
        val people = arrayListOf(
            spawnFor(player, if (scared) SAFALAAN_EXP else SAFALAAN_BODY, Location(3630, 9684, 0)),
            spawnFor(player, if (scared) ANDIESS_EXP else ANDIESS_BODY, Location(3631, 9686, 0)),
            spawnFor(player, if (scared) KAEL_EXP else KAEL_BODY, Location(3634, 9684, 0))
        )
        setAttribute(player, EXPEDITION, people)
        if (!scared) {
            people.forEach { it.animate(Animation(836)) }
            runTask(player, 2) {
                sendPlayerDialogue(player, "Hmm, something doesn't seem quite right... it's a bit dark down here, and it's too quiet! Hello? Is anyone there? Oh, no! Safalaan and the Myreque fighters!", FacialExpression.SCARED)
                scareWhenNear(player, people)
            }
        }
    }

    /** The bodies' own option is named "hidden", which the client never shows: whoever walks up to one has looked at it. */
    private fun scareWhenNear(player: Player, bodies: List<NPC>) = GameWorld.Pulser.submit(object : Pulse(1) {
        override fun pulse(): Boolean {
            if (!player.isActive || !inBorders(player, LAB) || getAttribute(player, Q.ATTR_SCARED, false)) return true
            val near = bodies.firstOrNull { it.isActive && it.location.withinDistance(player.location, 1) } ?: return false
            if (player.dialogueInterpreter.dialogue != null || player.interfaceManager.isOpened) return false
            openDialogue(player, ScareDialogue(seergazeName(player), near.id, if (player.isMale) "him" else "her"), near)
            return true
        }
    })

    /** The bodies get up: they were only playing dead. */
    fun springUp(player: Player) {
        setAttribute(player, Q.ATTR_SCARED, true)
        getAttribute<ArrayList<NPC>?>(player, EXPEDITION, null)?.forEach {
            when (it.id) {
                SAFALAAN_BODY -> it.transform(SAFALAAN_EXP)
                ANDIESS_BODY -> it.transform(ANDIESS_EXP)
                KAEL_BODY -> it.transform(KAEL_EXP)
            }
            it.animate(Animation(-1))
        }
    }

    /** Through the sawn door: Safalaan sends the player on, and the three go ahead into the tunnels. */
    fun throughDoor(player: Player) {
        player.musicPlayer.unlock(521, true) // The Terrible Caverns
        if (Q.stage(player) != Q.DOOR_SAWN) return
        sendNPCDialogue(player, SAFALAAN_EXP, "Okay, good work getting us through that door! We're going to go on ahead, catch up with us later.")
        Q.setStage(player, Q.IN_TUNNELS)
        clearExpedition(player)
        sendMessage(player, "The Myreque disappear.")
    }

    fun clearExpedition(player: Player) {
        getAttribute<ArrayList<NPC>?>(player, EXPEDITION, null)?.forEach { if (it.isActive) poofClear(it) }
        removeAttribute(player, EXPEDITION)
    }

    // ---- The cavern of the strange stones ----

    fun enteredCavern(player: Player) {
        val at = Q.stage(player)
        if (at !in Q.IN_TUNNELS..Q.STONES_SEARCHED) return
        if (getAttribute<ArrayList<NPC>?>(player, EXPEDITION, null)?.any { it.isActive } == true) return
        val people = arrayListOf(
            spawnFor(player, SAFALAAN_EXP, Location(3552, 9775, 0)),
            spawnFor(player, ANDIESS_EXP, Location(3550, 9774, 0)),
            spawnFor(player, KAEL_EXP, Location(3554, 9774, 0))
        )
        setAttribute(player, EXPEDITION, people)
        if (at == Q.IN_TUNNELS) {
            Q.setStage(player, Q.MET_UP)
            openDialogue(player, MeetingDialogue(), people[0])
        }
    }

    fun leftArea(player: Player) {
        if (Q.stage(player) < Q.BACK_AT_BASE) clearExpedition(player)
    }

    /** "I sense our expedition might be in some danger." Two Vyrewatch, Andiess's death, Kael's flight and Safalaan's power. */
    fun fightOrFlight(player: Player) {
        val people = getAttribute<ArrayList<NPC>?>(player, EXPEDITION, null) ?: return
        val safalaan = people.firstOrNull { it.id == SAFALAAN_EXP } ?: return
        val andiess = people.firstOrNull { it.id == ANDIESS_EXP }
        val kael = people.firstOrNull { it.id == KAEL_EXP }
        if (getAttribute(player, "seergaze:ambush", false)) return
        setAttribute(player, "seergaze:ambush", true)
        val vyreA = spawnFor(player, SeergazeCombat.CUTSCENE_VYRE_A, Location(3549, 9778, 0), walks = true)
        val vyreB = spawnFor(player, SeergazeCombat.CUTSCENE_VYRE_B, Location(3560, 9776, 0), walks = true)
        people.add(vyreA); people.add(vyreB)
        GameWorld.Pulser.submit(object : Pulse(1) {
            var t = 0
            override fun pulse(): Boolean {
                if (!player.isActive || !inBorders(player, CAVERN)) {
                    removeAttribute(player, "seergaze:ambush")
                    clearExpedition(player)
                    return true
                }
                when (t++) {
                    0 -> sendChat(vyreA, "Slurp! Meat sacks!")
                    2 -> sendChat(vyreB, "No! Spear practice!")
                    4 -> andiess?.let { sendChat(it, "${seergazeName(player)}, attack the Vyres! We'll get Safalaan out!") }
                    6 -> { vyreB.faceLocation(andiess?.location ?: safalaan.location); vyreB.animate(Animation(SeergazeCombat.VYRE_ATTACK_ANIM)); andiess?.animate(Animation(836)) }
                    9 -> andiess?.let { poofClear(it) }
                    10 -> kael?.let { sendChat(it, "LET'S GO!"); forceWalk(it, Location(3572, 9767, 0), "smart") }
                    14 -> {
                        kael?.let { poofClear(it) }
                        vyreA.transform(SeergazeCombat.AMBUSH_VYRE_A); vyreB.transform(SeergazeCombat.AMBUSH_VYRE_B)
                        vyreA.attack(player)
                        face(vyreB, safalaan)
                    }
                    18, 22, 26, 30, 34 -> { vyreB.animate(Animation(SeergazeCombat.VYRE_ATTACK_ANIM)); safalaan.animate(Animation(424)) }
                    20 -> sendMessage(player, "Safalaan seems to be getting weaker.")
                    28 -> sendMessage(player, "Safalaan seems quite busy at the moment.")
                    36 -> { sendChat(player, "Oh, my! What's happening to Safalaan?"); safalaan.animate(Animation(836)) }
                    39 -> {
                        safalaan.transform(SAFALAAN_RISEN)
                        playAudio(player, 4785)
                        safalaan.graphics(Graphics(SeergazeCombat.ENERGY_GFX))
                    }
                    43 -> { playAudio(player, 4789); safalaan.graphics(Graphics(SeergazeCombat.ENERGY_GFX)) }
                    47 -> {
                        playAudio(player, 4781)
                        safalaan.graphics(Graphics(SeergazeCombat.EXPLOSION_GFX))
                        player.properties.combatPulse.stop()
                        vyreA.properties.combatPulse.stop(); vyreB.properties.combatPulse.stop()
                    }
                    49 -> { forceWalk(vyreA, Location(3545, 9784, 0), "smart"); forceWalk(vyreB, Location(3570, 9768, 0), "smart") }
                    52 -> {
                        poofClear(vyreA); poofClear(vyreB)
                        safalaan.transform(SAFALAAN_EXP)
                        removeAttribute(player, "seergaze:ambush")
                        openDialogue(player, AfterAmbushDialogue(seergazeName(player)), safalaan)
                        return true
                    }
                }
                return false
            }
        })
    }

    /** "Please, let's just get back to the base": both of them back in the Meiyerditch hideout. */
    fun backToBase(player: Player) {
        Q.setStage(player, Q.BACK_AT_BASE)
        player.lock(12)
        fadeOut(player)
        runTask(player, 8) {
            clearExpedition(player)
            teleport(player, HIDEOUT_ARRIVAL)
            fadeIn(player)
            Q.sync(player)
        }
    }

    // ---- The hideout and the columbarium ----

    fun panToBarrel(player: Player) {
        val cam = PlayerCamera(player)
        cam.panTo(3624, 9645, 400, 4)
        cam.rotateTo(3624, 9647, 300, 4)
    }

    fun resetCamera(player: Player) = PlayerCamera(player).reset()

    /** The wall storage at its first search: the camera moves in on the sparkle. */
    fun showTalisman(player: Player) {
        val cam = PlayerCamera(player)
        cam.panTo(3425, 9958, 350, 3)
        cam.rotateTo(3425, 9961, 250, 3)
        runTask(player, 4) {
            sendPlayerDialogue(player, "Blimey! A blood talisman!", FacialExpression.AMAZED)
            cam.reset()
        }
    }

    /** Drezel follows the player down, congratulates and blesses them, and goes back up. */
    fun drezelBlessing(player: Player) {
        setVarbit(player, Q.VB_DREZEL_AWAY, 1)
        val drezel = spawnFor(player, DREZEL, Location(3422, 9964, 0), walks = true)
        forceWalk(drezel, player.location.transform(0, 1, 0), "smart")
        runTask(player, 6) {
            face(drezel, player)
            openDialogue(player, DrezelBlessingDialogue(seergazeName(player)), drezel)
        }
    }

    fun drezelLeaves(player: Player, drezel: NPC?) {
        sendMessage(player, "Drezel heads back upstairs.")
        if (drezel != null && drezel.isActive) forceWalk(drezel, Location(3422, 9964, 0), "smart")
        runTask(player, 6) {
            if (drezel != null && drezel.isActive) poofClear(drezel)
            setVarbit(player, Q.VB_DREZEL_AWAY, 0)
            sendMessage(player, "You admire your newly found blood rune talisman.")
        }
    }
}

/** The conspirators on Paterdomus' top floor, on the live map: they see the player and teleport out. */
class ConspiracyScene(player: Player) : Cutscene(player) {
    private val people = intArrayOf(7666, 7667, 7668, 7669, 7670, 7671)
    private val spots = arrayOf(3408 to 3491, 3410 to 3492, 3411 to 3490, 3409 to 3489, 3412 to 3491, 3408 to 3488)

    private fun lx(x: Int) = x - base.x
    private fun ly(y: Int) = y - base.y

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        for (i in people.indices) addNPC(people[i], lx(spots[i].first), ly(spots[i].second), Direction.SOUTH, 2)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                fadeFromBlack()
                player.musicPlayer.unlock(513, true)
                moveCamera(lx(3410), ly(3484), 500, 5)
                rotateCamera(lx(3410), ly(3490), 300, 5)
                timedUpdate(3)
            }
            2 -> playerDialogueUpdate(FacialExpression.SCARED, "Eh, strangers? That's suspicious! I'd better get out of sight!")
            3 -> dialogueUpdate(7666, FacialExpression.NEUTRAL, "...so these Guthixian Edicts will soon be removed...")
            4 -> dialogueUpdate(7667, FacialExpression.NEUTRAL, "...and not before time...")
            5 -> dialogueUpdate(7666, FacialExpression.ANGRY, "...silence, dog! I didn't give you leave to speak...")
            6 -> playerDialogueUpdate(FacialExpression.WORRIED, "Looks nasty - better get ready for trouble!")
            7 -> {
                getNPCs(7667).forEach { face(it, player) }
                dialogueUpdate(7667, FacialExpression.ANGRY, "Intruder! Everyone teleport now!")
            }
            8 -> dialogueUpdate(7666, FacialExpression.ANGRY, "Guards! Kill this intruder then clean the room! Leave nothing behind!")
            9 -> {
                dialogueClose()
                for (id in people) getNPCs(id).forEach { it.visualize(Animation(8939), Graphics(1576)) }
                timedUpdate(4)
            }
            10 -> {
                LegacyOfSeergaze.setStage(player, LegacyOfSeergaze.AMBUSH)
                end(false) { SeergazeScenes.spawnGuards(player, false) }
            }
        }
    }
}

/** Ivan takes his helmet off at Burgh de Rott. */
class IvanRevealDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        npc(IVAN, "Hey, thanks for getting me to Burgh de Rott, $name. Now I can go and see my friends.")
        player(FacialExpression.ANGRY, "What? Ivan! You tricked me!")
        npc(IVAN, "Don't be angry, $name, I didn't mean to trick you. But I have to visit my friends the Myreque and continue the fight against Drakan!")
        exec { player, _ -> SeergazeScenes.finishReveal(player) }
    }
}

/** Catching up with the Myreque in the cavern. */
class MeetingDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(SAFALAAN_EXP, "Hey there, ${seergazeName(player!!)}, I'm glad you caught up with us!")
        player("These tunnels are long!")
        npc(SAFALAAN_EXP, "Indeed, and did you see those odd rooms filled with strange creatures back there?")
        player("Yeah! Strange! Anyway, what's this room about?")
        npc(SAFALAAN_EXP, "I'm not sure, but I sense a strange magical aura about it: can you sense it? You can search that selection of rocks in the north of the room; Andiess, Kael and myself are going to search the rest of the room.")
        player("Okay, fair enough.")
    }
}

/** After Safalaan's power has driven the Vyrewatch off. */
class AfterAmbushDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        player(FacialExpression.SCARED, "Safalaan! Are you okay?")
        npc(SAFALAAN_EXP, "$name, I'm very weak, help me back to base!")
        player("What happened? Are you okay?")
        npc(SAFALAAN_EXP, "Please, let's just get back to the base, we'll talk then.")
        exec { player, _ -> SeergazeScenes.backToBase(player) }
    }
}

/** Drezel in the columbarium once the blood talisman is out of the wall. */
class DrezelBlessingDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        npc(DREZEL, "Oh, well done... you seem to have cracked the puzzle of the columbarium! Perhaps there are more riches to be had with more cremations!")
        player(FacialExpression.AMAZED, "Drezel! You made me jump! This talisman looks great though!")
        npc(DREZEL, "Ah yes, but you'll need protection before you can use it. Prepare for the blessings of Saradomin!")
        player("What? Oh! Ok.")
        exec { _, npc -> npc.animate(Animation(1670)) }
        npc(DREZEL, "Ashustru, blessidium, adverturasi, fidum!")
        exec { player, _ -> sendMessage(player, "Nothing interesting happens.") }
        line("Drezel heads back upstairs.")
        exec { player, npc -> SeergazeScenes.drezelLeaves(player, npc) }
    }
}
