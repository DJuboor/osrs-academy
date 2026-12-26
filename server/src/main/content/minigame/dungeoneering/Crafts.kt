package content.minigame.dungeoneering

import content.data.Quests
import content.skill.MakeX
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.tools.END_DIALOGUE

/**
 * One thing a floor's skills make: [level] in [skill] and [takes] (601 objs and counts) make [amount] of [makes] for
 * [xp]; [tool] is kept. All ids are 601's ([Dg.obj] makes them ours).
 */
data class Craft(val skill: Int, val level: Int, val xp: Double, val takes: List<Pair<Int, Int>>, val makes: Int, val amount: Int = 1, val tool: Int? = null) {
    fun materials() = takes.map { (o, n) -> Item(Dg.obj(o), n) }
    fun recipe() = MakeX.Recipe(skill, level, materials())

    /** How many [p]'s pack makes. */
    fun most(p: Player): Int = takes.minOf { (o, n) -> amountInInventory(p, Dg.obj(o)) / n }

    /** Makes one: false, with the reason told, if [p] can't. */
    fun once(p: Player): Boolean {
        val name = Skills.SKILL_NAME[skill].lowercase()
        when {
            // Summoning's current level is its points, spent on familiars: a pouch needs the level itself
            (if (skill == Skills.SUMMONING) getStatLevel(p, skill) else getDynLevel(p, skill)) < level -> sendMessage(p, "You need a $name level of $level to make that.")
            tool != null && !Dg.hasTool(p, tool) -> sendMessage(p, "You need a ${itemDefinition(Dg.obj(tool)).name.lowercase()} to make that.")
            most(p) < 1 -> sendMessage(p, "You don't have the materials to make that.")
            else -> {
                val saved = KinshipClasses.roll(p, KinshipClasses.Kin.ARTISAN) // the artisan keeps half of each, rounded down
                materials().forEach { removeItem(p, if (saved) Item(it.id, it.amount - it.amount / 2) else it) }
                addItemOrDrop(p, Dg.obj(makes), amount)
                SharedXp.reward(p, skill, xp, level)
                DaemonheimTasks.made(p, Dg.obj(makes))
                // a pouch infused on the floor: clearing it at complexity 5 opens 6 (DungeonProgress.complete)
                if (makes in Summoning.POUCHES until Summoning.POUCHES + 60) Dungeon.of(p)?.pouches?.add(p.name)
                return true
            }
        }
        return false
    }
}

/**
 * The in-dungeon making skills at the start room's stations and from the pack: smelting and smithing (furnace, anvils),
 * spinning (wheel), sewing cloth and leather, fletching, runecrafting (altar) and herblore. Levels and XP are the 2010
 * wiki's (README); one made every [TICKS] ticks, the overworld's pace.
 */
object Crafts {
    const val TICKS = 3
    const val HAMMER = 17883; const val NEEDLE = 17446; const val THREAD = 17447; const val KNIFE = 17754
    const val BOW_STRING = 17752; const val FEATHER = 17796; const val SHAFT = 17742; const val HEADLESS = 17747
    const val ESSENCE = 17776; const val VIAL = 17490; const val VIAL_OF_WATER = 17492
    // the overworld's anims: smelt, hammer, spin, sew, fletch, string, runecraft (601's), mix
    const val SMELT_ANIM = 3243; const val SMITH_ANIM = 898; const val SPIN_ANIM = 894; const val SEW_ANIM = 1249
    /** The sound each making plays with its seq, where the seq has none of its own: the furnace's and the wheel's, as the overworld's
     *  smelting and spinning play them (SmeltingPulse, SpinningPulse); the anvil's seq carries its own hammer. */
    val SOUNDS = mapOf(SMELT_ANIM to org.rs09.consts.Sounds.FURNACE_2725, SPIN_ANIM to org.rs09.consts.Sounds.SPINNING_2590)
    const val FLETCH_ANIM = 1248; const val STRING_ANIM = 6678; const val MIX_ANIM = 363
    const val IMBUE_RUNES = 13659; const val IMBUE_STAFF = 13662; const val IMBUE_SPOT = 2571

    private fun lvl(t: Int, plus: Int = 0) = maxOf(1, 10 * t + plus)

