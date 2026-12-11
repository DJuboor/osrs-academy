package content.quest.lunardiplomacy

import content.data.skill.SkillingTool
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_CHANCE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_MEMORY
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_MIMIC
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_NUMBERS
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_RACE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_TREES
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.CHALLENGES
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.CHANCE_NEEDED
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.DEFEATED_ME
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.FIGHT_ME
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.IN_DREAM
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.MIMIC_NEEDED
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.NUMBERS_NEEDED
import content.quest.lunardiplomacy.LunarDiplomacyListeners.Companion.near
import content.quest.lunardiplomacy.LunarDiplomacyListeners.Companion.setLocVarbit
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * The Dream World of Lunar Diplomacy: a centre with the Ethereal Man, the lectern "My life" and six platforms, each
 * leading to one challenge (a race over hurdles, number sequences, copying emotes, dice that must add up, a path
 * over puffs of cloud, a woodcutting contest), then the fight with Me. Every challenge keeps its state in
 * attributes and says what it shows in the chat box as well, so none depends on an object's drawn form.
 */
object LunarDreamWorld {
    val CENTRE: Location = Location.create(1760, 5089, 2)
    val ARENA: Location = Location.create(1823, 5087, 2)
    val BORDERS = ZoneBorders(1720, 5050, 1845, 5120)

    /** Platform id to its tile in the centre and its tile at the challenge. */
    val PLATFORMS: Map<Int, Pair<Location, Location>> = mapOf(
        16632 to (Location.create(1765, 5079, 2) to Location.create(1773, 5070, 2)), // mimic
        16633 to (Location.create(1768, 5080, 2) to Location.create(1787, 5067, 2)), // numbers
        16634 to (Location.create(1770, 5088, 2) to Location.create(1785, 5078, 2)), // race
        16635 to (Location.create(1764, 5098, 2) to Location.create(1768, 5112, 2)), // trees
        16636 to (Location.create(1751, 5095, 2) to Location.create(1736, 5112, 2)), // cloud path
        16637 to (Location.create(1751, 5080, 2) to Location.create(1735, 5069, 2))  // chance
    )

    fun stepOnPlatform(player: Player, id: Int, at: Location) {
        val (centre, far) = PLATFORMS[id] ?: return
        if (LunarDiplomacy.stage(player) < CHALLENGES) return sendMessage(player, "You should talk to the Ethereal being first.")
        val toCentre = at.getDistance(far) < at.getDistance(centre)
        teleport(player, near(if (toCentre) centre else far))
    }

    // ---- The race is on: four hurdles before the Ethereal Expert walks the course ----
    const val HURDLE = 16600
    val RACE_START: Location = Location.create(1785, 5079, 2)
    const val RACE_TICKS = 75
    const val ATTR_RACE_START = "lunar:race-start"
    const val ATTR_RACE_JUMPED = "lunar:race-jumped"
    val HURDLE_ROWS = intArrayOf(5085, 5091, 5096, 5101)

    fun startRace(player: Player) {
        setAttribute(player, ATTR_RACE_START, getWorldTicks())
        setAttribute(player, ATTR_RACE_JUMPED, 0)
        sendMessage(player, "The race is on! Jump all four hurdles before the Ethereal Expert reaches the end.")
    }

