package content.skill.construction

import content.data.Quests
import content.skill.construction.Decoration
import core.api.addDialogueAction
import core.api.animate
import core.api.hasLevelStat
import core.api.hasRequirement
import core.api.lock
import core.api.playAudio
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.game.event.SpellbookChangeEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * OSRS's spellbook altars on the study's crystal ball space (Decoration's ANCIENT_ALTAR, LUNAR_ALTAR and OCCULT_ALTAR;
 * locs and icons are server/tools/cache's). Venerate on the Ancient or Lunar altar switches to its book or back to the
 * standard one; the occult altar switches among all three (530 has no Arceuus). A book needs what the real altar asks
 * (its quest and Magic level), and the switch is the real altars' (MagicAltarListener) but for the Ancient altar's
 * prayer drain, which OSRS's house altars don't take. Upgrade turns either altar into the occult one for the other's
 * materials.
 */
object SpellbookAltars {
    const val ANCIENT = 42028
    const val LUNAR = 42029
    const val OCCULT = 42030

    fun current(player: Player): SpellBook = SpellBook.forInterface(player.spellBookManager.spellBook)

    /** Venerate on the Ancient or Lunar altar: to its book, or back to the standard one from it. */
    fun venerate(player: Player, book: SpellBook) = switch(player, if (current(player) == book) SpellBook.MODERN else book)

    /** Venerate on the occult altar: a pick of the other books. */
    fun occultMenu(player: Player) {
        val books = listOf(SpellBook.MODERN, SpellBook.ANCIENT, SpellBook.LUNAR) - current(player)
        sendDialogueOptions(player, "Select a spellbook", *books.map(::label).toTypedArray())
        addDialogueAction(player) { p, button -> books.getOrNull(button - 2)?.let { switch(p, it) } }
    }

    private fun label(book: SpellBook) = when (book) { SpellBook.ANCIENT -> "Ancient"; SpellBook.LUNAR -> "Lunar"; else -> "Standard" }

    fun switch(player: Player, book: SpellBook) {
        if (current(player) == book) {
            sendMessage(player, "You're already using the ${label(book).lowercase()} spellbook.")
            return
        }
        if (book == SpellBook.ANCIENT && !(hasRequirement(player, Quests.DESERT_TREASURE) && magic(player, 50))) return
        if (book == SpellBook.LUNAR && !(hasRequirement(player, Quests.LUNAR_DIPLOMACY) && magic(player, 65))) return
        lock(player, 3)
        playAudio(player, Sounds.PRAYER_RECHARGE_2674)
        animate(player, 645)
        val weaponInterface = player.getExtension<WeaponInterface>(WeaponInterface::class.java)
        if (weaponInterface != null && player.properties.autocastSpell != null) weaponInterface.selectAutoSpell(-1, true, true)
        player.dispatch(SpellbookChangeEvent(current(player), book, SpellBookManager.SpellbookChangeSource.ALTAR))
        sendMessage(player, when (book) {
            SpellBook.ANCIENT -> "You feel a strange wisdom fill your mind..."
            SpellBook.LUNAR -> "Lunar spells activated!"
            else -> "Modern spells activated!"
        })
        player.spellBookManager.setSpellBook(book)
        player.spellBookManager.update(player)
    }

    private fun magic(player: Player, level: Int): Boolean {
        if (hasLevelStat(player, Skills.MAGIC, level)) return true
        sendMessage(player, "You need a Magic level of at least $level in order to do this.")
        return false
    }

    /** What the occult altar costs over the altar it upgrades: the other altar's materials but the bricks and magic stone. */
    fun upgradeCost(altar: Int): Array<Item> = if (altar == ANCIENT) arrayOf(Item(Items.ASTRAL_RUNE_9075, 11000))
        else arrayOf(Item(Items.PHARAOHS_SCEPTRE_9050), Item(Items.BLOOD_RUNE_565, 1000))
}

class SpellbookAltarsListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(SpellbookAltars.ANCIENT), IntType.SCENERY, "venerate") { player, _ -> SpellbookAltars.venerate(player, SpellBook.ANCIENT); true }
        on(intArrayOf(SpellbookAltars.LUNAR), IntType.SCENERY, "venerate") { player, _ -> SpellbookAltars.venerate(player, SpellBook.LUNAR); true }
        on(intArrayOf(SpellbookAltars.OCCULT), IntType.SCENERY, "venerate") { player, _ -> SpellbookAltars.occultMenu(player); true }
        on(intArrayOf(SpellbookAltars.OCCULT), IntType.SCENERY, "standard") { player, _ -> SpellbookAltars.switch(player, SpellBook.MODERN); true }
        on(intArrayOf(SpellbookAltars.OCCULT), IntType.SCENERY, "ancient") { player, _ -> SpellbookAltars.switch(player, SpellBook.ANCIENT); true }
        on(intArrayOf(SpellbookAltars.OCCULT), IntType.SCENERY, "lunar") { player, _ -> SpellbookAltars.switch(player, SpellBook.LUNAR); true }
        on(intArrayOf(SpellbookAltars.ANCIENT, SpellbookAltars.LUNAR), IntType.SCENERY, "upgrade") { player, node ->
            PohBuild.upgrade(player, node as Scenery, Decoration.OCCULT_ALTAR, SpellbookAltars.upgradeCost(node.id))
            true
        }
    }
}