    /** A furnace: each ore to its bar (Smithing page, 2010-04). */
    val SMELT = (0..9).map { t ->
        Craft(Skills.SMITHING, lvl(t), listOf(7.0, 13.3, 19.6, 25.9, 32.2, 38.5, 44.8, 51.1, 57.4, 63.7)[t], listOf(17630 + 2 * t to 1), 17650 + 2 * t)
    }

    /**
     * An anvil's work for a bar of tier t, in three lists: weapons, tools and arrowtips, armour (Smithing tables,
     * 2010-05): each item its level offset from 10t, its XP at tier 0 and its bars, the XP rising 9 a bar a tier.
     * Weapons and tools from complexity 3, armour from 4 (Complexity page).
     */
    class Smithed(val name: String, val first: Int, val step: Int, val plus: Int, val xp0: Double, val bars: Int, val amount: Int = 1)
    private val WEAPONS = listOf(Smithed("dagger", 16757, 8, 0, 10.0, 1), Smithed("rapier", 16935, 2, 3, 23.0, 2), Smithed("longsword", 16383, 2, 4, 24.0, 2),
        Smithed("battleaxe", 15753, 2, 5, 25.0, 2), Smithed("warhammer", 17019, 2, 3, 23.0, 2), Smithed("spear", 17063, 8, 7, 54.0, 4),
        Smithed("maul", 16405, 2, 8, 56.0, 4), Smithed("2h sword", 16889, 2, 8, 56.0, 4))
    private val TOOLS = listOf(Smithed("arrowtips", 17885, 5, 0, 10.0, 1, 15), Smithed("hatchet", 16361, 2, 2, 11.0, 1), Smithed("pickaxe", 16295, 2, 2, 11.0, 1))
    private val ARMOUR = listOf(Smithed("full helm", 16691, 2, 5, 25.0, 2), Smithed("chainbody", 16713, 2, 6, 39.0, 3), Smithed("platebody", 17239, 2, 9, 72.5, 5),
        Smithed("plateskirt", 16647, 2, 7, 40.5, 3), Smithed("platelegs", 16669, 2, 7, 40.5, 3), Smithed("kiteshield", 17341, 2, 6, 39.0, 3),
        Smithed("gauntlets", 16273, 2, 1, 10.5, 1), Smithed("boots", 16339, 2, 1, 10.5, 1))
    val SMITH_GROUPS = listOf("Weapons" to WEAPONS, "Tools and arrowtips" to TOOLS, "Armour" to ARMOUR)

    fun smithing(group: Int, t: Int): List<Craft> = SMITH_GROUPS[group].second.map { s ->
        Craft(Skills.SMITHING, lvl(t, s.plus), s.xp0 + 9.0 * s.bars * t, listOf(17650 + 2 * t to s.bars), s.first + s.step * t, s.amount, tool = HAMMER)
    }

    /** A spinning wheel: each textile to its cloth (Crafting page, 2011-10, the earliest with it; Duskweed's XP, unknown there, is ours). */
    val SPIN = (0..9).map { t ->
        Craft(Skills.CRAFTING, lvl(t), listOf(2.5, 3.0, 3.5, 4.0, 4.5, 6.0, 7.5, 9.0, 11.0, 12.0)[t], listOf(17448 + 2 * t to 1), 17468 + 2 * t)
    }

    /**
     * A needle on cloth of tier t: gloves, shoes, hood, robe bottom, robe top; on a hide: vambraces, boots, coif, chaps,
     * body (Crafting page, 2010-04: levels, XP, the cloth or hides each takes); a thread a piece (ours).
     */
    fun sewing(t: Int): List<Craft> = listOf(
        Triple(17151, 0, 1), Triple(16911, 2, 1), Triple(16735, 4, 2), Triple(16845, 6, 3), Triple(17217, 8, 5),
    ).mapIndexed { i, (first, plus, n) -> Craft(Skills.CRAFTING, lvl(t, plus), CLOTH_XP[i][t], listOf(17468 + 2 * t to n, THREAD to 1), first + 2 * t, tool = NEEDLE) }

    fun leather(t: Int): List<Craft> = listOf(
        Triple(17195, 1, 1), Triple(17297, 3, 1), Triple(17041, 5, 2), Triple(17319, 7, 3), Triple(17173, 9, 5),
    ).mapIndexed { i, (first, plus, n) -> Craft(Skills.CRAFTING, lvl(t, plus), LEATHER_XP[i][t], listOf(17424 + 2 * t to n, THREAD to 1), first + 2 * t, tool = NEEDLE) }

