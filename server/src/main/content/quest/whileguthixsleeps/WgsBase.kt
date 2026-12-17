package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * Movario's base. Every answer the puzzles need is chosen once per player, kept on the account, and published to
 * `quest_helper`/`travel` through [WgsPuzzles]:
 * - the old battered door: its sign names one of five runes; that rune in the slot unlocks it; a second search finds
 *   a trap that needs a Thieving roll to disarm;
 * - the library: live floor wires run to some of the seven bookcases; pulling every wired lever (and no other) cuts
 *   the power to the gate before the spiral staircase, whose own trap is found by searching it;
 * - the weighted door: the floor weighed the player on entering the library (the thermometer's tickits); the door
 *   opens when what the player weighs now equals the tickits plus what sits on the statue. Three failures gas the
 *   player into the cell by the first room, and the notes and key pieces stay behind.
 */
object WgsBase {
    val RUNES = intArrayOf(W.FIRE_RUNE, W.AIR_RUNE, W.EARTH_RUNE, W.WATER_RUNE, W.MIND_RUNE)
    private val RUNE_NAMES = arrayOf("fire", "air", "earth", "water", "mind")
    /** The seven library bookcases' tiles, in [W.BOOKCASES] order, for the guide's per-player answer. */
    val BOOKCASE_TILES = arrayOf("2069,4382", "2062,4380", "2059,4374", "2057,4376", "2057,4384", "2062,4388", "2075,4385")

    /** The rune the sign asks for (0-4), chosen on first sight. */
    fun doorRune(p: Player): Int {
        var r = Q.flag(p, "rune")
        if (r == 0) { r = 1 + RandomFunction.random(RUNES.size); Q.setFlag(p, "rune", r) }
        setAttribute(p, Q.ATTR + "answer-rune", RUNE_NAMES[r - 1])
        return r - 1
    }

    /** Which bookcases are wired, as a bit mask over [W.BOOKCASES]; three or four of the seven. */
    fun wired(p: Player): Int {
        var m = Q.flag(p, "wires")
        if (m == 0) {
            val picks = (0 until 7).shuffled().take(3 + RandomFunction.random(2))
            m = picks.fold(0) { a, i -> a or (1 shl i) }
            Q.setFlag(p, "wires", m)
        }
        setAttribute(p, Q.ATTR + "answer-bookcases", (0 until 7).filter { m and (1 shl it) != 0 }.joinToString("; ") { BOOKCASE_TILES[it] })
        // the guide's next bookcase (1-7), 0 once every wired lever is pulled
        Q.setFlag(p, "next-bookcase", (0 until 7).firstOrNull { (m and Q.flag(p, "levers").inv()) and (1 shl it) != 0 }?.plus(1) ?: 0)
        return m
    }

    fun searchDoor(p: Player) {
        when {
            Q.flag(p, "door-trap") != 0 -> sendMessage(p, "The door is unlocked.")
            Q.flag(p, "door-rune") != 0 -> openDialogue(p, DisarmDoor())
            else -> {
                val r = doorRune(p)
                sendDialogue(p, "A sign slides open: \"Further Access Prohibited\". Beneath it, a slot is marked with the symbol of a ${RUNE_NAMES[r]} rune.")
            }
        }
    }

    fun runeOnDoor(p: Player, rune: Int) {
        val want = RUNES[doorRune(p)]
        if (Q.flag(p, "door-rune") != 0) { sendMessage(p, "The slot is already filled."); return }
        if (rune != want) { sendMessage(p, "The rune doesn't fit the slot."); return }
        if (!removeItem(p, rune)) return
        Q.setFlag(p, "door-rune")
        sendMessage(p, "The rune slides into the slot on the front of the door. You hear a click.")
    }

    class DisarmDoor : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> { sendDialogue(p, "You search the door once more and find a trap has been engaged. You think you may be able to disarm the trap."); stage = 1 }
                1 -> { options("Yes, I'm an awesome thief, I'll disable it easily!", "No, this is going to end badly, I can tell.", title = "Attempt to disarm the trap?"); stage = 2 }
                2 -> {
                    end()
                    if (buttonID != 1) return
                    if (RandomFunction.random(100) < 30 + getStatLevel(p, Skills.THIEVING)) {
                        Q.setFlag(p, "door-trap")
                        rewardXP(p, Skills.THIEVING, 100.0)
                        sendMessage(p, "You carefully disarm the trap.")
                    } else {
                        impact(p, 3 + RandomFunction.random(8))
                        sendMessage(p, "You set off the trap!")
                    }
                }
            }
        }
    }

    /** The floor weighs the player as they walk into the library. */
    fun enterLibrary(p: Player) {
        Q.setFlag(p, "tickits", weight(p))
        wired(p)
        sendMessage(p, "As you enter the room, a section of floor sinks slightly under your weight.")
    }

    fun weight(p: Player) = Math.round(p.settings.weight).toInt().coerceAtLeast(0)
    fun tickits(p: Player) = Q.flag(p, "tickits").takeIf { it > 0 } ?: weight(p).also { Q.setFlag(p, "tickits", it) }

    /** What the statue must carry for the door to open now: the guide shows it (negative: carry that much more). */
    fun statueNeeds(p: Player) = weight(p) - tickits(p) - onStatue(p)
    fun onStatue(p: Player) = Q.flag(p, "statue")

    fun lookBookcase(p: Player, i: Int) {
        if (wired(p) and (1 shl i) != 0) sendMessage(p, "A thin wire runs out of the floor and into the base of this bookcase.")
        else sendMessage(p, "A tall bookcase, full of dusty tomes.")
    }

    fun bookcase(p: Player, i: Int) {
        if (Q.stage(p) < Q.LIBRARY) { sendMessage(p, "You find nothing of interest."); return }
        val pulled = Q.flag(p, "levers") or (1 shl i)
        Q.setFlag(p, "levers", pulled)
        val want = wired(p)
        sendMessage(p, "You search the bookcase and find that one of the books is in fact a lever. You gently pull it out.")
        when {
            want and (1 shl i) == 0 -> {
                sendMessage(p, "You pull a book lever and hear a faint click, but notice nothing in particular happening.")
                // a wrong lever resets the circuit
                Q.setFlag(p, "levers", 0)
            }
            pulled and want == want -> {
                Q.setFlag(p, "gate-off")
                sendMessage(p, "You pull a book lever.")
                sendMessage(p, "CLICK! Chherrkizzz. You hear a locking sound coming from the large door in the north.")
                Q.setStage(p, Q.STUDY)
            }
            else -> { sendMessage(p, "You pull a book lever."); sendMessage(p, "CLICK!") }
        }
        wired(p)
    }

    fun climbSpiral(p: Player) {
        if (Q.stage(p) < Q.COMPLETE && Q.flag(p, "gate-off") == 0) {
            impact(p, 10 + RandomFunction.random(10))
            sendMessage(p, "The electrified floor before the stairs throws you back!")
            return
        }
        if (Q.stage(p) < Q.COMPLETE && Q.flag(p, "stairs-trap") == 0) {
            impact(p, 5 + RandomFunction.random(6))
            sendMessage(p, "A trap on the stairs catches you as you climb!")
        } else sendMessage(p, "You wander up the stairs.")
        teleport(p, W.STUDY)
    }

    fun showSteps(p: Player) {
        // the steps rise from the tiling by the ruby bookcase
        val tile = getScenery(Location.create(2061, 4380, 1)) ?: return
        if (tile.id == W.TILING) replaceScenery(tile, W.HIDDEN_STAIRS_UP, 200)
    }

    fun showChest() {
        // the bed with its sheets back: the chest lies where the bed stood, the way it stood
        getScenery(Location.create(2067, 4378, 2))?.takeIf { it.id == W.BED }?.let { replaceScenery(it, W.BED_CHEST, 300) }
    }

    fun searchChest(p: Player) {
        if (Q.flag(p, "chest-trap") != 0) {
            if (Q.flag(p, "chest-unlocked") != 0) openChest(p) else sendMessage(p, "The chest is locked.")
            return
        }
        sendMessage(p, "You think you've spotted a trap on the chest; would you like to attempt to disable it?")
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("Yes.", "No.", title = "Attempt to disable the difficult trap?"); stage = 1 }
                    1 -> {
                        end()
                        if (buttonID != 1) return
                        sendMessage(p, "You attempt to disable the trap.")
                        if (RandomFunction.random(100) < 20 + getStatLevel(p, Skills.THIEVING)) {
                            Q.setFlag(p, "chest-trap"); rewardXP(p, Skills.THIEVING, 150.0); sendMessage(p, "You disarm the trap.")
                        } else { impact(p, 5 + RandomFunction.random(10)); sendMessage(p, "Poisoned needles spring from the lock!") }
                    }
                }
            }
        })
    }

    fun keyOnChest(p: Player) {
        if (Q.flag(p, "chest-trap") == 0) {
            impact(p, 8 + RandomFunction.random(8))
            sendMessage(p, "You unlock the bed chest with the ruby key. However, you hear a suspicious click as you do so.")
            return
        }
        Q.setFlag(p, "chest-unlocked")
        sendMessage(p, "You unlock the bed chest with the ruby key.")
        sendMessage(p, "You hear a secondary click when you unlock the chest.")
    }

    fun openChest(p: Player) {
        if (Q.flag(p, "chest-unlocked") == 0) { sendMessage(p, if (Q.flag(p, "chest-trap") == 0) "The chest is trapped." else "The chest is locked."); return }
        sendMessage(p, "You open the bed chest.")
        if (freeSlots(p) < 3) { sendMessage(p, "You need three free spaces to take what is inside."); return }
        var found = false
        if (!inInventory(p, W.NOTES_2)) { addItemOrDrop(p, W.NOTES_2); found = true }
        if (!inInventory(p, W.KEY_LOOP) && !inBank(p, W.KEY_LOOP) && !inInventory(p, W.KEY_TEETH) && Q.flag(p, "key-halves") == 0) {
            addItemOrDrop(p, W.KEY_LOOP); addItemOrDrop(p, W.KEY_TEETH); Q.setFlag(p, "key-halves"); found = true
        }
        if (found) sendDoubleItemDialogue(p, W.NOTES_2, W.KEY_TEETH, "You search the bed chest and find the remaining research notes, and two strange pieces of metal.")
        else sendMessage(p, "The chest is empty.")
        if (inInventory(p, W.NOTES_1) && inInventory(p, W.NOTES_2)) Q.setStage(p, Q.GOT_NOTES)
    }

    fun painting(p: Player) {
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { sendDialogue(p, "You search the painting and find a catch on the back."); stage = 1 }
                    1 -> { options("Yes.", "No.", title = "Operate the catch on the back of the painting?"); stage = 2 }
                    2 -> {
                        end()
                        if (buttonID != 1) return
                        sendMessage(p, "You find a catch at the back of the painting. You release it and the painting flies sideways.")
                        val at = Location.create(2077, 4382, 0)
                        if (getScenery(at)?.id != W.HIDDEN_DOORWAY) addScenery(W.HIDDEN_DOORWAY, at, 1, 0).also { s -> runWorldTask(100) { removeScenery(s) } }
                    }
                }
            }
        })
    }

    fun takeWeight(p: Player) {
        if (freeSlots(p) == 0) { sendMessage(p, "You have no free space to take any weights."); return }
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("1kg", "2kg", "5kg", "None", title = "Which weight would you like to take?"); stage = 1 }
                    1 -> {
                        end()
                        val id = when (buttonID) { 1 -> W.WEIGHT_1; 2 -> W.WEIGHT_2; 3 -> W.WEIGHT_5; else -> return }
                        addItemOrDrop(p, id); sendMessage(p, "You add a weight to your inventory.")
                    }
                }
            }
        })
    }

    fun weightOnStatue(p: Player, id: Int) {
        if (!removeItem(p, id)) return
        val kg = when (id) { W.WEIGHT_1 -> 1; W.WEIGHT_2 -> 2; else -> 5 }
        Q.setFlag(p, "statue", onStatue(p) + kg)
        sendMessage(p, "You add another weight to the statue.")
        sendMessage(p, "The weight balances on the statue.")
    }

    /** The study's east door, which comes out at the west end of the first room: weight now == tickits + statue opens it. Three
     *  failures and the gas takes the player to the cell. From the first room it lets in whoever has finished the quest. */
    fun officeDoor(p: Player) {
        if (p.location.z == 0) { if (Q.stage(p) >= Q.COMPLETE) teleport(p, W.OFFICE_IN) else sendMessage(p, "The door is locked."); return }
        if (Q.stage(p) >= Q.COMPLETE) { teleport(p, W.OFFICE_OUT); return }
        if (weight(p) == tickits(p) + onStatue(p)) {
            sendMessage(p, "The door clicks open.")
            Q.setFlag(p, "statue", 0); Q.setFlag(p, "fails", 0)
            teleport(p, W.OFFICE_OUT)
            return
        }
        val fails = Q.flag(p, "fails") + 1
        Q.setFlag(p, "fails", fails)
        if (fails < 3) { sendMessage(p, "The door won't budge. A small dial beside it counts down: ${3 - fails}."); return }
        Q.setFlag(p, "fails", 0); Q.setFlag(p, "statue", 0)
        for (id in intArrayOf(W.NOTES_1, W.NOTES_2, W.KEY_LOOP, W.KEY_TEETH)) if (removeItem(p, id)) Q.setFlag(p, "lost-$id")
        Q.setFlag(p, "key-halves", 0)
        if (Q.stage(p) >= Q.GOT_NOTES && Q.stage(p) < Q.NOTES_TO_THAERISK) Q.setFlag(p, "chest-unlocked", 1)
        sendMessage(p, "The dial reaches zero. A choking gas fills the room...")
        lock(p, 4)
        runTask(p, 3) { teleport(p, W.JAIL); sendMessage(p, "You wake up in a cell. Movario's notes are gone from your pack.") }
    }

    /** Movario's stores, open after the quest: 100 each of magic logs, coal, fire and death runes, once. */
    fun loot(p: Player, pile: Int) {
        if (Q.stage(p) < Q.COMPLETE) { sendMessage(p, "Better not; Movario's guards are still about."); return }
        val (name, item) = when (pile) {
            in 40963..40966 -> "coal" to W.COAL
            in 40969..40972 -> "fire" to W.FIRE_RUNE
            in 40975..40978 -> "death" to W.DEATH
            in 40981..40984 -> "logs" to W.MAGIC_LOGS
            else -> {
                for (n in listOf("coal", "fire", "death", "logs")) if (Q.flag(p, "loot-$n") == 0) return loot(p, mapOf("coal" to 40963, "fire" to 40969, "death" to 40975, "logs" to 40981)[n]!!)
                sendMessage(p, "There's nothing left here for you."); return
            }
        }
        if (Q.flag(p, "loot-$name") != 0) { sendMessage(p, "You've already taken your share of that."); return }
        val stack = item == W.FIRE_RUNE || item == W.DEATH
        if (!stack && freeSlots(p) == 0) { sendMessage(p, "You don't have enough space."); return }
        Q.setFlag(p, "loot-$name")
        if (stack) addItemOrDrop(p, item, 100) else { p.bank.add(core.game.node.item.Item(item, 100)); sendMessage(p, "There is too much to carry; the rest is sent to your bank.") }
        sendMessage(p, "You help yourself to Movario's supplies.")
    }
}
