package content.quest.kingsransom

import content.data.Quests
import content.quest.TranscriptDialogue
import content.quest.TranscriptHooks
import content.quest.kingsransom.KingsRansom.Companion.ACQUITTED
import content.quest.kingsransom.KingsRansom.Companion.ARTHUR_FREE
import content.quest.kingsransom.KingsRansom.Companion.CELL_OPEN
import content.quest.kingsransom.KingsRansom.Companion.COMPLETE
import content.quest.kingsransom.KingsRansom.Companion.DISGUISED
import content.quest.kingsransom.KingsRansom.Companion.EVIDENCE
import content.quest.kingsransom.KingsRansom.Companion.GRAIL
import content.quest.kingsransom.KingsRansom.Companion.HISTORY
import content.quest.kingsransom.KingsRansom.Companion.INVESTIGATE
import content.quest.kingsransom.KingsRansom.Companion.JAILED
import content.quest.kingsransom.KingsRansom.Companion.MERLIN_OUT
import content.quest.kingsransom.KingsRansom.Companion.PLAN
import content.quest.kingsransom.KingsRansom.Companion.SCROLL
import content.quest.kingsransom.KingsRansom.Companion.SEE_ANNA
import content.quest.kingsransom.KingsRansom.Companion.STARTED
import content.quest.kingsransom.KingsRansom.Companion.STATUE
import content.quest.kingsransom.KingsRansom.Companion.TRIAL
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

private typealias KR = KingsRansom.Companion

/**
 * The people, objects and interfaces of King's Ransom. Ids are this cache's, each confirmed by its tile in the
 * knowledge dump; people the cache shows by the quest's varbit are registered on the wrapper and on what it shows.
 * People who belong to other quests (Gossip, the mansion's guard and servants, King Arthur, Merlin, Wizard Cromperty)
 * come here first and fall back to their own dialogue when this quest has nothing to say.
 */
class KingsRansomListeners : InteractionListener {

