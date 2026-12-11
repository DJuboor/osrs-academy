package content.area.polypore

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation

/**
 * The fungal, grifolic and ganodermic visors, leggings and ponchos (January 2012's wiki: flakes, Crafting levels and XP).
 * A piece's charge is the ticks of combat it has left ([LIFE], ten hours); a hit taken wears it by the ticks since the
 * last hit, at most [MAX_STEP] (so time out of combat costs nothing).
 */
object PolyporeArmour {
    /** One piece: its web, its flake, the pristine piece (whole), its degraded look (worn) and its half-spent look (spent). */
    class Piece(val web: Int, val flake: Int, val whole: Int, val flakes: Int, val level: Int, val xp: Double) {
        val worn get() = whole + 2
        val spent get() = whole + 3
    }

    const val LIFE = 60000
    const val MAX_STEP = 8
    private const val LAST_HIT = "polypore:armour-hit"

    /** The XP: each piece's own page (January 2012's for the ganodermic pieces and grifolic visor, the wiki's recipes for the rest). */
    val PIECES: List<Piece> = listOf(
        Piece(Polypore.VISOR_WEB, Polypore.FUNGAL_FLAKE, 20958, 300, 3, 15.0),
        Piece(Polypore.LEGGINGS_WEB, Polypore.FUNGAL_FLAKE, 20962, 1000, 12, 50.0),
        Piece(Polypore.PONCHO_WEB, Polypore.FUNGAL_FLAKE, 20966, 2500, 21, 125.0),
        Piece(Polypore.VISOR_WEB, Polypore.GRIFOLIC_FLAKE, 20970, 400, 65, 40.0),
        Piece(Polypore.LEGGINGS_WEB, Polypore.GRIFOLIC_FLAKE, 20974, 1200, 72, 120.0),
        Piece(Polypore.PONCHO_WEB, Polypore.GRIFOLIC_FLAKE, 20978, 3500, 78, 350.0),
        Piece(Polypore.VISOR_WEB, Polypore.GANODERMIC_FLAKE, 20982, 500, 86, 100.0),
        Piece(Polypore.LEGGINGS_WEB, Polypore.GANODERMIC_FLAKE, 20986, 1500, 92, 300.0),
        Piece(Polypore.PONCHO_WEB, Polypore.GANODERMIC_FLAKE, 20990, 5000, 98, 1000.0),
    )

    fun piece(id: Int): Piece? = PIECES.firstOrNull { id == it.whole || id == it.worn || id == it.spent }

    /** The ticks of combat [item] has left. */
    fun life(item: Item): Int = if (item.id == piece(item.id)?.whole) LIFE else item.charge.coerceIn(1, LIFE)

    /** Flakes on a web (with a needle and thread about) make the piece; on a worn piece they mend it to whole. */
    fun sew(player: Player, piece: Piece, target: Item) {
        val mending = target.id != piece.web
        if (target.id == piece.whole) { sendMessage(player, "Your ${target.name.lowercase()} needs no mending."); return }
        if (!inInventory(player, Polypore.NEEDLE) || !inInventory(player, Polypore.THREAD)) {
            sendMessage(player, "You need a needle and thread to sew the flakes on."); return
        }
        if (getDynLevel(player, Skills.CRAFTING) < piece.level) {
            sendMessage(player, "You need a Crafting level of ${piece.level} to do that."); return
        }
        val need = if (mending) Math.ceil(piece.flakes * (LIFE - life(target)) / LIFE.toDouble()).toInt().coerceAtLeast(1) else piece.flakes
        if (!inInventory(player, piece.flake, need)) {
            sendMessage(player, "You need $need ${getItemName(piece.flake).lowercase()}s to do that."); return
        }
        // the wiki's recipe takes a thread as a material; a mend is made "in the same manner" (the armour pages), paying the flakes' share of the XP
        if (!removeItem(player, Item(piece.flake, need)) || !removeItem(player, Item(Polypore.THREAD))) return
        replaceSlot(player, target.slot, Item(piece.whole, 1, LIFE))
        animate(player, Animation(1249))
        rewardXP(player, Skills.CRAFTING, piece.xp * need / piece.flakes)
        sendMessage(player, if (mending) "You mend the ${getItemName(piece.whole).lowercase()}." else "You sew the flakes onto the web.")
    }

    fun check(player: Player, item: Item) {
        val p = piece(item.id) ?: return
        sendMessage(player, "${getItemName(p.whole)}: %.1f%% remaining.".format(100.0 * life(item) / LIFE))
    }

    /** Clean: back to its web, half the flakes still in it handed back. */
    fun clean(player: Player, item: Item) {
        val p = piece(item.id) ?: return
        val flakes = p.flakes * life(item) / LIFE / 2
        if (flakes > 0 && !hasSpaceFor(player, Item(p.flake, flakes))) { sendMessage(player, "You don't have enough inventory space."); return }
        replaceSlot(player, item.slot, Item(p.web))
        if (flakes > 0) addItem(player, p.flake, flakes)
        sendMessage(player, "You pick the flakes off the web and recover $flakes of them.")
    }

    /** A hit taken: each piece worn wears by the ticks since the last hit (at most [MAX_STEP]). */
    @JvmStatic fun wearArmour(player: Player) {
        val now = getWorldTicks()
        val step = (now - getAttribute(player, LAST_HIT, now - MAX_STEP)).coerceIn(0, MAX_STEP)
        setAttribute(player, LAST_HIT, now)
        if (step == 0) return
        for (slot in intArrayOf(0, 4, 7)) {
            val item = player.equipment.get(slot) ?: continue
            val p = piece(item.id) ?: continue
            val left = life(item) - step
            val id = when { left <= 0 -> p.web; left <= LIFE / 2 -> p.spent; else -> p.worn }
            if (id == item.id) { item.charge = left; continue }
            player.equipment.replace(Item(id, 1, maxOf(left, 0)), slot)
            when (id) {
                p.web -> sendMessage(player, "Your ${getItemName(p.whole).lowercase()} has worn back to its web.")
                p.spent -> sendMessage(player, "Your ${getItemName(p.whole).lowercase()} is half worn.")
            }
        }
    }
}
