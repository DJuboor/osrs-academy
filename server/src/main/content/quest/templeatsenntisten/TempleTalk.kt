package content.quest.templeatsenntisten

import content.data.Quests
import content.quest.templeatsenntisten.TempleAtSenntisten.Companion as Q
import content.quest.templeatsenntisten.TempleIds as I
import content.quest.whileguthixsleeps.WgsDialogue
import content.quest.whileguthixsleeps.WgsHooks
import content.quest.whileguthixsleeps.WgsItem
import content.quest.whileguthixsleeps.WgsTranscript
import content.skill.prayer.AncientCurses
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.tools.RandomFunction

/**
 * Who says what in The Temple at Senntisten: each talk-to picks a section of the RuneScape Wiki's transcript
 * (`data/academy/transcripts/temple_at_senntisten.wikitext`) by stage and plays it through [WgsDialogue]; what a line does
 * hangs on its text here. Ali the Wise belongs to Missing My Mummy, Terry Balando to The Dig Site, the High Priest to
 * Entrana: their handlers ask [answer] first.
 */
object TempleTalk : WgsHooks {
    val BOOK: Map<String, List<WgsItem>> by lazy {
        WgsTranscript.read("temple_at_senntisten.wikitext" to "", "strange_old_man.wikitext" to "")
    }

    const val ALI = "Talking to Ali the Wise"
    const val NABANIK = "Talking to Dr Nabanik"
    const val TERRY = "Talking to Terry Balando"
    const val WORKMAN = "Talking to a Dig Site workman at Senntisten Temple"
    const val AZZANADRA = "Talking to Azzanadra at Senntisten Temple"
    const val OLD_MAN = "Talking to the Strange Old Man"
    const val FINAL = "The final artefact"
    const val ASSASSIN = "Talking to the assassin"
    const val PRIEST = "Talking to the High Priest of Entrana with the relic"
    const val WITH_RELIC = "Talking to Azzanadra with the relic"
    const val COMMUNION = "Enter the Empty Lord"
    const val REWARD = "Talking to Azzanadra after establishing contact with Zaros"
    const val POST = "Post-quest dialogue"
    const val LETTER = "$AZZANADRA/After asking about the contents of the letter"

    // what the player has done along the way, kept with the account
    const val PENDANT = "/save:tas:pendant"
    const val ASKED_MORYTANIA = "/save:tas:asked-morytania"
    const val ASKED_NORTH = "/save:tas:asked-north"
    const val OPENED_BACKPACK = "/save:tas:opened-backpack"
    const val READ_LETTER = "/save:tas:read-letter"
    const val LETTER_TALKED = "/save:tas:letter-talked"
    const val GOT_ICON = "/save:tas:got-icon"
    const val ICON_GIVEN = "/save:tas:icon-given"
    const val HORN_GIVEN = "/save:tas:horn-given"
    const val DEMON_KILLED = "/save:tas:demon-killed"
    const val TERRY_AREA = "/save:tas:terry-area"
    const val TERRY_BACKGROUND = "/save:tas:terry-background"
    private const val WORKMAN_PICK = "tas:workman"

    fun flag(p: Player, key: String) = getAttribute(p, key, false)
    fun set(p: Player, key: String) = setAttribute(p, key, true)

    /** The NPC the current conversation is with: the head for its speaker's name. */
    private var talking = I.AZZANADRA

    override fun speaker(name: String): Int = when (name.substringBefore(" (")) {
        "Ali the Wise" -> if (talking == I.ALI_DESERT) I.ALI_DESERT else I.ALI_NARDAH
        "Dr Nabanik" -> I.NABANIK
        "Azzanadra" -> I.AZZANADRA
        "Terry Balando" -> I.TERRY
        "Dig Site workman" -> I.WORKMAN
        "Strange Old Man" -> I.STRANGE_OLD_MAN
        "Assassin" -> I.ASSASSIN
        "High Priest" -> I.HIGH_PRIEST
        "Communion portal", "Zaros" -> I.ZAROS
        "Dark mage" -> I.DARK_MAGE
        "Monk of Zamorak" -> I.MONK_OF_ZAMORAK
        else -> talking
    }

    /** Plays a section; with no [npc] (a loc's or an item's boxes) the last speaker's head stays. */
    fun play(player: Player, key: String, npc: NPC?, from: String? = null, until: String? = null) {
        if (BOOK[key].isNullOrEmpty()) return
        if (npc != null) talking = npc.id
        openDialogue(player, WgsDialogue(key, this, from, until, BOOK), npc ?: player)
    }

