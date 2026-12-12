package content.activity.courtcases

import content.quest.whileguthixsleeps.WgsDialogue
import content.quest.whileguthixsleeps.WgsHooks
import content.quest.whileguthixsleeps.WgsItem
import content.quest.whileguthixsleeps.WgsTranscript
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.tools.Log

/** How a trial ends. */
enum class Verdict { WON, LOST, UNDECIDED }

/**
 * A trial in progress. Not saved: leaving the courtroom starts it over, as the judge warns. [reactions] holds the jury's
 * reaction to each piece of evidence ("e:<name>") and each witness ("w:<name>"); the first decisive one sticks, as the
 * transcripts' "If the Jury didn't disagree with the player's argument about X before" lines have it.
 */
class Trial(val case: CourtCase, val side: Side) {
    val reactions = HashMap<String, Int>()
    var topic = ""
    val asked = HashSet<String>()
    var juror: Juror? = null
    val emotes = ArrayList<String>()
    val told = HashSet<String>()
    var rematched = false
    var over = false
    /** The last line the trial's words said, as the transcript has it. */
    var said = ""

    fun react(r: Int) {
        if (topic.isEmpty()) return
        val was = reactions[topic]
        if (was == null || was == 0) reactions[topic] = r
    }
}

/**
 * Court Cases' words and their flow: every conversation is the RuneScape Wiki's transcript ([book]: the common one and
 * the sixteen cases', in `data/academy/transcripts/court_cases/`), played by [WgsDialogue]; [CourtHooks] answers its
 * conditions from the player's record and the trial, and follows its jumps between sections. The verdict: a side wins
 * with no argument the jury disagreed with, at least half of the arguments its transcript lets the jury agree with (the
 * "enough correct choices" the summaries name), and its closing aimed at a juror the case's walkthrough names (the
 * Mime's: the four emotes); more disagreements than agreements lose it; anything else leaves the jury undecided.
 */
object CourtTalk {
    private const val C = "Common dialogue across all cases"
    const val CLERK = "$C/Outside the courtroom/Talking to the clerk"
    const val GUARD_1 = "$C/Outside the courtroom/Talking to guard #1"
    const val GUARD_2 = "$C/Outside the courtroom/Talking to guard #2"
    const val EARLY = "$C/Outside the courtroom/Trying to talk to a witness before picking your side"
    const val CABINET = "$C/Outside the courtroom/Searching the filing cabinet"
    const val ENTER = "$C/Outside the courtroom/Entering the court room"
    const val COMMENCE = "$C/Inside the courtroom/Trial commencement"
    const val FIRST = "$C/Inside the courtroom/First Time"
    const val ADVICE = "$C/Inside the courtroom/Asking the judge for advice"
    const val VERDICT = "$C/Inside the courtroom/Pronouncing verdict"
    const val AFTER_JUDGE = "$C/Inside the courtroom/After a successful verdict/Talking to the judge"
    const val AFTER_LAWYER = "$C/Inside the courtroom/After a successful verdict/Talking to the prosecutor/defender"
    const val NO_CASE_REPORT = "Reading a case report without an assigned court case"

    /** King's Ransom's courtroom, where every trial is argued. */
    val COURT: Location = Location.create(1820, 4269, 0)
    val COURTHOUSE: Location = Location.create(2736, 3469, 0)
    private const val TRIAL = "court:trial"
    /** Conditions met that no rule answers (logged; a test keeps it empty). */
    val unanswered: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    val book: Map<String, List<WgsItem>> by lazy {
        WgsTranscript.read("court_cases/common.wikitext" to "",
            *CourtCases.CASES.map { "court_cases/${it.slug}.wikitext" to "${it.slug}:" }.toTypedArray())
    }

    private fun same(a: String, b: String) = a.lowercase().replace("defense", "defence").trim() == b.lowercase().replace("defense", "defence").trim()

    /** A case's section by the end of its heading path ("Cross-examination/Molly"), or the common one by its own. */
    fun section(case: CourtCase?, path: String): String? {
        if (case != null) book.keys.firstOrNull { it.startsWith("${case.slug}:") && (same(it.substringAfter(":"), path) || same(it.substringAfterLast("/"), path) || it.lowercase().endsWith("/" + path.lowercase())) }?.let { return it }
        return book.keys.firstOrNull { !it.contains(":") && (same(it.substringAfterLast("/"), path) || it.lowercase().endsWith("/" + path.lowercase())) }
    }

