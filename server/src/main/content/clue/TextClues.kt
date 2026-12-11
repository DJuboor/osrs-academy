package content.clue

import content.clue.ClueLevel
import content.clue.ClueScrollPlugin
import core.api.addItem
import core.api.inInventory
import core.api.removeItem
import core.api.sendInputDialogue
import core.api.sendItemDialogue
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Anagram, simple, cryptic and challenge clues: the clue names or hints at a person, and talking to them
 * with the scroll in the pack completes the step. The texts, answers and places are 2009's (the snapshot's Treasure
 * Trails guide); a clue is here when its person is one NPC with a spawn in this world. Each takes one of the cache's
 * clue scroll items no other clue uses. The scroll's text shows on 345, as an emote clue's does.
 *  - anagram: "This anagram reveals who to speak to next"; in 2009 some asked a challenge question, some gave a puzzle box;
 *  - challenge: the person hands over a challenge scroll with [Clue.question] (Read shows it); the next talk takes the
 *    answer, a number; a wrong one changes nothing;
 *  - puzzle box: a hard clue's person hands over a [PuzzleBox]; talking again with it solved is the step.
 * The zone around the person ([Clue.zone], their spawn and ten tiles) is where the talk is caught, before their own dialogue.
 */
class TextClues(val clue: Clue?) : ClueScrollPlugin(clue?.let { "text-clue-" + it.id }, clue?.id ?: -1, clue?.level, 345, *(clue?.let { arrayOf(it.zone) } ?: emptyArray())) {
    constructor() : this(null)

    enum class Kind { ANAGRAM, SIMPLE, CRYPTIC }

    class Clue(val id: Int, val level: ClueLevel, val kind: Kind, val text: String, val person: String, val npcs: IntArray, val zone: ZoneBorders,
               val question: String? = null, val answers: IntArray = IntArray(0)) {
        /** What the scroll reads, broken into the window's lines. */
        fun scroll(): String = wrap(if (kind == Kind.ANAGRAM) "This anagram reveals who to speak to next: ${text.uppercase()}" else text)
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        for (c in CLUES) register(TextClues(c))
        @Suppress("UNCHECKED_CAST")
        return this as Plugin<Any>
    }

    override fun read(player: Player) {
        for (i in 1 until 9) player.packetDispatch.sendString("", interfaceId, i)
        super.read(player)
        player.packetDispatch.sendString(clue?.scroll() ?: "", interfaceId, 1)
    }

    override fun interact(e: Entity, target: Node, option: Option): Boolean {
        val c = clue
        if (c == null || e !is Player || target !is NPC || target.id !in c.npcs || !option.name.equals("talk-to", true) || !inInventory(e, clueId))
            return super.interact(e, target, option)
        if (c.question == null && c.level == ClueLevel.HARD) {
            // 2009: a hard clue's person hands over a puzzle box; the step is done when it comes back solved
            val box = PuzzleBox.held(e)
            when {
                box == null -> if (PuzzleBox.give(e)) sendItemDialogue(e, PuzzleBox.held(e)!!, "${target.name} has given you a puzzle box!")
                               else sendMessage(e, "You need a free space for ${target.name}'s puzzle box.")
                PuzzleBox.solved(e, box) -> { PuzzleBox.takeBack(e, box); solve(e) }
                else -> sendNPCDialogue(e, target.id, "You haven't solved the puzzle yet!")
            }
            return true
        }
        if (c.question == null) {
            solve(e)
            return true
        }
        val scroll = challengeScroll(c)
        if (!inInventory(e, scroll)) {
            // 2009: the person hands over a challenge scroll with the question; the answer is given on the next talk
            if (!addItem(e, scroll)) { sendMessage(e, "You need a free space for ${target.name}'s challenge scroll."); return true }
            sendItemDialogue(e, scroll, "${target.name} has given you a challenge scroll!")
            return true
        }
        sendInputDialogue(e, true, "${target.name}'s question: your answer?") { value ->
            if (value.toString().toIntOrNull()?.let { it in c.answers } == true) { removeItem(e, scroll); solve(e) }
            else sendNPCDialogue(e, target.id, "No, that's not it. Come back when you know the answer.")
        }
        return true
    }

    private fun solve(player: Player) {
        if (!inInventory(player, clueId)) return
        reward(player)
        sendItemDialogue(player, Items.CASKET_405, "You've been given a casket!")
    }

