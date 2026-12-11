package content.event.random

import content.event.random.kidnapPlayer
import content.event.random.returnPlayer
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Centralized utilities, constants, and helper functions for Kiss the Frog random event
 * and Frogland punishment zone.
 */
object KissTheFrogUtils {

    // ========== NPC IDs ==========
    const val FROG_HERALD = NPCs.FROG_2472
    const val ROYAL_FROG_MALE = NPCs.FROG_2469
    const val ROYAL_FROG_FEMALE = NPCs.FROG_2470
    const val COMPANION_FROG = NPCs.FROG_2471
    const val FROG_TRANSFORMED = NPCs.FROG_2473
    const val ROYAL_HUMAN_PRINCE = NPCs.FROG_PRINCE_2474
    const val ROYAL_HUMAN_PRINCESS = NPCs.FROG_PRINCESS_2475
    const val FROGLAND_ROYAL_FROG = NPCs.FROG_3300

    // ========== Item IDs ==========
    const val FROG_TOKEN = Items.FROG_TOKEN_6183

    // ========== Animations ==========
    val PLAYER_KISS_ANIM = Animation(2376)
    val FROG_KISS_START_ANIM = Animation(2374)
    val FROG_TRANSFORM_ANIM = Animation(2375)
    val HUMAN_KISS_ANIM = Animation(1374)

    // ========== Attribute Keys ==========
    const val ROYAL_FROG_ATTR = "royal-frog"
    const val ROYAL_HUMAN_ATTR = "royal-human-npc"
    const val COMPANION_FROGS_ATTR = "frog-companions"
    const val FROGLAND_KEY = "/save:frog:in-frogland"

    // ========== Locations & Zones ==========
    val FROGLAND_AREA = ZoneBorders(2450, 4764, 2479, 4794)
    val FROGLAND_SPAWN = Location.create(2464, 4773, 0)

    // ========== Timing Constants ==========
    const val PHRASE_INTERVAL = 50  // Ticks between Frog Herald's phrases

    // ========== Herald Phrases ==========
    val HERALD_PHRASES = arrayOf(
        "Hello, @name!",
        "@name, the frog @title desires your attention!",
        "If you kiss @pronoun, @name, @pronounSubject will turn into a human!",
        "But if you ignore @pronoun, @name, we will turn you into a frog!",
        "That's IT, @name, you're a frog!"
    )

    // ========== Helper Functions ==========

    /**
     * Get the appropriate Royal Frog ID based on player gender.
     * Male players get female frog, female players get male frog.
     */
    fun getRoyalFrogId(player: Player): Int {
        return if (player.isMale) ROYAL_FROG_FEMALE else ROYAL_FROG_MALE
    }

    /**
     * Get the appropriate Royal Human ID based on player gender.
     * Male players get princess, female players get prince.
     */
    fun getRoyalHumanId(player: Player): Int {
        return if (player.isMale) ROYAL_HUMAN_PRINCESS else ROYAL_HUMAN_PRINCE
    }

    /**
     * Format a Herald phrase with player-specific information.
     */
    fun getFormattedPhrase(player: Player, index: Int): String {
        if (index >= HERALD_PHRASES.size) return ""

        val title = if (player.isMale) "princess" else "prince"
        val pronoun = if (player.isMale) "her" else "him"
        val pronounSubject = if (player.isMale) "she" else "he"

        return HERALD_PHRASES[index]
            .replace("@name", player.username.capitalize())
            .replace("@title", title)
            .replace("@pronounSubject", pronounSubject)
            .replace("@pronoun", pronoun)
    }

    /**
     * Get the gender-appropriate title (prince/princess) for dialogue.
     */
    fun getRoyalTitle(player: Player): String {
        return if (player.isMale) "princess" else "prince"
    }

    // ========== Event Functions ==========