    fun jumpHurdle(player: Player, hurdle: Location) {
        val started = getAttribute(player, ATTR_RACE_START, -1)
        // outside a race (won already, or not started) the hurdles are still crossed, so nobody is left standing between them
        val racing = started >= 0 && !LunarDiplomacy.raceDone(player)
        if (racing && getWorldTicks() - started > RACE_TICKS) {
            removeAttribute(player, ATTR_RACE_START)
            teleport(player, near(RACE_START))
            return sendMessage(player, "The Ethereal Expert reaches the end before you. Talk to him to race again.")
        }
        animate(player, 1603)
        if (racing && RandomFunction.random(100) >= (55 + getDynLevel(player, Skills.AGILITY) / 2).coerceAtMost(95)) {
            impact(player, 8)
            return sendMessage(player, "You trip over the hurdle.")
        }
        val north = player.location.y <= hurdle.y
        teleport(player, near(Location.create(player.location.x, if (north) hurdle.y + 1 else hurdle.y - 1, 2)))
        if (!racing) {
            if (started < 0 && !LunarDiplomacy.raceDone(player)) sendMessage(player, "Talk to the Ethereal Expert to start the race.")
            return
        }
        val row = HURDLE_ROWS.indexOfFirst { Math.abs(it - hurdle.y) <= 1 }
        val jumped = getAttribute(player, ATTR_RACE_JUMPED, 0) or (if (row >= 0) 1 shl row else 0)
        setAttribute(player, ATTR_RACE_JUMPED, jumped)
        if (jumped == 0b1111) {
            removeAttribute(player, ATTR_RACE_START)
            setAttribute(player, ATTR_RACE, true)
            // the course is closed in by its hurdles: the winner is set down by the platform again
            teleport(player, near(RACE_START))
            sendMessage(player, "You clear the last hurdle ahead of the Ethereal Expert. You have won the race!")
            challengeWon(player)
        }
    }

    // ---- Communicating in numbers: the two numbers that finish a sequence ----
    const val NUMBER_ZERO = 16619
    const val ATTR_NUM_SEQ = "lunar:num-seq"
    const val ATTR_NUM_POS = "lunar:num-pos"
    /** What is shown, and the two numbers that follow. */
    val SEQUENCES: Array<Pair<String, IntArray>> = arrayOf(
        "1, 3, 5" to intArrayOf(7, 9), "1, 9, 2, 8" to intArrayOf(3, 7), "0, 1, 3, 4" to intArrayOf(6, 7),
        "1, 1, 1, 2, 1, 3, 1, 4" to intArrayOf(1, 5), "8, 6, 4" to intArrayOf(2, 0), "1, 2, 3" to intArrayOf(4, 5),
        "3, 4, 2, 5" to intArrayOf(1, 6), "1, 1, 2, 2, 3" to intArrayOf(3, 4), "1, 6, 2, 5" to intArrayOf(3, 4),
        "1, 4, 2, 5" to intArrayOf(3, 6), "9, 7, 5" to intArrayOf(3, 1), "2, 6, 3, 7" to intArrayOf(4, 8)
    )

    fun newSequence(player: Player) {
        val index = RandomFunction.random(SEQUENCES.size)
        setAttribute(player, ATTR_NUM_SEQ, index)
        setAttribute(player, ATTR_NUM_POS, 0)
        sendNPCDialogue(player, LunarNpcs.NUMERATOR, "Press the two numbers that come next: ${SEQUENCES[index].first}, ...")
        sendMessage(player, "The sequence is: ${SEQUENCES[index].first}, ... Press the next two numbers.")
    }

    fun pressNumber(player: Player, number: Int) {
        val index = getAttribute(player, ATTR_NUM_SEQ, -1)
        if (LunarDiplomacy.numbersDone(player)) return sendMessage(player, "You have already finished the Ethereal Numerator's sequences.")
        if (index < 0) return sendMessage(player, "Talk to the Ethereal Numerator to be given a sequence.")
        val pos = getAttribute(player, ATTR_NUM_POS, 0)
        if (SEQUENCES[index].second[pos] != number) {
            sendMessage(player, "That is not the next number. The Ethereal Numerator thinks of another sequence.")
            return newSequence(player)
        }
        if (pos == 0) {
            setAttribute(player, ATTR_NUM_POS, 1)
            return sendMessage(player, "Correct. And the one after that?")
        }
        val solved = getAttribute(player, ATTR_NUMBERS, 0) + 1
        setAttribute(player, ATTR_NUMBERS, solved)
        if (solved >= NUMBERS_NEEDED) {
            removeAttribute(player, ATTR_NUM_SEQ)
            sendMessage(player, "You have finished every sequence. The numbers challenge is complete!")
            challengeWon(player)
        } else {
            sendMessage(player, "Correct! $solved of $NUMBERS_NEEDED sequences finished.")
            newSequence(player)
        }
    }