    fun trial(player: Player): Trial? = getAttribute<Trial?>(player, TRIAL, null)
    fun inCourt(player: Player) = player.location.regionId == COURT.regionId

    fun play(player: Player, key: String, npc: Int, from: String? = null, at: String? = null, until: String? = null) {
        if (book[key] == null) { log(this::class.java, Log.ERR, "Court Cases: no transcript section $key"); return }
        val hooks = CourtHooks(player, npc, CourtCases.current(player))
        trial(player)?.let { t -> topicOf(key)?.let { t.topic = it } }
        openDialogue(player, WgsDialogue(key, hooks, from, until, book, at), player)
    }

    private fun topicOf(key: String): String? {
        val path = key.substringAfter(":")
        return when {
            path.startsWith("Trial/Presenting evidence/") -> "e:" + CourtCases.norm(path.substringAfterLast("/"))
            path.startsWith("Trial/Cross-examination/") -> "w:" + CourtCases.norm(path.substringAfterLast("/"))
            else -> null
        }
    }

    /** The speaker heads, by the names the transcripts give them. */
    fun speaker(name: String, fallback: Int): Int = when (CourtCases.norm(name)) {
        "clerk" -> CourtCases.CLERK
        "judge" -> CourtCases.JUDGE
        "prosecutor" -> CourtCases.PROSECUTOR
        "defender" -> CourtCases.DEFENDER
        "guard" -> CourtCases.GUARD_1
        "jury" -> CourtCases.JURY_530
        "arresting officer", "arresting" -> CourtCases.OFFICER
        "mugger", "mugger (level: 6)" -> CourtCases.MUGGER
        "roger murray", "mr. murray" -> CourtCases.ROGER_MURRAY
        "river troll" -> CourtCases.RIVER_TROLL
        "moira" -> CourtCases.MOIRA
        "molly" -> CourtCases.MOLLY
        "botros" -> CourtCases.BOTROS
        "oliver b'gard" -> CourtCases.OLIVER
        "richard maney" -> CourtCases.RICHARD_MANEY
        "mime" -> CourtCases.MIME
        "gamdin" -> CourtCases.GAMDIN
        "vidar ilknot" -> CourtCases.VIDAR
        "barbarian" -> CourtCases.BARBARIAN
        "wizard" -> CourtCases.WIZARD
        "ernest" -> CourtCases.ERNEST
        "flora" -> CourtCases.FLORA
        "party pete" -> CourtCases.PARTY_PETE
        "ikis krum" -> CourtCases.IKIS_KRUM
        "will" -> CourtCases.WILL
        "sawmill operator", "bill" -> CourtCases.SAWMILL_OPERATOR
        "simon sez" -> CourtCases.SIMON_SEZ
        "frog prince" -> CourtCases.FROG
        "drunken dwarf" -> 956
        "karim", "kebab seller" -> 543
        "rick turpentine" -> 2476
        "estate agent" -> 4247
        "megan" -> 661
        "professor oddenstein" -> 286
        "ava" -> 5198
        "veronica" -> 285
        "miss schism" -> 2634
        "bank guard" -> 2574
        "morgan" -> 755
        "evil dave" -> 3378
        "doris", "dave's mum" -> 3381
        "aris" -> 882
        "oziach" -> 747
        "sandwich lady" -> 3117
        "baba yaga", "baba yag" -> 4513
        "entrance guardian", "entrace guardian" -> 3097
        "olaf the bard", "olaf" -> 1269
        "leo" -> 3508
        else -> fallback
    }

    // ---- the verdict

    private fun sideOf(cond: String): Side? {
        val c = cond.lowercase()
        return when {
            c.contains("prosecut") && !c.contains("defen") -> Side.PROSECUTE
            c.contains("defen") && !c.contains("prosecut") -> Side.DEFEND
            else -> null
        }
    }

    /** How many pieces of evidence and witnesses a side's transcript lets the jury agree with. */
    fun agreeable(case: CourtCase, side: Side): Int = book.filterKeys {
        it.startsWith("${case.slug}:Trial/Presenting evidence/") || it.startsWith("${case.slug}:Trial/Cross-examination/")
    }.values.count { items ->
        val conds = ArrayList<WgsItem>()
        items.any { item ->
            while (conds.isNotEmpty() && conds.last().depth >= item.depth) conds.removeAt(conds.size - 1)
            if (item.kind == 'C') conds.add(item)
            item.kind == 'B' && item.b.contains("jury agrees", true) && conds.none { c -> sideOf(c.b).let { it != null && it != side } }
        }
    }

