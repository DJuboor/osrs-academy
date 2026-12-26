package content.quest.wanted

import content.data.Quests
import content.area.falador.SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile
import content.quest.wanted.Wanted.Companion.ATTR_CALLED
import content.quest.wanted.Wanted.Companion.ATTR_CLUE
import content.quest.wanted.Wanted.Companion.ATTR_DAQ
import content.quest.wanted.Wanted.Companion.ATTR_DAQ_DONE
import content.quest.wanted.Wanted.Companion.ATTR_ESS
import content.quest.wanted.Wanted.Companion.ATTR_INTEL
import content.quest.wanted.Wanted.Companion.ATTR_MAGE
import content.quest.wanted.Wanted.Companion.ATTR_SQUIRE
import content.quest.wanted.Wanted.Companion.COMMORB
import content.quest.wanted.Wanted.Companion.HAT
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.appearance.Gender
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.scaling.Batching

/**
 * What the Wanted! transcript's conditions, actions and speakers mean on this world, and which sections each person
 * says at each stage. The sections themselves are [WantedScript]'s, verbatim.
 */
object WantedRules {
    /** A scene's NPCs: Solus where he appears, and whoever he summons or kills. */
    class Scene(var solus: NPC? = null) {
        val extra = ArrayList<NPC>()
        var after: ((Player) -> Unit)? = null
    }

    private const val ATTR_THEN = "wanted:then"          // what opens when the conversation ends: tiffy / mage / quest
    const val ATTR_SKIP_MAGE = "wanted:skip-mage"
    private const val ATTR_PAY = "wanted:pay"            // "coins" or "parts": how the Commorb is being paid for

    private val SPEAKERS = mapOf(
        "Sir Tiffy Cashien" to NPCs.SIR_TIFFY_CASHIEN_2290, "Sir Amik Varze" to NPCs.SIR_AMIK_VARZE_608,
        "Savant" to NPCs.SAVANT_2748, "Solus Dellagar" to NPCs.SOLUS_DELLAGAR_2747, "Solus" to NPCs.SOLUS_DELLAGAR_2747,
        "Lord Daquarius" to NPCs.LORD_DAQUARIUS_200, "Mage of Zamorak" to NPCs.MAGE_OF_ZAMORAK_2261,
        "Woman" to NPCs.WOMAN_2776, "Black Knight" to NPCs.BLACK_KNIGHT_2777,
    )

    fun speakerId(npc: NPC?, who: String): Int {
        val id = SPEAKERS[who.trim()] ?: return npc?.id ?: NPCs.SAVANT_2748
        if (npc != null && (npc.id == id || npc.name.equals(who.trim(), true))) return npc.id
        return id
    }

    /** [player name], and the transcript's [male/female(/other)] choices. */
    fun fill(player: Player, text: String): String {
        val male = player.appearance.gender == Gender.MALE
        return Regex("\\[([^\\]]+)]").replace(text) { m ->
            val inner = m.groupValues[1]
            when {
                inner == "player name" -> player.username
                inner.contains("/") -> inner.split("/").let { if (male) it[0] else it[1] }
                else -> m.value
            }
        }
    }

    // ---- the people ---------------------------------------------------------------------------------------------

    private fun open(player: Player, npc: NPC?, vararg sections: List<N>, scene: Scene? = null) {
        val talk = WantedTalk(sections.toList(), scene)
        if (npc != null) openDialogue(player, talk, npc) else openDialogue(player, talk)
    }

    private fun opt(section: List<N>, label: String): List<N> =
        section.filterIsInstance<Sel>().flatMap { it.opts }.first { it.text == label }.body

