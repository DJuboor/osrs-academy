package core.game.interaction

import core.api.*
import core.game.bots.AIPlayer
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.tools.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.Integer.max

class ScriptProcessor(val entity: Entity) {
    private var apScript: Script<*>? = null
    private var opScript: Script<*>? = null
    private var interactTarget: Node? = null
    private var currentScript: Script<*>? = null
    private val queue = ArrayList<Script<*>>()

    var delay = 0
    var interacted = false
    var apRangeCalled = false
    var apRange = 10
    var persistent = false
    var targetDestination: Location? = null

    /** academy: what the interaction under way is with (a bot's report: platform.bots.BotLog) */
    fun target(): Node? = interactTarget

    fun preMovement() {
        var allSkipped = false
        while (!allSkipped) {
            allSkipped = processQueue()
        }

        if (isStunned(entity)) return
        if (entity.delayed()) return

        var canProcess = !entity.delayed()
        if (entity is Player && entity !is AIPlayer)
            canProcess = canProcess && !entity.hasModalOpen()

        if (entity !is Player) return
        if (!entity.delayed() && canProcess && interactTarget != null) {
            if (opScript != null && inOperableDistance()) {
                face(entity, interactTarget?.getFaceLocation(entity.location) ?: return reset())
                processInteractScript(opScript ?: return reset())
            }
            else if (apScript != null && inApproachDistance(apScript ?: return reset())) {
                face(entity, interactTarget?.getFaceLocation(entity.location) ?: return reset())
                processInteractScript(apScript ?: return reset())
            }
            else if (apScript == null && opScript == null && inOperableDistance()) {
                sendMessage(entity, "Nothing interesting happens.")
            }
        }
    }

    fun postMovement(didMove: Boolean) {
        if (didMove)
            entity.clocks[Clocks.MOVEMENT] = GameWorld.ticks + if (entity.walkingQueue.isRunning) 0 else 1
        var canProcess = !entity.delayed()
        if (entity is Player && entity !is AIPlayer)
            canProcess = canProcess && !entity.interfaceManager.isOpened && !entity.interfaceManager.hasChatbox()

        if (entity !is Player) return
        if (!entity.delayed() && canProcess && interactTarget != null && !interacted) {
            if (opScript != null && inOperableDistance()) {
                face(entity, interactTarget?.centerLocation ?: return reset())
                processInteractScript(opScript ?: return reset())
            }
            else if (apScript != null && inApproachDistance(apScript ?: return reset())) {
                face(entity, interactTarget?.centerLocation ?: return reset())
                processInteractScript(apScript ?: return reset())
            }
            else if (apScript == null && opScript == null && inOperableDistance()) {
                sendMessage(entity, "Nothing interesting happens.")
            }
        }
        if (canProcess && (apScript != null || opScript != null)) {
            if (!interacted && !didMove && finishedMoving(entity)) {
                if (reachesFromHere()) {
                    // academy: the walk stopped beside the object on another tile than the one kept: act from here
                    targetDestination = entity.location
                    face(entity, interactTarget?.centerLocation ?: return reset())
                    processInteractScript(opScript ?: apScript ?: return reset())
                } else {
                    sendMessage(entity, "I can't reach that!")
                    reset()
                }
            }
        }
        if (interacted && !apRangeCalled && !persistent) reset()
        if (interactTarget != null && interactTarget?.isActive != true) reset()
    }

    fun processQueue() : Boolean {
        var anyExecuted = false
        val strongInQueue = hasTypeInQueue(QueueStrength.STRONG)

        if (strongInQueue) {
            if (entity is Player) {
                closeAllInterfaces(entity)
            }
        }

        if (strongInQueue) {
            removeWeakScripts()
        }

        val toRemove = ArrayList<Script<*>>()

        for (i in 0 until queue.size) {
            when (val script = queue[i]) {
                is QueuedScript -> {
                    if (entity.delayed() && script.strength != QueueStrength.SOFT)
                        continue
                    if (script.nextExecution > GameWorld.ticks)
                        continue
                    if ((script.strength == QueueStrength.STRONG) && entity is Player) {
                        closeAllInterfaces(entity)
                    }
                    script.nextExecution = GameWorld.ticks + 1
                    val finished = executeScript(script)
                    script.state++
                    if (finished && !script.persist)
                        toRemove.add(script)
                    else if (finished)
                        script.state = 0
                    anyExecuted = true
                }
                is QueuedUseWith -> {
                    if (entity.delayed() && script.strength != QueueStrength.SOFT)
                        continue
                    if (entity !is Player) {
                        toRemove.add(script)
                        log(this::class.java, Log.ERR, "Tried to queue an item UseWith interaction for a non-player!")
                        continue
                    }
                    if (script.nextExecution > GameWorld.ticks)
                        continue
                    if ((script.strength == QueueStrength.STRONG)) {
                        closeAllInterfaces(entity)
                    }
                    script.nextExecution = GameWorld.ticks + 1
                    val finished = executeScript(script)
                    script.state++
                    if (finished && !script.persist)
                        toRemove.add(script)
                    else if (finished)
                        script.state = 0
                    anyExecuted = true
                }
            }
        }

        queue.removeAll(toRemove.toSet())
        return !anyExecuted
    }