    private val CLOTH_XP = listOf(
        listOf(12.5, 21.0, 29.5, 38.0, 46.5, 55.0, 63.5, 72.0, 80.5, 89.0), listOf(14.2, 22.7, 31.2, 39.7, 48.2, 56.7, 65.2, 73.7, 82.2, 90.7),
        listOf(31.8, 48.8, 65.8, 82.8, 99.8, 116.8, 133.8, 150.8, 167.8, 184.8), listOf(52.8, 78.3, 103.8, 129.3, 154.8, 180.3, 205.8, 231.3, 256.8, 282.3),
        listOf(96.5, 139.0, 181.5, 224.0, 266.5, 309.0, 351.5, 394.0, 439.5, 482.0))
    private val LEATHER_XP = listOf(
        listOf(13.1, 21.6, 30.1, 38.6, 47.1, 55.6, 64.1, 72.6, 81.1, 89.6), listOf(14.8, 23.3, 31.8, 40.3, 48.8, 57.3, 65.8, 74.3, 82.8, 91.3),
        listOf(33.0, 50.0, 67.0, 84.0, 101.0, 118.0, 135.0, 152.0, 169.0, 186.0), listOf(54.6, 80.1, 105.6, 131.1, 156.6, 182.1, 207.6, 233.1, 258.6, 284.1),
        listOf(99.5, 142.0, 184.5, 269.5, 269.5, 312.0, 354.5, 397.0, 439.5, 482.0))

    /**
     * A knife on branches of tier t (Fletching page, 2010-04: the bows and the staves' levels; 2011-10, the earliest with
     * them: the shafts and traps): a shortbow and longbow unstrung, a staff (its XP unrecorded; ours, the shortbow's),
     * arrow shafts (more the higher the tier, 0.3 XP each) and a bovimastyx trap.
     */
    fun fletching(t: Int): List<Craft> = listOf(
        Craft(Skills.FLETCHING, 1 + 10 * t, SHORT_XP[t], listOf(17682 + 2 * t to 1), 17702 + 2 * t, tool = KNIFE),
        Craft(Skills.FLETCHING, 6 + 10 * t, LONG_XP[t], listOf(17682 + 2 * t to 1), 17722 + 2 * t, tool = KNIFE),
        Craft(Skills.FLETCHING, 8 + 10 * t, SHORT_XP[t], listOf(17682 + 2 * t to 1), 16977 + 2 * t, tool = KNIFE),
        Craft(Skills.FLETCHING, lvl(t), 0.3 * SHAFTS[t], listOf(17682 + 2 * t to 1), SHAFT, SHAFTS[t], tool = KNIFE),
        Craft(Skills.FLETCHING, 3 + 10 * t, TRAP_XP[t], listOf(17682 + 2 * t to 1), 17756 + 2 * t, tool = KNIFE),
    )
    private val SHORT_XP = listOf(5.0, 9.0, 15.0, 23.0, 33.0, 45.0, 59.0, 75.0, 93.0, 113.0)
    private val LONG_XP = listOf(5.7, 10.3, 17.2, 26.4, 37.9, 51.7, 67.8, 86.2, 106.9, 129.9)
    private val SHAFTS = listOf(15, 21, 26, 32, 37, 43, 48, 54, 59, 65)
    private val TRAP_XP = listOf(12.0, 21.6, 36.0, 55.2, 79.2, 108.0, 141.6, 180.0, 223.2, 271.2)

    /** A bow string on an unstrung bow: its XP again (2010-04). */
    fun stringing(t: Int, long: Boolean) = Craft(Skills.FLETCHING, (if (long) 6 else 1) + 10 * t, (if (long) LONG_XP else SHORT_XP)[t],
        listOf((if (long) 17722 else 17702) + 2 * t to 1, BOW_STRING to 1), (if (long) 16317 else 16867) + 2 * t)

    /** Feathers on shafts, then tips on headless arrows, fifteen at a time (2011-10: the arrows' levels and XP; a headless arrow's 1 XP is the overworld's). */
    val HEADLESS_ARROWS = Craft(Skills.FLETCHING, 1, 15.0, listOf(SHAFT to 15, FEATHER to 15), HEADLESS, 15)
    fun arrows(t: Int) = Craft(Skills.FLETCHING, maxOf(1, 11 * t), 19.5 + (if (t == 0) 0.0 else 18.0 + 37.5 * (t - 1)), listOf(17885 + 5 * t to 15, HEADLESS to 15), 16427 + 5 * t, 15)

