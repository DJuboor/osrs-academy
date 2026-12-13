package platform.live

import content.data.Quests
import core.api.equipSlot
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * What the page's side panel and bank window show of a player, read on the game thread: skills, inventory, worn
 * items, prayer, run energy (/api/player/panel) and the bank with its tabs (/api/player/bank).
 */
object Views {
    internal val SLOTS = mapOf(
        "head" to EquipmentContainer.SLOT_HAT, "cape" to EquipmentContainer.SLOT_CAPE, "neck" to EquipmentContainer.SLOT_AMULET,
        "weapon" to EquipmentContainer.SLOT_WEAPON, "body" to EquipmentContainer.SLOT_CHEST, "shield" to EquipmentContainer.SLOT_SHIELD,
        "legs" to EquipmentContainer.SLOT_LEGS, "hands" to EquipmentContainer.SLOT_HANDS, "feet" to EquipmentContainer.SLOT_FEET,
        "ring" to EquipmentContainer.SLOT_RING, "ammo" to EquipmentContainer.SLOT_ARROWS,
    )

    /** The page's skill names (the client's own: "Runecraft", not the server's "Runecrafting"). */
    internal fun skillName(i: Int) = Skills.SKILL_NAME[i].let { if (it == "Runecrafting") "Runecraft" else it }

    private fun item(it: Item?) = it?.let { mapOf("id" to it.id, "name" to it.name, "count" to it.amount) }

    internal fun title(name: String) = name.lowercase().split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private val spells: Map<Int, Int> by lazy { (0..80).mapNotNull { b -> SpellBook.MODERN.getSpell(b)?.let { b to it.levelRequirement() } }.toMap() }

    fun panel(p: Player): Map<String, Any?> = mapOf(
        "name" to Live.key(p), "online" to true,
        "skills" to Skills.SKILL_NAME.indices.associate { i ->
            skillName(i) to mapOf("level" to p.skills.getStaticLevel(i), "boosted" to p.skills.getLevel(i), "xp" to p.skills.getExperience(i).toLong())
        },
        "inventory" to p.inventory.toArray().mapIndexedNotNull { slot, it -> it?.let { mapOf("slot" to slot, "id" to it.id, "name" to it.name, "count" to it.amount) } },
        "equipment" to SLOTS.mapValues { (_, slot) -> item(p.equipment[slot]) },
        "prayer" to mapOf("points" to p.skills.prayerPoints.toInt(), "max" to p.skills.getStaticLevel(Skills.PRAYER), "active" to p.prayer.active.map { title(it.name) }),
        "spec" to p.settings.specialEnergy,
        "familiar" to familiar(p),
        "runEnergy" to p.settings.runEnergy.toInt(),
        // the quest tab: each quest's state by its name (0 not started, 1 started, 2 done), as the client script colours it
        "questPoints" to p.questRepository.points,
        "quests" to Quests.values().associate { q -> q.questName to p.questRepository.getStage(q).let { if (it >= 100) 2 else if (it > 0) 1 else 0 } },
        // the magic tab: the standard spellbook's level for each spell, by the interface child the spell is
        "spells" to spells,
        "objective" to Live.objectives[Live.key(p)],
        "score" to Live.scores[Live.key(p)],
        "lines" to Live.agentLines(Live.key(p)),
        "copilot" to platform.agent.Copilot.session(Live.key(p))?.takeIf { it.state != "stopped" }?.view(), "controlledBy" to null,
    )

    /** What a fight's view and its replay show of a fighter: the backpack and worn gear as the panel has them,
     *  hitpoints, prayer (and which are on) and special energy. Compared tick to tick, so a replay keeps only changes. */
    fun kit(p: Player): Map<String, Any?> = mapOf(
        "inventory" to p.inventory.toArray().mapIndexedNotNull { slot, it -> it?.let { mapOf("slot" to slot, "id" to it.id, "name" to it.name, "count" to it.amount) } },
        "equipment" to SLOTS.mapValues { (_, slot) -> item(p.equipment[slot]) },
        "hp" to listOf(p.skills.lifepoints, p.skills.maximumLifepoints),
        "prayer" to mapOf("points" to p.skills.prayerPoints.toInt(), "max" to p.skills.getStaticLevel(Skills.PRAYER), "active" to p.prayer.active.map { title(it.name) }),
        "spec" to p.settings.specialEnergy,
        "food" to p.inventory.toArray().count { it != null && it.definition.hasAction("eat") },
        "skills" to Skills.SKILL_NAME.indices.associate { i -> skillName(i) to mapOf("level" to p.skills.getStaticLevel(i), "boosted" to p.skills.getLevel(i)) },
        "familiar" to familiar(p),
    )

    /** The familiar [p] has out, and what it carries when it is a beast of burden; null for none. */
    fun familiar(p: Player): Map<String, Any?>? {
        val f = p.familiarManager.takeIf { it.hasFamiliar() }?.familiar ?: return null
        val pack = (f as? content.skill.summoning.BurdenBeast)?.container
        return mapOf("id" to f.id, "name" to f.name,
            "items" to pack?.toArray()?.mapIndexedNotNull { slot, it -> it?.let { mapOf("slot" to slot, "id" to it.id, "name" to it.name, "count" to it.amount) } })
    }

    /** The academy's category for the bank's category tabs. */
    private fun group(it: Item): String {
        val n = it.name.lowercase()
        val d = it.definition
        return when {
            n.endsWith(" logs") || n == "logs" -> "Logs"
            n.endsWith(" ore") || n.endsWith(" bar") || n == "coal" -> "Ores & bars"
            n.endsWith(" rune") -> "Runes"
            n.startsWith("grimy ") || d.hasAction("clean") -> "Herbs"
            d.hasAction("eat") || d.hasAction("drink") -> "Food"
            equipSlot(it.id) != null -> "Gear"
            else -> "Other"
        }
    }

    /** The bank in the page's order: the tabs 1-8 first, then the main tab, as the page lays out its runs. */
    fun bank(p: Player): Map<String, Any?> {
        val b = p.bank
        val all = b.toArray()
        val starts = b.tabStartSlot
        val tabSizes = (1..8).map { b.getItemsInTab(it) }
        // tabs 1-8 hold [start, start + size); the main tab is every other slot, after them
        val order = ArrayList<Item>()
        val tabbed = HashSet<Int>()
        for (tab in 1..8) for (s in starts[tab] until starts[tab] + tabSizes[tab - 1]) { tabbed.add(s); all.getOrNull(s)?.let { order.add(it) } }
        for (s in all.indices) if (s !in tabbed) all[s]?.let { order.add(it) }
        val items = order.mapIndexed { slot, it ->
            val value = it.definition.value.toLong() * it.amount
            mapOf("slot" to slot, "id" to it.id, "name" to it.name, "count" to it.amount, "value" to value, "group" to group(it))
        }
        return mapOf(
            "name" to Live.key(p), "live" to true, "at" to System.currentTimeMillis(), "used" to items.size, "capacity" to b.capacity(),
            "value" to items.sumOf { it["value"] as Long }, "tabSizes" to tabSizes, "mainTab" to 0, "items" to items,
        )
    }
}