    companion object : TranscriptHooks {
        const val FORM = 11680
        const val NOTE = 11681
        const val HELM = 11678
        const val HAIR_CLIP = 11682
        const val LAMP = 11679
        const val THREAD = 1809
        const val LOCKPICK = 1523
        const val SCROLL_ITEM = 4428
        const val HOLY_GRAIL = 19
        val GRANITE = intArrayOf(6979, 6981, 6983)
        const val RING_OF_STONE = 6583
        const val BRONZE_MED = 1139
        const val IRON_CHAIN = 1101
        val BLACK_LEGS = intArrayOf(1077, 1089)

        const val GOSSIP = 813
        val GUARDS = intArrayOf(812, 6191)
        const val DONOVAN = 806; const val PIERRE = 807; const val HOBBES = 808
        const val LOUISA = 809; const val MARY = 810; const val STANFORD = 811
        val SERVANTS = intArrayOf(DONOVAN, PIERRE, HOBBES, LOUISA, MARY, STANFORD)
        const val WITNESS = 6186
        val CELL_ANNA = intArrayOf(6199, 6178)
        const val COURT_ANNA = 6180
        const val JUDGE_HEAD = 6181
        const val PROSECUTOR = 6185
        val COURT_GUARDS = intArrayOf(6183, 6184)
        const val DAVID = 6179
        const val MORGAN = 248
        val JAIL_MERLIN = intArrayOf(3780, 249)
        const val HAIR_GUARD = 6190
        const val RENEGADE = 6188
        val BASEMENT_ARTHUR = intArrayOf(3778, 3779)
        const val KING_ARTHUR = 251
        const val WORKSHOP_MERLIN = 213
        const val BLACK_KNIGHT = 6189

        /** The knights by name: the cell's five carved figures and three NPCs, and the eight who fight in the corridor. */
        val CELL_KNIGHT_OBJECTS = mapOf(25666 to "Sir Lancelot", 25667 to "Sir Bedivere", 25664 to "Sir Lucan", 25889 to "Sir Tristram", 2901 to "Sir Palomedes")
        val CELL_KNIGHT_NPCS = mapOf(6166 to "Sir Pelleas", 6167 to "Sir Gawain", 6168 to "Sir Kay")
        val BATTLE_KNIGHTS = mapOf(6160 to "Sir Lancelot", 6161 to "Sir Bedivere", 6162 to "Sir Tristram", 6163 to "Sir Pelleas", 6164 to "Sir Gawain", 6165 to "Sir Kay", 6158 to "Sir Lucan", 1882 to "Sir Palomedes")
        private val HEADS = mapOf(
            "Gossip" to GOSSIP, "Guard" to 812, "Pierre" to PIERRE, "Stanford" to STANFORD, "Hobbes" to HOBBES, "Louisa" to LOUISA,
            "Mary" to MARY, "Donovan the Family Handyman" to DONOVAN, "Donovan" to DONOVAN, "Anna" to 6178, "The judge" to JUDGE_HEAD,
            "Prosecutor" to PROSECUTOR, "David" to DAVID, "Morgan Le Faye" to MORGAN, "Merlin" to 249, "King Arthur" to KING_ARTHUR,
            "Wizard Cromperty" to 2328, "Squire" to KnightWaves.SQUIRE, "Renegade Knight" to 237, "Fortress Guard" to 609, "Black Knight" to BLACK_KNIGHT,
            "Sir Lancelot" to 239, "Sir Gawain" to 240, "Sir Kay" to 241, "Sir Bedivere" to 242, "Sir Tristram" to 243, "Sir Pelleas" to 244,
            "Sir Lucan" to 245, "Sir Palomedes" to 3787,
        )
        /** What each knight has in his pockets (the transcript's pictures), by bit. */
        private val POCKETS = mapOf(
            "Sir Lancelot" to (0 to intArrayOf(1734, 2335)), "Sir Pelleas" to (1 to intArrayOf(1935, 1511)), "Sir Gawain" to (2 to intArrayOf(229, 341)),
            "Sir Tristram" to (3 to intArrayOf(1203, 1759)), "Sir Kay" to (4 to intArrayOf(563, 2015)), "Sir Bedivere" to (5 to intArrayOf(385, 556)),
        )

        val WINDOWS = intArrayOf(26123, 26111, 26112)
        const val BOOKCASE = 26053
        const val COURT_STAIRS = 26017
        const val JUDGE = 25956
        const val COURT_GATE = 26042
        const val STATUE_OBJECT = 26073
        const val CELL_DOOR = 25876
        const val VENT = 25880
        const val JAIL_LADDER = 25663
        const val KEEP_LADDER = 25662
        const val GRAIL_TABLE = 2650
        val KEEP_EAST_DOORS = intArrayOf(25788, 25790)
        val ARTHUR_STATUE = intArrayOf(25943, 25942)
        const val FORTRESS_LADDER = 25843
        const val BASEMENT_LADDER = 25844

        val COURT: Location = Location.create(1820, 4269, 0)
        val COURTHOUSE: Location = Location.create(2736, 3469, 0)
        val CELL: Location = Location.create(1905, 4278, 0)
        val CELL_DOOR_AT: Location = Location.create(1904, 4273, 0)
        val KEEP_GROUND: Location = Location.create(1697, 4262, 0)
        val KEEP_WEST_OUTSIDE: Location = Location.create(2762, 3402, 0)
        val KEEP_EAST_OUTSIDE: Location = Location.create(2777, 3401, 0)
        val THROWN_OUT: Location = Location.create(2589, 3231, 0)
        val BASEMENT: Location = Location.create(1867, 4243, 0)
        val FORTRESS_ROOM: Location = Location.create(3016, 3518, 0)

        // Transcript sections
        private const val A = "Strange things are afoot"
        private const val B = "Peril at the End House"
        private const val C = "Breaking and entering"
        private const val D = "Snooping around"
        private const val E = "Devil's Advocate"
        private const val F = "Ace Detective, part 2"
        private const val G = "Trials and Tribulations"
        private const val H = "(In)justice has prevailed"
        private const val I = "The Round Tables have turned"
        private const val J = "Prison Break"
        private const val K = "The King in the Stone"
        private const val L = "Infiltrating the Black Knights' Fortress... again"
        private const val M = "Back at the Round Table"
        const val N = "Post-quest dialogue"
        private const val GUARD_EVIDENCE = "$C/Returning to the guard with the evidence"
        private const val ASK_GOSSIP = "$D/Asking Gossip about the Sinclairs"
        private const val SESSION = "$G/The court is in session"
        private const val VERDICT = "$G/After successfully disproving all four evidences"
        private const val MERLIN_TALK = "$I/Talking to Merlin"
        private const val SQUIRE_TALK = "$N/Talking to Squire"
        private val COURT_SECTIONS = mapOf(1 to "$G/Donovan", 2 to "$G/Pierre", 3 to "$G/Talking to Hobbes", 5 to "$G/Mary")
        private val WITNESS_NAMES = mapOf(1 to "Donovan", 2 to "Pierre", 3 to "Hobbes", 4 to "Louisa", 5 to "Mary", 6 to "Stanford")
        private val SERVANT_NAMES = mapOf(DONOVAN to "Donovan", PIERRE to "Pierre", HOBBES to "Hobbes", LOUISA to "Louisa", MARY to "Mary", STANFORD to "Stanford")
        private fun testimony(name: String) = "$F/${if (name == "Hobbes") "Hobbes'" else "$name's"} testimony"

        fun stage(player: Player) = KR.stage(player)
        fun inCourt(e: Entity) = e.location.x in 1808..1830 && e.location.y in 4250..4280
        fun inKeepCopy(location: Location) = location.x in 1664..1727 && location.y in 4224..4287
        fun hasGranite(player: Player) = GRANITE.any { inInventory(player, it) } || inEquipmentOrInventory(player, RING_OF_STONE)
        fun inBlackArmour(player: Player) = inEquipment(player, 1165) && inEquipment(player, 1125) && BLACK_LEGS.any { inEquipment(player, it) }

        fun play(player: Player, key: String, head: Int, from: String? = null, until: String? = null) {
            openDialogue(player, TranscriptDialogue(Transcript, key, this, from, until), NPC(head))
        }
        fun box(player: Player, key: String) = sendDialogue(player, Transcript.box(key))

        // ---- transcript hooks

        override fun speaker(player: Player, name: String) = speaker(name)
        fun speaker(name: String): Int = HEADS[name] ?: HEADS[name.substringBefore("/")] ?: GOSSIP

        override fun visible(player: Player, key: String, label: String, cond: String): Boolean = when {
            key == GUARD_EVIDENCE && label.contains("have left") -> inInventory(player, FORM) && getVarbit(player, KR.VB_FORM) == 0
            key == GUARD_EVIDENCE && label.contains("links the Sinclairs") -> inInventory(player, NOTE) && getVarbit(player, KR.VB_NOTE) == 0
            key == GUARD_EVIDENCE && label.contains("foul play") -> inInventory(player, HELM) && getVarbit(player, KR.VB_HELM) == 0
            cond.contains("lost the spell scroll") -> !inInventory(player, SCROLL_ITEM)
            else -> true
        }

        override fun cond(player: Player, key: String, text: String): Boolean = when {
            text.contains("lost the thread") -> !inInventory(player, THREAD)
            text.contains("After showing all 3") -> allEvidence(player)
            text.contains("already has an animate rock scroll") -> inInventory(player, SCROLL_ITEM)
            else -> false
        }

        private fun allEvidence(player: Player) = getVarbit(player, KR.VB_FORM) == 1 && getVarbit(player, KR.VB_NOTE) == 1 && getVarbit(player, KR.VB_HELM) == 1

        override fun event(dialogue: TranscriptDialogue, text: String) {
            val player = dialogue.who
            val key = dialogue.key
            when {
                text.contains("change of address form") -> { removeItem(player, Item(FORM)); setVarbit(player, KR.VB_FORM, 1, true) }
                text.contains("with the scrap of paper") -> { removeItem(player, Item(NOTE)); setVarbit(player, KR.VB_NOTE, 1, true) }
                text.contains("with the black full helm") -> { removeItem(player, Item(HELM)); setVarbit(player, KR.VB_HELM, 1, true) }
                text.contains("find a way into the house") -> KR.setStage(player, INVESTIGATE)
                text.contains("best historians are the town gossips") -> KR.setStage(player, EVIDENCE)
                text.contains("She hands you a thread") -> { addItemOrDrop(player, THREAD, 1); KR.setStage(player, TRIAL) }
                text.contains("receives=Criminal's thread") -> addItemOrDrop(player, THREAD, 1)
                text.contains("courtroom cutscene begins") -> dialogue.after = { enterCourt(player) }
                text.contains("camera pans over to the jury") -> proof(player, key)
                text == "NOT GUILTY" -> {
                    KR.setStage(player, ACQUITTED)
                    setVarbit(player, KR.VB_WITNESS, 0)
                    player.packetDispatch.sendPositionedGraphic(524, 0, 0, player.location)
                }
                text.contains("allowing Merlin to escape") -> dialogue.after = { pyramid(player) { KR.setStage(player, MERLIN_OUT) } }
                text.contains("allowing the player to escape") -> dialogue.after = { pyramid(player) { teleport(player, KEEP_EAST_OUTSIDE) } }
                text.contains("empties his pockets") -> pockets(player, key.substringAfterLast("/"))
                text.contains("get that spell scroll for you") -> {
                    if (!inInventory(player, SCROLL_ITEM)) addItemOrDrop(player, SCROLL_ITEM, 1)
                    KR.setStage(player, SCROLL)
                }
                text == "There you go." && !inInventory(player, SCROLL_ITEM) -> addItemOrDrop(player, SCROLL_ITEM, 1)
                text.contains("here, take this disguise") -> {
                    if (removeItem(player, Item(BRONZE_MED)) && removeItem(player, Item(IRON_CHAIN))) KR.setStage(player, DISGUISED)
                }
                text.contains("Quest complete!") -> dialogue.after = { if (stage(player) == DISGUISED) finishQuest(player, Quests.KINGS_RANSOM) }
                text == "above" && key == "$D/Talking to Gossip again" -> dialogue.after = { play(player, ASK_GOSSIP, GOSSIP, from = "Select an option") }
                text.contains("Merlin disappears") -> Unit
            }
        }

        override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
            when {
                key == "$A/Talking to Gossip" && label == "Yes." -> startQuest(player, Quests.KINGS_RANSOM)
                key == ASK_GOSSIP -> {
                    val bit = when { label.contains("family") -> 1; label.contains("mansion") -> 2; label.contains("Anna") -> 4; else -> 0 }
                    if (bit != 0) {
                        setVarbit(player, KR.VB_GOSSIP, getVarbit(player, KR.VB_GOSSIP) or bit, true)
                        KR.setStage(player, HISTORY)
                        if (bit == 4) KR.setStage(player, SEE_ANNA)
                    }
                }
                key == MERLIN_TALK && label == "What do we do now?" -> KR.setStage(player, PLAN)
                key == "$I/Talking to Merlin again" -> {
                    val from = when {
                        label.contains("plan") -> "What do we do now?"
                        label.contains("King Arthur") -> "Tell me where King Arthur is."
                        else -> "Tell me about Morgan Le Faye and the Sinclairs."
                    }
                    return { play(player, MERLIN_TALK, 249, from = from) }
                }
                key == "$N/Talking to Squire again after having granted an access" -> {
                    if (label == "No, thank you.") return { sendPlayerDialogue(player, "No, thank you.") }
                    return { play(player, SQUIRE_TALK, KnightWaves.SQUIRE, from = label) }
                }
                key == SQUIRE_TALK && label == "Yes please." -> setVarbit(player, KnightWaves.VB_RULES, 1, true)
                inCourt(player) && stage(player) == TRIAL -> {
                    if (label.contains("thread") && inInventory(player, THREAD)) setVarbit(player, KR.VB_COURT_THREAD, 1)
                    // an answer the court transcript lacks is the one the witness gave at the mansion
                    val items = Transcript.sections[key] ?: return null
                    val at = items.indexOfFirst { it.kind == 'O' && it.b == label }
                    if (key in COURT_SECTIONS.values && at >= 0 && items.getOrNull(at + 1)?.kind == 'M') {
                        val name = WITNESS_NAMES[getVarbit(player, KR.VB_WITNESS)] ?: return null
                        val subject = when {
                            label.contains("dagger") -> "Tell me about the dagger."
                            label.contains("thread") -> "Tell me about the thread."
                            label.contains("poison") -> "Tell me about the poison."
                            else -> "Tell me about the night of the murder."
                        }
                        return { play(player, testimony(name), speaker(name), from = subject) }
                    }
                }
            }
            return null
        }

