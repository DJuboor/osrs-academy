package content.skill.summoning

import content.data.Quests
import content.skill.summoning.SummoningPouch
import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import core.ServerConstants
import core.api.isQuestComplete
import core.api.openDialogue
import core.api.splitLines
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * Every familiar's own chat (Interact, then Chat) and overhead lines, word for word from the wiki's familiar
 * transcripts. `server/tools/familiar_chat.py` turns the transcripts into `data/academy/familiar-chat.json`; a conversation
 * whose transcript heading names a condition (an item carried or worn, an area, the beast's load, a quest) is offered
 * only while it holds. Below the transcript's Summoning level the familiar's words come untranslated.
 */
object FamiliarChat {
    class Line(val who: String, val text: List<String>, val of: List<Line>)
    class Conv(val lines: List<Line>, val conds: List<Map<*, *>>, val seq: Int)
    class Entry(val conv: List<Conv>, val lowLevel: Int, val low: List<Line>?, val overhead: List<String>)

    private const val STEP = "academy:familiar-chat:step:"

    val ENTRIES: Map<String, Entry> by lazy { load(File(ServerConstants.DATA_PATH, "academy/familiar-chat.json")) }

    fun load(file: File): Map<String, Entry> {
        if (!file.exists()) return emptyMap()
        val json = file.reader().use { JSONParser().parse(it) } as JSONObject
        fun line(m: Map<*, *>): Line = Line(m["s"].toString(), (m["t"] as? List<*>).orEmpty().map { it.toString() },
            (m["of"] as? List<*>).orEmpty().map { line(it as Map<*, *>) })
        fun lines(l: Any?): List<Line> = (l as? List<*>).orEmpty().map { line(it as Map<*, *>) }
        return (json as Map<*, *>).entries.associate { (k, v) ->
            v as Map<*, *>
            val low = v["low"] as? Map<*, *>
            k.toString() to Entry(
                (v["conv"] as List<*>).map { c ->
                    c as Map<*, *>
                    Conv(lines(c["lines"]), (c["if"] as? List<*>).orEmpty().map { it as Map<*, *> }, (c["seq"] as? Number)?.toInt() ?: 0)
                },
                (low?.get("level") as? Number)?.toInt() ?: 0, low?.let { lines(it["lines"]) },
                (v["overhead"] as? List<*>).orEmpty().map { it.toString() })
        }
    }

    /** [f]'s transcript; Stealing Creation's "Clay familiar (class n)" share one, found without the class. */
    fun entry(f: Familiar): Entry? = ENTRIES[f.name.lowercase()] ?: ENTRIES[f.name.lowercase().substringBefore(" (class")]

    /** Opens a chat with [f]; false when the transcripts have nothing for it. */
    @JvmStatic
    fun chat(player: Player, f: Familiar): Boolean {
        val lines = pick(player, f, entry(f) ?: return false) ?: return false
        openDialogue(player, Talk(lines), f)
        return true
    }

    /** A random overhead line for [f], or "" (Familiar.getText, said every 30 seconds). */
    @JvmStatic
    fun overhead(f: Familiar): String = entry(f)?.overhead?.randomOrNull() ?: ""

    fun pick(player: Player, f: Familiar, e: Entry): List<Line>? {
        val needed = if (e.lowLevel > 0) e.lowLevel else SummoningPouch.get(f.pouchId)?.levelRequired ?: 0
        if (e.low != null && player.skills.getStaticLevel(Skills.SUMMONING) < needed) return e.low
        if (e.conv.any { it.seq > 0 }) {
            // The giant ent: its first three conversations in order, then the rest at random.
            val key = STEP + f.name.lowercase()
            val step = player.getAttribute(key, 0)
            if (step < 3) {
                player.setAttribute(key, step + 1)
                e.conv.firstOrNull { it.seq == step + 1 }?.let { return it.lines }
            }
            return e.conv.filter { it.seq > 3 || it.seq == 0 }.randomOrNull()?.lines
        }
        return e.conv.filter { c -> c.conds.all { holds(player, f, it) } }.randomOrNull()?.lines
    }

    private fun ids(c: Map<*, *>): List<Int> = (c["ids"] as? List<*>).orEmpty().map { (it as Number).toInt() }

    private fun inBox(player: Player, c: Map<*, *>): Boolean {
        val b = (c["box"] as List<*>).map { (it as Number).toInt() }
        val l = player.location
        return l.x in b[0]..b[2] && l.y in b[1]..b[3]
    }

    fun holds(player: Player, f: Familiar?, c: Map<*, *>): Boolean = when (c["t"]) {
        "inv" -> ids(c).sumOf { player.inventory.getAmount(it) } >= ((c["n"] as? Number)?.toInt() ?: 1)
        "have" -> ids(c).any { player.inventory.contains(it, 1) || player.equipment.contains(it, 1) }
        "equip" -> ids(c).any { player.equipment.contains(it, 1) }
        "notEquip" -> ids(c).none { player.equipment.contains(it, 1) }
        "weapon" -> player.equipment.get(EquipmentContainer.SLOT_WEAPON) != null
        "weaponAny" -> player.equipment.get(EquipmentContainer.SLOT_WEAPON) != null ||
            player.inventory.toArray().any { it != null && it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) == EquipmentContainer.SLOT_WEAPON }
        "run0" -> player.settings.runEnergy < 1.0
        "hurt" -> player.skills.lifepoints < player.skills.maximumLifepoints
        "area" -> inBox(player, c)
        "notArea" -> !inBox(player, c)
        "dark" -> player.zoneMonitor.isInZone("Dark zone")
        "bob" -> f is BurdenBeast && ids(c).any { f.container.contains(it, 1) }
        "bobCount" -> f is BurdenBeast && f.container.itemCount().let { n ->
            n >= ((c["min"] as? Number)?.toInt() ?: 0) && n <= ((c["max"] as? Number)?.toInt() ?: Int.MAX_VALUE) }
        "quest" -> Quests.values().firstOrNull { it.questName == c["name"] }
            ?.let { isQuestComplete(player, it) == (c["done"] == true) } ?: false
        "attr" -> f?.getAttribute(c["key"].toString(), false) ?: false
        else -> false
    }

    /** Plays one conversation, a page per box of up to four lines. */
    class Talk(lines: List<Line>) : DialogueFile() {
        private val chosen = lines.mapNotNull { if (it.who == "random") it.of.randomOrNull() else it }
        private var page = 0
        private val pages: List<Pair<String, Array<String>>> by lazy {
            chosen.flatMap { l ->
                val text = l.text.map { it.replace("@name", player!!.username) }.flatMap { splitLines(it).toList() }
                text.chunked(4).map { l.who to it.toTypedArray() }
            }
        }

        override fun handle(componentID: Int, buttonID: Int) {
            val (who, text) = pages.getOrNull(page++) ?: run { end(); return }
            when (who) {
                "npc" -> npc(*text)
                "player" -> player(*text)
                else -> interpreter!!.sendDialogue(*text)
            }
        }
    }
}