    // ---- A game of chance: six dice, each one of two faces, to add up to the Ethereal Fluke's number ----
    /** The six dice: the varbit object, its tile, and the face it shows when not flipped (the other is seven minus it). */
    class Die(val loc: Int, val tile: Location, val base: Int)
    val DICE = arrayOf(
        Die(17019, Location.create(1735, 5064, 2), 1), Die(17024, Location.create(1737, 5063, 2), 6),
        Die(17023, Location.create(1732, 5067, 2), 5), Die(17020, Location.create(1732, 5060, 2), 2),
        Die(17022, Location.create(1739, 5067, 2), 4), Die(17021, Location.create(1739, 5060, 2), 3)
    )
    val DICE_IDS = intArrayOf(17019, 17020, 17021, 17022, 17023, 17024, 16843, 16844, 16845, 16846, 16847, 16848)
    const val ATTR_DICE = "lunar:dice"
    const val ATTR_DICE_TARGET = "lunar:dice-target"

    fun diceTotal(flipped: Int): Int = DICE.indices.sumOf { if (flipped and (1 shl it) != 0) 7 - DICE[it].base else DICE[it].base }

    fun newTarget(player: Player) {
        var target: Int
        do { target = 12 + RandomFunction.random(19) } while (target == diceTotal(getAttribute(player, ATTR_DICE, 0)))
        setAttribute(player, ATTR_DICE_TARGET, target)
        sendNPCDialogue(player, LunarNpcs.FLUKE, "Make my dice add up to $target. They show ${diceTotal(getAttribute(player, ATTR_DICE, 0))} now.")
        sendMessage(player, "The dice must add up to $target.")
    }

    fun rollDie(player: Player, at: Location) {
        val target = getAttribute(player, ATTR_DICE_TARGET, -1)
        if (LunarDiplomacy.chanceDone(player)) return sendMessage(player, "You have already beaten the Ethereal Fluke's game.")
        if (target < 0) return sendMessage(player, "Talk to the Ethereal Fluke to be given a number.")
        val index = DICE.indices.minByOrNull { DICE[it].tile.getDistance(at) } ?: return
        val die = DICE[index]
        val flipped = getAttribute(player, ATTR_DICE, 0) xor (1 shl index)
        setAttribute(player, ATTR_DICE, flipped)
        val isFlipped = flipped and (1 shl index) != 0
        // the object's forms run through the faces in order from its own, so the other face is this many steps on
        setLocVarbit(player, die.loc, if (isFlipped) Math.floorMod(7 - 2 * die.base, 6) else 0)
        val total = diceTotal(flipped)
        sendMessage(player, "The die turns to show ${if (isFlipped) 7 - die.base else die.base}. The dice add up to $total; you need $target.")
        if (total != target) return
        val won = getAttribute(player, ATTR_CHANCE, 0) + 1
        setAttribute(player, ATTR_CHANCE, won)
        if (won >= CHANCE_NEEDED) {
            removeAttribute(player, ATTR_DICE_TARGET)
            sendMessage(player, "That is the last of the Ethereal Fluke's numbers. The game of chance is complete!")
            challengeWon(player)
        } else {
            sendMessage(player, "That's it! $won of $CHANCE_NEEDED numbers made.")
            newTarget(player)
        }
    }

    // ---- Anything you can do: copy the Ethereal Mimic's emotes ----
    val MIMIC_EMOTES = arrayOf(Emotes.CRY to 860, Emotes.BOW to 858, Emotes.DANCE to 866, Emotes.WAVE to 863, Emotes.THINK to 857)
    const val ATTR_MIMIC_EMOTE = "lunar:mimic-emote"
    const val EMOTE_TAB = 464

    fun nextEmote(player: Player, mimic: NPC?) {
        val index = RandomFunction.random(MIMIC_EMOTES.size)
        setAttribute(player, ATTR_MIMIC_EMOTE, index)
        mimic?.animate(Animation(MIMIC_EMOTES[index].second))
        sendMessage(player, "The Ethereal Mimic performs the ${MIMIC_EMOTES[index].first.name.lowercase()} emote. Copy it.")
    }