        override fun ended(player: Player, key: String) {
            when {
                key == GUARD_EVIDENCE && stage(player) == INVESTIGATE && allEvidence(player) ->
                    play(player, GUARD_EVIDENCE, 812, from = "After showing all 3")
                key == "$H/Talking to Anna in her cell" -> KR.setStage(player, STATUE)
                key == SESSION && stage(player) == TRIAL && inCourt(player) -> openDialogue(player, JudgeMenu(), NPC(JUDGE_HEAD))
                inCourt(player) && stage(player) == TRIAL && (key in COURT_SECTIONS.values || key.endsWith("testimony")) && proven(player) ->
                    play(player, VERDICT, JUDGE_HEAD)
            }
        }

        // ---- the trial

        fun proven(player: Player) = getVarbit(player, KR.VB_PROOF_POISON) == 1 && getVarbit(player, KR.VB_PROOF_DAGGER) == 1 &&
            getVarbit(player, KR.VB_PROOF_NIGHT) == 1 && getVarbit(player, KR.VB_COURT_THREAD) == 1

        private fun proof(player: Player, key: String) {
            val varbit = when (key) {
                "$G/Pierre" -> KR.VB_PROOF_POISON
                "$G/Talking to Hobbes" -> KR.VB_PROOF_DAGGER
                "$G/Mary" -> KR.VB_PROOF_NIGHT
                else -> KR.VB_COURT_THREAD
            }
            if (getVarbit(player, varbit) == 0) {
                setVarbit(player, varbit, 1)
                setVarbit(player, KR.VB_COURT_GOOD, getVarbit(player, KR.VB_COURT_GOOD) + 1)
            }
        }

        fun resetTrial(player: Player) {
            for (v in intArrayOf(KR.VB_WITNESS, KR.VB_COURT_GOOD, KR.VB_COURT_THREAD, KR.VB_PROOF_POISON, KR.VB_PROOF_DAGGER, KR.VB_PROOF_NIGHT)) setVarbit(player, v, 0)
        }

        fun enterCourt(player: Player) {
            resetTrial(player)
            teleport(player, COURT)
            runTask(player, 2) { play(player, SESSION, JUDGE_HEAD, until = "Choose your witness:") }
        }

