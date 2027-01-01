package content.area.varrock

import core.api.*
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * The Natural History exhibit in the museum's basement: Orlando Smith's quiz (three right answers on each of the
 * fourteen plaques, 2 kudos each, then 1,000 Hunter and Slayer experience from him), the natural historians' lectures
 * at each display, and the buttons that set the displays moving.
 */
object NaturalHistory {
    const val IFACE = 533
    private const val NUMBER = 25
    private const val CREATURE_TEXT = 26
    private const val QUIZ_TEXT = 27
    private const val QUESTION = 28
    private val ANSWERS = intArrayOf(29, 30, 31)
    private val WRONG = intArrayOf(21, 22, 23)
    /**
     * The screen's picture of each display case, by component: 530 leaves the components empty (model -1) and keeps the
     * cases, animal and all, as models 25547-25566, which nothing else uses. The sea slugs' case is in four parts, each
     * the size of its component's box.
     */
    private val MODELS = mapOf(2 to 25547, 3 to 25548, 4 to 25550, 5 to 25551, 6 to 25552, 7 to 25554, 8 to 25557, 9 to 25555,
        10 to 25560, 11 to 25558, 12 to 25559, 13 to 25739, 14 to 25741, 15 to 25740, 16 to 25561, 17 to 25562, 18 to 25563,
        19 to 25564, 20 to 25565)
    private const val ATTR_OPEN = "vm:quiz:open"
    private const val ATTR_QUESTION = "vm:quiz:question"

    fun display(plaque: Int) = MuseumData.QUIZ.firstOrNull { it.plaque == plaque }
    // the quiz's own state is saved attributes: OSRS's varbits for it (3662-3692) are not in this cache, where each reads
    // one bit of varp 0, so a right answer would wipe "agreed" and no display count past one
    private const val AGREED = "/save:vm:nathis:agreed"
    private const val REWARDED = "/save:vm:nathis:rewarded"
    fun right(player: Player, d: Display) = getAttribute(player, "/save:vm:quiz:right:${d.key}", 0)
    fun done(player: Player, d: Display) = right(player, d) >= 3
    fun allDone(player: Player) = MuseumData.QUIZ.all { done(player, it) }
    private fun answered(player: Player, d: Display) = getAttribute(player, "/save:vm:quiz:${d.key}", 0)

    fun agree(player: Player) = setAttribute(player, AGREED, true)

    fun study(player: Player, plaque: Int) {
        val d = display(plaque) ?: return
        if (!getAttribute(player, AGREED, false)) {
            sendMessage(player, "This looks like some sort of quiz. I wonder if I can take part...")
            return
        }
        setAttribute(player, ATTR_OPEN, d.key)
        if (!done(player, d)) {
            val mask = answered(player, d)
            val pool = d.questions.indices.filter { mask and (1 shl it) == 0 }.ifEmpty { d.questions.indices.toList() }
            setAttribute(player, ATTR_QUESTION, pool.random())
        }
        openInterface(player, IFACE)
    }

    fun draw(player: Player) {
        val d = MuseumData.QUIZ.firstOrNull { it.key == getAttribute(player, ATTR_OPEN, "") } ?: return
        for ((c, model) in MODELS) {
            setComponentVisibility(player, IFACE, c, c !in d.models)
            if (c in d.models) player.packetDispatch.sendModelOnInterface(model, IFACE, c, 0)
        }
        for (c in WRONG) setComponentVisibility(player, IFACE, c, true)
        setInterfaceText(player, d.number.toString(), IFACE, NUMBER)
        if (done(player, d)) {
            setComponentVisibility(player, IFACE, QUIZ_TEXT, true)
            setComponentVisibility(player, IFACE, CREATURE_TEXT, false)
            setInterfaceText(player, "${d.common}<br>${d.scientific}", IFACE, CREATURE_TEXT)
            return
        }
        val q = d.questions[getAttribute(player, ATTR_QUESTION, 0)]
        setComponentVisibility(player, IFACE, CREATURE_TEXT, true)
        setComponentVisibility(player, IFACE, QUIZ_TEXT, false)
        setInterfaceText(player, q.text, IFACE, QUESTION)
        q.answers.forEachIndexed { i, a -> setInterfaceText(player, a, IFACE, ANSWERS[i]) }
    }