    fun onEmote(player: Player, emote: Emotes) {
        val index = getAttribute(player, ATTR_MIMIC_EMOTE, -1)
        if (index < 0 || LunarDiplomacy.mimicDone(player)) return
        val mimic = findLocalNPC(player, LunarNpcs.MIMIC)
        if (MIMIC_EMOTES[index].first != emote) {
            sendMessage(player, "That is not what the Ethereal Mimic did.")
            return nextEmote(player, mimic)
        }
        val copied = getAttribute(player, ATTR_MIMIC, 0) + 1
        setAttribute(player, ATTR_MIMIC, copied)
        if (copied >= MIMIC_NEEDED) {
            removeAttribute(player, ATTR_MIMIC_EMOTE)
            sendMessage(player, "You have copied every emote. The mimic challenge is complete!")
            challengeWon(player)
        } else {
            sendMessage(player, "Well copied! $copied of $MIMIC_NEEDED.")
            nextEmote(player, mimic)
        }
    }

    // ---- Where am I? Eight rows of four puffs of cloud, one safe path, found by trial and error ----
    const val PUFF = 16638
    const val EDGE = 16858
    val PUFF_X = intArrayOf(1731, 1734, 1737, 1740)
    const val FIRST_ROW_Y = 5106 // row 0, by the start ledge; row 7 is y 5085, by the far ledge
    const val START_LEDGE_Y = 5108
    const val END_LEDGE_Y = 5083
    val MEMORY_START: Location = Location.create(1736, 5109, 2)
    const val ATTR_PATH = "/save:lunar:cloud-path"

    /** A path as eight four-bit masks of the safe puffs, row 0 first: forward one row at a time, with sidesteps. */
    fun generatePath(): String {
        val rows = IntArray(8)
        var col = RandomFunction.random(4)
        for (row in 0 until 8) {
            rows[row] = 1 shl col
            if (row < 7 && RandomFunction.random(2) == 0) {
                val to = (col + if (RandomFunction.random(2) == 0) -1 else 1).coerceIn(0, 3)
                rows[row] = rows[row] or (1 shl to)
                col = to
            }
        }
        return rows.joinToString("") { Integer.toHexString(it) }
    }

    fun path(player: Player): String {
        var path = getAttribute(player, ATTR_PATH, "")
        if (path.length != 8) {
            path = generatePath()
            setAttribute(player, ATTR_PATH, path)
        }
        return path
    }

    fun isSafe(path: String, col: Int, row: Int) = Character.digit(path[row], 16) and (1 shl col) != 0
    fun puffCol(tile: Location) = PUFF_X.indices.minByOrNull { Math.abs(PUFF_X[it] - tile.x) } ?: 0
    fun puffRow(tile: Location) = ((FIRST_ROW_Y - tile.y + 1) / 3).coerceIn(0, 7)
    fun puffTile(col: Int, row: Int): Location = Location.create(PUFF_X[col], FIRST_ROW_Y - 3 * row, 2)
    /** The puff a player stands on as (column, row), or null on either ledge. */
    fun standingOn(player: Player): Pair<Int, Int>? =
        if (player.location.y >= START_LEDGE_Y - 1 || player.location.y <= END_LEDGE_Y + 1) null else puffCol(player.location) to puffRow(player.location)

    fun jumpToPuff(player: Player, puff: Location) {
        val col = puffCol(puff)
        val row = puffRow(puff)
        val from = standingOn(player)
        val reachable = if (from == null) row == 0 && player.location.y >= START_LEDGE_Y - 1
            else (row == from.second + 1 && col == from.first) || (row == from.second && Math.abs(col - from.first) == 1)
        if (!reachable) return sendMessage(player, "You can't jump that far.")
        animate(player, 741)
        if (isSafe(path(player), col, row)) {
            teleport(player, puffTile(col, row))
        } else {
            teleport(player, near(MEMORY_START))
            sendMessage(player, "The puff of cloud gives way beneath you, and you find yourself back at the start.")
        }
    }