        fun talkWitness(player: Player) {
            val witness = getVarbit(player, KR.VB_WITNESS)
            val name = WITNESS_NAMES[witness] ?: return
            val section = COURT_SECTIONS[witness]
            if (section != null) play(player, section, speaker(name)) else play(player, testimony(name), speaker(name), from = "Select an option")
        }

        // ---- the mansion

        /** Break or investigate on the east window, whichever of its three states it shows. False leaves it to Murder Mystery. */
        @JvmStatic fun window(player: Player, option: String): Boolean {
            val stage = stage(player)
            if (stage == 0 || stage >= COMPLETE) return false
            if (option == "investigate") { box(player, "$B/Investigating the smashed window"); return true }
            if (stage < INVESTIGATE) { box(player, "$B/Trying to break in without a permission"); return true }
            if (getVarbit(player, KR.VB_WINDOW) != 1) {
                animate(player, 2572)
                setVarbit(player, KR.VB_WINDOW, 1, true)
                sendMessage(player, "You smash the window.")
            }
            // 2748 is outside: a click from there walks onto the window's own tile
            teleport(player, if (player.location.x >= 2748) Location.create(2747, 3577, 0) else Location.create(2749, 3577, 0))
            return true
        }

        /** A servant at the mansion or in the witness box. False leaves them to Murder Mystery. */
        fun servant(player: Player, id: Int): Boolean {
            val stage = stage(player)
            if (inCourt(player)) { if (stage == TRIAL) talkWitness(player); return true }
            val name = SERVANT_NAMES[id] ?: return false
            val section = when (stage) {
                STARTED -> when (id) { PIERRE -> "$B/Talking to Pierre before talking to the guard"; STANFORD -> "$B/Talking to Stanford before talking to the guard"; else -> null }
                INVESTIGATE, EVIDENCE, HISTORY -> when (id) {
                    PIERRE -> "$B/Talking to Pierre after talking to the guard"
                    STANFORD -> "$B/Stanford after talking to the guard"
                    else -> "$C/Talking to $name"
                }
                SEE_ANNA -> "$D/$name"
                TRIAL -> testimony(name)
                else -> null
            } ?: return false
            play(player, section, id)
            return true
        }

        fun gossip(player: Player): Boolean {
            val stage = stage(player)
            val section = when {
                stage == 0 -> if (KR.meetsRequirements(player)) "$A/Talking to Gossip" else return false
                stage == STARTED -> "$A/Talking to Gossip again"
                stage == INVESTIGATE -> "$B/Talking to Gossip after talking to the guard"
                stage in EVIDENCE..SEE_ANNA -> if (getAttribute(player, KR.ATTR_ASKED_GOSSIP, false)) "$D/Talking to Gossip again" else {
                    setAttribute(player, KR.ATTR_ASKED_GOSSIP, true)
                    ASK_GOSSIP
                }
                stage == TRIAL -> "$E/Talking to Gossip after becoming an attorney"
                stage < COMPLETE -> "$M/Talking to Gossip before finishing the quest"
                else -> return false
            }
            play(player, section, GOSSIP)
            return true
        }

        fun guard(player: Player): Boolean {
            val section = when (val stage = stage(player)) {
                STARTED -> "$B/Talking to the Guard"
                INVESTIGATE -> GUARD_EVIDENCE
                EVIDENCE, HISTORY -> "$C/Talking to the guard after giving him the evidence"
                SEE_ANNA -> "$D/Talking to the guard after learning about Anna"
                TRIAL -> "$F/Talking to Sinclair guard"
                else -> if (stage in ACQUITTED until COMPLETE) "$M/Talking to Sinclair guard before turning in the quest" else return false
            }
            play(player, section, 812)
            return true
        }

        // ---- the jail

        fun jail(player: Player) {
            teleport(player, CELL)
            removeAttribute(player, KR.ATTR_THROWN)
        }

        /** The knights' pyramid (interface 585), then what it achieved. */
        private fun pyramid(player: Player, then: () -> Unit) {
            lock(player, 8)
            openInterface(player, 585)
            runTask(player, 7) { closeInterface(player); then() }
        }

        private fun pockets(player: Player, knight: String) {
            val (bit, items) = POCKETS[knight] ?: return
            val had = getAttribute(player, KR.ATTR_POCKETS, 0)
            if (had and (1 shl bit) != 0) return
            setAttribute(player, KR.ATTR_POCKETS, had or (1 shl bit))
            for (item in items) addItemOrDrop(player, item, 1)
        }

        fun cellKnight(player: Player, name: String) {
            val stage = stage(player)
            val head = speaker(name)
            val before = "$I/Talking to the knights before talking to Merlin/$name"
            val planning = "$I/Talking to the knights after talking to Merlin/$name"
            when {
                stage >= CELL_OPEN -> play(player, "$J/Talking to the knights in the cell after an unsuccessful escape/$name", head)
                stage >= MERLIN_OUT -> {
                    val emptied = POCKETS[name]?.let { getAttribute(player, KR.ATTR_POCKETS, 0) and (1 shl it.first) != 0 } ?: false
                    if (emptied) sendMessage(player, "$name has nothing else in his pockets.")
                    else play(player, "$I/Talking to the knights after rescuing Merlin/$name", head)
                }
                stage >= PLAN && Transcript.sections.containsKey(planning) -> play(player, planning, head)
                Transcript.sections.containsKey(before) -> play(player, before, head)
                else -> sendMessage(player, "$name is lost in thought.")
            }
        }

        fun hasPick(player: Player) = inInventory(player, HAIR_CLIP) || inInventory(player, LOCKPICK)

        fun cellDoor(player: Player, door: Scenery) {
            val stage = stage(player)
            when {
                door.location != CELL_DOOR_AT -> sendMessage(player, "The door is locked.")
                stage >= CELL_OPEN || stage == 0 -> handleAutowalkDoor(player, door)
                stage < MERLIN_OUT -> play(player, "$I/Trying to open the cell door", 249)
                !hasPick(player) -> box(player, "$I/Trying to open the doors without a lockpick")
                else -> openLock(player)
            }
        }

        /** Telekinetic Grab cast on the guard combing his hair (called by the spell, which otherwise takes only ground items). */
        @JvmStatic fun telegrabGuard(player: Player, npc: NPC): Boolean {
            if (npc.id != HAIR_GUARD) return false
            if (inInventory(player, HAIR_CLIP) || freeSlots(player) < 1) {
                sendMessage(player, if (freeSlots(player) < 1) "You don't have enough inventory space." else "You already have a hair clip.")
                return false
            }
            return true
        }

