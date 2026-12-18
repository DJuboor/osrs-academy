package content.diary

import content.data.Quests
import core.api.hasRequirement
import core.api.isQuestComplete
import core.api.sendString
import core.game.component.Component
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.AchievementDiary
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import content.minigame.dungeoneering.DaemonheimTasks
import content.system.CollectionLog
import content.system.CollectionLogInterface
import platform.scaling.Telemetry
import org.rs09.consts.Components

/**
 * OSRS's Achievement Diary windows, drawn by the client (the client's AcademyDiary) from texts the world sends:
 *  - the quest tab's other two pages (530's 259), under OSRS's three tabs (Character Summary, Quest List, Achievement
 *    Diaries): the Character Summary (levels, experience, quests, diary tasks, collection log slots and time played;
 *    its Collections Logged box opens the collection log) and the diary list, one row per area and one for the
 *    Daemonheim Tasks, its name coloured by progress (red not started, yellow started, green done), its done/total
 *    count and a bar per tier;
 *  - the journal, on the journal scroll (275) as 2009's and OSRS's is: the area's name, then each tier's heading with
 *    its count, its tasks, a paragraph each (done ones struck through, open ones followed by what they need in
 *    brackets, met parts struck through and unmet ones red, as RuneLite's Diary Requirements shows them), and the
 *    tier's reward with who hands it out. The world sends whole paragraphs, one to a line of the scroll, and how many
 *    ([WRAP]); the client, which has the font, wraps them to the scroll's width and sets its length.
 * The client only lays the tab's texts out; every rule (what's done, what's met, what's claimable) is decided here.
 */
object DiaryJournal {
    const val TAB = Components.AREA_TASK_259
    const val JOURNAL = Components.QUESTJOURNAL_SCROLL_275

    // 259: components the client adds after 530's own (the client's AcademyDiary.TAB_*)
    const val TAB_BACK = 40
    const val TAB_AREA = 41 // 41..46: an area's row, "Open"
    const val TAB_SUMMARY = 47 // the Character Summary tab
    const val TAB_DIARIES = 48 // the Achievement Diaries tab
    const val TAB_COLLECTIONS = 49 // the summary's Collections Logged box
    const val TAB_DATA = 50 // 50..55: an area's row text
    const val SUMMARY_DATA = 56 // the summary's figures
    const val PAGE = 57 // which page shows: "summary" or "diaries"
    const val BOX_QUESTS = 58 // the summary's Quests Completed box: to the quest list
    const val BOX_DIARIES = 59 // the summary's Achievements Completed box: to the diary list
    const val TAB_DAEMONHEIM = 60 // the Daemonheim Tasks' row, "Open", last in the list
    const val TAB_DAEMONHEIM_DATA = 61 // its row text

    /** 274: the Character Summary tab the client adds to the quest list (its Achievement Diaries tab is 530's own button 3). */
    const val QUEST_SUMMARY = 167

    // 275: its title and its lines (11..310, each one line of text 404 px wide; as 2009's diaries, from the second)
    const val TITLE = 2
    const val LINE = 12
    const val LINES = 299
    /**
     * The component the client adds after 275's own (the client's AcademyDiary.J_WRAP): how many of the lines from [LINE]
     * hold a paragraph for it to wrap. A paragraph is its kind, "|" and its text: "h" a heading (centred, bold), "c"
     * centred, "t" a task (from the left, a gap above it), "l" from the left under the one before; an empty one is a
     * blank line.
     */
    const val WRAP = 311

    /** The areas in the list's order: OSRS lists its diaries alphabetically. The Daemonheim Tasks ([DaemonheimTasks]) follow them, as
     *  2013's Tasks listed them beside the area diaries. */
    val AREAS = listOf(DiaryType.FALADOR, DiaryType.FREMENNIK, DiaryType.KARAMJA, DiaryType.LUMBRIDGE, DiaryType.SEERS_VILLAGE, DiaryType.VARROCK)

    private const val OPEN = "academy:diary-journal"
    // on the scroll: a heading's colour for not started, started and done, in the journal's own dark red, blue and the
    // green of a claimed reward (the list's yellow and light green are for its dark tab, and fade on the parchment);
    // RuneLite's for a requirement
    private val STATUS = arrayOf("<col=8A0808>", "<col=000080>", "<col=006000>")
    fun status(done: Int, total: Int) = STATUS[if (done == total) 2 else if (done > 0) 1 else 0]
    private const val BLUE = "<col=000080>"
    private const val UNMET = "<col=800000>"
    private const val BRACKET = "<col=ffffff>"
    private const val SUMMARY = "academy:quest-tab-summary"