    fun isPersist (script: Script<*>) : Boolean {
        return script.persist
    }

    fun processInteractScript(script: Script<*>) {
        if (interactTarget == null || !interactTarget!!.isActive) {
            log(this::class.java, Log.FINE, "Interact target $interactTarget no longer active, cancelling interaction.")
            reset()
        }
        if (script.nextExecution < GameWorld.ticks) {
            val finished = executeScript(script)
            script.state++
            if (finished && isPersist(script))
                script.state = 0
            interacted = true
        }
    }

    fun executeScript(script: Script<*>) : Boolean {
        currentScript = script
        try {
            when (script) {
                is Interaction -> return script.execution.invoke(entity as? Player ?: return true, interactTarget ?: return true, script.state)
                is UseWithInteraction -> return script.execution.invoke(entity as? Player ?: return true, script.used, script.with, script.state)
                is QueuedScript -> return script.execution.invoke(script.state)
                is QueuedUseWith -> return script.execution.invoke(entity as? Player ?: return true, script.used, script.with, script.state)
            }
        } catch (e: Exception) {
            val sw = StringWriter()
            val pw = PrintWriter(sw)
            e.printStackTrace(pw)
            log(this::class.java, Log.ERR, "Error processing ${script::class.java.simpleName} - stopping the script. Exception follows: $sw")
            reset()
        }
        currentScript = null
        return true
    }

    fun removeWeakScripts() {
        queue.removeAll(queue.filter { it is QueuedScript && it.strength == QueueStrength.WEAK || it is QueuedUseWith && it.strength == QueueStrength.WEAK }.toSet())
    }

    fun removeNormalScripts() {
        queue.removeAll(queue.filter { it is QueuedScript && it.strength == QueueStrength.NORMAL || it is QueuedUseWith && it.strength == QueueStrength.NORMAL }.toSet())
    }

    /** academy: drops the soft scripts too (a forced move still to land, as a minigame sends its player home), which nothing else interrupts */
    fun removeSoftScripts() {
        queue.removeAll(queue.filter { it is QueuedScript && it.strength == QueueStrength.SOFT || it is QueuedUseWith && it.strength == QueueStrength.SOFT }.toSet())
    }

    fun inApproachDistance(script: Script<*>) : Boolean {
        val distance = when (script) {
            is Interaction -> script.distance
            is UseWithInteraction -> script.distance
            else -> 10
        }
        targetDestination?.let {
            return it.location.getDistance(entity.location) <= distance && hasLineOfSight(entity, it)
        }
        return false
    }

    fun inOperableDistance() : Boolean {
        targetDestination?.let {
            return it.cardinalTiles.any {loc -> loc == entity.location} && hasLineOfSight(entity, it)
        }
        return false
    }

    /**
     * academy: the search a walk to the target runs (MovementPulse.searcher): a person's own walk the client's breadth-first
     * route (Pathfinder.WALK), the rest Pathfinder.SMART. The tile kept to act from is searched the same way, else the two
     * could stop on different sides of a tree or rock and the walk ended beside it with "I can't reach that!".
     */
    private fun searcher(): Pathfinder = if (Pathfinder.isPerson(entity)) Pathfinder.WALK else Pathfinder.SMART

    /**
     * academy: whether the entity, its walk over, stands where it can act on the scenery it walked to (a search from here
     * ends here, nothing in the way), though not on the tile kept for it: a walk cut short and searched again on the way can
     * stop on another side. Searched only then, so once a walk at most.
     */
    private fun reachesFromHere(): Boolean {
        val target = interactTarget as? Scenery ?: return false
        if (!target.isActive) return false
        if (entity.location.getDistance(target.location) > Pathfinder.reach(entity)) return false // teleported off since: further than a walk is searched
        val path = Pathfinder.find(entity, target, false, searcher())
        if (!path.isSuccessful || path.isMoveNear) return false
        val last = path.points.lastOrNull() ?: return true
        return last.x == entity.location.x && last.y == entity.location.y
    }

    fun reset() {
        apScript = null
        opScript = null
        currentScript = null
        apRangeCalled = false
        interacted = false
        apRange = 10
        interactTarget = null
        persistent = false
        targetDestination = null
        resetAnimator(entity as? Player ?: return)
    }

