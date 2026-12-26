package content

import TestUtils
import content.data.Quests
import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.DgSpellbook
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Smuggler
import content.minigame.dungeoneering.SurgeSpell
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import content.skill.magic.SpellUtils
import core.api.itemDefinition
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Daemonheim's spellbook: the book in and out, its runes and staves, its XP and alchemy, gatestones and surges. */
class DgSpellbookTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); DgSpellbook.Spells().defineListeners(); DgSpellbook.Stones().defineListeners()
        content.skill.magic.AirSpell().newInstance(null); content.skill.magic.WaterSpell().newInstance(null); content.skill.magic.EarthSpell().newInstance(null)
        content.skill.magic.FireSpell().newInstance(null); content.skill.magic.VengeanceSpell().newInstance(null) } } // a lean world's class scan does not find them

    private val made = ArrayList<Player>()

    private fun mage(name: String, magic: Int = 99) = TestUtils.getMockPlayer("dgb-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3445, 3730, 0)
        it.inventory.clear(); it.equipment.clear()
        it.skills.setStaticLevel(Skills.MAGIC, magic); it.skills.setLevel(Skills.MAGIC, magic)
    }

    private fun floor(p: Player, complexity: Int = 1): Dungeon =
        Dungeon(DungeonSettings(1, complexity, DungeonSize.SMALL, 1), listOf(p)).also { it.start(); TestUtils.advanceTicks(2, false) }

    @AfterEach fun after() {
        made.forEach { p -> Dungeon.of(p)?.leave(p, false) }
        made.forEach { (it as AutoCloseable).close() }
    }

    @Test fun the_book_opens_in_a_dungeon_and_the_players_own_comes_back_as_they_leave() {
        val p = mage("book")
        p.spellBookManager.setSpellBook(SpellBook.LUNAR)
        val d = floor(p)
        assertEquals(DgSpellbook.IFACE, p.spellBookManager.spellBook)
        assertEquals(DgSpellbook.IFACE, p.interfaceManager.tabs[6]?.id, "the magic tab shows it, on a world no one has logged in on a floor")
        d.leave(p, false)
        assertEquals(SpellBook.LUNAR.interfaceId, p.spellBookManager.spellBook)
    }

    /** The fight takes the spell's style as the book sets it: with the staff's, the caster walked up to the monster first. */
    @Test fun autocast_set_in_the_book_is_cast_from_a_spells_range() {
        val p = mage("auto")
        p.equipment.replace(Item(1381), 3) // a staff of air
        p.getExtension<WeaponInterface>(WeaponInterface::class.java).updateInterface()
        p.properties.autocastSpell = null
        p.properties.combatPulse.updateStyle()
        assertEquals(CombatStyle.MELEE, p.properties.combatPulse.style)
        val wind = (0..200).first { DgSpellbook.combat(it) != null }
        assertTrue(DgSpellbook.button(p, 155, wind))
        assertNotNull(p.properties.autocastSpell)
        assertEquals(CombatStyle.MAGIC, p.properties.combatPulse.style)
        DgSpellbook.button(p, 155, wind) // the same spell again: off
        assertNull(p.properties.autocastSpell)
        assertEquals(CombatStyle.MELEE, p.properties.combatPulse.style)
    }

    /** The Spell buttons open the book's list, each of its buttons the spell its tooltip names; a pick autocasts, Cancel does not. */
    @Test fun a_staffs_spell_button_opens_the_books_own_list() {
        val p = mage("list")
        floor(p)
        p.equipment.replace(Item(18409), 3) // an air staff
        val staff = p.getExtension<WeaponInterface>(WeaponInterface::class.java)
        staff.updateInterface()
        val picks = content.interfaces.AutocastSelectPlugin().also { it.newInstance(null) }
        fun press(button: Int) { staff.setAttackStyle(5); staff.openAutocastSelect(); picks.handle(p, p.interfaceManager.tabs[0]!!, 155, button, -1, -1) }
        staff.setAttackStyle(5); staff.openAutocastSelect()
        assertEquals(DgSpellbook.AUTOCAST, p.interfaceManager.tabs[0]?.id)
        for (i in 0..19) {
            press(i)
            val spell = p.properties.autocastSpell!!
            val args = core.cache.def.impl.IfaceDefinition.forId(DgSpellbook.AUTOCAST, i).scripts.unknown.args
            assertEquals(spell.levelRequirement(), args[4], "button $i: ${args[5]}")
            assertEquals(CombatStyle.MAGIC, p.properties.combatPulse.style)
            assertEquals(90, p.interfaceManager.tabs[0]?.id, "the combat tab is back")
        }
        press(0); press(0) // the spell it has already: kept
        assertSame(SpellBook.MODERN.getSpell(1), p.properties.autocastSpell)
        DgSpellbook.button(p, 155, 25) // its Autocast in the book turns it off
        press(20)
        assertNull(p.properties.autocastSpell)
        assertEquals(CombatStyle.MELEE, p.properties.combatPulse.style)
    }

    @Test fun its_spells_take_daemonheims_runes_and_staves_not_the_surfaces() {
        val p = mage("runes")
        floor(p)
        val strike = DgSpellbook.spell(p, 25) as CombatSpell
        assertSame(SpellBook.MODERN.getSpell(1), strike) // Wind Strike
        p.inventory.clear(); p.equipment.clear() // the start kit's runes and staff
        p.inventory.add(Item(556), Item(558)) // the surface's air and mind runes
        assertNotNull(SpellUtils.hasRunes(p, strike.castRunes))
        p.inventory.add(Item(19184)) // Daemonheim's mind rune and an air staff
        p.equipment.replace(Item(18409), 3)
        assertNull(SpellUtils.hasRunes(p, strike.castRunes))
        assertEquals(listOf(19184 to 1), p.getAttribute<List<Item>>("spell:runes", null).map { it.id to it.amount })
    }

    @Test fun a_combat_spell_gives_a_tenth_of_its_base_xp_from_the_book() {
        val p = mage("xp")
        val strike = SpellBook.MODERN.getSpell(1)!!
        val before = p.skills.getExperience(Skills.MAGIC)
        strike.addExperience(p, 0)
        val surface = p.skills.getExperience(Skills.MAGIC) - before
        floor(p)
        val inside = p.skills.getExperience(Skills.MAGIC)
        strike.addExperience(p, 0)
        assertEquals(surface / 10, p.skills.getExperience(Skills.MAGIC) - inside, 1e-6)
    }

    @Test fun alchemy_pays_the_smugglers_coins_and_refuses_what_he_wont_take() {
        val p = mage("alch")
        floor(p)
        val helm = Dg.obj(16709) // a promethium full helm
        assertTrue(Smuggler.pays(helm) > 0)
        p.inventory.clear()
        p.inventory.add(Item(19183, 10), Item(19191, 2), Item(helm), Item(DgSpellbook.GATESTONE))
        SpellListeners.run(46, SpellListener.ITEM, "dungeoneering", p, p.inventory.toArray().first { it?.id == helm })
        assertEquals(itemDefinition(helm).value * 6 / 10, p.inventory.getAmount(Smuggler.COINS))
        assertEquals(2.0 * Smuggler.pays(helm), p.inventory.getAmount(Smuggler.COINS).toDouble(), 1.0) // twice what he pays
        TestUtils.advanceTicks(6, false)
        SpellListeners.run(46, SpellListener.ITEM, "dungeoneering", p, p.inventory.toArray().first { it?.id == DgSpellbook.GATESTONE })
        assertTrue(p.inventory.contains(DgSpellbook.GATESTONE, 1))
    }

    @Test fun a_gatestone_is_made_once_dropped_and_teleported_to_once() {
        val p = mage("stone")
        val d = floor(p)
        p.inventory.clear()
        p.inventory.add(Item(19189, 9))
        SpellListeners.run(DgSpellbook.CREATE, SpellListener.NONE, "dungeoneering", p)
        assertEquals(1, p.inventory.getAmount(DgSpellbook.GATESTONE))
        TestUtils.advanceTicks(6, false)
        SpellListeners.run(DgSpellbook.CREATE, SpellListener.NONE, "dungeoneering", p) // pointless with one in the pack
        assertEquals(1, p.inventory.getAmount(DgSpellbook.GATESTONE))
        val at = d.home.transform(2, 0, 0)
        p.location = at
        DgSpellbook.drop(p, DgSpellbook.GATESTONE)
        assertEquals(at, DgSpellbook.stone(p)!!.location)
        p.location = d.home
        SpellListeners.run(DgSpellbook.TELEPORT, SpellListener.NONE, "dungeoneering", p)
        TestUtils.advanceTicks(8, false)
        assertEquals(at, p.location)
        assertNull(DgSpellbook.stone(p)) // it shattered
    }

    @Test fun bound_runes_cast_as_their_runes_after_the_unbound() {
        val p = mage("bound")
        floor(p)
        p.inventory.clear()
        p.inventory.add(Item(19189, 1), Item(17500, 10)) // a cosmic rune and ten bound ones
        SpellListeners.run(DgSpellbook.CREATE, SpellListener.NONE, "dungeoneering", p)
        assertEquals(1, p.inventory.getAmount(DgSpellbook.GATESTONE), "the bound cosmic runes were not counted")
        assertEquals(0, p.inventory.getAmount(19189))
        assertEquals(8, p.inventory.getAmount(17500))
    }

    @Test fun the_books_home_teleport_takes_you_to_the_start_room() {
        val p = mage("home")
        val d = floor(p)
        val room = d.layout.rooms.first { it != d.layout.start }
        d.open(room)
        p.properties.teleportLocation = d.map.tile(room, 7, 7); TestUtils.advanceTicks(1, false)
        SpellListeners.run(DgSpellbook.HOME, SpellListener.NONE, "dungeoneering", p) // the book's own button
        TestUtils.advanceTicks(20, false)
        assertSame(d, Dungeon.of(p))
        assertEquals(d.home, p.location)
    }

    @Test fun no_teleport_leaves_the_icefiends_room_or_a_hard_mode_boss_room() {
        val rooms = listOf(Triple(Boss.LUMINESCENT_ICEFIEND, false, true), Triple(Boss.ICY_BONES, true, true), Triple(Boss.ICY_BONES, false, false))
        for ((boss, hard, holds) in rooms) {
            val p = mage("held$boss$hard")
            val d = Dungeon(DungeonSettings(3, 1, DungeonSize.SMALL, 1, hard = hard), listOf(p), boss = boss).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            d.bossMonster!!.isAggressive = false
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2); TestUtils.advanceTicks(1, false)
            SpellListeners.run(DgSpellbook.HOME, SpellListener.NONE, "dungeoneering", p)
            TestUtils.advanceTicks(20, false)
            assertEquals(if (holds) d.layout.boss else d.layout.start, d.map.roomAt(p.location), "$boss, hard mode $hard")
        }
    }

    @Test fun a_walk_click_ends_the_books_home_teleport() {
        val p = mage("homewalk")
        val d = floor(p)
        val room = d.layout.rooms.first { it != d.layout.start }
        d.open(room)
        val at = d.keyTile(room)
        p.properties.teleportLocation = at; TestUtils.advanceTicks(1, false)
        SpellListeners.run(DgSpellbook.HOME, SpellListener.NONE, "dungeoneering", p)
        TestUtils.advanceTicks(3, false)
        PacketProcessor.enqueue(Packet.WorldspaceWalk(p, at.x, at.y, false)) // the caster's click, even onto their own tile
        TestUtils.advanceTicks(20, false)
        assertEquals(room, d.map.roomAt(p.location), "walked out of it: still in the room")
    }

    @Test fun the_leader_of_a_complexity_5_floor_carries_the_group_gatestone_and_the_party_follows_it() {
        val p = mage("group")
        val d = floor(p, complexity = 5)
        assertTrue(p.inventory.contains(DgSpellbook.GROUP_GATESTONE, 1))
        assertEquals(p.location, DgSpellbook.groupStone(d))
        val at = d.home.transform(1, 1, 0)
        p.location = at
        DgSpellbook.drop(p, DgSpellbook.GROUP_GATESTONE)
        p.location = d.home
        assertEquals(at, DgSpellbook.groupStone(d))
    }

    @Test fun the_surges_hit_up_to_22_to_28_and_cast_with_daemonheims_runes() {
        val p = mage("surge")
        floor(p)
        val wind = SpellBook.DUNGEONEERING.getSpell(61) as SurgeSpell
        val fire = SpellBook.DUNGEONEERING.getSpell(66) as SurgeSpell
        assertEquals(22, wind.getMaximumImpact(p, p, null))
        assertEquals(28, fire.getMaximumImpact(p, p, null))
        p.inventory.clear(); p.equipment.clear()
        p.inventory.add(Item(19180, 7), Item(19187), Item(19186))
        assertNull(SpellUtils.hasRunes(p, wind.castRunes))
        assertSame(wind, DgSpellbook.combat(61))
    }

    @Test fun its_lunar_spells_want_lunar_diplomacy() {
        val p = mage("lunar")
        floor(p)
        assertEquals(6 to "none", DgSpellbook.listener(p, 51)) // Monster Examine
        assertNull(DgSpellbook.spell(p, 65)) // Vengeance
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LUNAR_DIPLOMACY), 100)
        assertEquals(6 to "lunar", DgSpellbook.listener(p, 51))
        assertSame(SpellBook.LUNAR.getSpell(14), DgSpellbook.spell(p, 65))
    }

    @Test fun the_filters_hide_their_spells_and_the_rest_close_up() {
        val p = mage("filter", magic = 1)
        floor(p)
        assertEquals(43, DgSpellbook.layout(p).size)
        assertEquals(13 to 12, DgSpellbook.layout(p)[24])
        DgSpellbook.button(p, 155, 9) // teleports off
        assertEquals(40, DgSpellbook.layout(p).size)
        assertEquals(13 to 12, DgSpellbook.layout(p)[25]) // Wind Strike closes up into the home teleport's place
        DgSpellbook.button(p, 155, 9); DgSpellbook.button(p, 155, 13) // teleports back, those above level 1 off
        assertEquals(setOf(24, 25), DgSpellbook.layout(p).keys)
    }
}
