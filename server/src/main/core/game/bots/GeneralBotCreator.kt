package core.game.bots

import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.RandomFunction
import core.Server
import content.bots.Idler
import core.api.*
import core.game.interaction.MovementPulse

/** Count changes of tile, so a slow walk and a pause at a door cannot look like pacing. */
internal class WalkProgress {
    private var last: Location? = null
    private var previous: Location? = null
    private var reversals = 0

    fun reset() {
        last = null
        previous = null
        reversals = 0
    }

    fun pacing(at: Location): Boolean {
        if (at == last) return false
        reversals = if (at == previous) reversals + 1 else 0
        previous = last
        last = at.transform(0, 0, 0)
        return reversals >= 6
    }
}

/**
 * A bot's fight that gets nowhere. A target past a wall or river is chased for ever when the way round is longer than the
 * pathfinder looks: each step finds the way back again, and a script decides nothing while its fight runs. The fight is over
 * once the bot has walked to and fro without a swing, or gone [LIMIT] ticks without one; a swing or another target starts
 * the count again.
 */
internal class FightProgress {
    private var victim: Entity? = null
    private var nextAttack = 0
    private var since = 0
    private val walk = WalkProgress()

    /** Asked once a tick. */
    private fun stuck(bot: Player): Boolean {
        val fight = bot.properties.combatPulse
        val foe = if (fight.isAttacking) fight.getVictim() else null
        if (foe == null || foe !== victim || fight.getNextAttack() != nextAttack) {
            victim = foe
            nextAttack = fight.getNextAttack()
            since = getWorldTicks()
            walk.reset()
            return false
        }
        val ticks = getWorldTicks() - since
        return walk.pacing(bot.location) && ticks >= PACING || ticks >= LIMIT
    }

    /** Ends [bot]'s fight when it gets nowhere, so that it decides again; true if it did. Asked once a tick. */
    fun giveUp(bot: Player): Boolean {
        if (!stuck(bot)) return false
        platform.bots.BotLog.gaveUp(bot, "stopped fighting ${platform.bots.BotLog.describe(victim)}: no swing at it for ${getWorldTicks() - since} ticks")
        victim = null
        bot.properties.combatPulse.stop()
        bot.walkingQueue.reset()
        return true
    }

    companion object {
        /** Ticks without a swing before walking to and fro counts: a moving target can turn a chase about for a moment. */
        const val PACING = 20
        /** A minute: the longest way round to a target that is reached at all takes under 50 ticks. */
        const val LIMIT = 100
    }
}

class GBCTick : TickListener {
    override fun tick() {
        GeneralBotCreator.botPulsesTriggeredThisTick = 0
    }
}

class GeneralBotCreator {
    //org/crandor/net/packet/in/InteractionPacket.java <<< This is a very useful class for learning to code bots
    constructor(botScript: Script, loc: Location?) {
        botScript.bot = AIPBuilder.create(loc)
        GameWorld.Pulser.submit(BotScriptPulse(botScript))
    }

    constructor(botScript: Script, bot: AIPlayer?) {
        botScript.bot = bot
        GameWorld.Pulser.submit(BotScriptPulse(botScript).also { AIRepository.PulseRepository[it.botScript.bot.username.lowercase()] = it })
    }

    constructor(botScript: Script, player: Player, isPlayer: Boolean){
        botScript.bot = player
        val pulse = BotScriptPulse(botScript,isPlayer)
        GameWorld.Pulser.submit(pulse)
        player.setAttribute("/save:not_on_highscores",true)
        player.setAttribute("botting:script",pulse)
    }

    companion object {
        var botPulsesTriggeredThisTick = 0
    }