    fun isAli(id: Int) = id == I.ALI_NARDAH || id == I.ALI_DESERT

    /** True when the quest had something to say to this NPC. */
    @JvmStatic
    fun answer(player: Player, npc: NPC): Boolean {
        val s = Q.stage(player)
        val key = when {
            isAli(npc.id) -> when (s) {
                0 -> if (Q.meetsRequirements(player)) "$ALI/Before accepting the quest" else return false
                in Q.STARTED until Q.COMPLETE -> "$ALI/After accepting the quest"
                else -> return false
            }
            npc.id == I.NABANIK -> when (s) {
                Q.STARTED -> "$NABANIK/Before asking why he's at the Varrock Dig Site"
                Q.MET -> "$NABANIK/After asking why he's at the Varrock Dig Site"
                Q.ASKED -> "$NABANIK/After asking what he wants"
                Q.CERTIFICATE -> "$NABANIK/After receiving the restoration certificate"
                else -> return false
            }
            npc.id == I.TERRY -> when (s) {
                Q.ASKED -> "$TERRY/Before receiving the restoration certificate"
                in Q.CERTIFICATE until Q.COMPLETE -> "$TERRY/After receiving the restoration certificate"
                else -> return false
            }
            npc.id == I.WORKMAN -> {
                setAttribute(player, WORKMAN_PICK, RandomFunction.random(1, 5))
                WORKMAN
            }
            npc.id == I.AZZANADRA -> when (s) {
                Q.TEMPLE -> "$AZZANADRA/Before agreeing to help further"
                Q.MISSIONS -> when {
                    flag(player, ICON_GIVEN) && flag(player, HORN_GIVEN) -> FINAL // walked off before he went on to the relic
                    flag(player, LETTER_TALKED) -> LETTER
                    flag(player, ASKED_MORYTANIA) && flag(player, ASKED_NORTH) -> "$AZZANADRA/After asking about both missions"
                    else -> "$AZZANADRA/After agreeing to help further"
                }
                Q.ARTEFACTS -> "$FINAL/Talking to Azzanadra without the final relic"
                Q.RELIC -> if (inInventory(player, I.RELIC)) WITH_RELIC else "$FINAL/Talking to Azzanadra without the final relic"
                Q.CONTACT -> REWARD
                Q.COMPLETE -> POST
                else -> return false
            }
            npc.id == I.STRANGE_OLD_MAN -> {
                if (s != Q.MISSIONS || !flag(player, ASKED_MORYTANIA) || flag(player, ICON_GIVEN)) return false
                when {
                    inInventory(player, I.BARROWS_ICON) -> "$OLD_MAN/After getting the Barrows icon"
                    !flag(player, GOT_ICON) -> "$OLD_MAN/Before getting the Barrows icon"
                    hasAnItem(player, I.BARROWS_ICON).container == null -> "$OLD_MAN/If you lose the Barrows icon"
                    else -> return false
                }
            }
            npc.id == I.ASSASSIN -> when (s) {
                Q.ARTEFACTS -> "$ASSASSIN/Before obtaining the relic"
                Q.RELIC -> "$ASSASSIN/After obtaining the relic"
                else -> return false
            }
            npc.id == I.HIGH_PRIEST -> if (inInventory(player, I.RELIC)) PRIEST else return false
            else -> return false
        }
        play(player, key, npc)
        return true
    }

    /** The Strange Old Man's own talk, when the quest has none: one of his three, or the spade line without a spade. */
    fun oldManStandard(player: Player, npc: NPC) {
        val key = if (!inInventory(player, SPADE)) "Without a spade in backpack" else "Conversation ${RandomFunction.random(1, 4)}"
        play(player, "Strange Old Man: Standard dialogue/$key", npc)
    }

    private const val SPADE = 952

    fun hasCertificate(p: Player) =inInventory(p, I.CERTIFICATE)
    fun bankHas(p: Player, id: Int) = !inInventory(p, id) && inBank(p, id)
    fun lost(p: Player, id: Int) = hasAnItem(p, id).container == null

