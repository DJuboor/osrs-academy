package content.quest.curseofarrav

import content.data.Quests
import content.quest.curseofarrav.CurseOfArrav.Companion as Q
import content.quest.curseofarrav.ArravIds as I
import content.quest.whileguthixsleeps.WgsDialogue
import content.quest.whileguthixsleeps.WgsHooks
import content.quest.whileguthixsleeps.WgsItem
import content.quest.whileguthixsleeps.WgsTranscript
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.world.map.Location

/**
 * Who says what in The Curse of Arrav: each talk-to picks a section of the RuneScape Wiki's transcript
 * (`data/academy/transcripts/curse_of_arrav.wikitext`) by stage and plays it through [WgsDialogue]; what a line does hangs
 * on its text here. Ali the Wise and Senliten belong to Missing My Mummy, Hartwin to Defender of Varrock: their
 * handlers ask [answer] first.
 */
object ArravTalk : WgsHooks {
    val BOOK: Map<String, List<WgsItem>> by lazy { WgsTranscript.read("curse_of_arrav.wikitext" to "") }

    private const val ALI = "Talking to Ali the Wise"
    private const val RETURN = "Returning to Nardah"
    private const val SENLITEN = "Talking to Senliten"
    private const val PLAN = "Devising a Plan"

    /** The NPC the current conversation is with: the head for its speaker's name. */
    private var talking = I.ALI_NARDAH

    override fun speaker(name: String): Int = when (name.substringBefore(" (")) {
        "Arrav" -> I.ARRAV_TALK
        "Hartwin" -> I.HARTWIN
        "Macaw" -> 6851
        else -> talking
    }

    /** Plays a section; with no [npc] (a loc's or an item's boxes) the last speaker's head stays. */
    fun play(player: Player, key: String, npc: NPC?, from: String? = null, until: String? = null) {
        if (BOOK[key].isNullOrEmpty()) return
        if (npc != null) talking = npc.id
        openDialogue(player, WgsDialogue(key, this, from, until, BOOK), npc ?: player)
    }

    fun isAli(id: Int) = id == I.ALI_NARDAH || id == I.ALI_DESERT
    fun isSenliten(id: Int) = id in I.SENLITEN_MIN..I.SENLITEN_MAX

    /** True when the quest had something to say to this NPC. */
    @JvmStatic
    fun answer(player: Player, npc: NPC): Boolean {
        val s = Q.stage(player)
        val key = when {
            isAli(npc.id) -> when {
                s == 0 -> if (Q.meetsRequirements(player)) ALI else return false
                s < Q.PLANS -> "$ALI/Talking to Ali the Wise again"
                s == Q.PLANS -> if (inInventory(player, I.BASE_PLANS)) RETURN else "$ALI/Talking to Ali the Wise again"
                s == Q.SHOWN_PLANS -> "$RETURN/Talking to Ali the Wise again"
                s == Q.JAR -> if (inInventory(player, I.FULL_JAR)) "$PLAN/Talking to Ali the Wise once the jar is prepared" else "$RETURN/Talking to Ali the Wise again"
                s == Q.PLAN -> "$PLAN/Talking to Ali the Wise again"
                s == Q.HEART -> if (inInventory(player, I.HEART_JAR) || getAttribute(player, HEART_GIVEN, false)) "Mission complete" else "$PLAN/Talking to Ali the Wise again"
                else -> return false
            }
            isSenliten(npc.id) -> when (s) {
                Q.SHOWN_PLANS -> SENLITEN
                in Q.JAR until Q.COMPLETE -> "$SENLITEN/Talking to Senliten again"
                else -> return false
            }
            npc.id == I.ARRAV_TALK -> if (s == Q.STARTED) "Confronting Arrav" else return false
            npc.id == I.HARTWIN -> if (s in Q.PLAN until Q.COMPLETE) "$PLAN/Talking to Hartwin" else return false
            else -> return false
        }
        val until = if (key == RETURN) "Looking at the plans it seems" else if (key == "Mission complete") "Congratulations!" else null
        play(player, key, npc, until = until)
        return true
    }

    /** Any form of Senliten's jar, filled or not. */
    fun ownsJar(p: Player) = intArrayOf(I.EMPTY_JAR, I.OIL_JAR, I.OIL_BERRIES_JAR, I.FULL_JAR, I.HEART_JAR).any { hasAnItem(p, it).container != null }

