package content.boss.zulrah

import core.game.node.entity.player.Player

/**
 * Zulrah's four rotations, phase by phase, as the OSRS wiki's strategy guide gives them (archive/online/osrs/
 * bosses-zulrah/Zulrah_Strategies.wikitext). Each phase is a [Form] at a [Spot] doing its [Act]s in order; after the
 * closing phase a new rotation starts at phase two. The fight ([Zulrah.Fight]) plays them; [observe] tells the
 * agents and the co-pilot (platform.agent.Tools' observe) the phase now and the next, so they can move and pray ahead.
 */
object ZulrahRotation {
    /** The three forms: their NPC ids (server/tools/cache Zulrah.kt) and what each attacks with. */
    enum class Form(val npc: Int, val colour: String, val attacks: String, val weakTo: String) {
        GREEN(8720, "green (serpentine)", "ranged", "magic"),
        RED(8721, "red (magma)", "a tail whip at your tile (move two tiles away)", "magic"),
        BLUE(8722, "blue (tanzanite)", "magic and ranged, mostly magic", "ranged"),
    }

    /**
     * Where Zulrah surfaces, round the shrine: its south-west tile relative to the shrine's middle ([Zulrah.MIDDLE]).
     * OSRS's, as RuneLite's Zulrah plugin placed them: from the middle spot (in the water between the U's arms) east and
     * west are ten tiles across and two south, south eleven south; each four tiles off the island, in dart range. They
     * stood six tiles further south, where darts reached the south spot from nowhere and the others from a corner.
     */
    enum class Spot(val dx: Int, val dy: Int) {
        MIDDLE(-2, 6), WEST(-12, 4), EAST(8, 4), SOUTH(-2, -5),
    }

    sealed class Act {
        /** [n] ranged attacks. */
        data class Ranged(val n: Int) : Act()
        /** [n] attacks, each magic or ranged, magic three times in four. */
        data class Mixed(val n: Int) : Act()
        /** The "Jad" phase: [n] attacks alternating, starting with ranged when [rangedFirst]. */
        data class Jad(val n: Int, val rangedFirst: Boolean) : Act()
        /** [n] tail whips. */
        data class Melee(val n: Int) : Act()
        /** [n] barrages of venom clouds. */
        data class Clouds(val n: Int) : Act()
        /** [n] snakeling orbs. */
        data class Snakelings(val n: Int) : Act()
        /** [n] clouds and snakelings alternating, a cloud barrage first. */
        data class CloudsAndSnakelings(val n: Int) : Act()

        fun describe(): String = when (this) {
            is Ranged -> "$n ranged attacks"
            is Mixed -> "$n magic/ranged attacks"
            is Jad -> "$n alternating ${if (rangedFirst) "ranged/magic" else "magic/ranged"} attacks (starts with ${if (rangedFirst) "ranged" else "magic"})"
            is Melee -> "$n tail whips"
            is Clouds -> "$n venom cloud barrages"
            is Snakelings -> "$n snakeling orbs"
            is CloudsAndSnakelings -> "$n venom clouds and snakelings, alternating"
        }
    }

    data class Phase(val form: Form, val spot: Spot, val acts: List<Act>) {
        fun describe(): String = "${form.name.lowercase()} at ${spot.name.lowercase()}: " + acts.joinToString(", then ") { it.describe() }
    }

    private fun p(form: Form, spot: Spot, vararg acts: Act) = Phase(form, spot, acts.toList())
    private val G = Form.GREEN
    private val R = Form.RED
    private val B = Form.BLUE
    private val MID = Spot.MIDDLE
    private val W = Spot.WEST
    private val E = Spot.EAST
    private val S = Spot.SOUTH

    /** The start of every rotation: green in the middle, four cloud barrages. */
    private val OPENING = p(G, MID, Act.Clouds(4))
    /** The end of rotations 1 and 2 and the last phase of 3 and 4: green in the middle, five ranged, four cloud barrages. */
    private val CLOSING = p(G, MID, Act.Ranged(5), Act.Clouds(4))