    fun verdict(t: Trial): Verdict {
        if (t.rematched) return Verdict.WON
        val agrees = t.reactions.values.count { it > 0 }
        val disagrees = t.reactions.values.count { it < 0 }
        val need = maxOf(1, (agreeable(t.case, t.side) + 1) / 2)
        val closing = if (t.case.id == 14) t.emotes == CourtCases.MIME_EMOTES[t.side]
            else t.juror != null && t.juror in (t.case.jurors[t.side] ?: emptySet())
        return when {
            disagrees > agrees -> Verdict.LOST
            disagrees == 0 && agrees >= need && closing -> Verdict.WON
            else -> Verdict.UNDECIDED
        }
    }

    /**
     * A case's pieces of evidence ("e:") or witnesses ("w:") as [Trial.reactions] names them: its sections of each, those
     * the jury answers (the judge's menus are titled differently from case to case, and name some differently).
     */
    fun topics(case: CourtCase, kind: String): List<String> = book.filter { (key, items) ->
        topicOf(key)?.startsWith(kind) == true && key.startsWith("${case.slug}:") && items.any { it.b.contains("The jury agrees", true) || it.b.contains("The jury disagrees", true) }
    }.keys.map { topicOf(it)!! }

    fun allEvidence(t: Trial) = topics(t.case, "e:").all { t.reactions.containsKey(it) }
    fun allWitnesses(t: Trial) = topics(t.case, "w:").all { t.reactions.containsKey(it) }

    // ---- the trial

    fun startTrial(player: Player) {
        val case = CourtCases.active(player) ?: return
        val side = CourtCases.side(player) ?: return
        setAttribute(player, TRIAL, Trial(case, side))
        teleport(player, COURT)
        runTask(player, 2) {
            val start = section(case, "Trial/Commencement")
            if (start != null) play(player, start, CourtCases.JUDGE) else play(player, COMMENCE, CourtCases.JUDGE)
        }
    }

    fun leaveCourt(player: Player) {
        val t = trial(player)
        removeAttribute(player, TRIAL)
        if (t != null && !t.over) sendMessage(player, "You call a recess. The trial will start over when you return.")
        teleport(player, COURTHOUSE)
    }

    /** The judge's bench in a trial: the case's own judge, the verdict's farewell once it is over. */
    fun judge(player: Player) {
        val t = trial(player) ?: return play(player, AFTER_JUDGE, CourtCases.JUDGE)
        if (t.over) return play(player, AFTER_JUDGE, CourtCases.JUDGE)
        section(t.case, "Trial/Talking to the judge")?.let { play(player, it, CourtCases.JUDGE) }
    }

    /** The other desk: the prosecution when the player defends, the defence when they prosecute. */
    fun counsel(player: Player) {
        val t = trial(player) ?: return play(player, AFTER_LAWYER, CourtCases.PROSECUTOR)
        if (t.over) return play(player, AFTER_LAWYER, if (t.side == Side.PROSECUTE) CourtCases.DEFENDER else CourtCases.PROSECUTOR)
        val key = section(t.case, if (t.side == Side.DEFEND) "Trial/Talking to the prosecutor" else "Trial/Talking to the defender")
        if (key != null) return play(player, key, if (t.side == Side.DEFEND) CourtCases.PROSECUTOR else CourtCases.DEFENDER)
        val case = section(t.case, if (t.side == Side.DEFEND) "The prosecution's case" else "The defence's case") ?: return
        play(player, case, CourtCases.PROSECUTOR, until = "I think that will be enough")
    }