    companion object {
        /** The cache's challenge scroll items, one for each clue that asks a question, in the table's order. */
        val CHALLENGE_SCROLLS = intArrayOf(2842, 2844, 2846, 2850, 2852, 2854, 7269, 7271, 7273, 7275, 7277, 7279, 7281, 7283, 7285)

        fun challengeScroll(c: Clue): Int = CHALLENGE_SCROLLS[CLUES.filter { it.question != null }.indexOf(c)]

        /** Reading a challenge scroll shows its question, as the clue window shows a clue. */
        fun readChallenge(player: Player, scroll: Int): Boolean {
            val c = CLUES.filter { it.question != null }.getOrNull(CHALLENGE_SCROLLS.indexOf(scroll)) ?: return false
            for (i in 1 until 9) player.packetDispatch.sendString("", 345, i)
            player.interfaceManager.open(core.game.component.Component(345))
            player.packetDispatch.sendString(wrap(c.question!!), 345, 1)
            return true
        }

        /** Breaks [text] into lines of at most [width] characters, joined as the clue window wants them. */
        fun wrap(text: String, width: Int = 30): String {
            val lines = ArrayList<StringBuilder>()
            for (word in text.split(' ')) {
                if (lines.isEmpty() || lines.last().length + 1 + word.length > width) lines.add(StringBuilder(word))
                else lines.last().append(' ').append(word)
            }
            return lines.joinToString("<br><br>")
        }

        val CLUES = listOf(
        Clue(3542, ClueLevel.MEDIUM, Kind.ANAGRAM, "A Bas", "Saba", intArrayOf(1070), ZoneBorders(2259, 4748, 2279, 4768)),
        Clue(3544, ClueLevel.HARD, Kind.ANAGRAM, "Ace Match Elm", "Cam The Camel", intArrayOf(2812), ZoneBorders(3286, 3217, 3306, 3237)),
        Clue(3546, ClueLevel.MEDIUM, Kind.ANAGRAM, "Aha Jar", "Jaraah", intArrayOf(962), ZoneBorders(3352, 3266, 3372, 3286)),
        Clue(3548, ClueLevel.HARD, Kind.ANAGRAM, "A Zen She", "Zenesha", intArrayOf(589), ZoneBorders(2650, 3281, 2670, 3301)),
        Clue(3550, ClueLevel.MEDIUM, Kind.ANAGRAM, "Arc O Line", "Caroline", intArrayOf(696), ZoneBorders(2706, 3293, 2726, 3313), "How many fishermen are there on the fishing platform?", intArrayOf(11)),
        Clue(3552, ClueLevel.MEDIUM, Kind.ANAGRAM, "Are Col", "Oracle", intArrayOf(746), ZoneBorders(3000, 3492, 3020, 3512), "If x is 15 and y is 3, what is 3x + y?", intArrayOf(48)),
        Clue(3554, ClueLevel.MEDIUM, Kind.ANAGRAM, "Bail Trims", "Brimstail", intArrayOf(171), ZoneBorders(2399, 9807, 2419, 9827), "What is 19 to the power of 3?", intArrayOf(6859)),
        Clue(3556, ClueLevel.MEDIUM, Kind.ANAGRAM, "By Look", "Bolkoy", intArrayOf(471), ZoneBorders(2516, 3150, 2536, 3170), "How many flowers are in the clearing below this platform?", intArrayOf(13)),
        Clue(3558, ClueLevel.MEDIUM, Kind.ANAGRAM, "C on game hoc", "Gnome Coach", intArrayOf(2802), ZoneBorders(2396, 3488, 2416, 3508), "How many gnomes on the gnome ball field have red patches on their uniforms?", intArrayOf(6)),
        Clue(3560, ClueLevel.MEDIUM, Kind.ANAGRAM, "Dt Run B", "Brundt The Chieftain", intArrayOf(1294), ZoneBorders(2648, 3663, 2668, 3683), "How many people are waiting for the next bard to perform?", intArrayOf(4)),
        Clue(3562, ClueLevel.MEDIUM, Kind.ANAGRAM, "El Ow", "Lowe", intArrayOf(550), ZoneBorders(3222, 3413, 3242, 3433)),
        Clue(3564, ClueLevel.MEDIUM, Kind.ANAGRAM, "Err Cure It", "Recruiter", intArrayOf(720), ZoneBorders(2532, 3296, 2552, 3316), "How many houses have a cross on the door?", intArrayOf(20)),
        Clue(3566, ClueLevel.MEDIUM, Kind.ANAGRAM, "Goblin Kern", "King Bolren", intArrayOf(469), ZoneBorders(2532, 3159, 2552, 3179)),
        Clue(3568, ClueLevel.HARD, Kind.ANAGRAM, "Gulag Run", "Uglug Nar", intArrayOf(2039), ZoneBorders(2432, 3039, 2452, 3059)),
        Clue(3570, ClueLevel.MEDIUM, Kind.ANAGRAM, "Halt Us", "Luthas", intArrayOf(379), ZoneBorders(2929, 3146, 2949, 3166)),
        Clue(3572, ClueLevel.HARD, Kind.ANAGRAM, "I Eat Its Chart Hints Do U", "Shiratti The Custodian", intArrayOf(3044), ZoneBorders(3418, 2918, 3438, 2938)),
        Clue(3573, ClueLevel.HARD, Kind.ANAGRAM, "Land Doomd", "Odd Old Man", intArrayOf(3670), ZoneBorders(3351, 3495, 3371, 3515)),
        Clue(3574, ClueLevel.MEDIUM, Kind.ANAGRAM, "Lark In Dog", "King Roald", intArrayOf(648), ZoneBorders(3210, 3461, 3230, 3481)),
        Clue(3579, ClueLevel.HARD, Kind.ANAGRAM, "Or Zinc Fumes Ward", "Wizard Frumscone", intArrayOf(460), ZoneBorders(2580, 9478, 2600, 9498)),
        Clue(3580, ClueLevel.MEDIUM, Kind.ANAGRAM, "Peaty Pert", "Party Pete", intArrayOf(659), ZoneBorders(3042, 3363, 3062, 3383)),
        Clue(3582, ClueLevel.HARD, Kind.ANAGRAM, "Profs Lose Wrong Pie", "Professor Onglewip", intArrayOf(4585), ZoneBorders(3105, 3150, 3125, 3170)),
        Clue(3584, ClueLevel.MEDIUM, Kind.ANAGRAM, "R Ak Mi", "Karim", intArrayOf(543), ZoneBorders(3262, 3172, 3282, 3192), "I have 16 kebabs, I eat one myself and share the rest equally between 3 friends. How many do they have each?", intArrayOf(5)),
        Clue(3586, ClueLevel.HARD, Kind.ANAGRAM, "Sequin Dirge", "Queen Sigrid", intArrayOf(1359), ZoneBorders(2602, 3865, 2622, 3885)),
        Clue(3588, ClueLevel.MEDIUM, Kind.ANAGRAM, "Snah", "Hans", intArrayOf(0), ZoneBorders(3211, 3208, 3231, 3228)),
        Clue(3592, ClueLevel.EASY, Kind.SIMPLE, "Speak to Arhein in Catherby", "Arhein", intArrayOf(563), ZoneBorders(2793, 3420, 2813, 3440)),
        Clue(3594, ClueLevel.EASY, Kind.SIMPLE, "Speak to Doric who lives north of Falador", "Doric", intArrayOf(284), ZoneBorders(2943, 3440, 2963, 3460)),
        Clue(3596, ClueLevel.EASY, Kind.SIMPLE, "Speak to Donovan the Family Handyman", "Donovan The Family Handyman", intArrayOf(806), ZoneBorders(2735, 3566, 2755, 3586)),
        Clue(3598, ClueLevel.EASY, Kind.SIMPLE, "Speak to Ellis in Al Kharid.", "Ellis", intArrayOf(2824), ZoneBorders(3265, 3183, 3285, 3203)),
        Clue(3599, ClueLevel.EASY, Kind.SIMPLE, "Speak to Gaius in Taverley.", "Gaius", intArrayOf(586), ZoneBorders(2874, 3440, 2894, 3460)),
        Clue(3601, ClueLevel.EASY, Kind.SIMPLE, "Speak to Hajedy", "Hajedy", intArrayOf(510), ZoneBorders(2770, 3201, 2790, 3221)),
        Clue(3602, ClueLevel.EASY, Kind.SIMPLE, "Speak to Hans", "Hans", intArrayOf(0), ZoneBorders(3211, 3208, 3231, 3228)),
        Clue(3604, ClueLevel.MEDIUM, Kind.SIMPLE, "Speak to Hazelmere", "Hazelmere", intArrayOf(669), ZoneBorders(2668, 3076, 2688, 3096)),
        Clue(3605, ClueLevel.EASY, Kind.SIMPLE, "Speak to Kangai Mau", "Kangai Mau", intArrayOf(846), ZoneBorders(2777, 3174, 2797, 3194)),
        Clue(3607, ClueLevel.EASY, Kind.SIMPLE, "Speak to Roavar", "Roavar", intArrayOf(1042), ZoneBorders(3485, 3459, 3505, 3479)),
        Clue(3609, ClueLevel.EASY, Kind.SIMPLE, "Speak to Ulizius", "Ulizius", intArrayOf(1054), ZoneBorders(3434, 3449, 3454, 3469)),
        Clue(3610, ClueLevel.EASY, Kind.SIMPLE, "Talk to Zeke in Al Kharid", "Zeke", intArrayOf(541), ZoneBorders(3278, 3180, 3298, 3200)),
        Clue(3611, ClueLevel.MEDIUM, Kind.CRYPTIC, "'A bag belt only?' he asked his balding brothers", "Abbot Langley", intArrayOf(801), ZoneBorders(3048, 3475, 3068, 3495)),
        Clue(3612, ClueLevel.HARD, Kind.CRYPTIC, "Citric Cellar", "Heckel Funch", intArrayOf(603), ZoneBorders(2481, 3478, 2501, 3498)),
        Clue(3613, ClueLevel.HARD, Kind.CRYPTIC, "My name is like a tree, yet it is spelt with a \"g\", come see the fur, which is right near me", "Wilough", intArrayOf(783), ZoneBorders(3211, 3425, 3231, 3445)),
        Clue(3616, ClueLevel.HARD, Kind.CRYPTIC, "The Keeper of Melzars...Spare? Skeleton? Anar?", "Oziach", intArrayOf(747), ZoneBorders(3059, 3506, 3079, 3526)),
        )
    }
}

/** Read on a challenge scroll (TextClues.readChallenge). */
class ChallengeScrollListener : core.game.interaction.InteractionListener {
    override fun defineListeners() {
        on(TextClues.CHALLENGE_SCROLLS, core.game.interaction.IntType.ITEM, "read") { player, node ->
            TextClues.readChallenge(player, node.id)
        }
    }
}
