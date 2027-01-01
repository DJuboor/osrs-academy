package content.event.random

import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC

/**
 * Random Event NPC for Kiss the Frog.
 *
 * The Frog Herald (2472) that follows the player and manages the event:
 * - Spawns 3 companion frogs (2471) and 1 Royal Frog (2469/2470)
 * - Sends escalating warning phrases every 50 ticks
 * - Teleports player to Frogland punishment zone if event is ignored
 * - Routes dialogue interactions to appropriate dialogue files
 */
class KissTheFrogNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(KissTheFrogUtils.FROG_HERALD) {
    override val waits get() = true // academy

    private val companionFrogs = mutableListOf<NPC>()
    private var royalFrog: NPC? = null
    private var currentPhraseIndex = 0
    private var lastPhraseTime = 0
    private var cleanupStarted = false

    override fun init() {
        super.init()
        spawnCompanionFrogs()
        sendChat(KissTheFrogUtils.getFormattedPhrase(player, 0))
        lastPhraseTime = getWorldTicks()
        currentPhraseIndex = 1
    }

    override fun tick() {
        // Only check for walk-away AFTER reward dialogue has been shown
        val rewardDialogueShown = getAttribute(player, "frog:reward-dialogue-shown", false)
        if (rewardDialogueShown && !cleanupStarted) {
            val royalHuman = getAttribute(player, KissTheFrogUtils.ROYAL_HUMAN_ATTR, null) as? NPC
            if (royalHuman != null && royalHuman.isActive) {
                // Royal Human exists, check if player is no longer in dialogue
                val inDialogue = player.interfaceManager.isOpened || player.interfaceManager.hasChatbox()
                if (!inDialogue) {
                    // Player walked away (likely spam-clicked) - play animation and cleanup
                    cleanupStarted = true
                    removeAttribute(player, "frog:reward-dialogue-shown")

                    // Perform animated cleanup with callback that terminates the event
                    KissTheFrogUtils.performAnimatedCleanup(player) {
                        terminate()
                    }
                    return
                }
            }
        }

        sendEscalatingPhrases()
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        when (npc.id) {
            KissTheFrogUtils.FROG_HERALD -> openDialogue(player, FrogHeraldDialogue(), npc)
            KissTheFrogUtils.ROYAL_FROG_MALE, KissTheFrogUtils.ROYAL_FROG_FEMALE -> openDialogue(player, RoyalFrogKissDialogue(), npc)
        }
    }

    override fun onTimeUp() {
        KissTheFrogUtils.teleportToFrogland(this, player)
        terminate()
    }

    override fun terminate() {
        clearAllFrogs()
        clearHumanNPC()
        finalized = true  // Prevent poofClear in super.terminate()
        super.terminate()
    }

    private fun spawnCompanionFrogs() {
        val allFrogs = mutableListOf<NPC>()

        // Spawn 3 companion frogs (2471)
        for (i in 0..2) {
            val spawnLocation = getPathableRandomLocalCoordinate(player, 1, player.location, 3)
            val frog = NPC.create(KissTheFrogUtils.COMPANION_FROG, spawnLocation)
            frog.isRespawn = false
            frog.isWalks = true
            frog.init()
            companionFrogs.add(frog)
            allFrogs.add(frog)
        }

        // Spawn the Royal Frog (2469/2470) - the one to be kissed
        val royalFrogId = KissTheFrogUtils.getRoyalFrogId(player)
        val royalSpawnLocation = getPathableRandomLocalCoordinate(player, 1, player.location, 2)
        royalFrog = NPC.create(royalFrogId, royalSpawnLocation)
        royalFrog?.isRespawn = false
        royalFrog?.isWalks = true
        royalFrog?.init()
        royalFrog?.let {
            companionFrogs.add(it)
            allFrogs.add(it)
        }

        setAttribute(player, KissTheFrogUtils.COMPANION_FROGS_ATTR, allFrogs)
        setAttribute(player, KissTheFrogUtils.ROYAL_FROG_ATTR, royalFrog)
    }

    private fun sendEscalatingPhrases() {
        if (currentPhraseIndex >= KissTheFrogUtils.HERALD_PHRASES.size - (if (quiet) 2 else 0)) return // academy: no threats it won't keep
        if (getWorldTicks() <= lastPhraseTime + KissTheFrogUtils.PHRASE_INTERVAL) return

        sendChat(KissTheFrogUtils.getFormattedPhrase(player, currentPhraseIndex))
        lastPhraseTime = getWorldTicks()
        currentPhraseIndex++
    }

    private fun clearCompanionFrogs() {
        // Clear all companion frogs (including Royal Frog)
        companionFrogs.forEach { if (it.isActive) it.clear() }
        companionFrogs.clear()
        royalFrog = null

        // Clear attributes
        removeAttribute(player, KissTheFrogUtils.COMPANION_FROGS_ATTR)
        removeAttribute(player, KissTheFrogUtils.ROYAL_FROG_ATTR)
    }

    private fun clearAllFrogs() {
        // Clear the main event NPC (this Herald)
        if (this.isActive) this.clear()
        clearCompanionFrogs()
    }

    private fun clearHumanNPC() {
        val royalHuman = getAttribute(player, KissTheFrogUtils.ROYAL_HUMAN_ATTR, null) as? NPC
        if (royalHuman != null && royalHuman.isActive) {
            royalHuman.clear()
        }
        removeAttribute(player, KissTheFrogUtils.ROYAL_HUMAN_ATTR)
    }
}