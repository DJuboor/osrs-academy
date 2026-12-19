package content.minigame.duel

import core.api.*
import core.game.component.Component
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import platform.agent.ToolError
import platform.live.Ladder
import platform.live.Tournaments

/**
 * The Duel Tournament lobby under the Duel Arena, as the 2009 game built it (region 12879): the ladder down in the
 * arena hospital's south room (the Tournament entrance, 3366,3268) and up again (the Tournament exit, 3232,5091); the
 * five registrars, each in front of their board of Upcoming tournament rules (interface 636); the Tournament scoreboard;
 * the bank chests; its overlay ([OVERLAY]); and the Head Registrar outside the hospital's east side, by its bank chests. platform.live.Tournaments
 * holds the rules: who registers where, the brackets, the pot.
 */
class Tournament : InteractionListener {
    companion object {
        const val ENTRANCE = 27669
        const val EXIT = 27668
        /** the boards of Upcoming tournament rules, west to east: Registrar 1 to 5 */
        val BOARDS = intArrayOf(27680, 27681, 27682, 27683, 28095)
        const val SCOREBOARD = 27698
        /** The lobby's overlay (DuelArenaActivity opens it in the lobby, the arena's 638 above): Tourn. Rank, Registrar,
         *  Tourn. Value, Entry Fee and Time left, each label's value under it. */
        const val OVERLAY = 635
        private val O_VALUES = intArrayOf(38, 29, 34, 33, 31)
        private const val O_PANEL = 35
        private val O_UNFILLED = intArrayOf(13, 14)
        /** the entrant an overlay's rank is read for, kept from the lobby's entry (its lookup is the accounts' database) */
        private const val O_ENTRANT = "tournament:overlay-entrant"

        /** The overlay's values for [p], in [O_VALUES]' order: its tournament rank and the registrar it takes (its own
         *  bracket's once registered), that registrar's next tournament's value and fee, and the time to its start (the
         *  round, once running). */
        fun overlayLines(p: Player): List<String> {
            val mine = Tournaments.of(p.username)
            val id = mine?.entries?.get(platform.live.Live.key(p))?.entrant ?: p.getAttribute<String?>(O_ENTRANT, null) ?: ""
            val b = mine ?: Tournaments.next(Tournaments.registrar(Ladder.rankOf(Ladder.KITS, id)))
            val left = ((b.start - Tournaments.clock()) / 1000).coerceAtLeast(0)
            return listOf("${Ladder.rankOf(b.format.ladder, id)}", "${b.registrar}", "%,d".format(b.fee * b.format.size), "%,d".format(b.fee),
                if (b.state == "open") "%d:%02d".format(left / 60, left % 60) else "Round ${b.round}")
        }

        /** The lobby's overlay opened for [p] (DuelArenaActivity, on its entry to the lobby) and filled. */
        @JvmStatic fun openOverlay(p: Player) {
            p.interfaceManager.openOverlay(Component(OVERLAY))
            // the cache hides the boxed column (35); its Style and Options labels (13, 14) stay hidden: their icons are not filled
            setComponentVisibility(p, OVERLAY, O_PANEL, false)
            O_UNFILLED.forEach { setComponentVisibility(p, OVERLAY, it, true) }
            runCatching { Ladder.personOf(p.username) }.getOrNull()?.let { p.setAttribute(O_ENTRANT, it.id) } ?: p.removeAttribute(O_ENTRANT)
            overlay(p)
        }

        /** The overlay's values sent again (the tournaments' tick, every few ticks, for whoever stands in the lobby). */
        fun overlay(p: Player) = overlayLines(p).forEachIndexed { i, v -> setInterfaceText(p, v, OVERLAY, O_VALUES[i]) }
        val LOBBY_LANDING: Location = Location.create(3232, 5090, 0)
        val SURFACE_LANDING: Location = Location.create(3366, 3267, 0)
        /** the boards' x, west to east (the registrars stand in front of them, one tile south) */
        val BOARD_X = intArrayOf(3222, 3227, 3232, 3237, 3242)
        /** a person registering with this registrar seals a kit for its bring-your-own-kit tournament (RatedDuel) */
        const val REGISTERING = "tournament:registrar"

        /** Upcoming Tournament Rules (636): its title and its values, in the order of its labels. */
        const val RULES = 636
        private const val R_TITLE = 11
        private const val R_VALUES = 55

        /** Registrar [r]'s board: the next tournament's value, the rank it takes, the fee and its rules. */
        fun board(p: Player, r: Int) {
            val b = Tournaments.next(r)
            val rules = b.format.kit?.let { platform.rl.Duel.kit(it)?.arenaRules?.toSet() }.orEmpty()
            fun allowed(rule: DuelRule) = if (rule in rules) "No" else "Yes"
            // the values are the 2009 board's: short, in a column a hundred pixels wide (each round is kitted afresh: healed)
            val values = listOf(
                "%,d".format(b.fee * b.format.size),
                Tournaments.band(r),
                "%,d".format(b.fee),
                allowed(DuelRule.NO_DRINKS), allowed(DuelRule.NO_FOOD), allowed(DuelRule.NO_PRAYER), allowed(DuelRule.NO_SPECIAL_ATTACKS),
                if (DuelRule.OBSTACLES in rules) "Yes" else "No",
                allowed(DuelRule.NO_RANGE), allowed(DuelRule.NO_MELEE), allowed(DuelRule.NO_MAGIC),
                "Yes", "No",
                if (DuelRule.ENABLE_SUMMONING in rules) "Yes" else "No")
            p.interfaceManager.open(Component(RULES))
            setInterfaceText(p, "Upcoming Tournament Rules: Registrar $r", RULES, R_TITLE)
            values.forEachIndexed { i, v -> setInterfaceText(p, v, RULES, R_VALUES + i) }
            sendMessage(p, "Registrar $r's next tournament starts in ${mins(b.start)}: ${b.format.about()}, ${b.entries.size} of ${b.format.size} registered.")
        }

        private fun mins(at: Long): String = ((at - Tournaments.clock()) / 1000).coerceAtLeast(0).let { s -> if (s < 60) "${s}s" else "${s / 60} min" }

        /** The Tournament scoreboard: each registrar's next tournament, those running and the latest results (632's lines). */
        @Suppress("UNCHECKED_CAST")
        fun scoreboard(p: Player) {
            val v = Tournaments.view()
            val lines = ArrayList<String>()
            lines += "Next tournaments:"
            for (b in v["schedule"] as List<Map<String, Any?>>) lines += "Registrar ${b["registrar"]} (${b["band"]}): in ${mins(b["starts_at"] as Long)}, ${b["about"]}, ${b["registered"]}/${b["size"]}"
            val running = v["running"] as List<Map<String, Any?>>
            if (running.isNotEmpty()) { lines += ""; lines += "Running:" }
            for (b in running) lines += "Registrar ${b["registrar"]}: round ${b["round"]} of ${b["about"]}"
            lines += ""; lines += "Latest winners:"
            for (b in v["recent"] as List<Map<String, Any?>>) {
                val placed = b["placed"] as? List<String> ?: continue
                lines += "Registrar ${b["registrar"]}: ${placed.getOrNull(0)} beat ${placed.getOrNull(1) ?: "nobody"} (${b["about"]})"
            }
            p.lock(2)
            p.interfaceManager.open(Component(632))
            setInterfaceText(p, "Tournament Scoreboard", 632, 14)
            setInterfaceText(p, "Duel Tournaments under the Duel Arena", 632, 13)
            for (i in 16 until 65) setInterfaceText(p, lines.getOrElse(i - 16) { "" }, 632, i - 1)
        }

        /** A registrar's talk: their band and next tournament, then register, withdraw or look at the rules. */
        fun registrar(p: Player, r: Int) {
            val npc = Tournaments.REGISTRARS[r - 1]
            val b = Tournaments.next(r)
            val rank = Ladder.rankOf(b.format.ladder, Ladder.personOf(p.username)?.id ?: "")
            val mine = Tournaments.of(p.username)
            sendNPCDialogue(p, npc, "I register duellists with a tournament rank of ${Tournaments.band(r)}. My next tournament: ${b.format.about()}, " +
                "${b.format.size} seats, ${"%,d".format(b.fee)} coins to enter, in ${mins(b.start)}.")
            addDialogueAction(p) { pl, _ ->
                val opts = listOf(
                    if (mine != null && mine.registrar == r && mine.state == "open") "Withdraw, and take my fee back." else "Register me.",
                    "Show me the rules.", "What is my rank?", "Nothing, thanks.")
                sendDialogueOptions(pl, "Registrar $r", *opts.toTypedArray())
                addDialogueAction(pl) { p2, button ->
                    when (button) {
                        2 -> if (mine != null && mine.registrar == r && mine.state == "open") withdraw(p2, npc) else register(p2, r, npc)
                        3 -> board(p2, r)
                        4 -> sendNPCDialogue(p2, npc, "Your tournament rank on ${b.format.ladder} is $rank: that's Registrar ${Tournaments.registrar(rank)}'s band." +
                            (Ladder.personOf(p2.username)?.let { e -> Ladder.milestone(b.format.ladder, e.id)?.let { m -> " A loss won't take you below $m." } } ?: ""))
                        else -> p2.dialogueInterpreter.close()
                    }
                }
            }
        }

        private fun withdraw(p: Player, npc: Int) {
            try { val fee = Tournaments.withdraw(p); sendNPCDialogue(p, npc, "You're off the list: here are your ${"%,d".format(fee)} coins.") }
            catch (e: ToolError) { sendNPCDialogue(p, npc, e.message ?: "I can't do that.") }
        }

        private fun register(p: Player, r: Int, npc: Int) {
            val b = Tournaments.next(r)
            if (b.format.kit == null) {
                // a bring-your-own-kit tournament: the person builds and seals a kit, and the seal registers them
                val rank = Ladder.rankOf(b.format.ladder, Ladder.personOf(p.username)?.id ?: "")
                if (Tournaments.registrar(rank) != r) return sendNPCDialogue(p, npc, "Your rank on ${Ladder.bracketName(b.format.ladder)} is $rank: Registrar ${Tournaments.registrar(rank)} is yours.")
                p.setAttribute(REGISTERING, r)
                RatedDuel.build(p, b.format.ladder)
                sendMessage(p, "Build your kit for ${Ladder.bracketName(b.format.ladder)}, then seal it from the worn tab's Items Kept on Death: the seal registers you.")
                return
            }
            try {
                Tournaments.register(p, Ladder.person(p.username), r)
                sendNPCDialogue(p, npc, "You're registered: ${"%,d".format(b.fee)} coins in the pot. Stay in the world when it starts in ${mins(b.start)}; " +
                    "each round fetches you to the arena, in the tournament's kit.")
            } catch (e: ToolError) { sendNPCDialogue(p, npc, e.message?.replaceFirstChar { it.uppercase() } ?: "I can't register you.") }
        }

        /** The Head Registrar: the rules, and where the player stands. */
        fun head(p: Player) {
            sendNPCDialogue(p, Tournaments.HEAD, "Welcome to the Duel Tournaments. Below this building, my five registrars hold a tournament every " +
                "${Tournaments.PERIOD_MS / 60_000} minutes, each for its own band of tournament rank.")
            addDialogueAction(p) { pl, _ ->
                sendDialogueOptions(pl, "Head Registrar", "How do ranks work?", "What do I win?", "Who fills empty seats?", "Where do I stand?", "Goodbye.")
                addDialogueAction(pl) { p2, button ->
                    when (button) {
                        2 -> sendNPCDialogue(p2, Tournaments.HEAD, "Everyone starts at ${Ladder.rank(null)}. Win and it rises, lose and it falls; " +
                            "each time it passes a multiple of ${Ladder.MILESTONE} you keep that milestone, and a loss never takes you below it.")
                        3 -> sendNPCDialogue(p2, Tournaments.HEAD, "Every fee goes into the pot. The winner takes ${Tournaments.FIRST}% of it, " +
                            "the runner-up ${100 - Tournaments.FIRST}%; it's paid into your backpack.")
                        4 -> sendNPCDialogue(p2, Tournaments.HEAD, "The arena's champions, the best duellists of each kit, and the League's Bench bots fill a " +
                            "tournament's empty seats, the best rated first, and our own duellists after them; they pay nothing and win nothing. " +
                            "When nobody enters, they fight it out alone if they fill half the seats.")
                        5 -> {
                            val e = Ladder.personOf(p2.username)
                            val ranks = listOf(Ladder.KITS).map { l -> l to Ladder.rankOf(l, e?.id ?: "") }
                            sendNPCDialogue(p2, Tournaments.HEAD, ranks.joinToString(" ") { (l, r) -> "On $l your rank is $r: Registrar ${Tournaments.registrar(r)}." } +
                                (Tournaments.owing(p2.username).takeIf { it > 0 }?.let { " You're owed ${"%,d".format(it)} coins: make room and it's yours." } ?: ""))
                            Tournaments.pay(p2)
                        }
                        else -> p2.dialogueInterpreter.close()
                    }
                }
            }
        }
    }

    override fun defineListeners() {
        on(ENTRANCE, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, Animation(827), LOBBY_LANDING)
            true
        }
        on(EXIT, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), SURFACE_LANDING)
            true
        }
        for ((i, id) in BOARDS.withIndex()) on(id, IntType.SCENERY, "view") { player, _ -> board(player, i + 1); true }
        on(SCOREBOARD, IntType.SCENERY, "view") { player, _ -> scoreboard(player); true }
        for ((i, id) in Tournaments.REGISTRARS.withIndex()) on(id, IntType.NPC, "talk-to") { player, _ -> registrar(player, i + 1); true }
        on(Tournaments.HEAD, IntType.NPC, "talk-to") { player, _ -> head(player); true }
    }
}