    /** What follows a section the trial has played: the judge's opening, the twins' rematch, the judge's notes. */
    fun ended(h: CourtHooks, key: String) {
        val p = h.player
        val t = trial(p) ?: return
        if (key == COMMENCE) {
            if (!getAttribute(p, CourtCases.JUDGED, false) && t.side == Side.DEFEND) {
                setAttribute(p, CourtCases.JUDGED, true)
                return play(p, FIRST, CourtCases.JUDGE)
            }
            return opening(p, t)
        }
        if (key == FIRST) return opening(p, t)
        if (key == VERDICT) { t.over = true; return }
        if (topicOf(key) == null || t.over) return
        if (t.case.id == 4 && t.side == Side.DEFEND && !t.told.contains("rematch") && rematchReady(t)) {
            t.told.add("rematch")
            section(t.case, "Suspect that Moira might be Molly")?.let { return play(p, it, CourtCases.JUDGE) }
        }
        val both = section(t.case, "All evidence presented and witnesses interviewed")
        val evidence = section(t.case, "All evidence presented")
        val witnesses = section(t.case, "All witnesses interviewed")
        when {
            both != null && !t.told.contains("both") && allEvidence(t) && allWitnesses(t) -> { t.told.add("both"); play(p, both, CourtCases.JUDGE) }
            witnesses != null && !t.told.contains("witnesses") && topics(t.case, "e:").isEmpty() && allWitnesses(t) -> { t.told.add("witnesses"); play(p, witnesses, CourtCases.JUDGE) }
            evidence != null && !t.told.contains("evidence") && topicOf(key)!!.startsWith("e:") && allEvidence(t) -> { t.told.add("evidence"); play(p, evidence, CourtCases.JUDGE) }
        }
    }

    private fun opening(p: Player, t: Trial) {
        section(t.case, "Trial/Opening statement")?.let { play(p, it, CourtCases.JUDGE) }
    }

    private fun rematchReady(t: Trial) = t.asked.contains("arresting officer/the arrest.") && t.asked.contains("arresting officer/twin mix-up.") &&
        (t.asked.contains("molly/the arrest.") || t.asked.contains("moira/the arrest."))

    // ---- jumps between sections

    private val NOTE = Regex("^\\(?(?:Proceed to|Same as)\\s+(.*?)\\)?$")

    /** Where an action or note sends the conversation: a section (with an anchor or a line to start from), or null. */
    fun target(h: CourtHooks, current: String, text: String): Triple<String, String?, String?>? {
        var t = text.trim()
        NOTE.find(t)?.let { t = it.groupValues[1] }
        t = t.replace(Regex("\\{\\{sl\\|[^|}]*\\|([^}]*)}}"), "$1").replace(Regex(" (below|above)$"), "").trim('\'', ' ', '.')
        if (t.isEmpty()) return null
        val case = h.case
        if (t.contains(": ")) {
            val (a, b) = t.split(": ", limit = 2)
            section(case, "$a/$b")?.let { return Triple(it, null, null) }
            section(case, a)?.let { key -> return Triple(key, null, b) }
        }
        section(case, t)?.let { return Triple(it, null, null) }
        val anchored = listOf(current) + book.keys.filter { (case != null && it.startsWith("${case.slug}:")) || !it.contains(":") }
        for (k in anchored) if (book[k]?.any { it.anchor.equals(t, true) } == true) return Triple(k, t, null)
        // a menu or an option the words name ("What evidence do you want to present?"); never a line, box or stage
        // direction, which would find the note itself and play it over and over
        val judge = case?.let { section(it, "Trial/Talking to the judge") }
        for (k in listOfNotNull(current, judge)) if (book[k]?.any { (it.kind == 'S' || it.kind == 'O') && it.b.contains(t, true) } == true) return Triple(k, null, t)
        return null
    }
}

/** One conversation's answers to the transcript. */
class CourtHooks(val player: Player, val npc: Int, val case: CourtCase?) : WgsHooks {
    val trial: Trial? get() = CourtTalk.trial(player)
    var picked: Side? = null
    private var fingerprintFrom: String? = null

    // the clerk's view of the record as the conversation opened, so that giving out a case does not change its answers
    private val summoned = case == null && pendingFree() && (inInventory(player, CourtCases.SUMMONS) || CourtCases.doneCount(player) == 0)
    private val unpicked = case != null && CourtCases.side(player) == null
    private fun pendingFree() = CourtCases.pendingReward(player) == null && CourtCases.unlocked(player)

    private val side: Side? get() = trial?.side ?: CourtCases.side(player) ?: picked

    override fun speaker(name: String) = CourtTalk.speaker(name, npc)

    // the verdict opens on the line many summaries end on ("I believe we've heard enough."): it is said once
    override fun shows(player: Player, key: String, text: String): Boolean {
        val tr = trial ?: return true
        val again = key == CourtTalk.VERDICT && text == tr.said
        tr.said = text
        return !again
    }

