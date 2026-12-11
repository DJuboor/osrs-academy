package content.quest.backtomyroots

import content.data.Quests
import content.quest.backtomyroots.BackToMyRoots.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Components

/**
 * The player's own jade vine, in Handelmort's other patch (wrapper 27197, varbit 4064 = varp 1077 bits 23-27). The
 * cache's states: 0-3 weeds (3 clear), 4-9 growing, 10 grown (Check-health), 11 checked, 12-16 one to five unpruned
 * branches (Prune), 17 wild (Attack), 18-22 diseased, 23-27 dead. The general farming code has no jade vine (the
 * wrapper is in its patch list but no FarmingPatch carries its varbit), so the patch lives here: its state and the
 * time of its next change are saved on the player and caught up whenever the player is near it or touches it.
 *
 * 2009 numbers: seed 76 Farming XP to plant, the grown vine 1,500 to check, a wild vine 2,500 Slayer XP (the 2009 wiki);
 * Horacio watches it for 10 wildblood hops. Not in a 2009 source and set here: 2 hours a growth stage, a branch every
 * 40 minutes once checked (first after 5), 30 XP a prune (today's wiki).
 */
object JadeVinePatch {
    const val WRAPPER = 27197
    const val VARBIT = 4064
    const val FARMED_VINE = 3410
    const val WILDBLOOD_HOPS = 6002
    val LOCATION: Location = Location.create(2629, 3314, 0)

    private const val RAKE = 5341
    private const val SPADE = 952
    private const val PLANT_CURE = 6036
    private const val COMPOST = 6032
    private const val SUPERCOMPOST = 6034
    private const val BUCKET = 1925
    private const val VIAL = 229
    private const val WEEDS = 6055

    const val CLEAR = 3
    const val SEEDED = 4
    const val GROWN = 10
    const val CHECKED = 11
    const val WILD = 17
    const val DISEASED = 18
    const val DEAD = 23

    private const val GROW_MS = 2 * 60 * 60 * 1000L
    private const val FIRST_BRANCH_MS = 5 * 60 * 1000L
    private const val BRANCH_MS = 40 * 60 * 1000L

    private const val ATTR_STATE = "/save:jadevine:state"
    private const val ATTR_NEXT = "/save:jadevine:next"
    private const val ATTR_COMPOST = "/save:jadevine:compost"
    private const val ATTR_PROTECTED = "/save:jadevine:protected"
    private const val ATTR_SPAWNED = "jadevine:spawned"

    fun state(p: Player): Int = getAttribute(p, ATTR_STATE, 0)
    fun occupied(p: Player) = refresh(p) > CLEAR
    fun growing(p: Player) = refresh(p) in SEEDED until DISEASED
    fun isProtected(p: Player) = getAttribute(p, ATTR_PROTECTED, false)
    fun protect(p: Player) = setAttribute(p, ATTR_PROTECTED, true)

    private fun set(p: Player, state: Int, nextIn: Long = 0) {
        setAttribute(p, ATTR_STATE, state)
        setAttribute(p, ATTR_NEXT, if (nextIn > 0) platform.clock.GameClock.millis() + nextIn else 0L) // academy: game clock
        setVarbit(p, VARBIT, state, true)
    }

    /** Catch the vine up with the time that has passed, and show it. */
    fun refresh(p: Player): Int {
        var s = state(p)
        var next = getAttribute(p, ATTR_NEXT, 0L)
        val now = platform.clock.GameClock.millis() // academy: game clock
        while (next in 1..now) {
            val compost = getAttribute(p, ATTR_COMPOST, 0)
            val diseaseOdds = when (compost) { 2 -> 48; 1 -> 24; else -> 12 }
            when (s) {
                in SEEDED until GROWN -> {
                    s = if (!isProtected(p) && (1..diseaseOdds).random() == 1) DISEASED + (s - SEEDED).coerceAtMost(4) else s + 1
                    next = if (s >= GROWN) 0L else next + GROW_MS
                }
                in CHECKED until WILD -> { s += 1; next = if (s >= WILD) 0L else next + BRANCH_MS }
                in DISEASED until DEAD -> { s = DEAD + (s - DISEASED); next = 0L }
                else -> next = 0L
            }
        }
        setAttribute(p, ATTR_STATE, s)
        setAttribute(p, ATTR_NEXT, next)
        setVarbit(p, VARBIT, s, true)
        return s
    }