    fun jumpToEdge(player: Player, edge: Location) {
        val from = standingOn(player)
        when {
            edge.y >= START_LEDGE_Y -> sendMessage(player, "The way on is across the clouds.")
            from == null || from.second != 7 -> sendMessage(player, "You can't jump that far.")
            else -> {
                setAttribute(player, ATTR_MEMORY, true)
                removeAttribute(player, ATTR_PATH)
                sendMessage(player, "You reach the far side of the clouds. The memory challenge is complete!")
                teleport(player, near(CENTRE))
                challengeWon(player)
            }
        }
    }

    // ---- Chop, chop, chop away: twenty dream logs on the pile before the Ethereal Perceptive ----
    const val DREAM_TREE = 16604
    val LOG_PILES = intArrayOf(15585, 15586) + IntArray(10) { 16585 + it }
    const val LOGS_NEEDED = 20
    const val TICKS_PER_RIVAL_LOG = 9
    const val ATTR_TREES_START = "lunar:trees-start"
    const val ATTR_TREES_COUNT = "lunar:trees-count"

    fun startTrees(player: Player) {
        setAttribute(player, ATTR_TREES_START, getWorldTicks())
        setAttribute(player, ATTR_TREES_COUNT, 0)
        if (SkillingTool.getHatchet(player) == null) addItemOrDrop(player, LunarItems.BRONZE_AXE)
        sendMessage(player, "Chop dream trees and deposit $LOGS_NEEDED logs on a log pile before the Ethereal Perceptive does.")
    }

    fun rivalLogs(player: Player) = (getWorldTicks() - getAttribute(player, ATTR_TREES_START, getWorldTicks())) / TICKS_PER_RIVAL_LOG

    /** True if the Perceptive has finished his pile first: the contest is reset. */
    private fun treesLost(player: Player): Boolean {
        if (rivalLogs(player) < LOGS_NEEDED) return false
        removeAttribute(player, ATTR_TREES_START)
        removeItem(player, core.game.node.item.Item(LunarItems.DREAM_LOG, amountInInventory(player, LunarItems.DREAM_LOG)))
        sendMessage(player, "The Ethereal Perceptive has piled up $LOGS_NEEDED logs before you. Talk to him to try again.")
        return true
    }