        @JvmStatic fun grabbedClip(player: Player) {
            addItem(player, HAIR_CLIP)
            sendMessage(player, "You grab a hair clip from the guard.")
        }

        // ---- the lock (interface 588): four tumblers, each at a height from 0 to 5, ten guesses

        const val LOCK = 588
        private const val GREEN = 27217
        private const val BLUE = 27215
        private const val RED = 27221

        fun openLock(player: Player) {
            for (i in 0..3) {
                setVarbit(player, KR.VB_TUMBLER_ANSWER + i, RandomFunction.random(1, 6))
                setVarbit(player, KR.VB_TUMBLER_POSITION + i, 0)
            }
            setVarbit(player, KR.VB_TUMBLER_CURRENT, 1)
            setVarbit(player, KR.VB_GUESS, 0)
            openInterface(player, LOCK)
        }

        /** The colour of each tumbler for a guess: right height here, that height belongs to another tumbler, or neither. */
        fun judge(answer: IntArray, guess: IntArray): IntArray = IntArray(4) { i ->
            when {
                guess[i] == answer[i] -> GREEN
                answer.indices.any { it != i && answer[it] == guess[i] && guess[it] != answer[it] } -> BLUE
                else -> RED
            }
        }

        fun lockButton(player: Player, button: Int) {
            val current = getVarbit(player, KR.VB_TUMBLER_CURRENT).coerceIn(1, 4)
            val position = KR.VB_TUMBLER_POSITION + current - 1
            when (button) {
                in 20..23 -> setVarbit(player, KR.VB_TUMBLER_CURRENT, button - 19)
                12 -> setVarbit(player, position, (getVarbit(player, position) + 1).coerceAtMost(5))
                13 -> setVarbit(player, position, (getVarbit(player, position) - 1).coerceAtLeast(0))
                14 -> {
                    val answer = IntArray(4) { getVarbit(player, KR.VB_TUMBLER_ANSWER + it) }
                    val guess = IntArray(4) { getVarbit(player, KR.VB_TUMBLER_POSITION + it) }
                    val row = getVarbit(player, KR.VB_GUESS)
                    val colours = judge(answer, guess)
                    for (i in 0..3) player.packetDispatch.sendModelOnInterface(colours[i], LOCK, 24 + row * 4 + i, 1244)
                    if (colours.all { it == GREEN }) {
                        closeInterface(player)
                        KR.setStage(player, CELL_OPEN)
                        box(player, "$I/Successfully picking the lock")
                        startBattle()
                    } else if (row >= 9) {
                        closeInterface(player)
                        box(player, "$I/With the incorrect input")
                        sendMessage(player, "The tumblers fall back and the lock resets.")
                    } else {
                        setVarbit(player, KR.VB_GUESS, row + 1)
                        sendMessage(player, Transcript.box("$I/With the incorrect input"))
                    }
                }
            }
        }

        /** The presses that open the lock on screen, for the quest guide: each tumbler picked and set, then the try. */
        fun lockClicks(player: Player): List<Map<String, Any>>? {
            if (player.interfaceManager.opened?.id != LOCK) return null
            fun press(button: Int) = mapOf("interface" to LOCK, "component" to button)
            return (0..3).flatMap { i ->
                val turn = getVarbit(player, KR.VB_TUMBLER_ANSWER + i) - getVarbit(player, KR.VB_TUMBLER_POSITION + i)
                if (turn == 0) emptyList() else listOf(press(20 + i)) + List(Math.abs(turn)) { press(if (turn > 0) 12 else 13) }
            } + press(14)
        }

        // ---- the break-out: the eight knights against the corridor's renegade knights

        private val battle = ArrayList<NPC>()