    private fun gated(p: Player): Boolean {
        if (hasRequirement(p, Quests.BACK_TO_MY_ROOTS, false)) return false
        sendDialogue(p, "You can not use this patch until you have finished the Back to my Roots quest.")
        return true
    }

    /** An option on the patch: Inspect, Guide, Check-health, Prune, Attack. */
    fun option(p: Player, scenery: Scenery, option: String): Boolean {
        if (option == "guide") {
            openInterface(p, Components.SKILL_GUIDE_V2_499)
            setVarp(p, 965, 21)
            setAttribute(p, "skillMenu", 21)
            return true
        }
        if (gated(p)) return true
        val s = refresh(p)
        p.faceLocation(scenery.location)
        when (option) {
            "inspect" -> sendMessage(p, when (s) {
                in 0 until CLEAR -> "This is a jade vine patch. The patch needs weeding."
                CLEAR -> "This is a jade vine patch. The patch is empty and weeded."
                in SEEDED until GROWN -> "This is a jade vine patch. The vine is growing" + if (isProtected(p)) ", and Horacio is looking after it." else "."
                GROWN -> "This is a jade vine patch. The vine is fully grown: check its health."
                CHECKED -> "This is a jade vine patch. The vine is healthy and needs no pruning yet."
                in CHECKED + 1 until WILD -> "This is a jade vine patch. The vine has ${s - CHECKED} unpruned branch${if (s - CHECKED > 1) "es" else ""}."
                WILD -> "This is a jade vine patch. The vine has grown wild!"
                in DISEASED until DEAD -> "This is a jade vine patch. The vine is diseased and needs attending to before it dies."
                else -> "This is a jade vine patch. The vine is dead: dig it up with a spade."
            })
            "check-health" -> if (s == GROWN) {
                animate(p, 832)
                rewardXP(p, Skills.FARMING, 1500.0)
                set(p, CHECKED, FIRST_BRANCH_MS)
                sendMessage(p, "You examine the vine for signs of disease and find that it is in perfect health.")
            }
            "prune" -> if (s in CHECKED + 1 until WILD) {
                if (!Q.hasSecateurs(p)) { sendMessage(p, "You need a pair of secateurs to prune the vine."); return true }
                lock(p, 3)
                animate(p, if (inInventory(p, Q.MAGIC_SECATEURS) || inEquipment(p, Q.MAGIC_SECATEURS)) 3340 else 2277)
                rewardXP(p, Skills.FARMING, 30.0)
                set(p, s - 1, BRANCH_MS)
                sendMessage(p, if (s - 1 == CHECKED) "You prune the last of the branches: the vine is back to its proper shape." else "You prune a branch from the vine.")
            }
            "attack" -> if (s == WILD) {
                if (getAttribute<NPC?>(p, ATTR_SPAWNED, null)?.isActive == true) return true
                val vine = NPC.create(FARMED_VINE, LOCATION)
                vine.isRespawn = false
                vine.isWalks = false
                setAttribute(vine, VineBehavior.ATTR_OWNER, p.username)
                vine.init()
                setAttribute(p, ATTR_SPAWNED, vine)
                vine.attack(p)
                if (!Q.wieldsHatchet(p)) sendMessage(p, "You'll need to be wielding a hatchet to fight the vine!")
            }
        }
        return true
    }