    override fun visible(player: Player, key: String, label: String, cond: String): Boolean = when {
        // Ali's other talk is Missing My Mummy's: while this quest answers him, its menu is the quest's
        label.startsWith("About the Mahjarrat") -> false
        cond.startsWith("If this option has not been previously chosen") ->
            if (label.contains("Morytania")) !flag(player, ASKED_MORYTANIA) else !flag(player, ASKED_NORTH)
        cond.startsWith("After asking about the mission in Morytania") -> flag(player, ASKED_MORYTANIA)
        cond.startsWith("After asking about the mission in the north") -> flag(player, ASKED_NORTH)
        cond.startsWith("If you have only asked about the mission in Morytania") -> flag(player, ASKED_MORYTANIA) && !flag(player, ASKED_NORTH)
        cond.startsWith("After reading the battered letter") -> flag(player, READ_LETTER)
        cond.startsWith("After asking about both missions") -> flag(player, ASKED_MORYTANIA) && flag(player, ASKED_NORTH)
        cond.startsWith("Before opening the ruined backpack") -> !flag(player, OPENED_BACKPACK)
        cond.startsWith("After opening the ruined backpack") -> flag(player, OPENED_BACKPACK)
        cond.startsWith("Without any of the required items") -> !carriesArtefact(player)
        cond.startsWith("With at least one of the required items") -> carriesArtefact(player)
        else -> true
    }

    fun carriesArtefact(p: Player) = inInventory(p, I.BARROWS_ICON) || inInventory(p, I.FROSTENHORN)

    override fun cond(player: Player, key: String, text: String): Boolean = when {
        text.startsWith("If one of the options below have previously been selected") -> false
        text.startsWith("If one of the options below have not previously been selected") -> true
        text.startsWith("Before asking Dr Nabanik what he wants") -> Q.stage(player) < Q.ASKED
        text.startsWith("After asking Dr Nabanik what he wants") -> Q.stage(player) >= Q.ASKED
        text.startsWith("If Ali the Wise previously gave the player a pendant") -> flag(player, PENDANT)
        text.startsWith("If the restoration certificate is in the backpack") -> hasCertificate(player)
        text.startsWith("If the restoration certificate is in the bank") -> bankHas(player, I.CERTIFICATE)
        text.startsWith("If the restoration certificate was lost") -> lost(player, I.CERTIFICATE)
        text.startsWith("Dialogue depends on the options chosen") -> true
        text.startsWith("Without a rope") -> !inInventory(player, I.ROPE)
        text.startsWith("With a rope") -> inInventory(player, I.ROPE)
        text.startsWith("Dialogue ") -> text.removePrefix("Dialogue ").removeSuffix(":").toIntOrNull() == getAttribute(player, WORKMAN_PICK, 1).coerceAtMost(4)
        text.startsWith("Without at least one free backpack space") -> freeSlots(player) < 1
        text.startsWith("With at least one free backpack space") -> freeSlots(player) >= 1
        text.startsWith("If the player has not read the letter") -> !flag(player, READ_LETTER)
        text.startsWith("If the player has read the letter") -> flag(player, READ_LETTER)
        text.startsWith("With the ruined backpack in the backpack") -> inInventory(player, I.RUINED_BACKPACK)
        text.startsWith("Without the ruined backpack in the backpack") -> !inInventory(player, I.RUINED_BACKPACK)
        text.startsWith("With the heat globe in the backpack") -> inInventory(player, I.HEAT_GLOBE)
        text.startsWith("Without the heat globe in the backpack") -> !inInventory(player, I.HEAT_GLOBE)
        text.startsWith("With the battered letter in the backpack") -> inInventory(player, I.LETTER)
        text.startsWith("Without the battered letter in the backpack") -> !inInventory(player, I.LETTER)
        text.startsWith("If the Barrows icon is in the backpack") -> inInventory(player, I.BARROWS_ICON)
        text.startsWith("If the Barrows icon is in the bank") -> bankHas(player, I.BARROWS_ICON)
        text.startsWith("If the Frostenhorn is in the backpack") -> inInventory(player, I.FROSTENHORN)
        text.startsWith("If the player is below level 79 Agility") -> getStatLevel(player, Skills.AGILITY) < 79
        text.startsWith("If the player is level 79") -> getStatLevel(player, Skills.AGILITY) >= 79
        text.startsWith("With the relic in the backpack") -> inInventory(player, I.RELIC)
        text.startsWith("With the relic in the bank") -> bankHas(player, I.RELIC)
        text.startsWith("If the relic has been lost") -> lost(player, I.RELIC)
        text.startsWith("With less than four free backpack spaces") -> freeSlots(player) < 4
        text.startsWith("With at least four free backpack spaces") -> freeSlots(player) >= 4
        text.startsWith("If you don't have the ancient hymnal") -> lost(player, I.HYMNAL)
        text.startsWith("If you have the ancient hymnal in your inventory") -> inInventory(player, I.HYMNAL)
        text.startsWith("If you have the ancient hymnal in your bank") -> bankHas(player, I.HYMNAL)
        text.startsWith("If you have not read the hymnal") -> !AncientCurses.canCurse(player)
        text.startsWith("If you have read the hymnal") -> AncientCurses.canCurse(player)
        else -> false
    }