    fun chopTree(player: Player) {
        when {
            LunarDiplomacy.treesDone(player) -> sendMessage(player, "You have already won the woodcutting contest.")
            getAttribute(player, ATTR_TREES_START, -1) < 0 -> sendMessage(player, "Talk to the Ethereal Perceptive to start the contest.")
            treesLost(player) -> {}
            SkillingTool.getHatchet(player) == null -> sendMessage(player, "You need an axe to chop this tree.")
            freeSlots(player) == 0 -> sendMessage(player, "Your inventory is too full to hold any more logs.")
            else -> {
                animate(player, 879)
                lock(player, 2)
                queueScript(player, 2, QueueStrength.SOFT) { _ ->
                    addItem(player, LunarItems.DREAM_LOG)
                    sendMessage(player, "You get a dream log.")
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }

    fun depositLogs(player: Player, pile: Int) {
        if (getAttribute(player, ATTR_TREES_START, -1) < 0) return sendMessage(player, "Talk to the Ethereal Perceptive to start the contest.")
        if (treesLost(player)) return
        val logs = amountInInventory(player, LunarItems.DREAM_LOG)
        if (logs == 0 || !removeItem(player, core.game.node.item.Item(LunarItems.DREAM_LOG, logs))) return sendMessage(player, "You have no dream logs to deposit.")
        val count = getAttribute(player, ATTR_TREES_COUNT, 0) + logs
        setAttribute(player, ATTR_TREES_COUNT, count)
        if (pile == 15585 || pile == 15586) setLocVarbit(player, pile, (count * 9 / LOGS_NEEDED).coerceAtMost(9))
        if (count >= LOGS_NEEDED) {
            removeAttribute(player, ATTR_TREES_START)
            setAttribute(player, ATTR_TREES, true)
            sendMessage(player, "Your pile is finished first. You have won the woodcutting contest!")
            challengeWon(player)
        } else {
            sendMessage(player, "You have deposited $count of $LOGS_NEEDED logs. The Ethereal Perceptive has ${rivalLogs(player)}.")
        }
    }

    private fun challengeWon(player: Player) {
        player.questRepository.syncronizeTab(player)
        if (LunarDiplomacy.challengesLeft(player).isEmpty()) sendMessage(player, "You have passed all six challenges. Return to the centre and talk to the Ethereal being.")
    }

    // ---- Me ----
    const val ATTR_ME = "lunar:me"
    const val ATTR_ME_OWNER = "lunar:me-owner"
    val ME_LINES = arrayOf("You can't beat me, I'm you!", "Stop hitting yourself!", "I know every move you're going to make.",
        "This is all in your head, you know.", "Do I really look like that?", "We could just call it a draw.")

    fun startFight(player: Player) {
        getAttribute<NPC?>(player, ATTR_ME, null)?.clear()
        removeAttribute(player, ATTR_ME)
        teleport(player, near(ARENA))
        // the teleport lands on the next tick, and Me leaves when his dreamer is far away: he appears once they stand in the arena
        queueScript(player, 2, QueueStrength.SOFT) { _ ->
            val me = NPC.create(if (player.appearance.isMale) LunarNpcs.ME_MALE else LunarNpcs.ME_FEMALE, near(ARENA.transform(2, 1, 0)))
            me.isRespawn = false
            me.isWalks = true
            setAttribute(me, ATTR_ME_OWNER, player.name)
            setAttribute(player, ATTR_ME, me)
            me.init()
            sendChat(me, "So. It's me. I mean, you.")
            me.attack(player)
            return@queueScript stopExecuting(player)
        }
    }

    /** The arena is an island with no way off: a dreamer found there with no Me to fight (a login) is put back in the centre. */
    fun inArena(tile: Location) = tile.x in 1812..1840 && tile.y in 5076..5099

    fun defeatedMe(player: Player) {
        removeAttribute(player, ATTR_ME)
        LunarDiplomacy.setStage(player, DEFEATED_ME)
        teleport(player, near(CENTRE))
        sendMessage(player, "You have defeated yourself. Leave by the lectern and return to the Oneiromancer.")
    }

    fun wake(player: Player) {
        getAttribute<NPC?>(player, ATTR_ME, null)?.clear()
        removeAttribute(player, ATTR_ME)
        teleport(player, near(LunarDiplomacyListeners.BRAZIER_TILE), TeleportManager.TeleportType.LUNAR)
        sendMessage(player, "You close the book of your life and wake beside the brazier.")
    }
}

class LunarDreamListeners : InteractionListener, StartupListener {

    override fun startup() {
        registerMapZone(DreamZone(), LunarDreamWorld.BORDERS)
    }

    override fun defineDestinationOverrides() {
        // the puffs and the far ledge stand over nothing: the jump starts from wherever the player is
        setDest(IntType.SCENERY, intArrayOf(LunarDreamWorld.PUFF, LunarDreamWorld.EDGE), "jump-to") { entity, _ -> entity.location }
    }

    override fun defineListeners() {
        on(LunarDreamWorld.PLATFORMS.keys.toIntArray(), IntType.SCENERY, "step-on") { player, node ->
            LunarDreamWorld.stepOnPlatform(player, node.id, node.location)
            return@on true
        }
        on(16599, IntType.SCENERY, "read") { player, _ ->
            LunarDreamWorld.wake(player)
            return@on true
        }
        on(intArrayOf(LunarNpcs.ETHEREAL_MAN, LunarNpcs.ETHEREAL_LADY), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, EtherealDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(LunarNpcs.NUMERATOR, LunarNpcs.EXPERT, LunarNpcs.PERCEPTIVE, LunarNpcs.GUIDE, LunarNpcs.FLUKE, LunarNpcs.MIMIC), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ChallengerDialogue(), node as NPC)
            return@on true
        }
        on(LunarDreamWorld.HURDLE, IntType.SCENERY, "jump-over") { player, node ->
            LunarDreamWorld.jumpHurdle(player, node.location)
            return@on true
        }
        on(IntArray(10) { LunarDreamWorld.NUMBER_ZERO + it }, IntType.SCENERY, "press") { player, node ->
            LunarDreamWorld.pressNumber(player, node.id - LunarDreamWorld.NUMBER_ZERO)
            return@on true
        }
        on(LunarDreamWorld.DICE_IDS, IntType.SCENERY, "roll") { player, node ->
            LunarDreamWorld.rollDie(player, node.location)
            return@on true
        }
        on(LunarDreamWorld.PUFF, IntType.SCENERY, "jump-to") { player, node ->
            LunarDreamWorld.jumpToPuff(player, node.location)
            return@on true
        }
        on(LunarDreamWorld.EDGE, IntType.SCENERY, "jump-to") { player, node ->
            LunarDreamWorld.jumpToEdge(player, node.location)
            return@on true
        }
        on(LunarDreamWorld.DREAM_TREE, IntType.SCENERY, "chop") { player, _ ->
            LunarDreamWorld.chopTree(player)
            return@on true
        }
        on(LunarDreamWorld.LOG_PILES, IntType.SCENERY, "deposit") { player, node ->
            LunarDreamWorld.depositLogs(player, node.id)
            return@on true
        }
    }
}

/** The Dream World as a zone: the emote tab's clicks reach the mimic challenge from here. */
class DreamZone : MapZone("Lunar Dream World", true) {
    override fun actionButton(player: Player, interfaceId: Int, buttonId: Int, slot: Int, itemId: Int, opcode: Int): Boolean {
        if (interfaceId == LunarDreamWorld.EMOTE_TAB) Emotes.forId(buttonId)?.let { LunarDreamWorld.onEmote(player, it) }
        return false
    }

    override fun enter(e: Entity): Boolean {
        if (e is Player && LunarDreamWorld.inArena(e.location) && getAttribute<NPC?>(e, LunarDreamWorld.ATTR_ME, null) == null) {
            e.properties.teleportLocation = near(LunarDreamWorld.CENTRE)
        }
        return super.enter(e)
    }

    /** Nobody dies of a dream: the dreamer wakes beside the brazier with everything they carried. */
    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player) return false
        getAttribute<NPC?>(e, LunarDreamWorld.ATTR_ME, null)?.clear()
        removeAttribute(e, LunarDreamWorld.ATTR_ME)
        e.properties.teleportLocation = near(LunarDiplomacyListeners.BRAZIER_TILE)
        sendMessage(e, "You wake with a start beside the brazier. It was only a dream.")
        return true
    }
}