    /**
     * Runes from essence at the altar: each rune's level, a fiftieth of the overworld's XP an essence (Runecrafting
     * page from 2010-04-15 on: Jagex cut the first days' tenth), and the overworld's multiples.
     */
    data class Rune(val obj601: Int, val level: Int, val xp: Double, val multiples: List<Int>)
    val RUNES = listOf(
        Rune(17780, 1, 0.1, listOf(11, 22, 33, 44, 55, 66, 77, 88, 99)), Rune(17781, 5, 0.12, listOf(19, 38, 57, 76, 95)),
        Rune(17782, 9, 0.13, listOf(26, 52, 78)), Rune(17783, 14, 0.14, listOf(35, 70)), Rune(17784, 2, 0.11, listOf(14, 28, 42, 56, 70, 84, 98)),
        Rune(17785, 35, 0.17, listOf(74)), Rune(17786, 65, 0.2, emptyList()), Rune(17787, 77, 0.21, emptyList()),
        Rune(17788, 20, 0.15, listOf(46, 92)), Rune(17789, 27, 0.16, listOf(59)), Rune(17790, 40, 0.174, listOf(82)),
        Rune(17791, 44, 0.18, listOf(91)), Rune(17792, 54, 0.19, emptyList()),
    )

    /** Runes an essence makes at [level]: one, and one more for each multiple reached. */
    fun perEssence(r: Rune, level: Int) = 1 + r.multiples.count { level >= it }

    /** Imbues all [p]'s essence into [r]. */
    fun imbue(p: Player, r: Rune): Boolean {
        val n = amountInInventory(p, Dg.obj(ESSENCE))
        when {
            getDynLevel(p, Skills.RUNECRAFTING) < r.level -> sendMessage(p, "You need a runecrafting level of ${r.level} to imbue these runes.")
            n == 0 -> sendMessage(p, "You don't have any rune essence.")
            else -> {
                removeItem(p, Item(Dg.obj(ESSENCE), n))
                addItemOrDrop(p, Dg.obj(r.obj601), n * perEssence(r, getDynLevel(p, Skills.RUNECRAFTING) + KinshipClasses.runecrafting(p)))
                SharedXp.reward(p, Skills.RUNECRAFTING, r.xp * n, r.level)
                DaemonheimTasks.made(p, Dg.obj(r.obj601))
                animate(p, Dg.seq(IMBUE_RUNES)); p.graphics(Bosses.gfx(IMBUE_SPOT))
                sendMessage(p, "You bind the energy of the altar into ${itemDefinition(Dg.obj(r.obj601)).name.lowercase()}s.")
                return true
            }
        }
        return false
    }