    fun title(type: DiaryType) = if (type == DiaryType.LUMBRIDGE) "Lumbridge & Draynor" else type.getName()

    /** The quest tab's diary page, or its Character Summary, filled in. */
    @JvmOverloads fun openTab(player: Player, summary: Boolean = false) {
        if (player.interfaceManager.tabs.getOrNull(2)?.id != TAB) player.interfaceManager.openTab(2, Component(TAB))
        if (summary) player.setAttribute(SUMMARY, true) else player.removeAttribute(SUMMARY)
        refreshTab(player)
    }

    fun refreshTab(player: Player) {
        val summary = player.getAttribute(SUMMARY, false)
        sendString(player, if (summary) "summary" else "diaries", TAB, PAGE)
        AREAS.forEachIndexed { i, type -> sendString(player, tabRow(player, type), TAB, TAB_DATA + i) }
        sendString(player, DaemonheimTasks.tabRow(player), TAB, TAB_DAEMONHEIM_DATA)
        if (summary) sendString(player, summary(player), TAB, SUMMARY_DATA)
    }

    /**
     * The Character Summary's figures: "name|combat level|total level|total xp|quests done|quests|diary tasks done|
     * diary tasks|collection log slots filled|slots|seconds played".
     */
    fun summary(player: Player): String {
        val quests = QuestRepository.getQuests().values
        val tasks = AREAS.sumOf { type -> type.achievements.indices.sumOf { type.getAchievements(it).size } } + DaemonheimTasks.Task.values().size
        val tasksDone = AREAS.sumOf { type -> val diary = player.achievementDiaryManager.getDiary(type); type.achievements.indices.sumOf { done(diary, it) } } +
            DaemonheimTasks.done(player).size
        val (logged, slots) = CollectionLog.total(player)
        return listOf(player.username, player.properties.currentCombatLevel, player.skills.totalLevel, player.skills.totalXp,
            quests.count { it.getStage(player) >= 100 }, quests.size, tasksDone, tasks, logged, slots, Telemetry.played(player)).joinToString("|")
    }

    /** One area's row: "name|state|done|total|done/total per tier", state 0 not started, 1 started, 2 complete. */
    fun tabRow(player: Player, type: DiaryType): String {
        val diary = player.achievementDiaryManager.getDiary(type)
        val tiers = type.achievements.indices.map { level -> done(diary, level) to type.getAchievements(level).size }
        val done = tiers.sumOf { it.first }
        val total = tiers.sumOf { it.second }
        val state = if (done == total) 2 else if (done > 0) 1 else 0
        return "${title(type)}|$state|$done|$total|" + tiers.joinToString("|") { "${it.first}/${it.second}" }
    }

    fun open(player: Player, type: DiaryType) {
        // the scroll opens before its texts go out: opening closes whatever is up, and the client drops a closed
        // interface's texts (an area opened over another's journal showed the cache's "qj1" placeholders)
        val scroll = player.interfaceManager.open(Component(JOURNAL)) ?: return
        scroll.setCloseEvent { p, _ ->
            p.removeAttribute(OPEN)
            true
        }
        player.setAttribute(OPEN, type)
        sendJournal(player, type)
    }

    /** Sends the journal's title and paragraphs, every other line blank, then how many paragraphs for the client to wrap. */
    fun sendJournal(player: Player, type: DiaryType) {
        sendString(player, "<col=8A0808>Achievement Diary - ${title(type)}", JOURNAL, TITLE)
        val lines = lines(player, type).take(LINES)
        sendString(player, "", JOURNAL, LINE - 1)
        for (i in 0 until LINES) sendString(player, lines.getOrElse(i) { "" }, JOURNAL, LINE + i)
        sendString(player, lines.size.toString(), JOURNAL, WRAP)
    }

    /** The journal's heading: OSRS's names for its diaries' task lists. */
    fun heading(type: DiaryType) = when (type) {
        DiaryType.FALADOR, DiaryType.KARAMJA -> "${title(type)} Area Tasks"
        else -> "${title(type)} Tasks"
    }

    /** A task's text as one paragraph: 2009's own line breaks and doubled spaces out. */
    fun plain(text: String) = text.replace("<br><br>", " ").split(" ").filter { it.isNotEmpty() }.joinToString(" ")