    fun answer(player: Player, button: Int) {
        val d = MuseumData.QUIZ.firstOrNull { it.key == getAttribute(player, ATTR_OPEN, "") } ?: return
        if (done(player, d)) return
        val qi = getAttribute(player, ATTR_QUESTION, 0)
        val picked = ANSWERS.indexOf(button)
        if (picked < 0) return
        closeInterface(player)
        if (picked != d.questions[qi].correct) {
            animate(player, Animation(6381))
            sendNPCDialogue(player, NPCs.ORLANDO_SMITH_5965, "Hmm, I don't think that's right, mate. Try again.")
            return
        }
        setAttribute(player, "/save:vm:quiz:${d.key}", answered(player, d) or (1 shl qi))
        setAttribute(player, "/save:vm:quiz:right:${d.key}", right(player, d) + 1)
        if (!done(player, d)) {
            sendNPCDialogue(player, NPCs.ORLANDO_SMITH_5965, "Nice job, mate. That looks about right.")
            return
        }
        animate(player, Animation(6382))
        Kudos.add(player, 2)
        val lines = mutableListOf("Nice job, mate. That looks about right.", "Bonza, mate! I think that's all of them.")
        if (allDone(player)) {
            lines += "Well done, mate. You finished all of the displays."
            lines += "Come over and have a chat with me. I might have something for you."
        }
        openDialogue(player, Script(lines.map { Say(NPCs.ORLANDO_SMITH_5965, it) }))
    }

    private fun o(player: Player, vararg raw: String) = lines(player, NPCs.ORLANDO_SMITH_5965, raw.toList())

    fun orlando(player: Player): List<Step> {
        val diary: Step = Act { p ->
            if (Kudos.total(p) >= 153 && !p.achievementDiaryManager.hasCompletedTask(DiaryType.VARROCK, 2, 4))
                p.achievementDiaryManager.finishTask(p, DiaryType.VARROCK, 2, 4)
        }
        if (getAttribute(player, REWARDED, false))
            return listOf(diary) + o(player, "N|Thanks for all your help, mate. Hope you enjoy the museum!")
        if (!getAttribute(player, AGREED, false)) return listOf(diary) + o(player,
            "N|G'day there, mate.", "P|Good day. Are you alright? You look a little lost.",
            "N|Well, mate, to tell you the truth, I think I've come a gutser with these displays.", "P|Come a what?",
            "N|Gutser and no mistake. Me boss asked me to put together a quiz for the visitors.",
            "N|But to be deadset with you, I wasn't paying much attention to me boss over there and I've done a bit of a rush job.",
            "P|You mean the natural historian?", "N|Yep, that's the bloke. Say, mate, you do me a favour?", "P|Perhaps. What do you need?",
            "N|Well, you look like a pretty smart cobber. Could you take a look at the display plaques and give 'em a runthrough?"
        ) + Choose("Select an Option", listOf(
            "Sure thing." to { o(player, "P|Sure thing.", "N|Bonza, mate! I reckon three questions per case should be bang to rights.",
                "N|Take a gander at each case and I'll look over your shoulder to give some advice.", "P|Will do.") + Act { agree(it) } },
            "No thanks I'm too busy." to { o(player, "P|No thanks. I'm too busy.", "N|Fair dinkum mate. I'm sure I'll get someone else to help me.") },
        ))
        if (allDone(player)) return listOf(diary) + o(player, "N|G'day there, mate. How're the display cases coming along?",
            "P|All done. I've corrected the mistakes.", "N|Beaut' mate! That's the best news I've had all day.", "P|Glad I could help.",
            "N|Right, I'll have a chat to me boss over there and let him know you've helped me out.",
            "N|You know, with all this new information you've absorbed, I reckon you can say you're more experienced in Slaying and Hunting now."
        ) + Act { p ->
            if (!getAttribute(p, REWARDED, false)) {
                setAttribute(p, REWARDED, true)
                p.skills.addExperienceAsListed(Skills.SLAYER, 1000.0)
                p.skills.addExperienceAsListed(Skills.HUNTER, 1000.0)
            }
        } + o(player, "P|Oh, thank you very much.", "N|No worries, mate. You take care now.", "P|Goodbye.")
        if (MuseumData.QUIZ.none { right(player, it) > 0 }) return listOf(diary) + o(player,
            "N|G'day there, mate. How're the display cases coming along?", "P|I haven't had the chance to take a look yet.",
            "N|No worries, mate; just have a go when you can.", "P|Will do.")
        return listOf(diary) + o(player, "N|G'day there, mate. How're the display cases coming along?",
            "P|I'm getting there. I still have a few left to do.", "N|Bonza, mate. You're doing a great job so far.",
            "P|Righty ho! I'll get back and finish the rest.", "N|Good luck!")
    }