    /**
     * A staff of tier t imbued at the altar into the element of any tier up to its own (Runecrafting page 2011-08, the
     * earliest with all ten: each its level, 2 above the staff's Fletching, and XP in Runecrafting and Magic alike).
     */
    val STAVES = listOf(16997, 17001, 17005, 17009, 17013, 16999, 17003, 17007, 17011, 17015)
    val STAFF_LEVELS = listOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 99)
    val STAFF_XP = listOf(5.5, 12.0, 20.5, 29.0, 39.5, 51.0, 63.5, 76.0, 90.5, 106.0)

    /** Imbues the lowest-tier plain staff [p] carries that can take element [e] into it. */
    fun imbueStaff(p: Player, e: Int): Boolean {
        val staff = (e..9).map { Dg.obj(16977 + 2 * it) }.firstOrNull { inInventory(p, it) }
        when {
            getDynLevel(p, Skills.RUNECRAFTING) < STAFF_LEVELS[e] -> sendMessage(p, "You need a runecrafting level of ${STAFF_LEVELS[e]} to imbue that staff.")
            staff == null -> sendMessage(p, "You need a staff of a high enough tier to imbue.")
            else -> {
                removeItem(p, staff); addItemOrDrop(p, Dg.obj(STAVES[e]))
                SharedXp.reward(p, Skills.RUNECRAFTING, STAFF_XP[e], STAFF_LEVELS[e]); SharedXp.reward(p, Skills.MAGIC, STAFF_XP[e], STAFF_LEVELS[e])
                animate(p, Dg.seq(IMBUE_STAFF))
                return true
            }
        }
        return false
    }

    /** The nine herbs: grimy 17494 on, clean 17512 on, unfinished 17538 on (two apart); cleaning level and XP (Herblore page, 2011-06). */
    val CLEAN = listOf(3 to 2.1, 4 to 3.2, 8 to 4.0, 34 to 7.2, 37 to 7.7, 41 to 8.6, 67 to 12.7, 70 to 13.1, 74 to 13.8)
    fun clean(h: Int) = Craft(Skills.HERBLORE, CLEAN[h].first, CLEAN[h].second, listOf(17494 + 2 * h to 1), 17512 + 2 * h)
    /** A clean herb in a vial of water: unfinished, at the herb's cleaning level, no XP (as the overworld's). */
    fun unfinished(h: Int) = Craft(Skills.HERBLORE, CLEAN[h].first, 0.0, listOf(17512 + 2 * h to 1, VIAL_OF_WATER to 1), 17538 + 2 * h)

    /**
     * The twelve potions, each weak, regular and strong (Herblore page, 2011-06): level, herb and XP of each strength,
     * and the secondary (void dust 17530, misshapen claw 17532, red moss 17534, firebreath whiskey 17536). The objs:
     * weak from 17556 (the Smuggler's antipoison sits between stat restore and cure), regular from 17582, strong from 17606.
     */
    data class Potion(val name: String, val secondary: Int, val levels: List<Int>, val herbs: List<Int>, val xp: List<Double>, val objs: List<Int>)
    val POTIONS = listOf(
        Potion("magic", 17530, listOf(3, 36, 69), listOf(0, 3, 6), listOf(21.0, 79.5, 155.5), listOf(17556, 17582, 17606)),
        Potion("ranged", 17530, listOf(5, 38, 71), listOf(1, 4, 7), listOf(34.0, 83.0, 160.0), listOf(17558, 17584, 17608)),
        Potion("melee", 17532, listOf(7, 40, 73), listOf(1, 4, 7), listOf(37.5, 86.5, 164.0), listOf(17560, 17586, 17610)),
        Potion("defence", 17530, listOf(9, 42, 75), listOf(2, 5, 8), listOf(41.0, 89.0, 170.5), listOf(17562, 17588, 17612)),
        Potion("stat restore", 17534, listOf(12, 45, 78), listOf(2, 5, 8), listOf(47.0, 93.0, 173.5), listOf(17564, 17590, 17614)),
        Potion("cure", 17536, listOf(15, 48, 81), listOf(2, 5, 8), listOf(53.5, 98.5, 178.0), listOf(17568, 17592, 17616)),
        Potion("rejuvenation", 17532, listOf(18, 51, 84), listOf(2, 5, 8), listOf(57.0, 105.5, 189.5), listOf(17570, 17594, 17618)),
        Potion("weapon poison", 17536, listOf(21, 54, 87), listOf(0, 3, 6), listOf(61.0, 114.0, 205.5), listOf(17572, 17596, 17620)),
        Potion("gatherer's", 17534, listOf(24, 57, 90), listOf(0, 3, 6), listOf(65.0, 123.5, 234.0), listOf(17574, 17598, 17622)),
        Potion("artisan's", 17534, listOf(27, 60, 93), listOf(1, 4, 7), listOf(68.5, 131.0, 253.0), listOf(17576, 17600, 17624)),
        Potion("naturalist's", 17532, listOf(30, 63, 96), listOf(0, 3, 6), listOf(72.0, 139.5, 279.0), listOf(17578, 17602, 17626)),
        Potion("survivalist's", 17536, listOf(33, 66, 99), listOf(1, 4, 7), listOf(75.0, 147.0, 315.5), listOf(17580, 17604, 17628)),
    )
    fun mixing(pot: Potion, s: Int) = Craft(Skills.HERBLORE, pot.levels[s], pot.xp[s], listOf(17538 + 2 * pot.herbs[s] to 1, pot.secondary to 1), pot.objs[s])

    /** Makes up to [n] of [c], one each [TICKS] ticks with [anim]; [p]'s next action stops it. */
    fun make(p: Player, c: Craft, n: Int, anim: Int) {
        if (n < 1 || !c.once(p)) return
        animate(p, anim); SOUNDS[anim]?.let { playAudio(p, it) }
        if (n == 1) return
        p.pulseManager.run(object : Pulse(TICKS, p) {
            var left = n - 1
            override fun pulse(): Boolean {
                if (!c.once(p)) return true
                animate(p, anim); SOUNDS[anim]?.let { playAudio(p, it) }
                return --left <= 0
            }
        })
    }

    /** A Make-X menu of [crafts], or the one craft made straight away when that's all there is. */
    fun menu(p: Player, crafts: List<Craft>, title: String, verb: String, anim: Int) {
        if (crafts.isEmpty()) return
        MakeX.open(p, MakeX.Menu(crafts.map { Item(Dg.obj(it.makes), it.amount) }, title = title, verb = verb,
            all = { crafts[it].most(p) }, make = { i, n -> make(p, crafts[i], n, anim) }, recipes = crafts.map { it.recipe() }))
    }

    /** Asks [p] to pick one of [options], then runs [then] with its index. */
    fun choose(p: Player, options: List<String>, then: (Int) -> Unit) {
        if (options.size == 1) { then(0); return }
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> options(*options.toTypedArray()).also { stage++ }
                    1 -> { end(); stage = END_DIALOGUE; then(buttonID - 1) }
                }
            }
        })
    }

    /** The highest tier of [first601] (two apart) [p] carries, or null. */
    fun tierOf(p: Player, first601: Int): Int? = (9 downTo 0).firstOrNull { inInventory(p, Dg.obj(first601 + 2 * it)) }
    fun tierOfItem(id: Int, first601: Int, step: Int = 2): Int? = (id - Dg.obj(first601)).takeIf { it >= 0 && it % step == 0 }?.div(step)?.takeIf { it <= 9 }

    fun complexity(p: Player) = Dungeon.of(p)?.settings?.complexity ?: 0

    /** The anvil's lists at [complexity]: weapons and tools from 3, armour from 4. */
    fun smithGroups(complexity: Int) = SMITH_GROUPS.indices.filter { it < 2 || complexity >= 4 }

    /** The anvil with a bar of tier [t]: the lists the floor's complexity allows, then the menu. */
    fun anvil(p: Player, t: Int) {
        if (!Dg.hasTool(p, HAMMER)) { sendMessage(p, "You need a hammer to work the metal with."); return }
        val groups = smithGroups(complexity(p))
        choose(p, groups.map { SMITH_GROUPS[it].first }) { i -> menu(p, smithing(groups[i], t), "What would you like to smith?", "Smith", SMITH_ANIM) }
    }
}

class CraftListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        val furnace = Dg.locs(50191); val anvils = Dg.locs(50195, 50196, 50197, 54886, 55814) // the last two Occult's and Warped's start rooms'
        val altar = Dg.locs(50035); val wheel = Dg.locs(49934); val trough = Dg.locs(49937, 51607)

        on(furnace, IntType.SCENERY, "smelt") { p, _ -> Crafts.menu(p, Crafts.SMELT, "What would you like to smelt?", "Smelt", Crafts.SMELT_ANIM); true }
        onUseWith(IntType.SCENERY, (0..9).map { Dg.obj(17630 + 2 * it) }.toIntArray(), *furnace) { p, used, _ ->
            Crafts.make(p, Crafts.SMELT[Crafts.tierOfItem(used.id, 17630)!!], amountInInventory(p, used.id), Crafts.SMELT_ANIM); true
        }

        on(anvils, IntType.SCENERY, "smith") { p, _ ->
            val t = Crafts.tierOf(p, 17650)
            if (t == null) sendMessage(p, "You have no bars to smith.") else Crafts.anvil(p, t)
            true
        }
        for (a in anvils) onUseWith(IntType.SCENERY, (0..9).map { Dg.obj(17650 + 2 * it) }.toIntArray(), a) { p, used, _ -> Crafts.anvil(p, Crafts.tierOfItem(used.id, 17650)!!); true }

        on(wheel, IntType.SCENERY, "spin") { p, node ->
            // a grapple or winch room's wheel spins its meatcorn
            val hooks = Dungeon.of(p)?.puzzleAt(node.location) as? HookRoom
            if (hooks != null && inInventory(p, Dg.obj634(HookRoom.MEATCORN))) hooks.spin(p)
            else Crafts.menu(p, Crafts.SPIN, "What would you like to spin?", "Spin", Crafts.SPIN_ANIM)
            true
        }
        onUseWith(IntType.SCENERY, (0..9).map { Dg.obj(17448 + 2 * it) }.toIntArray(), *wheel) { p, used, _ ->
            Crafts.make(p, Crafts.SPIN[Crafts.tierOfItem(used.id, 17448)!!], amountInInventory(p, used.id), Crafts.SPIN_ANIM); true
        }

        // a needle on cloth or a hide
        onUseWith(IntType.ITEM, Dg.obj(Crafts.NEEDLE), *(0..9).map { Dg.obj(17468 + 2 * it) }.toIntArray()) { p, _, with ->
            val w = if (with.id == Dg.obj(Crafts.NEEDLE)) return@onUseWith true else with.id
            Crafts.menu(p, Crafts.sewing(Crafts.tierOfItem(w, 17468)!!), "What would you like to sew?", "Sew", Crafts.SEW_ANIM); true
        }
        onUseWith(IntType.ITEM, Dg.obj(Crafts.NEEDLE), *(0..9).map { Dg.obj(17424 + 2 * it) }.toIntArray()) { p, used, with ->
            val hide = if (used.id == Dg.obj(Crafts.NEEDLE)) with.id else used.id
            Crafts.menu(p, Crafts.leather(Crafts.tierOfItem(hide, 17424)!!), "What would you like to make?", "Make", Crafts.SEW_ANIM); true
        }

        // a knife on branches; a string on a bow; feathers on shafts; tips on headless arrows
        onUseWith(IntType.ITEM, Dg.obj(Crafts.KNIFE), *(0..9).map { Dg.obj(17682 + 2 * it) }.toIntArray()) { p, used, with ->
            val b = if (used.id == Dg.obj(Crafts.KNIFE)) with.id else used.id
            Crafts.menu(p, Crafts.fletching(Crafts.tierOfItem(b, 17682)!!), "What would you like to fletch?", "Fletch", Crafts.FLETCH_ANIM); true
        }
        val unstrung = (0..9).flatMap { listOf(Dg.obj(17702 + 2 * it), Dg.obj(17722 + 2 * it)) }.toIntArray()
        onUseWith(IntType.ITEM, Dg.obj(Crafts.BOW_STRING), *unstrung) { p, used, with ->
            val bow = if (used.id == Dg.obj(Crafts.BOW_STRING)) with.id else used.id
            val long = Crafts.tierOfItem(bow, 17722) != null
            Crafts.make(p, Crafts.stringing(Crafts.tierOfItem(bow, if (long) 17722 else 17702)!!, long), 1, Crafts.STRING_ANIM); true
        }
        onUseWith(IntType.ITEM, Dg.obj(Crafts.FEATHER), Dg.obj(Crafts.SHAFT)) { p, _, _ -> Crafts.make(p, Crafts.HEADLESS_ARROWS, 10, Crafts.FLETCH_ANIM); true }
        onUseWith(IntType.ITEM, Dg.obj(Crafts.HEADLESS), *(0..9).map { Dg.obj(17885 + 5 * it) }.toIntArray()) { p, used, with ->
            val tips = if (used.id == Dg.obj(Crafts.HEADLESS)) with.id else used.id
            Crafts.make(p, Crafts.arrows(Crafts.tierOfItem(tips, 17885, 5)!!), 10, Crafts.FLETCH_ANIM); true
        }

        // the altar: runes from essence, or a staff
        val runeLists = listOf("Elemental and combat runes" to (0..7).toList(), "Other runes" to (8..12).toList())
        val runeMenu: (Player, List<Int>) -> Unit = { p, list ->
            MakeX.open(p, MakeX.Menu(list.map { Item(Dg.obj(Crafts.RUNES[it].obj601)) }, title = "Which runes would you like to imbue?", verb = "Imbue",
                all = { amountInInventory(p, Dg.obj(Crafts.ESSENCE)) }, make = { k, _ -> Crafts.imbue(p, Crafts.RUNES[list[k]]) },
                recipes = list.map { MakeX.Recipe(Skills.RUNECRAFTING, Crafts.RUNES[it].level, listOf(Item(Dg.obj(Crafts.ESSENCE)))) }))
        }
        val runes: (Player) -> Unit = { p -> Crafts.choose(p, runeLists.map { it.first }) { i -> runeMenu(p, runeLists[i].second) } }
        on(altar, IntType.SCENERY, "imbue", "imbue-runes") { p, _ -> runes(p); true }
        // 634's altars name the kinds: each opens its own
        for ((option, kinds) in listOf("imbue-elemental-runes" to 0..3, "imbue-combat-runes" to 4..7, "imbue-other-runes" to 8..12))
            on(altar, IntType.SCENERY, option) { p, _ -> runeMenu(p, kinds.toList()); true }
        onUseWith(IntType.SCENERY, Dg.obj(Crafts.ESSENCE), *altar) { p, _, _ -> runes(p); true }
        val staff: (Player) -> Unit = { p ->
            // with no plain staff the menu offered all ten and made nothing, unsaid
            if ((0..9).none { inInventory(p, Dg.obj(16977 + 2 * it)) }) sendMessage(p, "You need a staff to imbue: fletch one from branches with a knife.")
            else MakeX.open(p, MakeX.Menu(Crafts.STAVES.map { Item(Dg.obj(it)) }, title = "Which staff would you like to imbue?", verb = "Imbue",
                all = { e -> (e..9).sumOf { amountInInventory(p, Dg.obj(16977 + 2 * it)) } }, make = { e, n -> repeat(n) { if (!Crafts.imbueStaff(p, e)) return@Menu } },
                recipes = Crafts.STAVES.indices.map { MakeX.Recipe(Skills.RUNECRAFTING, Crafts.STAFF_LEVELS[it], emptyList()) }))
        }
        on(altar, IntType.SCENERY, "imbue-staff") { p, _ -> staff(p); true }
        onUseWith(IntType.SCENERY, (0..9).map { Dg.obj(16977 + 2 * it) }.toIntArray(), *altar) { p, _, _ -> staff(p); true }

        // herblore: a trough fills vials, herbs are cleaned, mixed into water, then with a secondary
        on(trough, IntType.SCENERY, "fill-vial") { p, _ -> fillVials(p); true }
        onUseWith(IntType.SCENERY, Dg.obj(Crafts.VIAL), *trough) { p, _, _ -> fillVials(p); true }
        on((0..8).map { Dg.obj(17494 + 2 * it) }.toIntArray(), IntType.ITEM, "clean") { p, node ->
            if (herblore(p)) Crafts.make(p, Crafts.clean(Crafts.tierOfItem(node.id, 17494)!!), 1, -1); true
        }
        onUseWith(IntType.ITEM, Dg.obj(Crafts.VIAL_OF_WATER), *(0..8).map { Dg.obj(17512 + 2 * it) }.toIntArray()) { p, used, with ->
            val herb = if (used.id == Dg.obj(Crafts.VIAL_OF_WATER)) with.id else used.id
            if (herblore(p)) Crafts.make(p, Crafts.unfinished(Crafts.tierOfItem(herb, 17512)!!), 14, Crafts.MIX_ANIM); true
        }
        for (pot in Crafts.POTIONS) for (s in 0..2) onUseWith(IntType.ITEM, Dg.obj(pot.secondary), Dg.obj(17538 + 2 * pot.herbs[s])) { p, used, with ->
            // the secondary picks among the potions whose strength's herb this is
            val unf = if (used.id == Dg.obj(pot.secondary)) with.id else used.id
            val h = Crafts.tierOfItem(unf, 17538)!!
            val options = Crafts.POTIONS.flatMap { q -> (0..2).filter { q.secondary == pot.secondary && q.herbs[it] == h }.map { q to it } }
            if (herblore(p)) Crafts.choose(p, options.map { (q, k) -> itemDefinition(Dg.obj(q.objs[k])).name }) { i ->
                Crafts.make(p, Crafts.mixing(options[i].first, options[i].second), 14, Crafts.MIX_ANIM)
            }
            true
        }
    }

    /** Herblore needs Druidic Ritual, in Daemonheim as outside (Herblore page, 2011-06). */
    private fun herblore(p: Player): Boolean {
        if (isQuestComplete(p, Quests.DRUIDIC_RITUAL)) return true
        sendMessage(p, "You need to complete Druidic Ritual to use Herblore.")
        return false
    }

    private fun fillVials(p: Player) {
        val n = amountInInventory(p, Dg.obj(Crafts.VIAL))
        if (n == 0) { sendMessage(p, "You have no vials to fill."); return }
        removeItem(p, Item(Dg.obj(Crafts.VIAL), n)); addItem(p, Dg.obj(Crafts.VIAL_OF_WATER), n)
        animate(p, 832)
        sendMessage(p, "You fill the vial${if (n > 1) "s" else ""} from the trough.")
    }
}