    private val ARMOUR = Opt("Ask about buying armour.", emptyList())
    private val RESPAWN = Opt("Can I switch respawns, please?", emptyList())
    private fun tiffyMenu(wanted: List<N>) = listOf(Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", wanted), ARMOUR, RESPAWN)))

    /** Sir Tiffy: Wanted!'s part of his talk from the plan to the hat; the stage-0 job offer goes through [jobOffer]. */
    fun tiffy(player: Player, npc: NPC?): Boolean {
        if (!isQuestComplete(player, Quests.RECRUITMENT_DRIVE)) return false
        val st = Wanted.stage(player)
        when {
            st == 0 || st >= Wanted.COMPLETE -> return false
            st < Wanted.PLAN -> open(player, npc, tiffyMenu(opt(WantedScript.L53(), "Ask about the Wanted! Quest")))
            st == Wanted.PLAN && getAttribute(player, ATTR_SQUIRE, false) -> open(player, npc, WantedScript.L194())
            st == Wanted.PLAN -> open(player, npc, WantedScript.L53().let { s ->
                // "What am I supposed to be doing again?" and its own menu
                (opt(s, "Ask about the Wanted! Quest").filterIsInstance<Sel>().first().opts.first { it.text == "What am I supposed to be doing again?" }.body)
            })
            st == Wanted.DECLINED -> open(player, npc, WantedScript.L205())
            st == Wanted.CRISIS -> open(player, npc, WantedScript.L227())
            st == Wanted.DEPUTISED -> open(player, npc, WantedScript.L294())
            st == Wanted.NEED_ORB -> {
                if (hasParts(player) == 3) open(player, npc, tiffyMenu(opt(WantedScript.L294(), "Ask about the Wanted! Quest").filterIsInstance<Sel>()))
                else open(player, npc, WantedScript.L362())
            }
            // a lost Commorb: Tiffy lends his own once asked about the quest (handed over as he says so: see [chose])
            st < Wanted.DEFEATED && !hasOrb(player) -> open(player, npc, WantedScript.L384())
            st < Wanted.DEFEATED -> open(player, npc, WantedScript.L374())
            else -> open(player, npc, WantedScript.L1331())
        }
        return true
    }

    /** "Do you have any jobs for me yet?" once the player can take the quest: Tiffy's dossier and the offer. */
    fun jobOffer(player: Player, npc: NPC?) = open(player, npc, opt(WantedScript.L6(), "Do you have any jobs for me yet?"))

    /** Sir Amik in the White Knights' Castle while the quest runs. */
    fun amik(player: Player, npc: NPC?): Boolean {
        val st = Wanted.stage(player)
        when {
            st == 0 || st >= Wanted.COMPLETE -> return false
            st <= Wanted.PLAN && getAttribute(player, ATTR_SQUIRE, false) ->
                open(player, npc, if (inInventory(player, Items.ASGARNIAN_ALE_1905)) WantedScript.L182() else WantedScript.L171())
            st <= Wanted.PLAN -> open(player, npc, WantedScript.L105())
            st == Wanted.DECLINED -> open(player, npc, WantedScript.L159())
            st == Wanted.CRISIS -> open(player, npc, WantedScript.L237())
            st < Wanted.DEFEATED -> open(player, npc, WantedScript.L285())
            else -> open(player, npc, WantedScript.L1345())
        }
        return true
    }

    /** The Zamorakian mage in Varrock's chaos temple, once Lord Daquarius has talked. */
    fun mage(player: Player, npc: NPC?): Boolean {
        if (getAttribute(player, ATTR_SKIP_MAGE, false)) { removeAttribute(player, ATTR_SKIP_MAGE); return false }
        val st = Wanted.stage(player)
        if (st < Wanted.INVESTIGATE || st >= Wanted.COMPLETE || !getAttribute(player, ATTR_DAQ_DONE, false) && st == Wanted.INVESTIGATE) return false
        // Enter the Abyss not begun: the mage has never met the player, so he must first be found in the Wilderness
        if (getVarp(player, 492) == 0) return false
        if (wearsSaradominOrGuthix(player)) {
            sendMessage(player, "The mage doesn't seem interested in talking to you.")
            return true
        }
        when {
            st == Wanted.INVESTIGATE && !getAttribute(player, ATTR_MAGE, false) -> open(player, npc, WantedScript.L851())
            st == Wanted.INVESTIGATE -> open(player, npc, listOf(Sel("What would you like to talk about?", listOf(
                Opt("Solus Dellagar.", WantedScript.L879()), Opt("Something else.", emptyList())))))
            else -> open(player, npc, WantedScript.L906())
        }
        return true
    }

    /** Lord Daquarius in the Black Knights' base. */
    fun daquarius(player: Player, npc: NPC) {
        val st = Wanted.stage(player)
        val daq = getAttribute(player, ATTR_DAQ, 0)
        when {
            getAttribute(player, ATTR_DAQ_DONE, false) -> open(player, npc, WantedScript.L843())
            st == Wanted.INVESTIGATE && getAttribute(player, ATTR_INTEL, false) && daq == 0 && hasOrb(player) -> {
                setAttribute(player, ATTR_DAQ, 1)
                open(player, npc, WantedScript.L790())
            }
            daq == 2 && Wanted.BLACK_KNIGHTS_BASE.insideBorder(player) -> open(player, npc, WantedScript.L824(), scene = Scene().also {
                it.after = { p -> setAttribute(p, ATTR_DAQ_DONE, true) }
            })
            else -> {
                if (daq == 2) setAttribute(player, ATTR_DAQ, 1) // he left the room before Daquarius talked: start again
                open(player, npc, WantedScript.L812())
            }
        }
    }

    /** The Commorb's Contact: Savant, by what the player is doing. */
    fun contact(player: Player) {
        val st = Wanted.stage(player)
        when {
            st < Wanted.INVESTIGATE -> sendMessage(player, "There is no answer.")
            st == Wanted.INVESTIGATE && !getAttribute(player, ATTR_INTEL, false) -> open(player, null, WantedScript.L393())
            st == Wanted.INVESTIGATE -> open(player, null, WantedScript.L486())
            st == Wanted.HUNT && Wanted.scans(player) == 0 -> open(player, null, WantedScript.L959())
            st == Wanted.HUNT -> open(player, null, WantedScript.L1107())
            else -> open(player, null, WantedScript.L1319())
        }
    }

    /** The Commorb's Playback: the Temple Knights' files on this assignment. */
    fun playback(player: Player) = open(player, null, WantedScript.L504())

    /** Savant's call on the road into Canifis. */
    fun approachCanifis(player: Player) {
        if (Wanted.stage(player) != Wanted.HUNT || getAttribute(player, ATTR_CALLED, false) || !hasOrb(player)) return
        setAttribute(player, ATTR_CALLED, true)
        open(player, null, WantedScript.L913())
    }

    /** A scan that finds nothing: one of Savant's ten replies. */
    fun failedScan(player: Player) {
        val sel = WantedScript.L972().filterIsInstance<Sel>().first()
        open(player, null, sel.opts.random().body)
    }

    fun scene(player: Player, npc: NPC?, scene: Scene, vararg sections: List<N>) = open(player, npc, *sections, scene = scene)

    fun hasOrb(player: Player) = inInventory(player, COMMORB) || inEquipment(player, COMMORB)

    private fun hasParts(player: Player) =
        listOf(Items.LAW_RUNE_563, Items.ENCHANTED_GEM_4155, Items.MOLTEN_GLASS_1775).count { inInventory(player, it) }

    private fun essenceHeld(player: Player) = maxOf(Batching.held(player, Items.RUNE_ESSENCE_1436), Batching.held(player, Items.PURE_ESSENCE_7936))

    private fun wearsSaradominOrGuthix(player: Player) = player.equipment.toArray().filterNotNull().any {
        val n = it.name.lowercase()
        n.contains("saradomin") || n.contains("guthix") || n.contains("void knight") || n.startsWith("void ")
    }

    private fun clue(player: Player) = Clue.values().getOrNull(getAttribute(player, ATTR_CLUE, -1))

    // ---- the transcript's words -----------------------------------------------------------------------------------

    fun cond(player: Player, npc: NPC?, cond: String): Boolean {
        cond.removePrefix("If the item is ").removeSuffix(":").let { key -> Clue.byKey(key)?.let { return clue(player) == it } }
        return when (cond) {
            "If the player has not asked Tiffy about his plan:" -> Wanted.stage(player) < Wanted.PLAN
            "If the player is wearing Initiate Armour:" -> anyInEquipment(player, *Wanted.INITIATE)
            "If the player does not have enough inventory space:" -> freeSlots(player) == 0
            "If the player has enough inventory space and enough money:" -> freeSlots(player) > 0
            "If the player has one of the items needed:" -> hasParts(player) in 1..2
            "If the player doesn't have the materials:" -> hasParts(player) < 3
            "If the player has all the materials:" -> hasParts(player) == 3
            "Outside of the White Knights' Castle:" -> !Wanted.CASTLE.insideBorder(player)
            "Inside of the White Knights' Castle:" -> Wanted.CASTLE.insideBorder(player)
            "If the player does not have essence:" -> essenceHeld(player) == 0
            "If the player has less than 20 essence:" -> essenceHeld(player) in 1..19
            "If the player has 20 essence:" -> essenceHeld(player) >= 20
            "If the player lost the hat:" -> !inInventory(player, HAT) && !inBank(player, HAT) && !inEquipment(player, HAT)
            "If the player has the hat in the bank:" -> !inInventory(player, HAT) && inBank(player, HAT)
            "If the player has the hat:" -> inInventory(player, HAT)
            else -> false
        }
    }

    fun chose(player: Player, npc: NPC?, text: String) {
        val st = Wanted.stage(player)
        when (text) {
            "Yes." -> if (st == 0) startQuest(player, Quests.WANTED)
            "Ask about the Wanted! Quest" -> when (st) {
                Wanted.STARTED, 2 -> Wanted.setStage(player, Wanted.PLAN)
                Wanted.DECLINED -> Wanted.setStage(player, Wanted.CRISIS)
                Wanted.DEPUTISED -> Wanted.setStage(player, Wanted.NEED_ORB)
                // a lost Commorb: given with "Here, take another"; his menu comes back after it, so waiting for the
                // talk's end gave nothing to a player who asked again or went on to his armour or respawns
                Wanted.INVESTIGATE, Wanted.HUNT -> if (!hasOrb(player)) addItemOrDrop(player, COMMORB)
            }
            "Yes please!" -> if (st == Wanted.PLAN) setAttribute(player, ATTR_SQUIRE, true)
            "No, not right now..." -> if (st == Wanted.PLAN) Wanted.setStage(player, Wanted.DECLINED)
            "Sure, I'll help you!" -> if (st == Wanted.CRISIS) Wanted.setStage(player, Wanted.DEPUTISED)
            "Buy One", "YES" -> setAttribute(player, ATTR_PAY, "coins")
            "Have One Made", "Yes" -> setAttribute(player, ATTR_PAY, "parts")
            "Current Assignment" -> if (st == Wanted.INVESTIGATE) setAttribute(player, ATTR_INTEL, true)
            "Something else." -> setAttribute(player, ATTR_THEN, "mage")
            "Ask about buying armour.", "Ask about buying armour", "Can I switch respawns, please?",
            "Can I buy some armour?", "Can I switch respawns please?", "Goodbye." -> setAttribute(player, ATTR_THEN, "tiffy")
        }
        if (text == "Solus Dellagar." && st == Wanted.INVESTIGATE && !getAttribute(player, ATTR_MAGE, false)) setAttribute(player, ATTR_MAGE, true)
    }

    /** An option whose branch the transcript gives elsewhere ("above"/"below"): the branch it means. */
    fun redirect(player: Player, npc: NPC?, label: String, act: String): List<N>? {
        if (label == "Ask about the Wanted! Quest" && act == "below") return opt(WantedScript.L53(), label)
        // the CommOrb's playback (L504): the files the transcript gives after it
        when (label) {
            "Dossier on Solus Dellagar" -> return WantedScript.L535()
            "Lord Daquarius" -> return WantedScript.L604()
            "Zamorakian Research Mage" -> return WantedScript.L659()
            "Solus Observation Record 1" -> return WantedScript.L706()
            "Solus Observation Record 2" -> return WantedScript.L746()
        }
        if (label in listOf("Savant", "The Temple Knights", "Nothing")) return opt(WantedScript.L393().filterIsInstance<Sel>(), label)
        if (label == "Yes") return find(WantedScript.L294()) { o -> (o.body.firstOrNull() as? S)?.text?.startsWith("Here, take this") == true }
        if (label == "YES" || label == "NO") return find(WantedScript.L294()) { o -> o.text == label && (o.body.singleOrNull() as? A) == null }
        return null
    }

    /** The shallowest option in a section that matches. */
    private fun find(section: List<N>, match: (Opt) -> Boolean): List<N>? {
        var level: List<N> = section
        while (level.isNotEmpty()) {
            val opts = level.filterIsInstance<Sel>().flatMap { it.opts } + level.filterIsInstance<C>().flatMap { c -> c.body.filterIsInstance<Sel>().flatMap { it.opts } }
            opts.firstOrNull(match)?.let { return it.body }
            level = opts.flatMap { it.body } + level.filterIsInstance<C>().flatMap { it.body }.filter { it !is Sel }
        }
        return null
    }

    /** A line is about to be said: the items and stages that go with it. False ends the conversation instead. */
    fun said(player: Player, npc: NPC?, who: String, text: String, talk: WantedTalk): Boolean {
        when {
            text.startsWith("Here, take this Communications Orb") -> {
                val parts = getAttribute(player, ATTR_PAY, "coins") == "parts"
                val paid = if (parts) hasParts(player) == 3 && removeItem(player, Items.LAW_RUNE_563) && removeItem(player, Items.ENCHANTED_GEM_4155) && removeItem(player, Items.MOLTEN_GLASS_1775)
                           else removeItem(player, core.game.node.item.Item(Items.COINS_995, 10000))
                if (!paid) { sendMessage(player, if (parts) "You need a law rune, an enchanted gem and some molten glass." else "You don't have 10,000 coins."); return false }
                addItemOrDrop(player, COMMORB)
                Wanted.setStage(player, Wanted.INVESTIGATE)
            }
            text.startsWith("I have sent you a duplicate") -> if (!inInventory(player, HAT)) addItemOrDrop(player, HAT)
            text == "I have your essences right here, take them." -> {
                val type = if (Batching.held(player, Items.PURE_ESSENCE_7936) >= 20) Items.PURE_ESSENCE_7936 else Items.RUNE_ESSENCE_1436
                if (!Batching.take(player, core.game.node.item.Item(type, 20))) return false
                setAttribute(player, ATTR_ESS, type)
                Wanted.setStage(player, Wanted.HUNT)
            }
            text.startsWith("Sure thing, boss. I brought you a beer.") -> removeItem(player, Items.ASGARNIAN_ALE_1905)
        }
        return true
    }

    /** An item box: Savant's transfers give the clue (or the noted essence) and show it. */
    fun box(player: Player, text: String, pic: String?): Int? {
        if (text != "Savant transfers the item to you." || pic == null) return null
        if (pic.startsWith("Pure essence")) {
            val noted = if (getAttribute(player, ATTR_ESS, Items.PURE_ESSENCE_7936) == Items.RUNE_ESSENCE_1436) Items.RUNE_ESSENCE_1437 else Items.PURE_ESSENCE_7937
            addItemOrDrop(player, noted, 20)
            return noted
        }
        val c = clue(player) ?: return null
        addItemOrDrop(player, c.item)
        return c.item
    }

    fun overhead(player: Player, scene: Scene?, text: String) {
        val who = scene?.extra?.firstOrNull { it.id == NPCs.BLACK_KNIGHT_2777 } ?: scene?.solus ?: return
        sendChat(who, text)
    }

    /** The transcript's narration ({{qact}}) and the actions it names: the scenes' moving parts. */
    fun act(player: Player, npc: NPC?, act: String, scene: Scene?, talk: WantedTalk): Boolean {
        when (act) {
            "trandom", "tmissing" -> {}
            "q:(Solus teleports)" -> WantedHunt.solusVanishes(scene)
            "q:The player is teleported to Camelot." -> WantedHunt.toCamelot(player, scene)
            "q:(Screen goes black)" -> WantedHunt.blackout(player, scene)
            "q:Solus casts Flames of Zamorak." -> WantedHunt.flames(player, scene)
            "q:The player wakes up outside Falador Castle." -> WantedHunt.wakeInFalador(player, scene)
            "(Solus stuns the player and escapes)" -> WantedHunt.stunAndEscape(player, scene)
            "q:A Black Knight appears." -> WantedHunt.summonKnight(player, scene)
            "q:Savant teleports in Temple Knight rangers." -> WantedHunt.rangers(player, scene)
            "q:Solus casts Ice Barrage, killing all of the Temple Knight rangers." -> WantedHunt.barrage(player, scene)
            "q:Congratulations! Quest complete!" -> {
                if (!removeItem(player, HAT)) return false
                setAttribute(player, ATTR_THEN, "quest")
            }
            else -> {
                if (act.startsWith("(A random item is given to the player")) { WantedHunt.drawClue(player); talk.push(WantedHunt.clueBranches()) }
                // the observation records' narration ("Solus approaches Lord Daquarius...") is shown as the record plays
                else if (act.startsWith("q:")) sendMessage(player, act.removePrefix("q:"))
            }
        }
        return true
    }

    /** The conversation is over: what it leads to. */
    fun done(player: Player, npc: NPC?, scene: Scene?) {
        scene?.after?.invoke(player)
        val then = getAttribute(player, ATTR_THEN, "")
        removeAttribute(player, ATTR_THEN)
        removeAttribute(player, ATTR_PAY)
        when (then) {
            "tiffy" -> if (npc != null) openDialogue(player, SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile(), npc)
            "mage" -> if (npc != null) { setAttribute(player, ATTR_SKIP_MAGE, true); openDialogue(player, npc.id, npc) }
            "quest" -> finishQuest(player, Quests.WANTED)
        }
        if (Wanted.stage(player) == Wanted.PLAN && getAttribute(player, ATTR_SQUIRE, false) && npc?.id == NPCs.SIR_TIFFY_CASHIEN_2290)
            removeAttribute(player, ATTR_SQUIRE) // Tiffy sorted the squireship out
    }
}