    override fun cond(player: Player, key: String, text: String): Boolean = when {
        text.startsWith("If Troll Romance has been completed") -> isQuestComplete(player, Quests.TROLL_ROMANCE)
        text.startsWith("If the player does not have at least one free inventory space") -> freeSlots(player) < 1
        text.startsWith("If the player has at least one free inventory space") -> freeSlots(player) >= 1
        text.startsWith("If the player does not own the empty canopic jar") -> !ownsJar(player)
        text.startsWith("If the player owns the empty canopic jar") -> ownsJar(player)
        text.startsWith("If the player has a macaw summoned") -> familiar(player) in 6851..6852
        text.startsWith("If the player has a ravenous locust summoned") -> familiar(player) in 7372..7373
        text.startsWith("If the player has already the code key") -> hasAnItem(player, I.CODE_KEY).container != null
        text.startsWith("If the player has already some decoder strips") -> hasAnItem(player, I.DECODER_STRIPS).container != null
        text.startsWith("If the player has already some notes") -> hasAnItem(player, I.NOTES_KZ).container != null
        else -> false
    }

    fun familiar(p: Player): Int = if (p.familiarManager.hasFamiliar()) p.familiarManager.familiar.id else -1

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
        if (label == "Accept Quest" && Q.stage(player) == 0) {
            player.questRepository.getQuest(Quests.THE_CURSE_OF_ARRAV).start(player)
        }
        return null
    }

    override fun event(dialogue: WgsDialogue, text: String) {
        val p = dialogue.who
        when {
            text == "Arrav attacks." -> dialogue.after = { ArravFight.begin(p, dialogue.npc) }
            text.startsWith("Arrav teleports away") -> dialogue.after = { ArravFight.release(p) }
            text == "You find a key and some plans attached to the back of the tapestry." -> {
                if (!inInventory(p, I.BASE_PLANS)) addItemOrDrop(p, I.BASE_PLANS)
                if (!inInventory(p, I.BASE_KEY)) addItemOrDrop(p, I.BASE_KEY)
                Q.setStage(p, Q.PLANS)
            }
            text == "The mummy hands you a canopic jar." -> {
                if (!ownsJar(p)) addItemOrDrop(p, I.EMPTY_JAR)
                if (Q.stage(p) == Q.SHOWN_PLANS) Q.setStage(p, Q.JAR)
            }
            text.startsWith("Screen fade out/in. The player appears at the Chaos Temple") -> dialogue.after = {
                teleport(p, CHAOS_TEMPLE, TeleportManager.TeleportType.INSTANT)
            }
            text == "You hand the heart over to Ali." -> if (removeItem(p, I.HEART_JAR)) setAttribute(p, HEART_GIVEN, true)
        }
    }

    /** Ali has the heart, should the player walk off before he has had his say. */
    private const val HEART_GIVEN = "/save:coa:heart-given"
    val CHAOS_TEMPLE: Location = Location.create(3240, 3604, 0)

    override fun ended(player: Player, key: String) {
        when (key) {
            RETURN -> if (Q.stage(player) == Q.PLANS) ArravScenes.PlansCutscene(player).start()
            "$PLAN/Talking to Ali the Wise once the jar is prepared" -> Q.setStage(player, Q.PLAN)
            "Navigating the base/Entering the pipe at the end of the sewers" -> Heist.throughPipe(player)
            "Mission complete" -> if (Q.stage(player) == Q.HEART && !inInventory(player, I.HEART_JAR)) {
                player.questRepository.getQuest(Quests.THE_CURSE_OF_ARRAV).finish(player)
            }
        }
    }

    /** After Ali's walk through the plans: the rest of his talk, and the next step. */
    fun afterPlans(player: Player, ali: NPC?) {
        Q.setStage(player, Q.SHOWN_PLANS)
        talking = I.ALI_NARDAH
        play(player, RETURN, ali, from = "Well, that sounds an awful lot")
    }

    /** A section's lines, for scenes and boxes. */
    fun lines(key: String): List<WgsItem> = BOOK[key] ?: emptyList()

    /** A section's message boxes, in order. */
    fun boxes(key: String): List<String> = lines(key).filter { it.kind == 'B' && it.b.isNotEmpty() }.map { it.b }

    /**
     * Defender of Varrock's locked door at the end of its dungeon (3256,10044,1): with the base key it leads on into
     * Zemouregal's inner base. True when handled.
     */
    @JvmStatic
    fun baseDoor(player: Player): Boolean {
        if (Q.stage(player) < Q.PLANS || !inInventory(player, I.BASE_KEY)) return false
        sendMessage(player, "The base key turns in the lock.")
        teleport(player, I.INNER_ENTRY)
        return true
    }
}
