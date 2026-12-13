package platform.rl

import content.data.EnchantedJewellery
import content.data.Quests
import content.quest.plaguecity.PlagueCityListeners
import content.skill.magic.Lunar
import content.skill.slayer.RunePouchSpells
import core.api.hasRequirement
import content.item.TeleTabsListener.TeleTabs
import content.skill.magic.Modern
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import content.skill.magic.SpellUtils
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.SkillcapeFunctions
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.entity.combat.spell.MagicSpell
import content.skill.magic.AncientTeleportPlugin
import core.game.world.GameWorld
import org.rs09.consts.Items

/**
 * A live seat's way out (a seat's leave head left the character standing in the chamber, and a policy
 * holding a max cape and a rune pouch's runes was refused for want of a teleport). What the leave head does on a person's
 * own character seated through env_seat: their own teleport, by the game's own path, as their click would do it, so it
 * costs what it costs. In this order, each only if the character has it and can use it now:
 * 1. a teleport of their spellbook to a town or a guild (the standard book's, Trollheim's after Eadgar's Ruse among them,
 *    the Lunar book's and the Ancients' outside the Wilderness) at their Magic level, the runes counted as every spell
 *    counts them (the pack, a carried rune pouch, a staff, combination runes), cast through the spell's own listener;
 * 2. teleport jewellery worn or carried with a charge left (glory, dueling, games, skills, combat, slaying), through
 *    the function its destination dialogue calls, its first destination; a Max cape or a skillcape with a teleport, its
 *    own option's teleport;
 * 3. a teleport tablet carried, broken through its listener.
 * The place's own teleport checks hold (ZoneMonitor: a chamber or a minigame that forbids it, the Wilderness's level 20
 * and 30, a teleblock). None: the leave head stays shut and the policy fights on. Training's leave (Boss.act on a seat
 * that is not live) is untouched.
 */
object WayOut {
    /** A way out: what it is, its zone check's kind (0 a spell or tablet, 1 an item) and item, and the click (whether the teleport started). */
    class Way(val what: String, val type: Int, val node: Item?, val go: (Player) -> Boolean)

    /** What the AI is told when the character has none. */
    const val NONE = "none: no teleport the character can use here (a teleport spell's Magic level and runes, a rune pouch's " +
        "included; teleport jewellery or a cape; a tablet), so the policy will fight until the stop condition or a death"