    /**
     * Perform the kiss transformation sequence.
     * Called from RoyalFrogKissDialogue.
     */
    fun performKissTransformation(player: Player) {
        val royalFrog = getAttribute(player, ROYAL_FROG_ATTR, null) as? NPC ?: return

        submitWorldPulse(object : Pulse() {
            var counter = 0
            override fun pulse(): Boolean {
                when (counter++) {
                    0 -> {
                        lock(player, 8)
                        lock(royalFrog, 5)
                        royalFrog.face(player)
                        animate(player, PLAYER_KISS_ANIM)
                        royalFrog.animator.animate(FROG_KISS_START_ANIM)
                    }
                    3 -> royalFrog.animator.animate(FROG_TRANSFORM_ANIM)
                    5 -> transformFrogToHuman(player)
                    7 -> {
                        // Give token reward
                        reward(player)

                        // Play kiss animation with Royal Human
                        val royalHuman = getAttribute(player, ROYAL_HUMAN_ATTR, null) as? NPC
                        if (royalHuman != null && royalHuman.isActive) {
                            lock(royalHuman, 5)
                            royalHuman.face(player)
                        }

                        // Set flag BEFORE opening dialogue so spam-clicking doesn't prevent it
                        setAttribute(player, "frog:reward-dialogue-shown", true)

                        // Open reward dialogue
                        openDialogue(player, RoyalHumanRewardDialogue())
                        return true
                    }
                }
                return false
            }
        })
    }

    /**
     * Transform the Royal Frog into a Royal Human.
     */
    fun transformFrogToHuman(player: Player) {
        val royalFrog = getAttribute(player, ROYAL_FROG_ATTR, null) as? NPC ?: return
        if (!royalFrog.isActive) return

        val royalHumanId = getRoyalHumanId(player)
        val frogLocation = royalFrog.location

        royalFrog.clear()

        val royalHumanNpc = NPC.create(royalHumanId, frogLocation)
        royalHumanNpc.isRespawn = false
        royalHumanNpc.isWalks = false
        royalHumanNpc.init()
        royalHumanNpc.face(player)

        setAttribute(player, ROYAL_HUMAN_ATTR, royalHumanNpc)
    }

    /**
     * Give the player their reward (Frog Token).
     */
    fun reward(player: Player) {
        addItemOrDrop(player, FROG_TOKEN)
    }

    /**
     * Performs an animated cleanup - Royal Human blows a kiss, then executes callback
     */
    fun performAnimatedCleanup(player: Player, callback: () -> Unit = {}) {
        val royalHuman = getAttribute(player, ROYAL_HUMAN_ATTR, null) as? NPC

        if (royalHuman != null && royalHuman.isActive) {
            // Play goodbye kiss animation
            royalHuman.walkingQueue.reset()
            royalHuman.pulseManager.clear()
            royalHuman.face(player)
            royalHuman.animator.animate(HUMAN_KISS_ANIM)

            // Wait for animation to play, then execute callback
            submitWorldPulse(object : Pulse(3) {
                override fun pulse(): Boolean {
                    callback()
                    return true
                }
            })
        } else {
            // No Royal Human, execute callback immediately
            callback()
        }
    }

    /**
     * Clean up all event-related NPCs and attributes.
     */
    fun cleanupEvent(player: Player) {
        // Clear Royal Human
        val royalHuman = getAttribute(player, ROYAL_HUMAN_ATTR, null) as? NPC
        royalHuman?.let { if (it.isActive) it.clear() }
        removeAttribute(player, ROYAL_HUMAN_ATTR)

        // Clear companion frogs
        val companions = getAttribute(player, COMPANION_FROGS_ATTR, null) as? List<*>
        companions?.forEach { frog ->
            if (frog is NPC && frog.isActive) frog.clear()
        }
        removeAttribute(player, COMPANION_FROGS_ATTR)
        removeAttribute(player, ROYAL_FROG_ATTR)
    }

    // ========== Frogland Functions ==========

    /**
     * Teleport player to Frogland punishment zone and transform them into a frog.
     */
    fun teleportToFrogland(eventNpc: NPC, player: Player) {
        setAttribute(player, FROGLAND_KEY, true)
        kidnapPlayer(eventNpc, player, FROGLAND_SPAWN) { player, npc ->
        }
    }

    /**
     * Return player from Frogland and restore their normal appearance.
     */
    fun returnFromFrogland(player: Player) {
        removeAttribute(player, FROGLAND_KEY)
        player.appearance.transformNPC(-1)
        returnPlayer(player)
    }
}