    // ---- The natural historians' lectures ----

    private val LECTURE_ANIMAL = mapOf("lizards" to "LIZARD", "tortoises" to "TORTOISE", "dragons" to "DRAGON", "wyverns" to "WYVERN",
        "snails" to "SNAIL", "monkeys" to "MONKEY", "sea slugs" to "SEASLUG", "snakes" to "SNAKE", "terrorbirds" to "TERRORBIRD",
        "the Kalphite Queen" to "KALPHITE", "camels" to "CAMEL", "leeches" to "LEECH", "moles" to "MOLE", "penguins" to "PENGUIN")
    /** The historian's pose for each creature (VM_NATURAL_HISTORIAN_*). */
    private val POSE = mapOf("DRAGON" to 6396, "PENGUIN" to 6397, "SNAIL" to 6398, "LIZARD" to 6399, "MONKEY" to 6400, "SNAKE" to 6401,
        "MOLE" to 6402, "CAMEL" to 6403, "WYVERN" to 6404, "LEECH" to 6405, "SEASLUG" to 6406, "KALPHITE" to 6407, "TORTOISE" to 6408, "TERRORBIRD" to 6409)

    private fun section(npc: NPC): String {
        val l = npc.location
        return when {
            l.y >= 4970 -> "northern"
            l.y <= 4945 -> "southern"
            l.x <= 1750 -> "western"
            else -> "eastern"
        }
    }

    private fun h(player: Player, npc: NPC, raw: List<String>) = lines(player, npc.id, raw)

    fun historian(player: Player, npc: NPC): List<Step> {
        val first = !getAttribute(player, "/save:vm:historian-met", false)
        val intro = if (first) h(player, npc, listOf("N|Hello there and welcome to the Natural History exhibit of the Varrock Museum!",
            "P|Hello. So what is it you do here?", "N|Well, we look after all of the research in this section.",
            "N|When I'm not doing that, I'm teaching people like yourself about how wonderful the natural world is.",
            "P|Nice. So then, I've got a few questions for you.", "N|Well, fire away and I'll give you an insight into the exciting world of animals.")) +
            Act { setAttribute(it, "/save:vm:historian-met", true) }
        else h(player, npc, listOf("N|Hello again, @sir, how can I help you on this fine day?", "P|I was hoping you could tell me about something."))
        val lectures = MuseumData.LECTURES[section(npc)] ?: emptyList()
        val options = lectures.map { lec -> lec.option to { lecture(player, npc, lec) } }.toMutableList()
        if (options.none { it.first.startsWith("That's enough") }) options += "That's enough education for one day." to { h(player, npc, listOf("P|That's enough education for one day.")) }
        return intro + Choose("Select an Option", options)
    }

    private fun lecture(player: Player, npc: NPC, lec: Lecture): List<Step> {
        val animal = LECTURE_ANIMAL.entries.firstOrNull { lec.option.contains(it.key) }?.value
        val asked = listOf(Say(PLAYER, lec.asked))
        if (animal == null || lec.lines.size < 3) return asked + lec.lines.map { Say(npc.id, fill(player, it)) }
        val d = MuseumData.QUIZ.first { it.key == animal }
        val pose = POSE[animal] ?: -1
        val back = Location.create(player.location)
        val home = Location.create(npc.location)
        val stand = Location.create(d.location().x, d.location().y - if (d.location().y > 4960) 2 else -2, 0)
        val talk = lec.lines.drop(2).map { line -> listOf(Act { _ -> if (pose != -1) animate(npc, Animation(pose)) }, Say(npc.id, fill(player, line))) }.flatten()
        return asked + lec.lines.take(2).map { Say(npc.id, fill(player, it)) } + Act { p ->
            // The lecture is given at the display: the visitor and the historian stand before its plaque.
            teleport(p, stand)
            teleport(npc, Location.create(stand.x + 1, stand.y, 0))
            p.faceLocation(d.location()); npc.faceLocation(d.location())
        } + talk + Act { p ->
            teleport(p, back)
            teleport(npc, home)
        }
    }

