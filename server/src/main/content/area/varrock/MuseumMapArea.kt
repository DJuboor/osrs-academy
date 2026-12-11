package content.area.varrock

import core.api.MapArea
import core.api.closeOverlay
import core.api.openOverlay
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Varbit ids** (3637-3661 museum) are OSRS gameval ids, assumed equal to 530's because the museum is 2006
 *   content. That they also cover the guard animations 6391/6392 supports this. 3662-3692 (the Natural History quiz's)
 *   are not in this cache, so the quiz keeps its state in saved attributes (NaturalHistory).
 * - **Finds and their varbits:** 36 old symbol = 3646, 37 ancient symbol = 3645, 44 ancient coin = 3647, 45 old coin
 *   = 3648, 22 pottery = 3649, 42/43 talisman/tablet = 3644/3643. Varbit widths are unknown.
 * - **Interface 533 children** (2-20 models, 25 number, 26 creature text, 27 quiz text, 28 question, 29-31 answers)
 *   come from OSRS gameval; the 530 child count (33) matches. The same goes for 528 (text 2, number 16) and 534
 *   (text 2, number 84).
 * - **Runedoku 288/289** were laid out from the 530 cache, so the cells, palette and open/close buttons are
 *   reliable. Guesses: the palette's rune order, the clear button (289: 61; 288: 129) and the client container key
 *   (610).
 * - **Kudos interface 532:** text goes on child 1.
 * - **Lamp item ids:** 11188/11189 are new entries; the crate lamp reuses 11185 (500 XP).
 * - **Blackjack ids** 6408 (o) and 6410 (d), and the Menaphite range 6392-6406.
 * - **Blackjack swing animation** 4603.
 * - **Rates and prices:** the crunchy claw drop weight; the casket haul sizes and the 70% price.
 * - **Non-verbatim text** where no transcript has it: cleaning and crate messages, Nung's crab lines, the barge
 *   workers' line, "You don't know how to enchant that.", Runedoku messages.
 */

class MuseumMapArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> {
        val vmArea = ZoneBorders(3253, 3442, 3267, 3455)
        val vmBasementArea = ZoneBorders(1730, 4932, 1788, 4988)
        return arrayOf(vmArea, vmBasementArea)
    }

    override fun areaEnter(entity: Entity) {
        if (entity is Player) {
            openOverlay(entity.asPlayer(), Components.VM_KUDOS_532)
        }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player) {
            closeOverlay(entity.asPlayer())
        }
    }
}