    fun setInteractionScript(target: Node, script: Script<*>?) {
        if (apScript != null && script != null && script.execution == apScript!!.execution) return
        if (opScript != null && script != null && script.execution == opScript!!.execution) return
        reset()
        interactTarget = target
        if (script != null) {
            apRange = when(script) {
                is Interaction -> script.distance
                is UseWithInteraction -> script.distance
                else -> 10
            }
            persistent = script.persist
            if (apRange == -1)
                opScript = script
            else
                apScript = script
            targetDestination = when (interactTarget) {
                is NPC -> DestinationFlag.ENTITY.getDestination(entity, interactTarget)
                is Scenery -> {
                    val basicPath = Pathfinder.find(entity, interactTarget, true, searcher())
                    val path = basicPath.points.lastOrNull()
                    if (basicPath.isMoveNear) {
                        target.location
                        return
                    }
                    if (path == null) {
                        clearScripts(entity)
                        return
                    }
                    Location.create(path.x, path.y, entity.location.z)
                }
                is GroundItem -> DestinationFlag.ITEM.getDestination(entity, interactTarget)
                else -> target.location
            }
        }
    }

    fun addToQueue(script: Script<*>, strength: QueueStrength) {
        if (script !is QueuedScript && script !is QueuedUseWith) {
            log(this::class.java, Log.ERR, "Tried to queue ${script::class.java.simpleName} as a queueable script but it's not!")
            return
        }
        if (strength == QueueStrength.STRONG && entity is Player) {
            closeAllInterfaces(entity)
        }
        script.nextExecution = max(GameWorld.ticks + 1, script.nextExecution)
        queue.add(script)
    }

    /** academy: whether any script of theirs is set or queued, soft ones too, but for one set for [LATER_TICKS] on (platform.relay.Passage). */
    fun busy(): Boolean = opScript != null || apScript != null || queue.any(::soon)

    /** academy: whether they are still to act on what they clicked: not once another click (a knife on logs) took its place. */
    fun hasInteraction(): Boolean = opScript != null || apScript != null

    /** academy: what they gather from and its script, where that is all they do: it is run every tick till it ends, and all of it is in its count and its next tick. */
    fun gathering(): Pair<Node, Interaction>? {
        val script = (opScript ?: apScript) as? Interaction ?: return null
        val target = interactTarget?.takeIf { it.isActive } ?: return null
        return if (script.persist && targetDestination != null && queue.none(::soon)) target to script else null
    }

    /** academy: [script] on [target] goes on from where it was on another server, [destination] being where it is worked from. */
    fun goOn(target: Node, script: Interaction, destination: Location) {
        interactTarget = target
        if (script.distance == -1) opScript = script else apScript = script
        apRange = script.distance
        persistent = script.persist
        targetDestination = destination
        interacted = script.state > 0 || script.nextExecution > 0 // one that has run waits for its next tick; it is not out of reach
    }

    /** academy: the scripts queued for now where they are all they do and one maker's ([QueuedScript.maker]), else none. */
    fun making(): List<QueuedScript> {
        if (opScript != null || apScript != null) return emptyList()
        val now = queue.filter(::soon).map { it as? QueuedScript ?: return emptyList() }
        return if (now.isNotEmpty() && now.all { it.maker != null && it.maker === now[0].maker }) now else emptyList()
    }

    private fun soon(script: Script<*>) = script.nextExecution - GameWorld.ticks < LATER_TICKS

    /**
     * academy: whether the entity's own action is under way in a script, which no pulse shows: an interaction (a tree
     * chopped, a rock mined, a spot fished: it runs until it ends or is interrupted), or a queued step of one (a batch
     * fletched) due within [STEP_TICKS]. A soft script is the world's doing (a forced move still to land), and one set for
     * later (a plant looked at in five minutes) is no action now. getActiveScript can't say: it keeps the last script run.
     */
    fun working(): Boolean {
        if (opScript != null || apScript != null) return true
        for (i in queue.indices) { // by index: a spectator's thread reads this too
            val script = queue.getOrNull(i) ?: continue
            val strength = (script as? QueuedScript)?.strength ?: (script as? QueuedUseWith)?.strength
            if (strength != QueueStrength.SOFT && script.nextExecution - GameWorld.ticks <= STEP_TICKS) return true
        }
        return false
    }

    fun getActiveScript() : Script<*>? {
        return currentScript ?: getActiveInteraction()
    }

    private fun getActiveInteraction() : Script<*>? {
        return opScript ?: apScript
    }

    fun hasTypeInQueue (type: QueueStrength) : Boolean {
        for (script in queue) {
            if (script is QueuedScript && script.strength == type)
                return true
            else if (script is QueuedUseWith && script.strength == type)
                return true
        }
        return false
    }

    companion object {
        /** academy: the longest an action waits between two of its steps ([working]). */
        const val STEP_TICKS = 10
        /** academy: a script set for later than this is no part of what they do now, and its maker sets it again at a login: two minutes. */
        val LATER_TICKS get() = core.tools.secondsToTicks(120)
    }
}
