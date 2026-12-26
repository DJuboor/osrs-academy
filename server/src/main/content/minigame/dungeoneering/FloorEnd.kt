package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.minutesToTicks
import platform.scaling.Scaling
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * A floor's end, as the 2011 wiki's Dungeoneering page and its "WINterface" page give it:
 *  - Once the boss is dead, a member who climbs its ladder and says yes starts a countdown of (party - 1) minutes, a
 *    minute less for each further member who says yes; when everyone has, the floor ends at once.
 *  - Each member then gets their XP and tokens and the end screen ([EndScreen]), where each picks Ready (on to the next
 *    floor) or Leave. The next floor starts once everyone has picked, or when the chatbox's count from 30 is over, two
 *    ticks a count (a floor 9 end filmed in 2010: 6.1 seconds for five), which leaves the screen's animation (35
 *    seconds) time to finish; whoever has not picked by then goes on with the party (ours: the page names no default).
 *    While the players go over to an update's server the party comes out instead.
 *  - The next floor is the one after, if every member left may enter it, else the same again; complexity, size and
 *    difficulty stay, cut to what the smaller party may pick.
 */
object FloorEnd {
    const val READY = 1
    const val LEAVE = 2
    const val COUNT_FROM = 30
    const val COUNT_TICKS = 2
    const val CHOICE_TICKS = COUNT_FROM * COUNT_TICKS

    private class State {
        val yes = LinkedHashSet<String>()
        var due = Long.MAX_VALUE
        /** The floor has ended: the end screen is up, each member's choice by name. */
        var ended = false
        val choice = HashMap<String, Int>()
        var choiceDue = 0L
        val shown = HashMap<String, FloorXp>()
        /** The members at the floor's end, in the order every screen shows them. */
        var party = emptyList<String>()
    }

    private val states = WeakHashMap<Dungeon, State>()
    private fun now() = GameWorld.ticks.toLong()