        fun startBattle() {
            battle.removeAll { !it.isActive }
            if (battle.isNotEmpty()) return
            var i = 0
            for (id in BATTLE_KNIGHTS.keys) {
                val knight = NPC.create(id, Location.create(1900 + i, 4268 + i % 3, 0))
                knight.isRespawn = false
                knight.init()
                battle.add(knight)
                i++
            }
            submitWorldPulse(object : core.game.system.task.Pulse(5) {
                var rounds = 0
                override fun pulse(): Boolean {
                    if (++rounds > 60) { battle.forEach { it.clear() }; battle.clear(); return true }
                    for (knight in battle) {
                        if (!knight.isActive || knight.inCombat()) continue
                        val foe = findLocalNPCs(knight, intArrayOf(RENEGADE), 10).firstOrNull { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) } ?: continue
                        knight.attack(foe)
                    }
                    return false
                }
            })
        }

        // ---- the Grail table (interface 390): nine boxes, the Grail in the purple round one

        const val TABLE = 390
        /** The riddle, word for word (OSRS wiki, Transcript:Table (King's Ransom)). */
        const val RIDDLE = "You seek the grail of old,<br>but no longer is it a goblet of gold.<br>Among these nine will you find what you seek,<br>but be careful and don't peek!<br>A wrong choice will expel you,<br>so consider carefully each clue.<br><br>Three boxes contain only air,<br>beware of three boxes, for danger lurks there.<br>Two hold only rubbish but would fool you with disguise,<br>only one box holds your prize.<br><br>Clues will give the information you need,<br>rubbish always sits to the right of danger, pay heed.<br>There is nothing helpful in boxes great in height,<br>and boxes on either end will not end your plight.<br>A tall or small box will only bring you anger,<br>but a square box will not put you in danger."
        /** The nine boxes from the left: 0 air, 1 danger, 2 rubbish (broken arrows), 3 the Grail. */
        private val BOXES = intArrayOf(0, 1, 2, 0, 1, 2, 0, 3, 1)
        const val BROKEN_ARROW = 687

        fun tableButton(player: Player, button: Int) {
            when (button) {
                6 -> {
                    setInterfaceText(player, RIDDLE, TABLE, 18)
                    setComponentVisibility(player, TABLE, 3, false)
                }
                in 7..15 -> {
                    closeInterface(player)
                    when (BOXES[button - 7]) {
                        3 -> {
                            if (!addItem(player, HOLY_GRAIL)) { sendMessage(player, "You don't have enough inventory space."); return }
                            KR.setStage(player, GRAIL)
                            play(player, "$J/Solving the riddle and finding the grail", GOSSIP)
                        }
                        0 -> sendMessage(player, "The box is empty.")
                        2 -> { addItemOrDrop(player, BROKEN_ARROW, 1); sendMessage(player, "The box holds nothing but a broken arrow.") }
                        else -> {
                            setAttribute(player, KR.ATTR_THROWN, true)
                            box(player, "$J/Booby trapped box")
                            player.packetDispatch.sendGraphic(110)
                            teleport(player, THROWN_OUT)
                            impact(player, 5)
                            val skill = RandomFunction.random(0, 7)
                            if (skill != 3) player.skills.updateLevel(skill, -5, 0)
                        }
                    }
                }
            }
        }

        fun searchTable(player: Player) {
            val stage = stage(player)
            when {
                stage < CELL_OPEN -> sendMessage(player, "You find nothing of interest.")
                inInventory(player, HOLY_GRAIL) || inBank(player, HOLY_GRAIL) || stage >= ARTHUR_FREE -> play(player, "$J/Opening the grail box for another grail", GOSSIP)
                else -> openInterface(player, TABLE)
            }
        }

        /** Keep Le Faye's own front doors after the wrong box: Morgan sends the player back to the cell. */
        @JvmStatic fun keepDoor(player: Player, door: Scenery): Boolean {
            if (inKeepCopy(door.location)) { teleport(player, KEEP_WEST_OUTSIDE); return true }
            val stage = stage(player)
            if (stage < CELL_OPEN || stage >= GRAIL || !getAttribute(player, KR.ATTR_THROWN, false)) return false
            val morgan = NPC.create(MORGAN, player.location.transform(Direction.WEST, 1))
            morgan.isRespawn = false
            morgan.init()
            sendChat(morgan, "Back to your cell!")
            lock(player, 4)
            runTask(player, 3) { poofClear(morgan); jail(player) }
            return true
        }

        // ---- the Black Knights' Fortress

        /** The secret wall (2341 at 3016,3517): full black armour once this quest has begun. True when the push is refused. */
        @JvmStatic fun wallBlocked(player: Player, wall: Scenery): Boolean {
            if (wall.location.z != 0 || stage(player) < STARTED || inBlackArmour(player)) return false
            val knight = findLocalNPCs(player, intArrayOf(BLACK_KNIGHT), 6).firstOrNull { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }
            if (knight != null) {
                sendChat(knight, "Die intruder!")
                knight.attack(player)
            } else play(player, "$L/Attempting to push the wall on the ground floor without wearing black armour and the nearby black knight is dead", 609)
            return true
        }

        fun freeArthur(player: Player) {
            if (stage(player) != SCROLL) return
            if (!inInventory(player, SCROLL_ITEM) || !inInventory(player, HOLY_GRAIL) || !hasGranite(player)) {
                play(player, "$L/Trying to free King Arthur without all the items", GOSSIP)
                return
            }
            removeItem(player, Item(SCROLL_ITEM))
            removeItem(player, Item(HOLY_GRAIL))
            GRANITE.firstOrNull { inInventory(player, it) }?.let { removeItem(player, Item(it)) }
            lock(player, 8)
            animate(player, 1818)
            openInterface(player, 584)
            runTask(player, 7) {
                closeInterface(player)
                KR.setStage(player, ARTHUR_FREE)
                sendMessage(player, "The granite cracks and falls away. King Arthur is free!")
            }
        }

        /** King Arthur under the fortress, or at Camelot at the end and after. False leaves him to his other quests. */
        @JvmStatic fun arthur(player: Player, npc: NPC): Boolean {
            val stage = stage(player)
            val basement = npc.location.x < 2000
            val section = when {
                basement && stage == ARTHUR_FREE -> if (inInventory(player, BRONZE_MED) && inInventory(player, IRON_CHAIN))
                    "$L/Talking to King Arthur with a spare disguise" else "$L/Talking to King Arthur without a guard disguise"
                basement -> "$L/Talking to 'guard Arthur' again"
                stage == DISGUISED -> "$M/Talking to King Arthur"
                stage >= COMPLETE -> "$N/Talking to King Arthur after the quest"
                else -> return false
            }
            play(player, section, KING_ARTHUR)
            return true
        }

        /** Merlin in his workshop after the quest: the story, a new hair clip, and the respawn point. */
        @JvmStatic fun merlin(player: Player): Boolean {
            if (stage(player) < COMPLETE) return false
            if (!getAttribute(player, "/save:kingsransom:merlin-told", false)) {
                setAttribute(player, "/save:kingsransom:merlin-told", true)
                play(player, "$N/Talking to Merlin", WORKSHOP_MERLIN)
                return true
            }
            if (!inInventory(player, HAIR_CLIP) && !inBank(player, HAIR_CLIP) && freeSlots(player) > 0) {
                addItem(player, HAIR_CLIP)
                sendItemDialogue(player, HAIR_CLIP, "Merlin hands you a hair clip to remember your adventure by.")
                return true
            }
            if (KnightWaves.done(player)) { openDialogue(player, KnightWaves.RespawnDialogue(), NPC(WORKSHOP_MERLIN)); return true }
            return false
        }

        @JvmStatic fun cromperty(player: Player): Boolean {
            val stage = stage(player)
            val section = when {
                stage == GRAIL -> "$K/Talking to Wizard Cromperty"
                stage in SCROLL until COMPLETE -> "$K/Talking to Wizard Cromperty again"
                else -> return false
            }
            play(player, section, 2328, from = if (stage == GRAIL) null else "Hello, Wizard Cromperty.")
            return true
        }
    }

    override fun defineListeners() {
        on(GOSSIP, IntType.NPC, "talk-to") { player, node ->
            if (!gossip(player)) player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(GUARDS, IntType.NPC, "talk-to") { player, node ->
            if (!guard(player)) player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(SERVANTS, IntType.NPC, "talk-to") { player, node ->
            if (!servant(player, node.id)) player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(WITNESS, IntType.NPC, "talk-to") { player, _ ->
            if (stage(player) == TRIAL) talkWitness(player)
            return@on true
        }

        // The mansion
        on(WINDOWS, IntType.SCENERY, "break", "investigate") { player, _ ->
            if (!window(player, getUsedOption(player))) sendDialogue(player, "You need the guards' permission to do that.")
            return@on true
        }
        on(intArrayOf(FORM, NOTE), IntType.GROUNDITEM, "take") { player, node ->
            val form = node.id == FORM
            val have = inInventory(player, node.id) || inBank(player, node.id) || getVarbit(player, if (form) KR.VB_FORM else KR.VB_NOTE) == 1
            when {
                stage(player) != INVESTIGATE -> sendMessage(player, "You have no reason to take that.")
                have -> box(player, if (form) "$C/Trying to take another form" else "$C/Trying to take a second scrap paper")
                else -> core.game.global.action.PickupHandler.take(player, node as GroundItem)
            }
            return@on true
        }
        on(BOOKCASE, IntType.SCENERY, "search") { player, _ ->
            val have = inInventory(player, HELM) || inBank(player, HELM) || getVarbit(player, KR.VB_HELM) == 1
            if (stage(player) != INVESTIGATE || have) play(player, "$C/Searching the bookcase after finding the helmet", GOSSIP)
            else if (freeSlots(player) < 1) sendMessage(player, "You don't have enough inventory space.")
            else { addItem(player, HELM); play(player, "$C/Searching the bookcase", GOSSIP) }
            return@on true
        }
        on(NOTE, IntType.ITEM, "read") { player, _ ->
            sendDialogueLines(player, "The scrap is torn from a larger letter. All that can be read is:", "'...we shall all meet at Camel...'")
            return@on true
        }
        on(FORM, IntType.ITEM, "read") { player, _ ->
            sendDialogueLines(player, "A change of address form. Every part of it is filled in for the", "Sinclair family, except the new address, which is blank.")
            return@on true
        }

        // The courthouse
        on(CELL_ANNA, IntType.NPC, "talk-to") { player, _ ->
            val section = when (val stage = stage(player)) {
                SEE_ANNA -> "$E/Talking to Anna"
                TRIAL -> if (inInventory(player, THREAD)) "$E/Talking to Anna after agreeing to help her" else "$E/Claiming another criminal's thread"
                ACQUITTED -> "$H/Talking to Anna in her cell"
                STATUE -> "$H/Talking to Anna again"
                else -> { sendMessage(player, if (stage < SEE_ANNA) "She doesn't seem interested in talking to you." else "She has nothing more to say."); null }
            }
            if (section != null) play(player, section, 6178)
            return@on true
        }
        on(COURT_GUARDS, IntType.NPC, "talk-to") { player, node ->
            if (content.activity.courtcases.CourtListeners.kr(player, "guard", node as NPC)) return@on true // Court Cases, once the quest is done
            play(player, if (node.id == 6183) "$E/Talking to guard 1 at the courthouse" else "$E/Talking to guard 2 at the courthouse", node.id)
            return@on true
        }
        on(COURT_STAIRS, IntType.SCENERY, "climb-down") { player, _ ->
            if (content.activity.courtcases.CourtListeners.kr(player, "stairs")) return@on true
            when (val stage = stage(player)) {
                TRIAL -> play(player, "$G/Climbing down the stairs", JUDGE_HEAD)
                else -> if (stage in ACQUITTED until COMPLETE) teleport(player, Location.create(1819, 4260, 0)) else sendMessage(player, "Court is not in session.")
            }
            return@on true
        }
        on(JUDGE, IntType.SCENERY, "talk-to") { player, _ ->
            if (content.activity.courtcases.CourtListeners.kr(player, "judge")) return@on true
            if (stage(player) == TRIAL && proven(player)) play(player, VERDICT, JUDGE_HEAD) // walked off before he gave it
            else if (stage(player) == TRIAL) play(player, SESSION, JUDGE_HEAD, from = "Who would you like to call as a witness?", until = "Choose your witness:")
            else play(player, "$G/Talking to Judge after the case is over", JUDGE_HEAD)
            return@on true
        }
        on(PROSECUTOR, IntType.NPC, "talk-to") { player, _ ->
            if (content.activity.courtcases.CourtListeners.kr(player, "prosecutor")) return@on true
            if (stage(player) == TRIAL) play(player, SESSION, PROSECUTOR, from = "Members of the jury", until = "Thank you, prosecutor.")
            else play(player, "$G/Talking to Prosecutor after the case is over", PROSECUTOR)
            return@on true
        }
        on(COURT_ANNA, IntType.NPC, "talk-to") { player, _ ->
            if (stage(player) >= ACQUITTED) play(player, "$G/Talking to Anna after winning the case", 6178)
            else sendMessage(player, "The defendant may not speak during the trial.")
            return@on true
        }
        on(COURT_GATE, IntType.SCENERY, "exit") { player, _ ->
            if (content.activity.courtcases.CourtListeners.kr(player, "gate")) return@on true
            if (stage(player) == TRIAL) { resetTrial(player); sendMessage(player, "You call a recess. The trial will start over when you return.") }
            teleport(player, COURTHOUSE)
            return@on true
        }

        // The statue behind Camelot
        on(STATUE_OBJECT, IntType.SCENERY, "search") { player, _ ->
            val stage = stage(player)
            when {
                stage < STATUE -> sendMessage(player, "You search the statue but find nothing of interest.")
                stage == STATUE -> StatueCutscene(player).start()
                else -> { sendMessage(player, "You pull the statue's arm and drop into the dark."); jail(player) }
            }
            return@on true
        }

        // The jail
        on(JAIL_MERLIN, IntType.NPC, "talk-to") { player, _ ->
            when (stage(player)) {
                JAILED -> play(player, MERLIN_TALK, 249)
                PLAN -> play(player, "$I/Talking to Merlin again", 249)
            }
            return@on true
        }
        on(CELL_KNIGHT_OBJECTS.keys.toIntArray(), IntType.SCENERY, "talk-to") { player, node ->
            cellKnight(player, CELL_KNIGHT_OBJECTS[node.id]!!)
            return@on true
        }
        on(CELL_KNIGHT_NPCS.keys.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            cellKnight(player, CELL_KNIGHT_NPCS[node.id]!!)
            return@on true
        }
        on(BATTLE_KNIGHTS.keys.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            val name = BATTLE_KNIGHTS[node.id]!!
            val section = "$J/Talking to knights/$name"
            if (Transcript.sections.containsKey(section)) play(player, section, speaker(name)) else sendMessage(player, "$name is too busy fighting to talk.")
            return@on true
        }
        on(VENT, IntType.SCENERY, "reach") { player, _ ->
            val stage = stage(player)
            when {
                stage < PLAN -> play(player, "$I/Trying to open the cell door", 249)
                stage == PLAN -> play(player, "$I/Talking to the knights after talking to Merlin/Reaching for the vent", 249)
                else -> play(player, "$I/Venting out after rescuing Merlin", 249)
            }
            return@on true
        }
        on(CELL_DOOR, IntType.SCENERY, "open") { player, node ->
            cellDoor(player, node as Scenery)
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(HAIR_CLIP, LOCKPICK), CELL_DOOR) { player, _, with ->
            cellDoor(player, with as Scenery)
            return@onUseWith true
        }
        on(JAIL_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, KEEP_GROUND)
            return@on true
        }
        on(KEEP_LADDER, IntType.SCENERY, "climb-down") { player, node ->
            if (inKeepCopy(node.location)) box(player, "$J/Attempting to go down the ladder") else sendMessage(player, "The trapdoor is bolted from below.")
            return@on true
        }

        // Keep Le Faye
        on(GRAIL_TABLE, IntType.SCENERY, "search") { player, node ->
            if (inKeepCopy(node.location)) searchTable(player) else sendMessage(player, "You find nothing of interest.")
            return@on true
        }
        on(KEEP_EAST_DOORS, IntType.SCENERY, "open") { player, node ->
            if (inKeepCopy(node.location)) teleport(player, KEEP_EAST_OUTSIDE) else handleAutowalkDoor(player, node as Scenery)
            return@on true
        }

        // Wizard Cromperty (844 in Ardougne, 2328) is routed here by One Small Favour's listener

        // Under the Black Knights' Fortress
        on(FORTRESS_LADDER, IntType.SCENERY, "climb-down") { player, _ ->
            val stage = stage(player)
            when {
                stage == DISGUISED -> play(player, "$L/Trying to climb down ladder after rescuing Arthur", GOSSIP)
                stage < SCROLL -> sendMessage(player, "You have no reason to go down there.")
                else -> teleport(player, BASEMENT)
            }
            return@on true
        }
        on(BASEMENT_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, FORTRESS_ROOM)
            return@on true
        }
        on(ARTHUR_STATUE, IntType.SCENERY, "free") { player, _ ->
            freeArthur(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(SCROLL_ITEM, HOLY_GRAIL, *GRANITE), *ARTHUR_STATUE) { player, _, _ ->
            freeArthur(player)
            return@onUseWith true
        }
        on(BASEMENT_ARTHUR, IntType.NPC, "talk-to") { player, node ->
            arthur(player, node as NPC)
            return@on true
        }
    }

    override fun defineDestinationOverrides() {
        // the witness box and the judge's bench are walled in: speak from the floor of the court
        setDest(IntType.NPC, intArrayOf(WITNESS), "talk-to") { _, _ -> Location.create(1819, 4271, 0) }
        // Anna walks about behind the bars of her cell: she is spoken to from in front of them
        setDest(IntType.NPC, CELL_ANNA, "talk-to") { _, _ -> Location.create(2737, 3467, 0) }
        setDest(IntType.SCENERY, intArrayOf(JUDGE), "talk-to") { _, _ -> Location.create(1819, 4273, 0) }
    }
}

/** The judge's list of witnesses, two pages as in court. */
class JudgeMenu : DialogueFile() {
    private val pages = arrayOf(arrayOf("Handyman", "Dog handler", "Butler", "Next page"), arrayOf("Cook", "Maid", "Gardener", "Previous page"))
    private val witness = mapOf("Handyman" to 1, "Dog handler" to 2, "Butler" to 3, "Cook" to 4, "Maid" to 5, "Gardener" to 6)
    private var page = 0

    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { options(*pages[page], title = "Choose your witness:"); stage = 1 }
            1 -> {
                val pick = pages[page].getOrNull(buttonID - 1) ?: return end()
                when (pick) {
                    "Next page" -> { page = 1; options(*pages[page], title = "Choose your witness:") }
                    "Previous page" -> { page = 0; options(*pages[page], title = "Choose your witness:") }
                    else -> {
                        setVarbit(player!!, KingsRansom.VB_WITNESS, witness[pick]!!)
                        playerl(core.game.dialogue.FacialExpression.NEUTRAL, "The defence calls the Sinclairs' ${pick.lowercase()}.")
                        stage = 2
                    }
                }
            }
            else -> end()
        }
    }
}