    /** An item on the patch, from the farming use-with handler (which owns the tools' and composts' registrations). */
    fun useWith(p: Player, item: Item, scenery: Scenery): Boolean {
        if (gated(p)) return true
        val s = refresh(p)
        p.faceLocation(scenery.location)
        when (item.id) {
            RAKE -> if (s < CLEAR) {
                lock(p, 3)
                animate(p, 2273)
                runTask(p, 2) {
                    set(p, s + 1)
                    addItemOrDrop(p, WEEDS)
                    rewardXP(p, Skills.FARMING, 4.0)
                }
            } else sendMessage(p, "This patch doesn't need weeding right now.")
            SPADE -> if (s > CLEAR && s != WILD) {
                lock(p, 3)
                animate(p, 830)
                runTask(p, 2) {
                    set(p, CLEAR)
                    removeAttribute(p, ATTR_COMPOST)
                    removeAttribute(p, ATTR_PROTECTED)
                    sendMessage(p, "You have successfully cleared this patch for new crops.")
                }
            } else if (s == WILD) sendMessage(p, "The vine has grown wild: you'll have to kill it.")
            else sendMessage(p, "There is nothing in this patch to dig up.")
            PLANT_CURE -> if (s in DISEASED until DEAD) {
                if (removeItem(p, PLANT_CURE)) {
                    addItem(p, VIAL)
                    animate(p, 2288)
                    set(p, SEEDED + (s - DISEASED), GROW_MS)
                    sendMessage(p, "You treat the jade vine with the plant cure. It is restored to health.")
                }
            } else sendMessage(p, "This vine doesn't need curing.")
            COMPOST, SUPERCOMPOST -> if (s == CLEAR && getAttribute(p, ATTR_COMPOST, 0) == 0) {
                if (removeItem(p, item.id)) {
                    addItem(p, BUCKET)
                    animate(p, 2283)
                    setAttribute(p, ATTR_COMPOST, if (item.id == SUPERCOMPOST) 2 else 1)
                    rewardXP(p, Skills.FARMING, if (item.id == SUPERCOMPOST) 26.0 else 18.0)
                    sendMessage(p, "You treat the jade vine patch with ${if (item.id == SUPERCOMPOST) "supercompost" else "compost"}.")
                }
            } else sendMessage(p, "This patch doesn't need compost right now.")
            else -> sendMessage(p, "Nothing interesting happens.")
        }
        return true
    }

    fun plant(p: Player): Boolean {
        if (gated(p)) return true
        val s = refresh(p)
        if (s != CLEAR) { sendMessage(p, if (s < CLEAR) "This patch needs weeding first." else "There is already something growing in this patch."); return true }
        if (!hasLevelStat(p, Skills.FARMING, 53)) { sendMessage(p, "You need a Farming level of 53 to plant a jade vine seed."); return true }
        if (!removeItem(p, Q.JADE_VINE_SEED)) return true
        lock(p, 3)
        animate(p, 2291)
        rewardXP(p, Skills.FARMING, 76.0)
        set(p, SEEDED, GROW_MS)
        sendMessage(p, "You plant the jade vine seed in the patch.")
        return true
    }

    fun vineKilled(p: Player) {
        removeAttribute(p, ATTR_SPAWNED)
        if (state(p) != WILD) return
        rewardXP(p, Skills.SLAYER, 2500.0)
        set(p, CLEAR)
        removeAttribute(p, ATTR_COMPOST)
        removeAttribute(p, ATTR_PROTECTED)
        sendMessage(p, "You cut away what is left of the wild jade vine and clear the patch. Horacio will give you another seed.")
    }

    /** Handelmort's garden: the vine is caught up when the player comes near it. */
    object GardenZone : MapZone("Handelmort's garden", true) {
        override fun configure() { register(ZoneBorders(2618, 3300, 2648, 3326)) }
        override fun enter(e: Entity): Boolean {
            if (e is Player && hasRequirement(e, Quests.BACK_TO_MY_ROOTS, false)) refresh(e)
            return super.enter(e)
        }
    }
}
