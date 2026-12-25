package content.activity.courtcases

import content.quest.kingsransom.KingsRansom
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.tools.RandomFunction

/**
 * Court Cases at the Seers' Village courthouse, open once King's Ransom is done: the clerk and her filing cabinet, the
 * papers, the crime scene orb and magnifying glass, the reward boxes, and the courtroom King's Ransom built, which this
 * takes over once that quest is complete (its stairs, judge, counsel, gate and guards ask [kr] first).
 */
class CourtListeners : InteractionListener, LoginListener, LogoutListener {
    override fun login(player: Player) {
        // a trial is not kept over a logout: whoever comes back in the courtroom is back at the courthouse, to start it again
        if (CourtCases.unlocked(player) && CourtTalk.inCourt(player) && CourtTalk.trial(player) == null) player.location = CourtTalk.COURTHOUSE
        CourtPeople.refresh(player)
    }
    override fun logout(player: Player) = CourtPeople.clear(player)

    override fun defineListeners() {
        on(CourtCases.CLERK, IntType.NPC, "talk-to") { player, node ->
            if (!CourtCases.unlocked(player)) { sendNPCDialogue(player, node.id, "The court is closed to the public until the King's business is settled."); return@on true }
            CourtTalk.play(player, CourtTalk.CLERK, node.id)
            true
        }
        on(CABINET, IntType.SCENERY, "open") { player, node ->
            animate(player, 832)
            replaceScenery(node as Scenery, CABINET_OPEN, 100)
            true
        }
        on(CABINET_OPEN, IntType.SCENERY, "close") { player, node ->
            replaceScenery(node as Scenery, CABINET, -1)
            true
        }
        on(CABINET_OPEN, IntType.SCENERY, "search") { player, _ ->
            val case = CourtCases.active(player)
            val key = case?.let { c -> cabinet(c) } ?: CourtTalk.CABINET
            CourtTalk.play(player, key, CourtCases.CLERK)
            true
        }

        on(intArrayOf(CourtCases.SUMMONS, CourtCases.REPORT_1, CourtCases.REPORT_2, CourtCases.REPORT_3), IntType.ITEM, "read") { player, node ->
            CourtDocuments.read(player, node.id)
            true
        }
        on(CourtCases.ORB, IntType.ITEM, "view") { player, _ ->
            val case = CourtCases.active(player)
            if (case == null || !case.orb) { sendMessage(player, "The orb is cloudy: there is no crime scene in it for you."); return@on true }
            if (CrimeScenes.inScene(player)) { sendMessage(player, "You are already viewing the crime scene."); return@on true }
            if (player.familiarManager.hasFamiliar()) { sendMessage(player, "Your familiar would disturb the crime scene."); return@on true }
            CourtTalk.section(case, "View Crime scene viewing orb")?.let { CourtTalk.play(player, it, CourtCases.CLERK) } ?: CrimeScenes.enter(player)
            true
        }
        on(CourtCases.ORB, IntType.ITEM, "end-viewing") { player, _ ->
            val case = CourtCases.current(player)
            if (case == null || !CrimeScenes.inScene(player)) { sendMessage(player, "You are not viewing a crime scene."); return@on true }
            CourtTalk.section(case, "End-viewing Crime scene viewing orb")?.let { CourtTalk.play(player, it, CourtCases.CLERK) } ?: CrimeScenes.leave(player)
            true
        }
        on(CrimeScenes.BAT, IntType.ITEM, "get-reading") { player, _ -> CrimeScenes.bat(player); true }
        onUseWithWildcard(IntType.SCENERY, { used, _ -> used == CourtCases.GLASS }) { player, _, with -> glass(player, with) }
        onUseWithWildcard(IntType.NPC, { used, _ -> used == CourtCases.GLASS }) { player, _, with -> glass(player, with) }
        on(SCENE_OPS, IntType.SCENERY, "investigate", "inspect") { player, node ->
            if (!CrimeScenes.operate(player, node, "investigate")) sendMessage(player, "Nothing interesting happens.")
            true
        }

        on(CourtCases.MYSTERY_BOX, IntType.ITEM, "open") { player, node ->
            val reward = mysteryBox(player)
            if (removeItem(player, node.asItem())) {
                addItemOrDrop(player, reward.id, reward.amount)
                platform.market.CoinFlow.loot(player, "activities", listOf(Item(reward.id, reward.amount)))
                sendMessage(player, "Inside the box you find skilling resources! ${if (RandomFunction.random(2) == 0) "Awesome!" else "Excellent!"}")
            }
            true
        }
    }