    private class Spell(val name: String, val book: SpellBook, val button: Int, val level: Int, val runes: Array<Item>, val known: (Player) -> Boolean = { true })
    private fun runes(vararg r: Pair<Int, Int>) = r.map { (id, n) -> Item(id, n) }.toTypedArray()
    private const val LAW = Items.LAW_RUNE_563; private const val AIR = Items.AIR_RUNE_556; private const val FIRE = Items.FIRE_RUNE_554
    private const val WATER = Items.WATER_RUNE_555; private const val EARTH = Items.EARTH_RUNE_557; private const val ASTRAL = Items.ASTRAL_RUNE_9075
    private const val SOUL = Items.SOUL_RUNE_566; private const val BLOOD = Items.BLOOD_RUNE_565
    /** The teleports of the standard and Lunar books to a town or a guild, with their level, runes and the quest a
     *  listener asks for, as ModernListeners and LunarListeners cast them (Trollheim with the trollheim_gwd dial lands
     *  in God Wars, as its spell does); the Ancients' that land outside the Wilderness, as AncientTeleportPlugin casts
     *  them (Dareeyak, Carrallangar, Annakarl and Ghorrock land in it and are not taken). */
    private val SPELLS = listOf(
        Spell("Varrock Teleport", SpellBook.MODERN, Modern.VARROCK_TELEPORT, 25, runes(FIRE to 1, AIR to 3, LAW to 1)),
        Spell("Lumbridge Teleport", SpellBook.MODERN, Modern.LUMBRIDGE_TELEPORT, 31, runes(EARTH to 1, AIR to 3, LAW to 1)),
        Spell("Falador Teleport", SpellBook.MODERN, Modern.FALADOR_TELEPORT, 37, runes(WATER to 1, AIR to 3, LAW to 1)),
        Spell("Camelot Teleport", SpellBook.MODERN, Modern.CAMELOT_TELEPORT, 45, runes(AIR to 5, LAW to 1)),
        Spell("Ardougne Teleport", SpellBook.MODERN, Modern.ARDOUGNE_TELEPORT, 51, runes(WATER to 2, LAW to 2)) { it.getAttribute(PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, false) },
        Spell("Watchtower Teleport", SpellBook.MODERN, Modern.WATCHTOWER_TELEPORT, 58, runes(EARTH to 2, LAW to 2)) { hasRequirement(it, Quests.WATCHTOWER, false) },
        Spell("Trollheim Teleport", SpellBook.MODERN, Modern.TROLLHEIM_TELEPORT, 61, runes(FIRE to 2, LAW to 2)) { hasRequirement(it, Quests.EADGARS_RUSE, false) },
        Spell("Moonclan Teleport", SpellBook.LUNAR, Lunar.MOONCLAN_TELEPORT, 69, runes(ASTRAL to 2, LAW to 1, EARTH to 2)),
        Spell("Waterbirth Teleport", SpellBook.LUNAR, Lunar.WATERBIRTH_TELEPORT, 72, runes(ASTRAL to 2, LAW to 1, WATER to 1)),
        Spell("Barbarian Teleport", SpellBook.LUNAR, Lunar.BARBARIAN_TELEPORT, 75, runes(ASTRAL to 2, LAW to 2, FIRE to 3)),
        Spell("Khazard Teleport", SpellBook.LUNAR, Lunar.KHAZARD_TELEPORT, 78, runes(ASTRAL to 2, LAW to 2, WATER to 4)),
        Spell("Fishing Guild Teleport", SpellBook.LUNAR, Lunar.FISHING_GUILD_TELEPORT, 85, runes(ASTRAL to 3, LAW to 3, WATER to 10)),
        Spell("Catherby Teleport", SpellBook.LUNAR, Lunar.CATHERBY_TELEPORT, 87, runes(ASTRAL to 3, LAW to 3, WATER to 10)),
        Spell("Paddewwa Teleport", SpellBook.ANCIENT, 20, 54, runes(LAW to 2, FIRE to 1, AIR to 1)),
        Spell("Senntisten Teleport", SpellBook.ANCIENT, 21, 60, runes(SOUL to 1, LAW to 2)),
        Spell("Kharyrll Teleport", SpellBook.ANCIENT, 22, 66, runes(LAW to 2, BLOOD to 1)),
        Spell("Lassar Teleport", SpellBook.ANCIENT, 23, 72, runes(LAW to 2, WATER to 4)),
        Spell("Barrows Teleport", SpellBook.ANCIENT, AncientTeleportPlugin.BARROWS_BUTTON, 83, runes(BLOOD to 1, LAW to 2, SOUL to 2)))

    /** The capes' teleports taken, by their option's place (SkillcapeFunctions.options, MaxCape.TELEPORTS): towns and guilds. */
    private val CAPE_PLACES = listOf("Warriors' Guild", "Crafting Guild", "Fishing Guild", "Mining Guild", "Cooking Guild", "Wizards' Tower",
        "Seers' Village", "Catherby patches", "Ardougne Market", "Gnome Course", "Mage Training Arena", "Rimmington")

    /** The tablets taken, towns first. */
    private val TABS = listOf(TeleTabs.VARROCK_TELEPORT, TeleTabs.LUMBRIDGE_TELEPORT, TeleTabs.FALADOR_TELEPORT, TeleTabs.CAMELOT_TELEPORT,
        TeleTabs.ADDOUGNE_TELEPORT, TeleTabs.WATCH_TOWER_TELEPORT)