/** Me: belongs to one dreamer, talks back, and ends the fight for them when it dies or they leave. */
class MeBehavior : NPCBehavior(LunarNpcs.ME_MALE, LunarNpcs.ME_FEMALE) {
    private fun owner(self: NPC): Player? = getAttribute<String?>(self, LunarDreamWorld.ATTR_ME_OWNER, null)?.let { core.game.world.repository.Repository.getPlayerByName(it) }

    override fun tick(self: NPC): Boolean {
        val owner = owner(self)
        if (owner == null || !owner.location.withinDistance(self.location, 40)) {
            self.clear()
            return true
        }
        if (RandomFunction.random(30) == 0) sendChat(self, LunarDreamWorld.ME_LINES[RandomFunction.random(LunarDreamWorld.ME_LINES.size)])
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        val mine = attacker is Player && attacker == owner(self)
        if (!mine && shouldSendMessage && attacker is Player) sendMessage(attacker, "That is somebody else's self.")
        return mine
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        if (LunarDiplomacy.stage(owner) == FIGHT_ME) LunarDreamWorld.defeatedMe(owner)
    }
}

/** The Ethereal Man (or Lady) in the centre: the rules, what is left, and the way to Me. */
class EtherealDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                stage <= IN_DREAM -> "welcome"
                stage == CHALLENGES -> if (LunarDiplomacy.challengesLeft(player).isEmpty()) "ready" else "left"
                stage == FIGHT_ME -> "again"
                else -> "done"
            })
        }

        label("welcome")
            player(ChatAnim.ASKING, "Where am I? Who are you?")
            npc("You are in the Dream World, and I am what you might have been. Everything here is made of you.")
            npc("Around us are six platforms. Each leads to a challenge: a race, numbers, mimicry, chance, memory and the cutting of trees. Pass all six and return to me.")
            npc("If you wish to wake, read the book on the lectern. It is called My life. You will need the potion again to come back.")
            exec { player, _ -> LunarDiplomacy.setStage(player, CHALLENGES) }

        label("left")
            npc("You have not finished. Step on a platform to reach a challenge, and step on it again to return.")
            exec { player, _ -> sendMessage(player, "Challenges left: ${LunarDiplomacy.challengesLeft(player).joinToString(", ")}.") }

        label("ready")
            npc("Six challenges, and you have passed them all. One remains, and it is the only one that matters. Are you ready to face yourself?")
            options(
                DialogueOption("fight", "Of course. I'm ready."),
                DialogueOption("wait", "Not yet.")
            )

        label("wait")
            npc("I will be here. I am always here.")

        label("again")
            npc("You are not finished with yourself. Shall I send you back?")
            options(
                DialogueOption("fight", "Of course. I'm ready."),
                DialogueOption("wait", "Not yet.")
            )

        label("fight")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, FIGHT_ME)
                LunarDreamWorld.startFight(player)
            }

        label("done")
            npc("You have met yourself and won. Read My life on the lectern to wake, and tell the Oneiromancer.")
    }
}

