package content.minigame.dungeoneering

import content.skill.MakeX
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * The start room's Summoning obelisk (Dungeoneering/Summoning, 2011-08: since 28 April 2010 a pouch takes only its charm
 * and its tertiary): the six families' pouches in ten tiers, each its level and infusing XP; a higher charm made into a
 * lower one at the obelisk; Summoning points renewed. All ids are 601's.
 */
object Summoning {
    const val OBELISK = 50205; const val POUCHES = 17935; const val GOLD_CHARM = 18017
    const val INFUSE_ANIM = 8500

    /** A family, in 601's order of pouches: its level at tier 0, the tertiary's first obj and count, the XP of each tier. */
    enum class Family(val base: Int, val tertiary: Int, val count: Int, val xp: List<Double>) {
        BLOODRAGER(1, 17630, 1, listOf(5.0, 19.5, 43.0, 68.5, 99.5, 157.0, 220.0, 325.0, 517.5, 810.0)),
        STORMBRINGER(3, 17448, 1, listOf(6.4, 21.5, 45.8, 72.3, 104.5, 164.0, 229.2, 336.6, 531.7, 827.0)),
        HOARDSTALKER(5, 17424, 1, listOf(7.1, 22.5, 47.2, 74.2, 107.0, 167.5, 233.8, 342.4, 538.8, 835.5)),
        SKINWEAVER(9, 18159, 2, listOf(8.5, 24.5, 50.0, 78.0, 112.0, 174.5, 243.0, 354.0, 553.0, 852.5)),
        WORLDBEARER(7, 17995, 1, listOf(7.8, 23.5, 48.6, 76.1, 109.5, 171.0, 238.4, 348.2, 545.9, 844.0)),
        DEATHSLINGER(2, 17682, 2, listOf(5.7, 20.5, 44.4, 70.4, 102.0, 160.5, 224.6, 330.8, 524.6, 818.5));

        fun pouch(t: Int) = POUCHES + 10 * ordinal + t
    }

    /** A tier's charm: gold for tiers 1-3, green 4-6, crimson 7-8, blue 9-10. */
    fun charm(t: Int) = GOLD_CHARM + when (t) { in 0..2 -> 0; in 3..5 -> 1; in 6..7 -> 2; else -> 3 }

    fun recipe(f: Family, t: Int) = Craft(Skills.SUMMONING, f.base + 10 * t, f.xp[t], listOf(charm(t) to 1, f.tertiary + 2 * t to f.count), f.pouch(t))

    /** Every pouch whose tertiary [p] carries, then the scrolls of each pouch carried; at most ten (a Make-X menu's). */
    fun makeable(p: Player): List<Craft> =
        (Family.values().flatMap { f -> (0..9).filter { inInventory(p, Dg.obj(f.tertiary + 2 * it), f.count) }.map { recipe(f, it) } } +
            scrolls(p)).take(10)

    /** A pouch made into ten scrolls of its tier (DgFamiliars), as at the surface's obelisk; no page gives an XP for it. */
    fun scrollRecipe(f: Family, t: Int) =
        Craft(Skills.SUMMONING, f.base + 10 * t, 0.0, listOf(f.pouch(t) to 1), DgFamiliars.kind(f).scroll + t, DgFamiliars.SCROLLS_A_POUCH)

    fun scrolls(p: Player): List<Craft> = Family.values().flatMap { f -> (0..9).filter { inInventory(p, Dg.obj(f.pouch(it))) }.map { scrollRecipe(f, it) } }

    fun renew(p: Player) {
        val base = getStatLevel(p, Skills.SUMMONING)
        if (getDynLevel(p, Skills.SUMMONING) >= base) { sendMessage(p, "You already have full summoning points."); return }
        p.skills.setLevel(Skills.SUMMONING, base)
        animate(p, 8502)
        sendMessage(p, "You renew your summoning points.")
    }

    /** A charm used on the obelisk becomes one of the tier below. */
    fun lower(p: Player, charm601: Int) {
        if (charm601 == GOLD_CHARM || !removeItem(p, Dg.obj(charm601))) return
        addItem(p, Dg.obj(charm601 - 1))
        sendMessage(p, "The obelisk turns your ${itemDefinition(Dg.obj(charm601)).name.lowercase()} into a ${itemDefinition(Dg.obj(charm601 - 1)).name.lowercase()}.")
    }
}

class SummoningListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        val obelisk = Dg.locs(Summoning.OBELISK)
        on(obelisk, IntType.SCENERY, "infuse-pouch") { p, _ ->
            val crafts = Summoning.makeable(p)
            if (crafts.isEmpty()) sendMessage(p, "You need a charm and the right tertiary to infuse a pouch, or a pouch to make scrolls.")
            else Crafts.menu(p, crafts, "Which pouch would you like to infuse?", "Infuse", Summoning.INFUSE_ANIM)
            true
        }
        on(obelisk, IntType.SCENERY, "renew-points") { p, _ -> Summoning.renew(p); true }
        onUseWith(IntType.SCENERY, (1..3).map { Dg.obj(Summoning.GOLD_CHARM + it) }.toIntArray(), *obelisk) { p, used, _ ->
            Summoning.lower(p, used.id - Dg.obj(0)); true
        }
        onUseWith(IntType.SCENERY, (0 until 60).map { Dg.obj(Summoning.POUCHES + it) }.toIntArray(), *obelisk) { p, used, _ ->
            val (f, t) = DgFamiliars.pouchOf(used.id) ?: return@onUseWith true
            Crafts.menu(p, listOf(Summoning.scrollRecipe(f, t)), "How many pouches would you like to make into scrolls?", "Transform", Summoning.INFUSE_ANIM)
            true
        }
    }
}