    /** The journal's paragraphs, top to bottom, one to each line of the scroll (see [WRAP] for their kinds). */
    fun lines(player: Player, type: DiaryType): List<String> {
        val diary = player.achievementDiaryManager.getDiary(type)
        val out = ArrayList<String>()
        val all = type.achievements.indices.sumOf { type.getAchievements(it).size }
        out += "h|" + status(type.achievements.indices.sumOf { done(diary, it) }, all) + heading(type)
        for (level in type.achievements.indices) {
            val tasks = type.getAchievements(level)
            val done = done(diary, level)
            out += ""
            out += "h|" + status(done, tasks.size) + "${type.levelNames[level]} ($done/${tasks.size})"
            tasks.forEachIndexed { i, task ->
                if (diary.isComplete(level, i)) {
                    out += "t|<str>${plain(task)}"
                    return@forEachIndexed
                }
                // what it needs, in brackets after the task
                val parts = DiaryTasks.needs(type, level, i).split(", ").filter { it.isNotEmpty() }
                val needs = parts.mapIndexed { k, part ->
                    val met = met(player, part)
                    (if (k == 0) "$BRACKET(" else "") + (if (met == true) "$BLUE<str>$part</str>" else if (met == false) "$UNMET$part" else "$BLUE$part") +
                        BRACKET + (if (k == parts.size - 1) ")" else ",")
                }
                out += "t|" + (listOf(plain(task)) + needs).joinToString(" ")
            }
            val rewards = type.getRewards(level).joinToString(", ") { it.name }
            out += "t|$BLUE" + "Reward: $rewards"
            DiaryTasks.perks(type, level).forEach { perk -> out += "l|$BLUE" + plain(perk) }
            val from = DiaryTasks.claimFrom(type, level)
            out += "l|" + when {
                diary.isLevelRewarded(level) -> "<col=006000>Claimed."
                AchievementDiary.hasCompletedLevel(player, type, level) -> "<col=8A0808>Claim it from $from."
                else -> BLUE + "Claim it from $from once every task above is done."
            }
        }
        return out
    }

    /** After a task or a claim: the list and, if it shows that area, the journal. */
    @JvmStatic fun refresh(player: Player, type: DiaryType) {
        if (player.isArtificial) return
        if (player.interfaceManager.tabs.getOrNull(2)?.id == TAB) refreshTab(player)
        if (player.getAttribute<DiaryType?>(OPEN, null) == type && player.interfaceManager.opened?.id == JOURNAL) sendJournal(player, type)
    }

    private fun done(diary: AchievementDiary, level: Int) = diary.type.getAchievements(level).indices.count { diary.isComplete(level, it) }

    /** Whether the player meets one requirement ("40 Mining", "50 quest points", "100 combat", a quest), or null if unknown. */
    fun met(player: Player, part: String): Boolean? {
        val m = Regex("^(\\d+) (.+)$").find(part)
        if (m != null) {
            val n = m.groupValues[1].toInt()
            val what = m.groupValues[2]
            return when (what.lowercase()) {
                "quest points" -> player.questRepository.points >= n
                "combat" -> player.properties.currentCombatLevel >= n
                else -> {
                    val skill = Skills.SKILL_NAME.indexOfFirst { it.equals(what, true) }
                    if (skill < 0) null else player.skills.getStaticLevel(skill) >= n
                }
            }
        }
        val quest = Quests.values().firstOrNull { it.questName.equals(part, true) } ?: return null
        return if (isQuestComplete(player, quest)) true else hasRequirement(player, quest, false) && player.questRepository.getQuest(quest) == null
    }

    fun click(player: Player, iface: Int, button: Int): Boolean {
        when {
            iface == TAB && (button == TAB_BACK || button == BOX_QUESTS) -> player.interfaceManager.openTab(2, Component(Components.QUESTJOURNAL_V2_274))
            iface == TAB && button == TAB_SUMMARY -> openTab(player, true)
            iface == TAB && (button == TAB_DIARIES || button == BOX_DIARIES) -> openTab(player)
            iface == TAB && button == TAB_COLLECTIONS -> CollectionLogInterface.open(player)
            iface == TAB && button in TAB_AREA until TAB_AREA + AREAS.size -> open(player, AREAS[button - TAB_AREA])
            iface == TAB && button == TAB_DAEMONHEIM -> DaemonheimTasks.journal(player)
            else -> return false
        }
        return true
    }
}