    private fun Display.location(): Location = when (key) {
        "LIZARD" -> Location(1743, 4978); "TORTOISE" -> Location(1753, 4978); "DRAGON" -> Location(1768, 4978); "WYVERN" -> Location(1778, 4978)
        "CAMEL" -> Location(1737, 4963); "LEECH" -> Location(1744, 4963); "MOLE" -> Location(1735, 4957); "PENGUIN" -> Location(1742, 4957)
        "SNAIL" -> Location(1776, 4963); "SNAKE" -> Location(1783, 4963); "MONKEY" -> Location(1774, 4957); "SEASLUG" -> Location(1781, 4957)
        "TERRORBIRD" -> Location(1755, 4940); else -> Location(1762, 4938)
    }

    // ---- The display buttons: each sets its creature moving for a while. ----
    /** Button -> (display NPC or scenery id, its animation). Snake and Kalphite Queen are scenery. */
    val BUTTONS = mapOf(
        24590 to (NPCs.LIZARD_DISPLAY_5975 to 6436), 24591 to (NPCs.BATTLE_TORTOISE_DISPLAY_5981 to 6448),
        24592 to (NPCs.DRAGON_DISPLAY_5979 to 6446), 24593 to (NPCs.WYVERN_DISPLAY_5980 to 6444),
        24594 to (NPCs.CAMEL_DISPLAY_5977 to 6440), 24595 to (NPCs.LEECH_DISPLAY_5971 to 6428),
        24596 to (NPCs.MOLE_DISPLAY_5982 to 6450), 24597 to (NPCs.PENGUIN_DISPLAY_5976 to 6438),
        24598 to (NPCs.SNAIL_DISPLAY_5973 to 6430), 24599 to (-24569 to 6452),
        24600 to (NPCs.MONKEY_DISPLAY_5974 to 6434), 24601 to (NPCs.SEA_SLUGS_DISPLAY_5972 to 6432),
        24602 to (NPCs.TERRORBIRD_DISPLAY_5978 to 6442), 24603 to (0 to 6476),
    )

    private fun near(c: Location, r: Int) = (-r..r).flatMap { dx -> (-r..r).mapNotNull { dy -> core.game.world.map.RegionManager.getObject(c.x + dx, c.y + dy, c.z) } }

    fun push(player: Player, button: core.game.node.scenery.Scenery) {
        val (target, anim) = BUTTONS[button.id] ?: return
        animate(player, Animation(832))
        // The cogs beside the case turn.
        near(button.location, 6).filter { it.id in 24571..24587 }
            .minByOrNull { it.location.getDistance(button.location) }?.let { animateScenery(it, 6427) }
        when {
            target > 0 -> findLocalNPCs(player, intArrayOf(target), 12).minByOrNull { it.location.getDistance(button.location) }?.let { animate(it, Animation(anim)) }
            else -> near(button.location, 8)
                .filter { s -> if (target < 0) s.id == -target else s.name.contains("Kalphite", true) }
                .minByOrNull { it.location.getDistance(button.location) }?.let { animateScenery(it, anim) }
        }
    }
}

class NaturalHistoryListener : InteractionListener {
    override fun defineListeners() {
        on(MuseumData.QUIZ.map { it.plaque }.toIntArray(), IntType.SCENERY, "study") { player, node ->
            NaturalHistory.study(player, node.id)
            return@on true
        }
        on(NPCs.ORLANDO_SMITH_5965, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, Script(NaturalHistory.orlando(player)), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.NATURAL_HISTORIAN_5966, NPCs.NATURAL_HISTORIAN_5967, NPCs.NATURAL_HISTORIAN_5968, NPCs.NATURAL_HISTORIAN_5969), IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, Script(NaturalHistory.historian(player, node as NPC)), node)
            return@on true
        }
        on(NaturalHistory.BUTTONS.keys.toIntArray(), IntType.SCENERY, "push") { player, node ->
            NaturalHistory.push(player, node.asScenery())
            return@on true
        }
    }

}

class NaturalHistoryInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        onOpen(NaturalHistory.IFACE) { player, _ ->
            NaturalHistory.draw(player)
            return@onOpen true
        }
        on(NaturalHistory.IFACE) { player, _, _, buttonID, _, _ ->
            NaturalHistory.answer(player, buttonID)
            return@on true
        }
    }
}