    /** Every way out [p] has now, in order (game thread). */
    fun all(p: Player): Sequence<Way> = sequence {
        if (p.getAttribute("magic-delay", 0) <= GameWorld.ticks)
            for (s in SPELLS) if (p.spellBookManager.spellBook == s.book.interfaceId && p.skills.getLevel(Skills.MAGIC) >= s.level && s.known(p) && castable(p, s))
                yield(Way(s.name, 0, null) { q -> started(q) {
                    if (s.book == SpellBook.ANCIENT) MagicSpell.castSpell(q, SpellBook.ANCIENT, s.button, q)
                    else SpellListeners.run(s.button, SpellListener.NONE, s.book.name.lowercase(), q)
                } })
        val worn = (0 until 14).mapNotNull { p.equipment[it] }
        val carried = p.inventory.toArray().filterNotNull()
        for ((item, wearing) in worn.map { it to true } + carried.map { it to false }) {
            val j = EnchantedJewellery.idMap[item.id]?.takeIf { it != EnchantedJewellery.RING_OF_LIFE && it.locations.isNotEmpty() } ?: continue
            if (j.isLastItemIndex(j.getItemIndex(item)) && !j.isCrumble) continue // no charge left
            yield(Way(item.name, 1, item) { q -> j.attemptTeleport(q, item, 0, true, wearing) })
        }
        for (item in worn + carried) cape(item.id)?.let { (place, run) -> yield(Way("${item.name} ($place)", 1, null) { q -> started(q) { run(q) } }) }
        for (t in TABS) carried.firstOrNull { it.id == t.item }?.takeIf { t.requirementCheck(p) }?.let { tab ->
            yield(Way(tab.name, 0, null) { q -> started(q) { InteractionListeners.run(tab.id, IntType.ITEM, "break", q, tab) } })
        }
    }

    /** [p]'s first way out the place allows, but those it refused already ([barred]: asked once a seat, its refusal said once). */
    fun of(p: Player, barred: MutableSet<String>): Way? {
        if (p.isTeleBlocked) return null
        return all(p).firstOrNull { w -> w.what !in barred && (p.zoneMonitor.teleport(w.type, w.node) || !barred.add(w.what)) }
    }

    /** Takes [w] (game thread): whether the teleport started. */
    fun take(p: Player, w: Way): Boolean = w.go(p)

    /** What [p] has toward a way out, for a refusal that says why: the book, Magic level and the runes a spell counts
     *  (the pack's and a carried pouch's). */
    fun has(p: Player): String {
        val book = SpellBook.forInterface(p.spellBookManager.spellBook)?.name?.lowercase() ?: "unknown"
        val runes = listOf(LAW, AIR, FIRE, WATER, EARTH, ASTRAL, SOUL, BLOOD).mapNotNull { id -> RunePouchSpells.available(p, id).takeIf { it > 0 }?.let { "${Item(id).name} $it" } }
        return "the $book spellbook, Magic ${p.skills.getLevel(Skills.MAGIC)}, runes (pack and pouch): ${runes.ifEmpty { listOf("none") }.joinToString()}" +
            (if (p.isTeleBlocked) "; teleblocked" else "")
    }

    private fun castable(p: Player, s: Spell): Boolean = (SpellUtils.hasRunes(p, s.runes) == null).also { p.removeAttribute("spell:runes") }

    /** A Max cape's (where the preset's power has it) or a skillcape's first teleport of [CAPE_PLACES]: the place and its option. */
    private fun cape(id: Int): Pair<String, (Player) -> Unit>? {
        val options = if (MaxCape.isCape(id)) (if (platform.scaling.Power.on) MaxCape.TELEPORTS else return null)
            else SkillcapeFunctions.skillOf(id).takeIf { it >= 0 }?.let { SkillcapeFunctions.options(it) } ?: return null
        return CAPE_PLACES.firstNotNullOfOrNull { place -> options.firstOrNull { it.first.substringAfterLast('>') == place }?.let { place to it.second } }
    }

    /** Whether [click] started a teleport (TeleportManager's pulse is a new one). */
    private fun started(p: Player, click: () -> Unit): Boolean {
        val before = p.teleporter.currentTeleport
        click()
        return p.teleporter.currentTeleport.let { it != null && it !== before }
    }
}