/** The lock and the Grail table. */
class KingsRansomInterfaces : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(KingsRansomListeners.LOCK) { player, _, _, buttonID, _, _ ->
            KingsRansomListeners.lockButton(player, buttonID)
            return@on true
        }
        on(KingsRansomListeners.TABLE) { player, _, _, buttonID, _, _ ->
            KingsRansomListeners.tableButton(player, buttonID)
            return@on true
        }
    }
}

/**
 * The trap at the statue: Anna and David Sinclair, then Morgan Le Faye, who knocks the player out. The lines are the
 * transcript's, in order; the player wakes in the cell.
 */
class StatueCutscene(player: Player) : Cutscene(player) {
    private val script = (Transcript.sections["(In)justice has prevailed/Searching the statue near Camelot castle"] ?: emptyList()).filter { it.kind == 'L' || it.kind == 'Q' }.drop(1)

    override fun setup() {
        setExit(KingsRansomListeners.CELL)
        loadRegion(11062)
        addNPC(6178, 28, 49, Direction.NORTH)
        addNPC(KingsRansomListeners.DAVID, 29, 49, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, 29, 51)
                player.faceLocation(player.location.transform(0, -2, 0))
                moveCamera(33, 46, 500)
                rotateCamera(29, 50, 200)
                fadeFromBlack()
                timedUpdate(4)
            }
            else -> {
                val item = script.getOrNull(stage - 2)
                when {
                    item == null -> end { KingsRansom.setStage(player, JAILED) }
                    item.kind == 'Q' && item.b.contains("appears") -> {
                        addNPC(KingsRansomListeners.MORGAN, 31, 51, Direction.WEST)
                        getNPC(KingsRansomListeners.MORGAN)?.let { core.api.sendGraphics(86, it.location) }
                        timedUpdate(3)
                    }
                    item.kind == 'Q' -> {
                        dialogueClose()
                        getNPC(KingsRansomListeners.MORGAN)?.let { move(it, 30, 51); it.animate(Animation(429)) }
                        player.animate(Animation(836), 3)
                        timedUpdate(6)
                    }
                    item.a == "Player" -> playerDialogueUpdate(Transcript.expression(item.b), item.b)
                    else -> dialogueUpdate(KingsRansomListeners.speaker(item.a), Transcript.expression(item.b), item.b)
                }
            }
        }
    }
}