    override fun text(player: Player, text: String): String {
        val s = side
        val c = trial?.case ?: case ?: CourtCases.current(player)
        val other = if (s == Side.PROSECUTE) "Defence" else "Prosecution"
        // the judge's reminder names the other side's case with the same words the Jury use for the player's own
        val name = player.username.replaceFirstChar { it.uppercase() }
        return text.replace("[Player]", "Player").replace("presented by the [Prosecution/Defence]", "presented by the $other").replace("hear the [Prosecution/Defence]'s", "hear the $other's")
            .replace("[Prosecution/Defence]", if (s == Side.PROSECUTE) "Prosecution" else "Defence")
            .replace("[Prosecutor/Defender]", if (s == Side.PROSECUTE) "Defender" else "Prosecutor")
            .replace("[prosecute/defend]", if (s == Side.PROSECUTE) "prosecute" else "defend")
            .replace("[defendant]", c?.defendant ?: "the defendant").replace("[crime]", c?.crime ?: "the crime")
            .replace("Mr/Miss Player", (if (player.isMale) "Mr " else "Miss ") + name)
            .replace(", Player.", ", $name.") // "Well done, Player." ("Player," is the transcript's own)
            .replace("[profession]", getAttribute(player, CrimeScenes.PROFESSION, "woodcutting"))
    }

    override fun visible(player: Player, key: String, label: String, cond: String): Boolean = when (cond) {
        "lost" -> CourtCases.lost(player).isNotEmpty()
        "interviewed" -> CourtCases.heard(player, label)
        "found" -> CourtCases.found(player, label)
        else -> true
    }

    override fun cond(player: Player, key: String, text: String): Boolean {
        val t = text.lowercase().trim().trimEnd(':', '.').trim()
        val tr = trial
        val c = tr?.case ?: case
        return when {
            t in setOf("if prosecuting", "only if prosecuting") -> side == Side.PROSECUTE
            t in setOf("if defending", "only if defending", "if defencing") -> side == Side.DEFEND
            t == "if defending or prosecuting" -> true
            t.startsWith("if the jury didn't disagree") -> tr?.reactions?.get(tr.topic) != -1
            t.startsWith("if the jury didn't agree") -> tr?.reactions?.get(tr.topic) != 1
            t.contains("for each piece of evidence and each witness") -> tr != null && CourtTalk.allEvidence(tr) && CourtTalk.allWitnesses(tr)
            t.contains("for each piece of evidence") -> tr != null && CourtTalk.allEvidence(tr)
            t.contains("for each witness") -> tr != null && CourtTalk.allWitnesses(tr)
            t.contains("did not interview anyone") -> !CourtCases.heardAnyone(player)
            t.contains("did not make enough correct choices") -> tr != null && CourtTalk.verdict(tr) != Verdict.WON
            t.contains("made enough correct choices") -> tr != null && CourtTalk.verdict(tr) == Verdict.WON
            t.contains("successfully convinced") || t == "successful" -> tr != null && CourtTalk.verdict(tr) == Verdict.WON
            t.contains("did not convince") || t == "unsuccessful" -> tr != null && CourtTalk.verdict(tr) == Verdict.LOST
            t.contains("can't decide") || t.startsWith("partial success") -> tr != null && CourtTalk.verdict(tr) == Verdict.UNDECIDED
            t.contains("didn't find the matching") || t.contains("did not find the mathing") || t.contains("did not find the matching") -> getAttribute(player, CourtCases.MATCHED, 0) != 1
            t.contains("find the matching") || t.contains("found the matching") || t.contains("found the mathing") || t.contains("matches the correct fingerprint") -> getAttribute(player, CourtCases.MATCHED, 0) == 1
            t.contains("chooses an incorrect fingerprint") -> getAttribute(player, CourtCases.MATCHED, 0) != 1
            t.contains("attempts to match any fingerprint") -> true
            t.contains("matched ikis krum's fingerprint") -> getAttribute(player, CourtCases.MATCHED, 0) == 1
            t.contains("found the fingerprint only from the mausoleum") -> CourtCases.found(player, "mausoleum") && !CourtCases.found(player, "gravestone")
            t.contains("only the fingerprint from the gravestone") -> CourtCases.found(player, "gravestone") && !CourtCases.found(player, "mausoleum")
            t.contains("both fingerprint from the gravestone and the mausoleum") -> CourtCases.found(player, "gravestone") && CourtCases.found(player, "mausoleum")
            t.contains("found the fingerprint from the gravestone") -> CourtCases.found(player, "gravestone")
            t.contains("no physical evidence found") -> !CourtCases.foundAny(player)
            t == "if a case is active" -> CourtCases.active(player) != null && !(key == CourtTalk.ENTER && player.familiarManager.hasFamiliar())
            t.contains("court summons but no active case") -> if (key == CourtTalk.ENTER) CourtCases.current(player) != null && CourtCases.side(player) == null else summoned && assign()
            t.contains("starts a case but left before choosing") -> unpicked
            t.contains("first case with viewing orb") -> CourtCases.current(player)?.orb == true && !getAttribute(player, CourtCases.ORB_SHOWN, false)
                .also { if (!it) setAttribute(player, CourtCases.ORB_SHOWN, true) }
            t.contains("does not have an attack level of at least 65") -> getStatLevel(player, Skills.ATTACK) < 65
            t.contains("attack level of at least 65") -> getStatLevel(player, Skills.ATTACK) >= 65
            t.contains("just completed their fifth trial") -> (CourtCases.countReward(player) == 1).also { if (it) CourtCases.giveCountReward(player, 1) }
            t.contains("sixteenth and final trial") -> (CourtCases.countReward(player) == 4).also { if (it) CourtCases.giveCountReward(player, 4) }
            t.contains("rewards to be collected") -> CourtCases.pendingReward(player) != null
            t.contains("have the equipment in their inventory or in the bank") -> CourtCases.lost(player).isEmpty()
            t.contains("barrister top is missing") -> returned(CourtCases.TOP)
            t.contains("barrister wig is missing") -> returned(CourtCases.WIG)
            t.contains("gavel is missing") -> returned(CourtCases.GAVEL)
            t.contains("rainbow afro is missing") -> returned(CourtCases.AFRO)
            t.contains("familiar or pet") -> player.familiarManager.hasFamiliar()
            t == "if on the first case" -> false
            t.contains("presented as evidence") -> tr?.reactions?.containsKey("e:" + CourtCases.norm(t.removePrefix("if the ").substringBefore(" was presented"))) == true
            t.contains("evidence has not all been presented") -> tr != null && !CourtTalk.allEvidence(tr)
            t.contains("after all evidence has been presented") -> tr != null && CourtTalk.allEvidence(tr)
            t.contains("asked the arresting officer about the arrest") -> tr != null && tr.asked.contains("arresting officer/the arrest.") && tr.asked.contains("arresting officer/twin mix-up.")
            t.contains("asked all three of the questions") || t.contains("asked about evil and hellrats") || t.contains("all three of evil dave's") -> askedAll(key)
            t.contains("haven't finished") -> true
            c != null && t.removePrefix("if ").trim() == c.title.lowercase() -> true
            t.startsWith("if ") && CourtCases.CASES.any { t.removePrefix("if ").trim() == it.title.lowercase() } -> false
            else -> { CourtTalk.unanswered.add(text); log(this::class.java, Log.WARN, "Court Cases: unanswered condition \"$text\" in $key"); false }
        }
    }