/** The six challengers: each explains his game and starts it. */
class ChallengerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            loadLabel(player, when (npc.id) {
                LunarNpcs.EXPERT -> if (LunarDiplomacy.raceDone(player)) "won" else "race"
                LunarNpcs.NUMERATOR -> if (LunarDiplomacy.numbersDone(player)) "won" else "numbers"
                LunarNpcs.MIMIC -> if (LunarDiplomacy.mimicDone(player)) "won" else "mimic"
                LunarNpcs.FLUKE -> if (LunarDiplomacy.chanceDone(player)) "won" else "chance"
                LunarNpcs.GUIDE -> if (LunarDiplomacy.memoryDone(player)) "won" else "memory"
                else -> if (LunarDiplomacy.treesDone(player)) "won" else "trees"
            })
        }

        label("won")
            npc("You have already beaten my challenge. Step on the platform to go back to the centre.")

        label("no")
            npc("Come back when you feel up to it.")

        label("race")
            npc("The race is on! From here to the far end of the course. I shall walk; you must jump the four hurdles. Trip, and it will hurt.")
            options(DialogueOption("race_go", "Ok."), DialogueOption("no", "Not now."))
        label("race_go")
            exec { player, _ -> LunarDreamWorld.startRace(player) }

        label("numbers")
            npc("We shall communicate in numbers. I give you the start of a sequence; you press the two numbers that come next on the stones around us. Six sequences.")
            exec { player, _ -> LunarDreamWorld.newSequence(player) }

        label("mimic")
            npc("Anything you can do... no. Anything I do, you do. Five times.")
            options(DialogueOption("mimic_go", "Suppose I may as well have a go."), DialogueOption("no", "Not now."))
        label("mimic_go")
            exec { player, npc -> LunarDreamWorld.nextEmote(player, npc) }

        label("chance")
            npc("A game of chance! Six dice. Each has only two faces it will show: one and six, two and five, three and four. I name a number; you roll them until they add up to it. Five numbers.")
            options(DialogueOption("chance_go", "Suppose I may as well have a go."), DialogueOption("no", "Not now."))
        label("chance_go")
            exec { player, _ -> LunarDreamWorld.newTarget(player) }

        label("memory")
            npc("Where am I? Somewhere over there, past the clouds. Some puffs will hold you and some will not. One path is safe: forward or sideways, one puff at a time. Fall, and you begin again, but the path stays the same.")

        label("trees")
            npc("Chop, chop, chop away. We each cut dream trees and pile the logs. First to twenty logs on the pile wins.")
            options(DialogueOption("trees_go", "Ok, let's go!"), DialogueOption("no", "Not now."))
        label("trees_go")
            exec { player, _ -> LunarDreamWorld.startTrees(player) }
    }
}
