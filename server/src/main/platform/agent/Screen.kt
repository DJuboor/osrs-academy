package platform.agent

import content.interfaces.BookInterface
import core.cache.def.impl.ComponentType
import core.cache.def.impl.IfaceDefinition
import core.game.node.entity.player.Player

/**
 * What an open interface shows, for the `interface` tool: the text on it, its item grids and its buttons. The text,
 * items, hidden flags and clickable slots are what the server sent this player ([AgentSession]); the rest (a label
 * the server never set, a button's options) is the cache's definition of the interface, which is what a client draws.
 */
object Screen {
    private val TAGS = Regex("<[^>]+>")
    private fun clean(s: String) = s.replace("<br>", " ").replace(TAGS, "").trim()

    /** The side tabs by the name a player knows them by: their slot in InterfaceManager.tabs. */
    val TABS = linkedMapOf("combat" to 0, "stats" to 1, "quests" to 2, "inventory" to 3, "equipment" to 4, "prayer" to 5, "magic" to 6, "summoning" to 7,
        "friends" to 8, "ignore" to 9, "clan" to 10, "settings" to 11, "emotes" to 12, "music" to 13, "logout" to 14)

    /** The bank sends its two grids to a component id the interfaces don't have; these are the ones a click lands on. */
    private val GRID_COMPONENT = mapOf((762 to 64000) to 73, (763 to 64000) to 0)

    /**
     * Buttons whose label or options the client's own scripts draw, so neither the cache's definition nor the server's
     * packets carry them: component to its label and options (null: keep the definition's). The engine's own tables
     * say what each press does: the stats tab's skills, the prayer book's prayers, the weapon tab's styles, autocast
     * and auto-retaliate (CombatTabInterface; the weapon tabs are not in a form IfaceDefinition reads), the academy
     * client's Collection Log button on the quest tab.
     */
    private fun known(p: Player, id: Int): Map<Int, Pair<String, List<String>?>> {
        val out = LinkedHashMap<Int, Pair<String, List<String>?>>()
        // a rewards window's rows by what they sell, which its scripts or pictures draw
        for (r in RewardWindows.rows(p, id)) if (r.button != null) out[r.button] = "${r.label}${r.what?.let { " ($it)" } ?: ""}" to listOf("Select")
        when (id) {
            content.skill.slayer.SlayerRewardsInterface.IFACE -> content.skill.slayer.SlayerRewardsInterface.let { w ->
                listOf("Unlock", "Extend", "Buy", "Tasks").forEachIndexed { i, tab -> out[w.TAB + i] = "$tab tab" to listOf("Open") }
                out[w.CLOSE] = "Close" to listOf("Close"); out[w.BACK] = "Back" to listOf("Select"); out[w.CONFIRM] = "Confirm" to listOf("Select")
                if (w.skilling(p)) out[w.BLOCK_SKILL] = "Block its skill: ${w.BLOCK_SKILL_PRICE} points" to listOf("Select")
                for (i in 0 until w.BLOCKS) out[w.BLOCKED + i] = "Blocked task ${i + 1}, named at ${w.BLOCKED_NAME + i}" to listOf("Unblock")
                for (i in 0 until w.BUYS) out[w.BUY + i]?.let { out[w.BUY + i] = it.first to listOf("Value", "Buy-1", "Buy-5", "Buy-10", "Buy-50") }
            }
            320 -> for (s in content.interfaces.StatsTabInterface.SkillConfig.values()) out[s.buttonID] = core.game.node.entity.skill.Skills.SKILL_NAME[s.skillID] to null
            271 -> for (t in core.game.node.entity.player.link.prayer.PrayerType.values()) out[t.button] = Character.name(t) to null
            274 -> out[content.system.CollectionLogInterface.QUEST_BUTTON] = "Collection Log" to listOf("Open")
            // the house's room menu: the client draws its rows from its own tables, so its buttons carry no names or options
            402 -> content.skill.construction.ConstructionInterface.MENU_ROOMS.zip(content.skill.construction.ConstructionInterface.MENU_BUTTONS).forEach { (room, button) ->
                out[button] = "${room.name.lowercase().replace('_', ' ')}: level ${room.getLevel()}, ${room.getCost()} coins" to listOf("Build")
            }
            // the house's teleport windows, drawn by the client from one packed line: their rows by name
            content.skill.construction.JewelleryBox.IFACE -> out.putAll(content.skill.construction.JewelleryBox.buttons(p))
            content.skill.construction.PortalNexus.IFACE -> out.putAll(content.skill.construction.PortalNexus.buttons(p))
            // a book's arrows, which are pictures only
            BookInterface.FANCY_BOOK_26 -> out.putAll(arrows(BookInterface.FANCY_BOOK_26_BUTTON_IDS))
            BookInterface.FANCY_BOOK_2_27 -> out.putAll(arrows(BookInterface.FANCY_BOOK_2_27_BUTTON_IDS))
            BookInterface.FANCY_BOOK_3_49 -> out.putAll(arrows(BookInterface.FANCY_BOOK_3_49_BUTTON_IDS))
        }
        val wi = p.getExtension<core.game.node.entity.combat.equipment.WeaponInterface>(core.game.node.entity.combat.equipment.WeaponInterface::class.java)
        if (wi != null && wi.weaponInterface.interfaceId == id) {
            val staff = wi.weaponInterface == core.game.node.entity.combat.equipment.WeaponInterface.WeaponInterfaces.STAFF
            for (button in 1..6) {
                val style = Tools.styleName(wi.weaponInterface, button) ?: continue
                // a staff's fourth and fifth buttons open the spell list to autocast from (defensive, then plain)
                out[button] = (if (staff && button >= 4) "Spell (autocast${if (button == 4) ", defensive" else ""}): opens the spell list" else style) to listOf("Select")
            }
            out[24] = "Auto retaliate" to listOf("Toggle")
        }
        return out
    }