    val ROTATIONS: List<List<Phase>> = listOf(
        // 1, "Crimson A"
        listOf(OPENING, p(R, MID, Act.Melee(2)), p(B, MID, Act.Mixed(4)),
            p(G, S, Act.Ranged(5), Act.Snakelings(2), Act.Clouds(2), Act.Snakelings(2)),
            p(R, MID, Act.Melee(2)), p(B, W, Act.Mixed(5)), p(G, S, Act.Clouds(3), Act.Snakelings(4)),
            p(B, S, Act.Mixed(5), Act.CloudsAndSnakelings(5)), p(G, W, Act.Jad(10, rangedFirst = true), Act.Clouds(4)),
            p(R, MID, Act.Melee(2)), CLOSING),
        // 2, "Crimson B"
        listOf(OPENING, p(R, MID, Act.Melee(2)), p(B, MID, Act.Mixed(4)),
            p(G, W, Act.Clouds(3), Act.Snakelings(4)), p(B, S, Act.Mixed(5), Act.Snakelings(2), Act.Clouds(2), Act.Snakelings(2)),
            p(R, MID, Act.Melee(2)), p(G, E, Act.Ranged(5)), p(B, S, Act.Mixed(5), Act.CloudsAndSnakelings(5)),
            p(G, W, Act.Jad(10, rangedFirst = true), Act.Clouds(4)), p(R, MID, Act.Melee(2)), CLOSING),
        // 3, "Serp"
        listOf(OPENING, p(G, E, Act.Ranged(5), Act.Snakelings(3)), p(R, MID, Act.CloudsAndSnakelings(6), Act.Melee(2)),
            p(B, W, Act.Mixed(5)), p(G, S, Act.Ranged(5)), p(B, E, Act.Mixed(5)), p(G, MID, Act.Clouds(3), Act.Snakelings(3)),
            p(G, W, Act.Ranged(5)), p(B, MID, Act.Mixed(5), Act.Clouds(2), Act.Snakelings(3)),
            p(G, E, Act.Jad(10, rangedFirst = false)), p(B, MID, Act.Snakelings(4)), CLOSING),
        // 4, "Tanz"
        listOf(OPENING, p(B, E, Act.Snakelings(4), Act.Mixed(6)), p(G, S, Act.Ranged(4), Act.Clouds(2)),
            p(B, W, Act.Snakelings(4), Act.Mixed(4)), p(R, MID, Act.Melee(2), Act.Clouds(2)), p(G, E, Act.Ranged(4)),
            p(G, S, Act.Snakelings(6), Act.Clouds(3)), p(B, W, Act.Mixed(5), Act.Snakelings(4)), p(G, MID, Act.Ranged(4)),
            p(B, MID, Act.Mixed(4), Act.Clouds(3)), p(G, E, Act.Jad(8, rangedFirst = false)), p(B, MID, Act.Snakelings(4)), CLOSING),
    )

    /** The rotation's name as players call it. */
    val NAMES = listOf("Crimson A", "Crimson B", "Serp", "Tanz")

    /**
     * The phase after [phase] of [rotation]: the next, or after the last the second of a fresh rotation (the last
     * phase, green in the middle with its clouds, is the next rotation's first).
     */
    fun next(rotation: Int, phase: Int): Int = if (phase + 1 < ROTATIONS[rotation].size) phase + 1 else 1

    /** Infer from the surfaced forms only. Both crimson rotations share their first three phases. */
    internal fun visibleRotation(rotation: Int, phase: Int): String? =
        if (phase == 0 || (rotation < 2 && phase < 3)) null else "${rotation + 1} (${NAMES[rotation]})"

    internal fun visibleNext(rotation: Int, phase: Int): Phase? = when {
        phase == 0 || phase == ROTATIONS[rotation].lastIndex -> null
        rotation < 2 && phase == 2 -> null
        else -> ROTATIONS[rotation][phase + 1]
    }

    internal fun prayer(phase: Phase): String {
        val attack = phase.acts.firstOrNull { it !is Act.Clouds && it !is Act.Snakelings && it !is Act.CloudsAndSnakelings }
        return when (attack) {
            is Act.Jad -> if (attack.rangedFirst) "alternate missiles and magic, starting with missiles"
                else "alternate magic and missiles, starting with magic"
            is Act.Melee -> "move away from the targeted tile"
            is Act.Ranged -> "protect from missiles"
            is Act.Mixed -> "protect from magic (ranged is also possible)"
            else -> "no direct attacks"
        }
    }

    @JvmStatic fun observe(player: Player): Map<String, Any?>? {
        val fight = Zulrah.fight(player) ?: return null
        if (fight.over || fight.zulrah == null) return null
        val now = ROTATIONS[fight.rotation][fight.phase]
        val next = visibleNext(fight.rotation, fight.phase)
        return linkedMapOf(
            "rotation" to (visibleRotation(fight.rotation, fight.phase) ?: "not yet known"),
            "diving" to fight.diving,
            "phase" to fight.phase + 1,
            "now" to now.describe(),
            "form" to now.form.colour,
            "attacks" to now.acts.joinToString(", then ") { it.describe() },
            "weakTo" to now.form.weakTo,
            "pray" to if (fight.diving) "submerged" else prayer(now),
            "next" to next?.describe(),
            "zulrahHitpoints" to fight.zulrah?.skills?.lifepoints,
        )
    }

    /** observe's entries for platform.agent.Tools (none outside the shrine). */
    @JvmStatic fun observeEntries(player: Player): Array<Pair<String, Any?>> =
        observe(player)?.let { arrayOf("zulrah" to it) } ?: emptyArray()
}