    inner class BotScriptPulse(public val botScript: Script, val isPlayer: Boolean = false) : Pulse(1) {
        var ticks = 0
        init {
            botScript.init(isPlayer)
            if (!isPlayer) platform.bots.BotLog.script(botScript.bot, this) // academy: for a report about it
        }
        var randomDelay = 0
        private val progress = WalkProgress()
        private val fight = FightProgress()
        private var lastBotLocation: Location? = null
        private var lastBotMoveTicks = 0
        override fun pulse(): Boolean {
            // if the bot is a priority bot that shouldn't be delayed
            val isPriority = (botScript.bot as? AIPlayer)?.isHighPriority == true

            if(randomDelay > 0){
                randomDelay -= 1
                return false
            }
            val bot = botScript.bot
            val pulse = bot.pulseManager.current
            if (bot.pulseManager.hasPulseRunning() && pulse is MovementPulse) {
                val here = bot.location
                if (here != lastBotLocation) {
                    lastBotLocation = here.transform(0, 0, 0)
                    lastBotMoveTicks = getWorldTicks()
                }
                val pacing = !isPlayer && !bot.inCombat() && !bot.properties.combatPulse.isAttacking &&
                    !bot.locks.isMovementLocked && progress.pacing(here)
                if (pacing || getWorldTicks() - lastBotMoveTicks > 5) {
                    pulse.stop()
                    platform.bots.BotLog.gaveUp(bot, if (pacing) "stopped: it walked to and fro" else "stopped a walk to ${platform.bots.BotLog.describe(pulse.walkGoal())} that did not move it for 5 ticks")
                    progress.reset()
                    lastBotLocation = null
                    if (pacing) {
                        bot.walkingQueue.reset()
                        // Let traffic clear before the script requests another path.
                        randomDelay = RandomFunction.random(2, 6)
                        return false
                    }
                }
            } else {
                lastBotLocation = null
                progress.reset()
            }
            if (!isPlayer) fight.giveUp(bot) // academy: a target it can't get to

            /*
             * Chatboxes and interfaces will cause the authentic interaction subsystem
             * to pause any currently running authentically-implemented interactions.
             *
             * When this happens, if the interfaces are not handled by the script and closed,
             * execution will remain paused as the game believes the bot is still doing something
             * (because they still have an authentic interaction in the queue, that is not advancing
             * because it is paused) and so the script does not execute, but the pulse is waiting on botscript input.
             *
             * This deadlock can be worked around by just closing these.
             *
             * Set endDialogue to FALSE if you want
             * to avoid automatic dialogue termination (useful for, for example, boat travel)
             */
            if (botScript.bot.scripts.getActiveScript() != null && botScript.bot.hasModalOpen() && botScript.endDialogue) {
                botScript.bot.interfaceManager.closeChatbox()
                botScript.bot.interfaceManager.openChatbox(137)
                botScript.bot.interfaceManager.close()
                botScript.bot.dialogueInterpreter.close()
            }

            if (!botScript.bot.pulseManager.hasPulseRunning() && botScript.bot.scripts.getActiveScript() == null) {

                if(!botScript.running) return true //has to be separated this way or it double-submits the respawn pulse.

                // only 75 bots are allowed to trigger each tick.
                if (botPulsesTriggeredThisTick++ >= 75) {
                    return false
                }

                // if the bot is flagged as priority, skip idle roll
                if (!isPriority) {
                    if (RandomFunction.roll(10) && botScript !is Idler) {
                        randomDelay += RandomFunction.random(20, 50)
                        return false
                    }
                }

                platform.bots.BotLog.of(botScript.bot)?.decided = getWorldTicks()
                // academy: an error ends the script for good (Pulse.update), and the bot stands there: its log says so
                try { botScript.tick() } catch (e: Exception) { platform.bots.BotLog.error(botScript.bot, e); throw e }
            }
            return false
        }

        override fun stop() {
            ticks = Integer.MAX_VALUE - 20 //Sets the ticks as high as they can go (safely) and then runs pulse again
            pulse()                        //to trigger the transition pulse to be submitted.
            super.stop()
            if (Server.running) AIRepository.PulseRepository.remove(this.botScript.bot.username.lowercase())
        }
    }
}