    private fun arrows(ids: Array<Int>) = mapOf(ids[0] to ("Previous page" to listOf("Turn")), ids[1] to ("Next page" to listOf("Turn")))

    /**
     * The duel set-up screens' rule boxes (friendly 637, staked 631) by component, each with whether it is ticked: the
     * screen lists every rule, on or off, and the client draws the ticks from a varp, so the bare list reads as every
     * rule on (thorn declined each challenge as "a Fun Weapons duel" on a screen with no rule ticked).
     */
    private fun duelRules(p: Player, id: Int): Map<Int, Boolean> {
        if (id != 637 && id != 631) return emptyMap()
        val s = p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java) ?: return emptyMap()
        return content.minigame.duel.DuelRule.values().associate { platform.bots.minigames.duel.DuelFight.ruleButton(id == 631, it) to s.hasRule(it) }
    }

    /** The bank's main grid takes its options from the client's script; the opcodes are BankInterface's, in press_button's order. */
    private val GRID_OPTIONS = mapOf((762 to 73) to listOf("Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-last X", "Withdraw-X", "Withdraw-All", "Withdraw-All but one"),
        (396 to 132) to listOf("Build")) // a house space's furniture menu: a piece's slot is pressed to build it

    /** Every interface open for [p] with where it is: main, chatbox, overlay, tab (the one beside a main interface), or a side tab's name. */
    fun open(p: Player): List<Pair<String, Int>> {
        val m = p.interfaceManager
        val out = ArrayList<Pair<String, Int>>()
        m.opened?.let { out.add("main" to it.id) }
        m.singleTab?.let { out.add("tab" to it.id) }
        Tools.dialogueBox(p)?.let { out.add("chatbox" to it.id) }
        m.overlay?.let { out.add("overlay" to it.id) }
        for ((name, slot) in TABS) m.tabs[slot]?.let { out.add(name to it.id) }
        return out
    }

    /**
     * One interface's contents. [find] keeps only text, items and buttons containing it; each list is cut to [limit]
     * rows from [offset], with the full counts under `more` when anything was cut.
     */
    fun read(a: Agent, p: Player, id: Int, where: String, find: String?, offset: Int, limit: Int): Map<String, Any?> {
        val s = a.session
        val def = try { IfaceDefinition.forId(id) } catch (e: Exception) { null }
        val children = def?.children ?: emptyArray()
        val sentHidden = s.hidden[id].orEmpty()
        val rewards = content.skill.slayer.SlayerRewardsInterface
        fun hidden(child: Int): Boolean {
            if (id == rewards.IFACE && child < rewards.CLOSE) return true // the client draws the masters' window over 530's
            var c = child
            repeat(8) { // a component is hidden with the layer it sits on
                val d = children.getOrNull(c) ?: return false
                if (sentHidden[c] ?: d.hidden) return true
                if (d.overlayer < 0 || (d.overlayer and 0xFFFF) == c) return false
                c = d.overlayer and 0xFFFF
            }
            return false
        }
        val more = LinkedHashMap<String, Int>()
        fun <T> page(name: String, rows: List<T>): List<T> {
            if (rows.size > limit || offset > 0) more[name] = rows.size
            return rows.drop(offset).take(limit)
        }
        val want = find?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        fun keep(text: String?) = want == null || text?.lowercase()?.contains(want) == true

        // text: what the server set, else what the interface carries of its own
        val text = java.util.TreeMap<Int, String>()
        for ((i, d) in children.withIndex()) if (d?.type == ComponentType.TEXT && !d.text.isNullOrEmpty()) text[i] = d.text
        for ((i, t) in s.texts[id].orEmpty()) text[i] = t
        // the masters' entries as packed for the client's drawing: their buttons say them
        if (id == rewards.IFACE) text.keys.removeIf { it in rewards.ENTRY_DATA until rewards.RECLAIM }
        val shown = text.filter { (i, t) -> clean(t).isNotEmpty() && !hidden(i) && keep(clean(t)) }.map { (i, t) -> mapOf("component" to i, "text" to clean(t)) }

        // item grids: the containers the server bound to this interface's components
        val grids = s.grids[id].orEmpty().toSortedMap().mapNotNull { (child, key) ->
            val component = GRID_COMPONENT[id to child] ?: child
            if (hidden(component)) return@mapNotNull null
            val all = s.containers[key].orEmpty().withIndex().filter { it.value != null && keep(it.value!!.name) }
                .map { (slot, it) -> mapOf("slot" to slot, "id" to it!!.id, "name" to it.name, "count" to it.amount) }
            linkedMapOf("component" to component, "options" to (s.gridOptions[id]?.get(child) ?: options(children.getOrNull(component)).ifEmpty { GRID_OPTIONS[id to component].orEmpty() }),
                "items" to page("items.$component", all))
        }

        // buttons: components the interface gives options, and those whose slots the server made clickable
        val masks = s.masks[id].orEmpty()
        val known = known(p, id)
        val ticked = duelRules(p, id)
        val buttons = (children.indices + known.keys.filter { it >= children.size }).mapNotNull { i ->
            val d = children.getOrNull(i)
            if (d == null && i !in known) return@mapNotNull null
            val opts = s.gridOptions[id]?.get(i) ?: options(d).ifEmpty { known[i]?.second.orEmpty() }
            val mask = masks[i]
            if ((opts.isEmpty() && mask == null) || hidden(i)) return@mapNotNull null
            val label = text[i]?.let(::clean)?.takeIf { it.isNotEmpty() } ?: known[i]?.first
            if (!keep(label) && opts.none { keep(it) }) return@mapNotNull null
            linkedMapOf<String, Any?>("component" to i).also { b ->
                if (label != null) b["label"] = label
                ticked[i]?.let { b["on"] = it }
                b["options"] = opts
                if (mask != null && mask.third > 0) b["slots"] = listOf(mask.second, mask.third)
            }
        }
        // pictures the server put on components (a telescope's constellation, a star chart's): the model by id, an item or
        // NPC by name, so a picture can be matched to another without seeing it
        val pictures = s.models[id].orEmpty().toSortedMap().filter { (c, _) -> !hidden(c) }.map { (c, m) ->
            val (type, node) = m
            linkedMapOf<String, Any?>("component" to c, type.lowercase() to when (type) {
                "ITEM" -> core.cache.def.impl.ItemDefinition.forId(node).name
                "NPC" -> core.cache.def.impl.NPCDefinition.forId(node).name
                else -> node
            })
        }
        return linkedMapOf<String, Any?>("id" to id, "where" to where, "text" to page("text", shown), "items" to grids, "buttons" to page("buttons", buttons)).also {
            // a rewards window's name and what there is to spend; its rows are the buttons above, or a grid's prices here
            RewardWindows.view(p, id)?.let { w -> it["window"] = if (RewardWindows.rows(p, id).any { r -> r.button == null }) w else w - "rewards" }
            if (pictures.isNotEmpty()) it["pictures"] = pictures
            if (more.isNotEmpty()) it["more"] = more
        }
    }

    /** A component's options as the client lists them, first option first (press_button's option 0); "" for a gap. */
    private fun options(d: IfaceDefinition?): List<String> {
        if (d == null) return emptyList()
        val ops = d.ops?.map { clean(it ?: "") } ?: d.invOptions?.map { clean(it ?: "") } ?: listOfNotNull(d.option?.let(::clean)?.takeIf { it.isNotEmpty() })
        return ops.dropLastWhile { it.isEmpty() }
    }
}
