package content.item

import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Weapons that bite harder on one kind of creature, as OSRS has them: Silverlight and Darklight on demons (accuracy and
 * the maximum hit up 60%) and the Gadderhammer on shades (a quarter more damage, or one hit in twenty doubled).
 */
object BaneWeapons {
    private val SILVERLIGHTS = intArrayOf(Items.SILVERLIGHT_2402, Items.SILVERLIGHT_6745, Items.DARKLIGHT_6746)

    /** OSRS's monsters with its demon attribute (its wiki's infoboxes) that this world has. */
    private val DEMONS = hashSetOf("abyssal demon", "agrith naar", "balfrug kreeyath", "black demon", "bloodveld", "bouncer", "chronozon",
        "doomion", "greater demon", "hellhound", "holthion", "ice demon", "icefiend", "imp", "jungle demon", "k'ril tsutsaroth",
        "lesser demon", "lesser demon champion", "mutated bloodveld", "nechryael", "nezikchened", "othainian", "pyrefiend", "pyrelord",
        "skeleton hellhound", "tormented demon", "tstanon karlak", "waterfiend", "zakl'n gritch")

    /** A shade in its fighting form; its shadow turns into one when fought. */
    private val SHADES = hashSetOf("loar shade", "phrin shade", "riyl shade", "asyn shade", "fiyr shade")

    /** OSRS's fiery monsters: enchanted pearl bolts do more to them. */
    private val FIERY = hashSetOf("fire elemental", "fire giant", "pyrefiend")

    private fun weapon(attacker: Entity?): Int = (attacker as? Player)?.equipment?.get(3)?.id ?: -1

    @JvmStatic fun isDemon(victim: Entity?): Boolean = victim is NPC && victim.name.lowercase() in DEMONS

    @JvmStatic fun isFiery(victim: Entity?): Boolean =
        victim is NPC && victim.name.lowercase().let { it in FIERY || it == "king black dragon" || it.endsWith(" dragon") }

    /** What [attacker]'s accuracy and maximum hit on [victim] are multiplied by. */
    @JvmStatic fun demonbane(attacker: Entity?, victim: Entity?): Double =
        if (weapon(attacker) in SILVERLIGHTS && isDemon(victim)) 1.6 else 1.0

    /** A landed [hit] of the Gadderhammer's on a shade. */
    @JvmStatic fun gadderhammer(attacker: Entity?, victim: Entity?, hit: Int): Int {
        if (hit <= 0 || weapon(attacker) != Items.GADDERHAMMER_7668 || victim !is NPC || victim.name.lowercase() !in SHADES) return hit
        return if (RandomFunction.roll(20)) hit * 2 else hit * 5 / 4
    }
}