    private fun glass(player: Player, with: core.game.node.Node): Boolean {
        if (CrimeScenes.glass(player, with)) return true
        sendMessage(player, "Nothing interesting happens.")
        return true
    }

    companion object {
        const val CABINET = 45178
        const val CABINET_OPEN = 45179
        val SCENE_OPS = (45140..45144).toList().toIntArray() + intArrayOf(45149, 45150, 45151, 45152, 45153, 45154, 45155)

        /**
         * The mystery box's skilling resources (the wiki's table without the salvage and stone spirits added after 2010):
         * a tier by total level, one drawn from it. The wiki gives no tiers; these are ours, the dearer resources higher.
         */
        private val TIERS: List<Pair<Int, List<Item>>> = listOf(
            0 to listOf(Item(995, 2500), Item(561, 20), Item(5323, 5), Item(7937, 30), Item(1442), Item(1444), Item(1619), Item(563, 20)),
            500 to listOf(Item(8779, 10), Item(378, 60), Item(1518, 100), Item(1754, 16), Item(3050, 8), Item(214, 8), Item(1620, 6), Item(8781, 30)),
            1000 to listOf(Item(8783, 30), Item(384, 30), Item(1516, 60), Item(1748, 16), Item(2486, 8), Item(218, 8), Item(216, 8), Item(1618, 6)),
            1500 to listOf(Item(1514, 60), Item(7945, 60), Item(1392, 10), Item(1632, 4), Item(220, 8), Item(8783, 30), Item(1516, 100)),
        )

        fun mysteryBox(player: Player): Item {
            val total = player.skills.totalLevel
            val tier = TIERS.last { total >= it.first }.second
            val pick = tier.random()
            return if (pick.id == 995) Item(995, RandomFunction.random(1, 5001)) else pick
        }

        /**
         * King's Ransom's courtroom handlers ask this first: once the quest is done, Court Cases has the stairs, the judge,
         * the counsel's desk, the gate and the guards. True when it took the action.
         */
        /** A case's own cabinet section (Ernest's transcript calls it the filing cabinet). */
        fun cabinet(case: CourtCase): String? = CourtTalk.section(case, "Searching the File cabinet")
            ?: CourtTalk.book.keys.firstOrNull { it.startsWith("${case.slug}:") && it.endsWith("/Searching the filing cabinet") }

        @JvmStatic fun kr(player: Player, what: String, npc: NPC? = null): Boolean {
            if (KingsRansom.stage(player) < KingsRansom.COMPLETE) return false
            val trial = CourtTalk.trial(player)
            when (what) {
                "stairs" -> {
                    val days = CourtCases.daysLeft(player)
                    if (days > 0 && CourtCases.active(player) != null) sendMessage(player, "The court will hear your next case in $days day${if (days == 1) "" else "s"}: a second-batch case only a fortnight after the last.")
                    else CourtTalk.play(player, CourtTalk.ENTER, CourtCases.CLERK)
                }
                "judge" -> if (trial != null) CourtTalk.judge(player) else return false
                "prosecutor" -> if (trial != null) CourtTalk.counsel(player) else return false
                "gate" -> if (trial != null || CourtTalk.inCourt(player)) CourtTalk.leaveCourt(player) else return false
                "guard" -> CourtTalk.play(player, if (npc?.id == CourtCases.GUARD_1) CourtTalk.GUARD_1 else CourtTalk.GUARD_2, npc?.id ?: CourtCases.GUARD_1)
                else -> return false
            }
            return true
        }
    }
}