    fun ladder(d: Dungeon, p: Player, l: Location) {
        if (!(d.cleared && d.map.roomAt(l) == d.layout.boss)) { reward(d, p, false); d.leave(p, false); return }
        val s = states.getOrPut(d) { State() }
        if (s.ended || !s.yes.add(p.name)) return
        val left = d.players.count { it.name !in s.yes }
        if (left == 0) { end(d); return }
        s.due = now() + minutesToTicks(left)
        d.players.forEach { sendMessage(it, "${p.username} is ready to leave the floor: it ends in $left minute${if (left == 1) "" else "s"}, or once everyone has climbed the ladder.") }
        if (s.yes.size == 1) submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (s.ended || d.players.isEmpty()) return true
                if (now() >= s.due || d.players.all { it.name in s.yes }) { end(d); return true }
                return false
            }
        })
    }

    /** The floor ends for everyone in it: XP, tokens and progress, and the end screen. */
    fun end(d: Dungeon) {
        val s = states.getOrPut(d) { State() }
        if (s.ended) return
        s.ended = true
        s.choiceDue = now() + CHOICE_TICKS
        val party = d.players.toList()
        s.party = party.map { it.name }
        for (p in party) {
            s.shown[p.name] = reward(d, p, true)
            DaemonheimTasks.finished(d, p)
            if (d.settings.hard) HardMode.completed(p, d.settings.floor)
            EndScreen.open(p, d, s.shown.getValue(p.name), party)
            EndScreen.countdown(p, COUNT_FROM)
        }
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (d.players.isEmpty()) return true
                if (now() < s.choiceDue && d.players.any { it.name !in s.choice }) {
                    val left = (s.choiceDue - now()).toInt()
                    if (left < CHOICE_TICKS && left % COUNT_TICKS == 0) d.players.forEach { EndScreen.countdown(it, left / COUNT_TICKS) }
                    return false
                }
                next(d)
                return true
            }
        })
    }

    /** Whether [d]'s floor has ended and its end screen is up. */
    fun ended(d: Dungeon): Boolean = states[d]?.ended == true

    /** Whether [name] has climbed [d]'s boss ladder to end the floor. */
    fun ready(d: Dungeon, name: String): Boolean = states[d]?.yes?.contains(name) == true

    /** [name]'s choice on [d]'s end screen ([READY] or [LEAVE]), or null before they pick. */
    fun choice(d: Dungeon, name: String): Int? = states[d]?.takeIf { it.ended }?.choice?.get(name)

    /** Whether [p] is on an end screen and has yet to pick. */
    fun undecided(p: Player): Boolean = Dungeon.of(p)?.let { states[it] }?.let { it.ended && p.name in it.party && p.name !in it.choice } ?: false

    /** [p]'s place on the end screen of the floor they are on, or -1. */
    fun place(p: Player): Int = Dungeon.of(p)?.let { states[it] }?.party?.indexOf(p.name) ?: -1

    /** [p] picks Ready or Leave on the end screen; the others see it. */
    fun choose(p: Player, choice: Int) {
        val d = Dungeon.of(p) ?: return
        val s = states[d]?.takeIf { it.ended } ?: return
        if (s.choice.containsKey(p.name)) return
        s.choice[p.name] = choice
        val waiting = d.players.count { it.name !in s.choice }
        d.players.forEach { EndScreen.chosen(it, s.party.indexOf(p.name), p.username, choice, waiting) }
    }

    /** Everyone has picked, or the time is up: leavers go, the rest start the next floor together. */
    fun next(d: Dungeon) {
        val s = states.remove(d) ?: return
        val stay = d.players.filter { s.choice[it.name] != LEAVE }
        for (p in d.players.toList()) { EndScreen.close(p); d.leave(p, false) }
        if (stay.isEmpty()) return
        if (platform.relay.Crossing.leaving) { // a party going on floor after floor kept the world's update waiting for it
            stay.forEach { sendMessage(it, "The world is being updated. Go back into the waiting room to start your next floor.") }
            return
        }
        val leaderName = stay.firstNotNullOfOrNull { Parties.group(it)?.leader } ?: stay.first().name
        val party = stay.sortedBy { if (it.name == leaderName) 0 else 1 }
        Dungeoneering.start(party, following(d.settings, Parties.of(party), party.size, DaemonheimTasks.hardMode(party.first())))
    }

    /** The settings the floor after [s] takes for [party] of [count]: hard mode again if [leaderMay] lead one ([HardMode]). */
    fun following(s: DungeonSettings, party: DungeonParty, count: Int, leaderMay: Boolean): DungeonSettings {
        val floor = if (s.floor < Floors.LAST && party.deepest >= s.floor + 1) s.floor + 1 else minOf(s.floor, party.deepest)
        if (s.hard && leaderMay && party.complexity >= 6) return s.copy(floor = floor, size = HardMode.size(count), difficulty = count)
        val size = if (s.size in Floors.sizes(count)) s.size else Floors.sizes(count).last()
        return DungeonSettings(floor, minOf(s.complexity, party.complexity), size, s.difficulty.coerceIn(1, count), guide = s.guide)
    }

    /** [p]'s XP and tokens for [d], and their progress if they [finished] it; who leaves a floor that has ended has had them. */
    fun reward(d: Dungeon, p: Player, finished: Boolean): FloorXp {
        if (!finished) states[d]?.shown?.get(p.name)?.let { return it }
        val progress = Dungeoneering.progress(p)
        val layout = d.layout
        val bonus = layout.rooms.filter { it !in layout.criticalPath }
        val result = FloorResult(
            d.settings.floor, progress.prestige, progress.isDone(d.settings.floor), d.settings.size, d.settings.complexity,
            d.settings.difficulty, d.partySize, d.map.opened.size / layout.rooms.size.toDouble(),
            if (bonus.isEmpty()) 1.0 else bonus.count { it in d.map.opened } / bonus.size.toDouble(),
            if (d.monsters == 0) 1.0 else d.killed / d.monsters.toDouble(), d.deaths[p.name] ?: 0, finished, d.settings.guide,
        )
        val paid = Floors.paid(Floors.breakdown(result), Scaling.dgXp, Scaling.dgTokens) // academy: the preset's dg_xp and dg_tokens
        if (finished) {
            progress.complete(d.settings.floor, d.settings.complexity, getStatLevel(p, Skills.DUNGEONEERING), madePouch = p.name in d.pouches)
            Dungeoneering.save(p, progress)
        }
        val before = p.skills.getExperience(Skills.DUNGEONEERING)
        if (paid.xp > 0) {
            rewardXP(p, Skills.DUNGEONEERING, paid.xp.toDouble())
            platform.scaling.Telemetry.spent(p, Skills.DUNGEONEERING, (GameWorld.ticks - d.startedAt) * core.ServerConstants.TICK_MS.toLong()) // the whole floor is the skill's time
        }
        val given = p.skills.getExperience(Skills.DUNGEONEERING) - before
        // the screen and the message say what was given: the world's XP rate (Express's x25) comes on top of dg_xp, so
        // each XP line takes it too, the tokens not
        val xp = if (paid.xp > 0 && given > 0) Floors.paid(paid, given / paid.xp, 1.0).copy(xp = given.roundToInt()) else paid
        Dungeoneering.addTokens(p, xp.tokens)
        sendMessage(p, if (finished) "Floor ${d.settings.floor} complete: ${xp.xp} Dungeoneering XP and ${xp.tokens} tokens." else
            "You leave floor ${d.settings.floor} unfinished: ${xp.xp} Dungeoneering XP and ${xp.tokens} tokens.")
        return xp
    }
}