    /** Terry Balando's two questions: what Nabanik studies, and his background (what Azzanadra then thinks of it). */
    private val AREAS = listOf("He studies pyramids", "He studies the ways of ancient magic", "He studies matters so complex",
        "He studies ancient views on immortality", "He mainly studies fossilised dung")
    private val BACKGROUNDS = listOf("He has an aged benefactor", "He made his fortune selling magical staves",
        "He's extraordinarily miserly", "He has links to the desert religions", "He was involved in the recovery of desert treasure")

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
        when {
            label == "Accept Quest" && Q.stage(player) == 0 ->
                player.questRepository.getQuest(Quests.THE_TEMPLE_AT_SENNTISTEN).start(player)
            key.startsWith(TERRY) -> {
                AREAS.indexOfFirst { label.startsWith(it) }.takeIf { it >= 0 }?.let { setAttribute(player, TERRY_AREA, it) }
                BACKGROUNDS.indexOfFirst { label.startsWith(it) }.takeIf { it >= 0 }?.let { setAttribute(player, TERRY_BACKGROUND, it) }
            }
        }
        return null
    }

    /**
     * Azzanadra's verdict on what the player told Terry: the transcript lists eleven lines under one condition and no
     * rule. The pairing is this file's: the religions answer and the pyramid or magic answer the two "inspired" ones,
     * the dung and the miser the scornful ones, the rest by how well each half went.
     */
    fun verdict(p: Player): String {
        val area = getAttribute(p, TERRY_AREA, 0)
        val bg = getAttribute(p, TERRY_BACKGROUND, 0)
        val religions = bg == 3
        val good = bg == 0 || bg == 1 || bg == 4
        return when {
            area == 4 && bg == 2 -> "Characterising me as both a miser"
            area == 4 && religions -> "While I liked your mention of my links to ancient religions"
            area == 4 -> "Why would you be so bumble-headed"
            area == 0 && religions -> "Your combination of my background in pyramids"
            area == 1 && religions -> "Your combination of my background in ancient magic"
            religions -> "I am delighted to know of your realisation"
            area == 0 && bg == 2 -> "you used it to our advantage in your explanations. I wish"
            area == 0 -> "you used it to our advantage in your explanations."
            bg == 2 -> "I can't really say I was impressed"
            area == 1 || area == 3 -> "You were better than I expected."
            good -> "You displayed no more or less skill"
            else -> "I can't really say I was impressed"
        }
    }

    private val VERDICTS = listOf("You displayed no more or less skill", "Although my time in the pyramid was not pleasant",
        "I am delighted to know of your realisation", "You were better than I expected.", "Your combination of my background",
        "While I liked your mention", "I can't really say I was impressed", "Why would you be so bumble-headed",
        "Characterising me as both a miser")

    override fun shows(player: Player, key: String, text: String): Boolean {
        if (!key.startsWith(NABANIK) || VERDICTS.none { text.startsWith(it) }) return true
        val v = verdict(player)
        // the two pyramid lines differ only in their ending
        if (v.startsWith("you used it to our advantage")) {
            return text.startsWith("Although my time in the pyramid") && (v.contains("I wish") == text.contains("I wish"))
        }
        return text.startsWith(v)
    }

    override fun event(dialogue: WgsDialogue, text: String) {
        val p = dialogue.who
        when {
            // Ali the Wise
            text == "Ali gives you a Dig Site pendant." -> { addItemOrDrop(p, I.DIGSITE_PENDANT_5); set(p, PENDANT) }
            // Dr Nabanik
            text.startsWith("I wish for your aid in getting a restoration certificate") -> Q.setStage(p, Q.ASKED)
            text == "You hand Azzanadra the restoration certificate." -> {
                if (removeItem(p, I.CERTIFICATE)) Q.setStage(p, Q.TEMPLE)
            }
            text == "Azzanadra hands you an old, but sturdy, rope." -> addItemOrDrop(p, I.ROPE)
            // Terry Balando
            text == "The archaeology expert hands you a restoration certificate." -> {
                if (!inInventory(p, I.CERTIFICATE)) addItemOrDrop(p, I.CERTIFICATE)
                Q.setStage(p, Q.CERTIFICATE)
            }
            // Azzanadra in the temple
            text.startsWith("While the construction continues") -> Q.setStage(p, Q.MISSIONS)
            text.startsWith("You need to get an ancient icon from the Barrows") -> set(p, ASKED_MORYTANIA)
            text.startsWith("The mission in the north has already bested") -> {
                set(p, ASKED_NORTH)
                if (getVarbit(p, I.VB_ENTRANCE) == 0) setVarbit(p, I.VB_ENTRANCE, 1, true)
            }
            text.startsWith("Azzanadra carefully hands you the ruined backpack") -> {
                if (!inInventory(p, I.RUINED_BACKPACK)) addItemOrDrop(p, I.RUINED_BACKPACK)
            }
            text == "Azzanadra hands you the heat globe, though it feels cold." -> addItemOrDrop(p, I.HEAT_GLOBE)
            text == "Azzanadra hands you the battered letter." -> addItemOrDrop(p, I.LETTER)
            text.startsWith("The backpack disintegrates as you open it.") -> if (removeItem(p, I.RUINED_BACKPACK)) {
                addItemOrDrop(p, I.LETTER)
                addItemOrDrop(p, I.HEAT_GLOBE)
                set(p, OPENED_BACKPACK)
            }
            text.startsWith("So, basically, the letter says your contact didn't have the runes") -> set(p, LETTER_TALKED)
            text == "You give the Barrows icon to Azzanadra." -> if (removeItem(p, I.BARROWS_ICON)) {
                set(p, ICON_GIVEN)
                bothIn(dialogue)
            }
            text == "You give the Frostenhorn to Azzanadra." -> if (removeItem(p, I.FROSTENHORN)) {
                set(p, HORN_GIVEN)
                setVarbit(p, I.VB_HORN, 1, true)
                bothIn(dialogue)
            }
            text.startsWith("How wonderful. Now, almost all we need is gathered") -> Q.setStage(p, Q.ARTEFACTS)
            // the Strange Old Man
            text == "The Strange Old man shakingly hands you the Barrows icon." -> addItemOrDrop(p, I.BARROWS_ICON)
            // the assassin
            text.startsWith("The assassin carelessly tosses you the relic") || text.startsWith("The assassin tries to carelessly toss you the relic") -> {
                if (!inInventory(p, I.RELIC)) addItemOrDrop(p, I.RELIC)
                Q.setStage(p, Q.RELIC)
            }
            text == "The assassin hands you the relic." -> addItemOrDrop(p, I.RELIC)
            // the High Priest of Entrana
            text.startsWith("After being knocked out and returned to Port Sarim") -> {
                teleport(p, I.PORT_SARIM, TeleportManager.TeleportType.INSTANT)
                sendMessage(p, "You wake up in Port Sarim, your head aching.")
            }
            // the relic and the communion
            text == "You give Azzanadra the relic." -> removeItem(p, I.RELIC)
            text.startsWith("Screen fade out/in. Cutscene begins.") -> TempleScenes.communion(p)
            text.startsWith("Azzanadra walks towards the altar.") || text.startsWith("Azzanadra kneels") ||
                text.startsWith("Azzanadra receives Zaros's power") || text.startsWith("Scene changes to") ||
                text.startsWith("The Zamorak statue is broken") -> TempleScenes.direction(p, text)
            // the reward
            text.startsWith("Azzanadra hands you an ancient hymnal as well as your reward lamps.") -> {
                if (Q.stage(p) == Q.CONTACT) {
                    addItemOrDrop(p, I.COMBAT_LAMP, 2)
                    addItemOrDrop(p, I.XP_LAMP)
                    addItemOrDrop(p, I.HYMNAL)
                    dialogue.after = { p.questRepository.getQuest(Quests.THE_TEMPLE_AT_SENNTISTEN).finish(p) }
                }
            }
            text == "Azzanadra gives you a copy of the ancient hymnal." -> addItemOrDrop(p, I.HYMNAL)
        }
    }

    /** With both artefacts handed in, Azzanadra goes on to the last one when this talk ends. */
    private fun bothIn(dialogue: WgsDialogue) {
        val p = dialogue.who
        if (flag(p, ICON_GIVEN) && flag(p, HORN_GIVEN)) dialogue.after = { play(p, FINAL, null) }
    }

    override fun ended(player: Player, key: String) {
        when (key) {
            "$NABANIK/Before asking why he's at the Varrock Dig Site" -> Q.setStage(player, Q.MET)
            COMMUNION -> TempleScenes.endCommunion(player)
        }
    }

    /** A section's message boxes, in order. */
    fun boxes(key: String): List<String> = (BOOK[key] ?: emptyList()).filter { it.kind == 'B' && it.b.isNotEmpty() }.map { it.b }
}
