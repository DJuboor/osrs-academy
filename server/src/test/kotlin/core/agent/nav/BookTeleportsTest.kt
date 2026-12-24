package core.agent.nav

import TestUtils
import content.quest.plaguecity.PlagueCityListeners
import content.skill.magic.AncientTeleportPlugin
import content.skill.magic.Lunar
import content.skill.magic.LunarListeners
import content.skill.magic.Modern
import content.skill.magic.ModernListeners
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import core.api.setAttribute
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.nav.BookTeleports

/** The route planner's teleports are the spellbooks' own: each cast with only its listed runes lands where it says and spends them. */
class BookTeleportsTest {
    companion object { init { TestUtils.preTestSetup(); ModernListeners().defineListeners(); LunarListeners().defineListeners(); AncientTeleportPlugin().newInstance(null) } }

    private val modern = mapOf("Varrock" to Modern.VARROCK_TELEPORT, "Lumbridge" to Modern.LUMBRIDGE_TELEPORT, "Falador" to Modern.FALADOR_TELEPORT,
        "Camelot" to Modern.CAMELOT_TELEPORT, "Ardougne" to Modern.ARDOUGNE_TELEPORT)
    private val lunar = mapOf("Moonclan" to Lunar.MOONCLAN_TELEPORT, "Ourania" to Lunar.OURANIA_TELEPORT, "Waterbirth" to Lunar.WATERBIRTH_TELEPORT,
        "Barbarian" to Lunar.BARBARIAN_TELEPORT, "Khazard" to Lunar.KHAZARD_TELEPORT, "Fishing Guild" to Lunar.FISHING_GUILD_TELEPORT,
        "Catherby" to Lunar.CATHERBY_TELEPORT, "Ice Plateau" to Lunar.ICE_PLATEAU_TELEPORT)

    private fun cast(book: SpellBook, names: Map<String, Int>, run: (core.game.node.entity.player.Player, Int) -> Unit) {
        for ((name, button) in names) TestUtils.getMockPlayer("bt-${button}-${book.ordinal}").use { p ->
            p.spellBookManager.setSpellBook(book)
            setAttribute(p, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, true)
            val t = BookTeleports.of(p).single { it.name == name }
            assertTrue(t.learnt, name)
            p.skills.setStaticLevel(Skills.MAGIC, t.level); p.skills.setLevel(Skills.MAGIC, t.level)
            p.location = Location(3222, 3218, 0)
            for (r in t.runes) p.inventory.add(core.game.node.item.Item(r.id, r.amount))
            run(p, button)
            TestUtils.advanceTicks(8, false)
            assertEquals(t.to.x to t.to.z, p.location.x to p.location.z, "$name landed at ${p.location}")
            assertTrue(p.location.y - t.to.y in 0..(if (book == SpellBook.ANCIENT) 2 else 0), "$name landed at ${p.location}")
            assertEquals(0, p.inventory.itemCount(), "$name's runes")
        }
    }

    @Test fun theStandardBook() = cast(SpellBook.MODERN, modern) { p, b -> SpellListeners.run(b, SpellListener.NONE, "modern", p) }

    @Test fun theLunarBook() = cast(SpellBook.LUNAR, lunar) { p, b -> SpellListeners.run(b, SpellListener.NONE, "lunar", p) }

    @Test fun theAncientBook() {
        val names = TestUtils.getMockPlayer("bt-names").use { p -> p.spellBookManager.setSpellBook(SpellBook.ANCIENT); BookTeleports.of(p).map { it.name } }
        assertEquals(AncientTeleportPlugin.BUTTONS.size, names.size)
        cast(SpellBook.ANCIENT, names.zip(AncientTeleportPlugin.BUTTONS.toList()).toMap()) { p, b -> SpellBook.ANCIENT.getSpell(b)!!.cast(p, p) }
    }
}
