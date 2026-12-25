package content.event.holiday

import content.minigame.Minigames
import core.api.PersistPlayer
import core.api.sendMessage
import core.api.utils.WeightBasedTable
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.repository.Repository
import core.game.worldevents.holiday.christmas.Giftmas
import core.tools.RandomFunction
import core.tools.colorize
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.rs09.consts.Items
import java.time.LocalDate

/**
 * Christmas presents with the seasons on ([Seasons]): a mystery box for training at a steady pace, whatever the level.
 * A minute with [MIN_XP] of a kind's experience counts for that kind; every 3 to 5 of them bring a skilling present, up
 * to 15 a day, every 10 to 14 a combat one, up to 5. The minutes need not be in a row. Counts are the character's own,
 * saved with it, and start over when the date changes. A present goes to the pack or the bank, else it waits for a
 * later minute's training. A minigame's experience never counts, and none is handed over in one ([Minigames]). A box
 * opens all year (Giftmas).
 */
object Presents {
    const val SKILLING = 0
    const val COMBAT = 1
    const val MIN_XP = 20.0
    @JvmField val LIMIT = intArrayOf(15, 5)
    private val NAMES = arrayOf("skilling", "combat")
    private val PACE = arrayOf(3..5, 10..14)

    class State {
        var day = ""
        /** By kind: presents earned today, minutes toward the next, the minutes it takes, presents not yet handed over. */
        val today = IntArray(2)
        val minutes = IntArray(2)
        val needed = IntArray(2)
        val waiting = IntArray(2)
        // this minute's experience; magic's side is known when the minute ends
        var skilling = 0.0
        var combat = 0.0
        var magic = 0.0
        var hitpoints = false
    }

    private const val ATTR = "academy:presents"
    private const val SAVE_KEY = "academyPresents"
    private val MELEE_AND_RANGED = setOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE)

    fun state(p: Player): State = p.getAttribute<State>(ATTR, null) ?: State().also { p.setAttribute(ATTR, it) }

    /** [p] gained [xp] in [skill]. */
    fun trained(p: Player, skill: Int, xp: Double) {
        if (Seasons.active() != Holiday.Season.CHRISTMAS && p.getAttribute<State>(ATTR, null)?.waiting?.any { it > 0 } != true) return
        if (!Seasons.rolls(p) || Minigames.earning(p)) return
        val s = state(p)
        when (skill) {
            Skills.MAGIC -> s.magic += xp
            in MELEE_AND_RANGED -> { s.combat += xp; if (skill == Skills.HITPOINTS) s.hitpoints = true }
            else -> s.skilling += xp
        }
    }

    /** The active minute is over: everyone's experience in it counts. */
    fun minuteOver() {
        for (p in Repository.players) if (p != null && p.isActive && !p.isArtificial) p.getAttribute<State>(ATTR, null)?.let { settle(p, it) }
    }

    /** Counts [p]'s minute and hands over what is due. */
    fun settle(p: Player, s: State = state(p), day: LocalDate = Seasons.today()) {
        // magic that hit something is combat, else (alchemy, teleports, enchanting) a skill
        val xp = doubleArrayOf(s.skilling + if (s.hitpoints) 0.0 else s.magic, s.combat + if (s.hitpoints) s.magic else 0.0)
        s.skilling = 0.0; s.combat = 0.0; s.magic = 0.0; s.hitpoints = false
        if (xp.none { it > 0.0 }) return
        if (s.day != day.toString()) { s.day = day.toString(); s.today.fill(0) }
        if (Seasons.active() == Holiday.Season.CHRISTMAS) for (kind in 0..1) {
            if (xp[kind] < MIN_XP || s.today[kind] >= LIMIT[kind]) continue
            if (s.needed[kind] <= 0) s.needed[kind] = PACE[kind].random()
            if (++s.minutes[kind] < s.needed[kind]) continue
            s.minutes[kind] = 0
            s.needed[kind] = PACE[kind].random()
            s.today[kind]++
            s.waiting[kind]++
        }
        if (Minigames.at(p)) return // earned just before they went in: it waits until they train outside
        for (kind in 0..1) while (s.waiting[kind] > 0) if (!hand(p, s, kind)) return
    }

    private fun IntRange.random(): Int = first + RandomFunction.random(last - first + 1)

    private fun hand(p: Player, s: State, kind: Int): Boolean {
        val place = Seasons.give(p, Items.MYSTERY_BOX_6199, floor = false)
        if (place == Seasons.Place.NOWHERE) return false
        s.waiting[kind]--
        val n = s.today[kind] - s.waiting[kind] // one that waited past midnight is no part of today's count
        sendMessage(p, colorize("%GYou find a present while training!" + (if (n > 0) " ($n of ${LIMIT[kind]} from ${NAMES[kind]} today)" else "") +
            if (place == Seasons.Place.PACK) "" else " It was sent to your bank."))
        if (n == LIMIT[kind]) sendMessage(p, colorize("%RYou have reached your daily limit of presents from ${NAMES[kind]}!"))
        return true
    }

    /** The ordinary loot of a present: Giftmas's table without its jackpots (the whip, the santa hat, the million...). */
    private const val JACKPOT = 0.0015

    val LOOT: WeightBasedTable by lazy {
        WeightBasedTable().also { t -> Giftmas.MBOX_LOOT.filter { it.weight > JACKPOT }.forEach { t.add(it) } }
    }

    /** One present's contents. The shared rare drop table's "nothing" is rolled again: a present is never empty. */
    fun loot(): Item {
        val table = if (Seasons.on) LOOT else Giftmas.MBOX_LOOT
        while (true) return table.roll().firstOrNull() ?: continue
    }

    class Save : PersistPlayer {
        override fun savePlayer(player: Player, save: JSONObject) {
            val s = player.getAttribute<State>(ATTR, null) ?: return
            fun list(a: IntArray) = JSONArray().also { j -> a.forEach { n -> j.add(n) } }
            save[SAVE_KEY] = JSONObject().also { o ->
                o["day"] = s.day; o["today"] = list(s.today); o["minutes"] = list(s.minutes); o["needed"] = list(s.needed); o["waiting"] = list(s.waiting)
            }
        }

        override fun parsePlayer(player: Player, data: JSONObject) {
            val o = data[SAVE_KEY] as? JSONObject ?: return
            val s = state(player)
            s.day = o["day"]?.toString() ?: ""
            fun read(key: String, into: IntArray) { (o[key] as? JSONArray)?.forEachIndexed { i, n -> if (i < 2) into[i] = n.toString().toInt() } }
            read("today", s.today); read("minutes", s.minutes); read("needed", s.needed); read("waiting", s.waiting)
        }
    }
}
