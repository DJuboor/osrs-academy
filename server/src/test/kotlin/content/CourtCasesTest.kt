package content

import TestUtils
import content.activity.courtcases.*
import content.data.Quests
import content.quest.whileguthixsleeps.WgsDialogue
import content.quest.whileguthixsleeps.WgsItem
import core.api.getAttribute
import core.api.setAttribute
import core.api.setQuestStage
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * Court Cases: every case's words are in its transcript and every condition they meet has an answer; the fingerprints
 * match each case's culprit; summonses reach only those who can take a case; the clerk gives the first case, the
 * filing cabinet its papers, the stairs the trial, and a convinced jury the reward; the crime scenes' locs stand where
 * the scenes put them.
 */
class CourtCasesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            CourtListeners().defineListeners()
            CourtInterfaces.Listeners().defineInterfaceListeners()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun shown(p: Player): List<String> {
        val d = p.dialogueInterpreter.dialogue?.file as? WgsDialogue ?: return emptyList()
        val shown = WgsDialogue::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(d) as List<Int>
        val items = WgsDialogue::class.java.getDeclaredField("items").apply { isAccessible = true }.get(d) as List<WgsItem>
        return shown.map { items[it].b }
    }

    /**
     * Clicks through the open dialogue: at a menu the next of [picks] when offered, else the first option. True when it
     * ended on its own within [clicks].
     */
    private fun through(p: Player, vararg picks: String, clicks: Int = 400): Boolean {
        val left = ArrayDeque(picks.toList())
        repeat(clicks) {
            if (p.dialogueInterpreter.dialogue == null) return true
            val menu = shown(p)
            val button = when {
                menu.isEmpty() -> 0
                left.isNotEmpty() && menu.any { it.startsWith(left.first()) } -> left.removeFirst().let { pick -> menu.indexOfFirst { it.startsWith(pick) } } + 1
                else -> 1
            }
            p.dialogueInterpreter.handle(0, button + 1)
            TestUtils.advanceTicks(1, false)
        }
        p.dialogueInterpreter.close()
        return false
    }

    private fun ready(p: Player) {
        setQuestStage(p, Quests.KINGS_RANSOM, 100)
        p.skills.setStaticLevel(Skills.ATTACK, 70); p.skills.setLevel(Skills.ATTACK, 70)
    }

    @Test fun everyCasesSectionsAndPapersAreInTheTranscripts() {
        val missing = ArrayList<String>()
        for (case in CourtCases.CASES) {
            for (path in listOf("Trial/Commencement", "Opening statement", "Talking to the judge", "Summary"))
                if (CourtTalk.section(case, path) == null) missing += "${case.title}: $path"
            if (CourtListeners.cabinet(case) == null) missing += "${case.title}: its filing cabinet"
            for (name in case.present.values + case.away.values)
                if (CourtTalk.section(case, "Talking to $name") == null) missing += "${case.title}: Talking to $name"
            if (!CourtDocuments.papers.containsKey("${case.title}/Court summons")) missing += "${case.title}: its summons"
        }
        for (k in listOf(CourtTalk.CLERK, CourtTalk.GUARD_1, CourtTalk.GUARD_2, CourtTalk.EARLY, CourtTalk.CABINET, CourtTalk.ENTER,
                CourtTalk.COMMENCE, CourtTalk.FIRST, CourtTalk.VERDICT, CourtTalk.AFTER_JUDGE, CourtTalk.AFTER_LAWYER, CourtTalk.NO_CASE_REPORT))
            if (CourtTalk.book[k].isNullOrEmpty()) missing += k
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun everyConditionTheTranscriptsMeetHasAnAnswer() {
        TestUtils.getMockPlayer("court-conds").use { p ->
            ready(p)
            CourtTalk.unanswered.clear()
            for ((key, items) in CourtTalk.book) {
                val case = CourtCases.CASES.firstOrNull { key.startsWith("${it.slug}:") }
                val hooks = CourtHooks(p, CourtCases.CLERK, case)
                for (item in items) if (item.kind == 'C' && !item.b.startsWith("Otherwise")) hooks.cond(p, key, item.b)
            }
            assertEquals(emptySet<String>(), CourtTalk.unanswered.toSortedSet())
        }
    }

    @Test fun aSpeakerInBoldWithoutAColonSpeaks() {
        val judge = CourtTalk.book["mugger_v_roger_murray:Trial/Commencement"]!!.first { it.b.startsWith("This trial is to determine") }
        assertEquals('L' to "Judge", judge.kind to judge.a)
    }

    @Test fun noSpokenLineSaysPlayerForTheirName() {
        TestUtils.getMockPlayer("court-names").use { p ->
            ready(p)
            val literal = ArrayList<String>()
            for ((key, items) in CourtTalk.book) {
                val hooks = CourtHooks(p, CourtCases.CLERK, CourtCases.CASES.firstOrNull { key.startsWith("${it.slug}:") })
                for (item in items) if (item.kind == 'L' || item.kind == 'B') {
                    val text = hooks.text(p, content.quest.whileguthixsleeps.WgsTranscript.name(p, item.b))
                    if (Regex("\\bplayer\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) literal += "$key: $text"
                }
            }
            assertEquals(emptyList<String>(), literal)
        }
    }

    @Test fun eachFingerprintCaseMatchesItsCulpritOnly() {
        for (case in CourtCases.CASES.filter { it.prints != null }) {
            val r = CourtInterfaces.report(case)!!
            for (s in r.suspects.indices) {
                val same = CourtInterfaces.suspectPrint(r.n, s) == CourtInterfaces.culpritPrint(r.n)
                assertEquals(s == r.culprit, same, "${case.title}: suspect ${r.suspects[s]}")
            }
        }
        for (scene in CrimeScenes.SCENES.values) for (id in scene.locs.map { it.id } + scene.people.map { it.id }) {
            val node = if (id >= 45140) core.game.node.scenery.Scenery(id, Location.create(0, 0, 0)) else core.game.node.entity.npc.NPC(id)
            val r = scene.clues(node)?.print ?: continue
            if (r.culprit < 0) { assertTrue(r.suspects.indices.none { CourtInterfaces.suspectPrint(r.n, it) == CourtInterfaces.culpritPrint(5) }); continue }
            assertEquals(CourtInterfaces.culpritPrint(r.n), CourtInterfaces.suspectPrint(r.n, r.culprit), "scene ${scene.case}: $id")
        }
    }

    @Test fun aSummonsReachesOnlyOneWhoCanTakeACase() {
        TestUtils.getMockPlayer("court-summons").use { p ->
            assertTrue(CourtCases.refuse(p, CourtCases.SUMMONS), "before King's Ransom")
            ready(p)
            assertTrue(CourtCases.refuse(p, CourtCases.SUMMONS), "the clerk's first case comes first")
            assertTrue(CourtCases.starter(p)); CourtCases.pick(p, Side.DEFEND); CourtCases.won(p, CourtCases.case(1)!!); CourtCases.collect(p)
            assertFalse(CourtCases.refuse(p, CourtCases.SUMMONS))
            assertFalse(CourtCases.refuse(p, 995))
            p.inventory.add(Item(CourtCases.SUMMONS))
            assertTrue(CourtCases.refuse(p, CourtCases.SUMMONS), "one at a time")
            val loot = mutableListOf(Item(CourtCases.SUMMONS), Item(995, 5))
            CourtCases.onePerPlayer(p, loot)
            assertEquals(listOf(995), loot.map { it.id })
        }
        val tables = JSONParser().parse(File("data/configs/drop_tables.json").readText()) as JSONArray
        val droppers = tables.map { it as JSONObject }.filter { t -> (t["main"] as JSONArray).any { (it as JSONObject)["id"] == CourtCases.SUMMONS.toString() } }
            .map { it["ids"].toString() }.toSet()
        assertEquals(setOf("8973", "8975", "8971", "12996,12997"), droppers)
    }

    /** It stands behind the clerk's table, opened from the corridor's north end: turned to the west wall, no tile reached it. */
    @Test fun theFilingCabinetIsReachedFromTheCourthouseFloor() {
        val cabinet = RegionManager.getObject(Location.create(2732, 3470, 0))
        assertEquals(CourtListeners.CABINET, cabinet?.id)
        val path = core.game.world.map.path.Pathfinder.find(Location.create(2734, 3469, 0), cabinet!!)
        assertTrue(path.isSuccessful && !path.isMoveNear, "a path to the cabinet")
    }

    /** The listener magnifies a suspect's print on its click: each print needs the option to click. */
    @Test fun eachSuspectsPrintCanBeMagnified() {
        for (c in intArrayOf(7, 10, 13))
            assertEquals(listOf("Magnify"), core.cache.def.impl.IfaceDefinition.forId(CourtInterfaces.FINGERPRINTS, c).ops?.filterNotNull(), "print $c")
    }

    /** The client plays a model's animation on these screens: one the cache has no frames for crashes it. */
    @Test fun theCourtScreensAnimateOnlyWithFramesTheCacheHas() {
        for (iface in intArrayOf(CourtInterfaces.FINGERPRINTS, CourtInterfaces.JURY)) for (c in 0 until 120) {
            val d = runCatching { core.cache.def.impl.IfaceDefinition.forId(iface, c) }.getOrNull() ?: break
            for (seq in intArrayOf(d.modelAnimId, d.activeModelAnimId).filter { it != -1 })
                assertNotNull(core.cache.def.impl.AnimationDefinition.forId(seq)?.durations, "$iface:$c plays seq $seq")
        }
    }

    /** The jury screen's twelve figures idle on 634's seqs, ported to 13729-13740. */
    @Test fun theJurorsIdle() {
        val seqs = (0 until 120).mapNotNull { c -> runCatching { core.cache.def.impl.IfaceDefinition.forId(CourtInterfaces.JURY, c) }.getOrNull() }
            .filter { it.modelId != -1 }.map { it.modelAnimId }
        assertEquals(12, seqs.count { it in 13729..13740 }, "the jurors' seqs: $seqs")
    }

    /** A print found at a crime scene opens the fingerprint match, a trial left by a teleport or not. */
    @Test fun aPrintFoundAtTheSceneOpensTheMatch() {
        TestUtils.getMockPlayer("court-scene").use { p ->
            ready(p)
            p.location = Location.create(2733, 3470, 0)
            setAttribute(p, "/save:court:case", 8); setAttribute(p, "/save:court:side", 1)
            CourtTalk.startTrial(p)
            TestUtils.advanceTicks(3, false)
            p.dialogueInterpreter.close()
            assertNotNull(CourtTalk.trial(p), "a trial left by a teleport out of the courtroom")
            CrimeScenes.enter(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(CrimeScenes.inScene(p))
            val amplifier = RegionManager.getObject(p.location.transform(3045 - 3046, 3379 - 3376, 0))
            assertEquals(45167, amplifier?.id)
            assertTrue(CrimeScenes.glass(p, amplifier!!))
            through(p)
            assertEquals(CourtInterfaces.FINGERPRINTS, p.interfaceManager.opened?.id)
        }
    }

    @Test fun prosecutingAtTheClerkActivatesTheCase() {
        TestUtils.getMockPlayer("court-prosecute").use { p ->
            ready(p)
            p.location = Location.create(2733, 3470, 0)
            CourtTalk.play(p, CourtTalk.CLERK, CourtCases.CLERK)
            assertTrue(through(p, "Court summons.", "Prosecute.", clicks = 20), "the clerk's words end, not said over again")
            assertEquals(1, CourtCases.current(p)?.id)
            assertEquals(Side.PROSECUTE, CourtCases.side(p))
        }
    }

    @Test fun theJudgeRemindsTheDefenceOfTheProsecutionsCase() {
        TestUtils.getMockPlayer("court-reminder").use { p ->
            ready(p)
            p.location = Location.create(2733, 3470, 0)
            CourtTalk.play(p, CourtTalk.CLERK, CourtCases.CLERK)
            through(p, "Court summons.", "Defend.")
            val line = "Your job is to disprove the evidence presented by the [Prosecution/Defence] by cross-examining your witnesses " +
                "and presenting evidence of your own. If you need to hear the [Prosecution/Defence]'s case again, just speak to them."
            val said = CourtHooks(p, CourtCases.JUDGE, CourtCases.current(p)).text(p, line)
            assertTrue(said.contains("presented by the Prosecution") && said.contains("hear the Prosecution's"), said)
            assertEquals("This Defence lawyer isn't very skilled.", CourtHooks(p, CourtCases.JUDGE, CourtCases.current(p)).text(p, "This [Prosecution/Defence] lawyer isn't very skilled."))
            val hooks = CourtHooks(p, CourtCases.JUDGE, CourtCases.current(p))
            assertEquals("Well done, Court-reminder. The Jury seem to agree.", hooks.text(p, "Well done, Player. The Jury seem to agree."))
            assertEquals("Well done, Court-reminder.", hooks.text(p, "Well done, [Player]."))
            assertTrue(hooks.text(p, "instead of Defence, Mr/Miss [Player].").let { it.endsWith(", Mr Court-reminder.") || it.endsWith(", Miss Court-reminder.") }, "the title and the name")
        }
    }

    @Test fun loggingInToTheCourtroomWithoutATrialIsBackAtTheCourthouse() {
        TestUtils.getMockPlayer("court-relog").use { p ->
            ready(p)
            p.location = CourtTalk.COURT
            CourtListeners().login(p)
            assertEquals(CourtTalk.COURTHOUSE, p.location, "not before a judge with no trial, who calls it over")
        }
    }

    /** The judge sends the case to its summary once the jury has answered every argument, and the summary opens the jury. */
    @Test fun theJuryIsChosenOnceEveryArgumentIsHeard() {
        TestUtils.getMockPlayer("court-jury").use { p ->
            ready(p)
            p.location = Location.create(2733, 3470, 0)
            CourtTalk.play(p, CourtTalk.CLERK, CourtCases.CLERK)
            through(p, "Court summons.", "Defend.")
            assertTrue(CourtListeners.kr(p, "stairs"))
            through(p, "Yes")
            TestUtils.advanceTicks(3, false)
            through(p)
            val trial = CourtTalk.trial(p)!!
            trial.reactions["e:nightstick"] = 1; trial.reactions["e:face mask"] = 1
            CourtTalk.judge(p)
            through(p, "Your Honour, I'd like to present evidence.", "Fingerprint.")
            assertTrue(p.interfaceManager.opened?.id != CourtInterfaces.JURY && !trial.over, "the witnesses are still to be heard")

            trial.reactions["w:victim"] = 1; trial.reactions["w:arresting officer"] = -1; trial.reactions.remove("e:fingerprint")
            CourtTalk.judge(p)
            through(p, "Your Honour, I'd like to present evidence.", "Fingerprint.")
            assertEquals(CourtInterfaces.JURY, p.interfaceManager.opened?.id, "the summary opens the jury")

            // a juror chosen, the closing and the verdict: the judge's "heard enough" ends the one and opens the other, said once
            val jury = core.game.component.Component(CourtInterfaces.JURY)
            core.game.interaction.InterfaceListeners.run(p, jury, 155, 29 - Juror.SHADY_INDIVIDUAL.ordinal, -1, -1)
            core.game.interaction.InterfaceListeners.run(p, jury, 155, 13, -1, -1)
            assertEquals(Juror.SHADY_INDIVIDUAL, trial.juror)
            val said = ArrayList<String>()
            repeat(60) {
                val d = p.dialogueInterpreter.dialogue?.file as? WgsDialogue ?: return@repeat
                val items = WgsDialogue::class.java.getDeclaredField("items").apply { isAccessible = true }.get(d) as List<WgsItem>
                val pc = WgsDialogue::class.java.getDeclaredField("pc").apply { isAccessible = true }.get(d) as Int
                items.getOrNull(pc - 1)?.takeIf { it.kind == 'L' }?.let { said.add(it.b) }
                p.dialogueInterpreter.handle(0, 2)
                TestUtils.advanceTicks(1, false)
            }
            assertEquals(1, said.count { it.contains("heard enough") }, "$said")
            assertTrue(trial.over, "the verdict is read")
        }
    }

    @Test fun theMuggersCaseFromTheClerkToTheReward() {
        TestUtils.getMockPlayer("court-mugger").use { p ->
            ready(p)
            p.location = Location.create(2733, 3470, 0)
            CourtTalk.play(p, CourtTalk.CLERK, CourtCases.CLERK)
            through(p, "Court summons.", "Defend.")
            assertEquals(1, CourtCases.current(p)?.id, "the clerk's first case is the mugger's")
            assertEquals(Side.DEFEND, CourtCases.side(p))
            assertTrue(CourtPeople.spawned(p).any { it.id == CourtCases.MUGGER }, "the mugger waits in the cell")

            CourtTalk.play(p, CourtListeners.cabinet(CourtCases.case(1)!!)!!, CourtCases.CLERK)
            through(p)
            assertTrue(p.inventory.contains(CourtCases.REPORT_2, 1) && p.inventory.contains(CourtCases.REPORT_3, 1), "${p.inventory.toArray().filterNotNull().map { it.id }}")

            assertTrue(CourtListeners.kr(p, "stairs"))
            through(p, "Yes")
            TestUtils.advanceTicks(3, false)
            val trial = CourtTalk.trial(p)
            assertNotNull(trial, "the trial began")
            assertTrue(CourtTalk.inCourt(p))
            assertTrue(through(p), "the opening ends, no line said over again")
            CourtTalk.judge(p)
            assertTrue(through(p, "Your Honour, I'd like to present evidence.", "Fingerprint."), "the judge's praise is said once")

            // a jury convinced: every argument agreed with, the closing to a juror the case names
            for (k in CourtTalk.book.keys.filter { it.startsWith("mugger_v_roger_murray:Trial/Presenting evidence/") || it.startsWith("mugger_v_roger_murray:Trial/Cross-examination/") }) {
                val name = k.substringAfterLast("/")
                trial!!.reactions[(if (k.contains("Presenting")) "e:" else "w:") + CourtCases.norm(name)] = 1
            }
            trial!!.juror = Juror.SHADY_INDIVIDUAL
            assertEquals(Verdict.WON, CourtTalk.verdict(trial))
            trial.juror = Juror.ELDERLY_GENTLEMAN
            assertEquals(Verdict.UNDECIDED, CourtTalk.verdict(trial), "the prosecution's juror")
            trial.reactions[trial.reactions.keys.first()] = -1
            trial.juror = Juror.SHADY_INDIVIDUAL
            assertTrue(CourtTalk.verdict(trial) != Verdict.WON, "a disagreement loses the win")
            trial.reactions.keys.forEach { trial.reactions[it] = 1 }

            CourtTalk.play(p, CourtTalk.VERDICT, CourtCases.JUDGE)
            through(p)
            assertEquals(1, CourtCases.pendingReward(p)?.id, "the reward waits at the clerk")
            assertFalse(p.inventory.contains(CourtCases.REPORT_2, 1), "the papers go")

            CourtListeners.kr(p, "gate")
            TestUtils.advanceTicks(3, false)
            assertFalse(CourtTalk.inCourt(p))
            val defence = p.skills.getExperience(Skills.DEFENCE)
            CourtTalk.play(p, CourtTalk.CLERK, CourtCases.CLERK)
            through(p)
            assertEquals(2000.0, p.skills.getExperience(Skills.DEFENCE) - defence, 0.01)
            assertTrue(CourtCases.done(p, CourtCases.case(1)!!))
            assertEquals(null, CourtCases.current(p))
            assertTrue(CourtPeople.spawned(p).isEmpty())
        }
    }

    @Test fun theMysteryBoxAndHumblePie() {
        TestUtils.getMockPlayer("court-rewards").use { p ->
            val low = CourtListeners.mysteryBox(p)
            assertTrue(ItemDefinition.forId(low.id).name != null)
            val pie = ItemDefinition.forId(CourtCases.HUMBLE_PIE)
            assertEquals("Humble pie", pie.name)
            assertTrue(pie.hasAction("eat"))
            p.inventory.add(Item(CourtCases.HUMBLE_PIE))
            setAttribute(p, "lamp", p.inventory.get(p.inventory.getSlot(Item(CourtCases.HUMBLE_PIE))))
            p.skills.setStaticLevel(Skills.COOKING, 40); p.skills.setLevel(Skills.COOKING, 40)
            val before = p.skills.getExperience(Skills.COOKING)
            content.item.LampPlugin().handleSelectionCallback(Skills.COOKING, p)
            assertEquals(400.0, p.skills.getExperience(Skills.COOKING) - before, 0.01)
            assertTrue(p.inventory.contains(2313, 1), "the pie dish is left")
        }
    }

    @Test fun theCourtsItemsNpcsAndLocsAreThe2010Ones() {
        val items = mapOf(CourtCases.SUMMONS to "Court summons", CourtCases.REPORT_1 to "Case report 1", CourtCases.ORB to "Crime scene viewing orb",
            CourtCases.GLASS to "Magnifying glass", CourtCases.MYSTERY_BOX to "Mystery box", CourtCases.WIG to "Barrister wig",
            CourtCases.GAVEL to "Gavel", CourtCases.TOP to "Barrister top", CourtCases.AFRO to "Rainbow afro", CrimeScenes.BAT to "Bat in a box")
        for ((id, name) in items) assertEquals(name, ItemDefinition.forId(id).name, "obj $id")
        assertTrue(ItemDefinition.forId(CourtCases.ORB).hasAction("view"))
        val npcs = mapOf(CourtCases.CLERK to "Clerk", CourtCases.MUGGER to "Mugger (level: 6)", CourtCases.MIME to "Mime", CourtCases.GAMDIN to "Gamdin")
        for ((id, name) in npcs) assertEquals(name, NPCDefinition.forId(id).name, "npc $id")
        assertEquals("Filing cabinet", SceneryDefinition.forId(CourtListeners.CABINET).name)
        assertTrue(SceneryDefinition.forId(CourtListeners.CABINET_OPEN).hasAction("search"))
        assertEquals(CourtListeners.CABINET, RegionManager.getObject(Location.create(2732, 3470, 0))?.id)
        // the scenes replace these where they stand
        val replaced = listOf(Location.create(3110, 3362, 2), Location.create(3054, 3376, 0), Location.create(3054, 3378, 0),
            Location.create(1924, 4996, 0), Location.create(1927, 5004, 0))
        val wrong = replaced.filter { RegionManager.getObject(it) == null }
        assertTrue(wrong.isEmpty(), "nothing to replace at $wrong")
        assertEquals("Grave", SceneryDefinition.forId(45140).name)
        assertEquals("Magical amplifier", SceneryDefinition.forId(45167).name)
    }
}