    /** Whether every question of the menu above a condition was asked (Evil Dave's and the Mime's interviews). */
    private fun askedAll(key: String): Boolean {
        val items = CourtTalk.book[key] ?: return false
        val labels = items.filter { it.kind == 'O' && !it.b.contains("all", true) && !it.b.contains("no more", true) && !it.b.contains("nothing", true) }.map { it.b }
        return labels.isNotEmpty() && labels.all { asked.contains(it) }
    }

    private val asked = HashSet<String>()

    /** A count reward missing from the player: the clerk hands it back. */
    private fun returned(item: Int): Boolean {
        if (item !in CourtCases.lost(player)) return false
        addItemOrDrop(player, item)
        return true
    }

    /** The clerk gives out the case a summons names (the mugger's to a first-timer with none). */
    private fun assign(): Boolean = CourtCases.summoned(player) != null || CourtCases.starter(player)

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
        asked.add(label)
        when (label) {
            "Defend.", "Yes, I'll defend." -> picked = Side.DEFEND
            "Prosecute." -> picked = Side.PROSECUTE
        }
        val tr = trial ?: return null
        if (key.endsWith("Trial/Summary") && CourtCases.MIME_EMOTES.values.any { label in it || label in setOf("Curtsey.", "Salute.", "Laugh.", "Clap.", "Yawn.", "Blow kiss.") }) tr.emotes.add(label)
        if (tr.topic.startsWith("w:")) tr.asked.add(tr.topic.removePrefix("w:") + "/" + label.lowercase())
        return null
    }

    override fun ended(player: Player, key: String) = CourtTalk.ended(this, key)

    override fun event(dialogue: WgsDialogue, text: String) {
        val p = player
        val t = text.trim()
        val tr = trial
        when {
            t.contains("The jury agrees", true) -> tr?.react(1)
            t.contains("The jury disagrees", true) -> tr?.react(-1)
            t.contains("The jury doesn't know what to think", true) -> tr?.react(0)
            t == "Activates the case" -> CourtCases.pick(p, picked ?: Side.DEFEND)
            t.startsWith("Removes court documents") -> CourtCases.giveUp(p)
            t == "Case complete window" -> CourtCases.collect(p)
            t == "Receive court documents" -> CourtDocuments.give(p)
            t.startsWith("Screen fades out, and the trial begins") -> dialogue.jump { CourtTalk.startTrial(p) }
            t == "Opens court history interface" -> CourtDocuments.history(p)
            t == "Opens Jury selection interface" -> {
                val items = CourtTalk.book[dialogue.key] ?: return
                val at = items.indexOfFirst { it.b == t }
                val next = items.getOrNull(at + 1)?.b
                dialogue.jump { CourtInterfaces.jury(p) { CourtTalk.play(p, dialogue.key, npc, from = next) } }
            }
            t.startsWith("Fingerprint match interface comes up") -> {
                if (tr != null && CourtTalk.inCourt(p)) return // the twins' rematch: the judge's words carry it
                val items = CourtTalk.book[dialogue.key] ?: return
                val at = items.indexOfFirst { it.b == t }
                val next = items.getOrNull(at + 1)?.b
                val scene = CrimeScenes.prints(p)
                dialogue.jump { CourtInterfaces.fingerprints(p, scene) { if (next != null) CourtTalk.play(p, dialogue.key, npc, from = next) } }
            }
            t.startsWith("The scene fades out and the Player leaves") -> CrimeScenes.leave(p)
            t.startsWith("The scene fades out and the Player is taken") -> CrimeScenes.enter(p)
            t.contains("placed in your inventory") -> Unit
            t == "NOT GUILTY" && tr != null && tr.case.id == 4 && tr.side == Side.DEFEND && dialogue.key.endsWith("Suspect that Moira might be Molly") -> {
                tr.rematched = true; tr.over = true; CourtCases.won(p, tr.case)
            }
            t.startsWith("Collect your reward from the court clerk") -> if (tr != null && !tr.over) { tr.over = true; CourtCases.won(p, tr.case) }
            t.startsWith("You perform the '") -> emote(t.substringAfter("'").substringBefore("'"))
            t == "(Dialogue terminates)" || t == "(Dialogue terminates, finished)" || t == "(Non-relevant dialogue)" -> dialogue.jump {}
            t == "continue" && dialogue.key == CourtTalk.CLERK -> dialogue.jump { CourtTalk.play(p, CourtTalk.CLERK, npc, from = "What do you want to talk about?") }
            t == "below" -> dialogue.jump { CourtTalk.target(this, dialogue.key, "Witnesses")?.let { (k, at, from) -> CourtTalk.play(p, k, npc, from, at) } }
            else -> {
                // a spoken line is said where it stands: only a note or an action leads elsewhere
                if (CourtTalk.book[dialogue.key]?.any { it.kind == 'L' && it.b == text } == true) return
                val to = CourtTalk.target(this, dialogue.key, t) ?: return
                val (key, at, from) = to
                val head = if (key.contains("Talking to the judge") || key.startsWith("Common")) CourtCases.JUDGE else npc
                dialogue.jump { CourtTalk.play(p, key, if (key.startsWith(CourtTalk.CLERK) || key == CourtTalk.CABINET || key == CourtTalk.ENTER) CourtCases.CLERK else head, from, at) }
            }
        }
    }

    private fun emote(name: String) {
        val e = when (name) {
            "bow" -> Emotes.BOW; "salute" -> Emotes.SALUTE; "laugh" -> Emotes.LAUGH; "clap" -> Emotes.CLAP; "dance" -> Emotes.DANCE
            "yawn" -> Emotes.YAWN; "raspberry" -> Emotes.RASPBERRY; "blow kiss" -> Emotes.BLOW_KISS; "cheer" -> Emotes.CHEER; "angry" -> Emotes.ANGRY
            else -> null
        }
        e?.play(player)
    }
}
