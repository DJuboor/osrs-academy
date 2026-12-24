package content.event.holiday

import core.api.hasAnItem
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import java.time.LocalDate

/**
 * Holiday emotes and music through Diango's holiday system (board item x-emotes-no-unlock).
 * In 2009 each event taught its emote and played its tracks, and "all previous holiday events emotes will be unlocked
 * given that the player completed the event on that particular year" (RS wiki, Emotes). Here an event counts as done
 * when the account has earned any of its items in [Holiday] (a season's gift, bought from Diango, or held on the day
 * that system shipped), so every emote and track comes free with the event and the rest are bought with the event's
 * item, priced by its year. Thanksgiving 2008 gave no item: Diango teaches Give Thanks in its season.
 * The random-event costume emotes follow the wiki's rule for costumes sold after their event: holding any piece of
 * the zombie costume (Thessalia sells it; the Gravedigger event is not on this world) teaches Zombie Walk and Dance.
 */
object HolidayUnlocks {
    private fun event(season: Holiday.Season, year: Int) = Holiday.EVENTS.first { it.season == season && it.year == year }

    /** Event to the emotes it taught (RS wiki, Emotes: Holidays). */
    val EMOTES: Map<Holiday.Event, List<Emotes>> by lazy {
        mapOf(
            event(Holiday.Season.HALLOWEEN, 2005) to listOf(Emotes.SCARED),
            event(Holiday.Season.EASTER, 2006) to listOf(Emotes.BUNNY_HOP),
            event(Holiday.Season.HALLOWEEN, 2007) to listOf(Emotes.ZOMBIE_HAND),
            event(Holiday.Season.CHRISTMAS, 2007) to listOf(Emotes.SNOWMAN_DANCE),
            event(Holiday.Season.HALLOWEEN, 2008) to listOf(Emotes.TRICK),
            event(Holiday.Season.CHRISTMAS, 2008) to listOf(Emotes.FREEZE),
        )
    }

    /** Event to the tracks it unlocked (wiki track pages: release date and "unlocked after an Easter/Christmas event"). */
    val TRACKS: Map<Holiday.Event, IntArray> by lazy {
        mapOf(
            event(Holiday.Season.CHRISTMAS, 2005) to intArrayOf(189), // Land of Snow
            event(Holiday.Season.CHRISTMAS, 2006) to intArrayOf(209, 208, 210), // Jungle Bells, Jungle Island XMAS, Sea Shanty XMAS
            event(Holiday.Season.EASTER, 2007) to intArrayOf(273), // Easter Jig
            event(Holiday.Season.EASTER, 2008) to intArrayOf(502), // Bittersweet Bunny
            event(Holiday.Season.CHRISTMAS, 2008) to intArrayOf(593), // The Dance of the Snow Queen
        )
    }

    /** With the seasons on, the tracks the snowstorm and the egg hunt give out: they are found there, not with a set. */
    private val FOUND = setOf(189, 208, 209, 273, 502)
    private fun found(track: Int) = Seasons.on && track in FOUND

    val ZOMBIE_COSTUME = arrayOf(7592, 7593, 7594, 7595, 7596)
    val ZOMBIE_EMOTES = listOf(Emotes.ZOMBIE_WALK, Emotes.ZOMBIE_DANCE)

    private fun done(player: Player, event: Holiday.Event): Boolean {
        val earned = Holiday.state(player).earned
        return event.items.any { it in earned }
    }

    /** Every emote the account is owed now. Reads state only: safe inside the emote tab's refresh. */
    @JvmStatic fun emotesOwed(player: Player): List<Emotes> {
        val owed = EMOTES.filterKeys { done(player, it) }.values.flatten().toMutableList()
        if (hasAnItem(player, ZOMBIE_COSTUME, checkPOH = true).container != null) owed += ZOMBIE_EMOTES
        return owed
    }

    @JvmStatic fun tracksOwed(player: Player): List<Int> = TRACKS.filterKeys { done(player, it) }.values.flatMap { it.toList() }.filter { !found(it) }

    /** Called when [item] becomes earned: its event's emotes and tracks unlock at once. */
    @JvmStatic fun onEarn(player: Player, item: Int) {
        for (e in Holiday.EVENTS) {
            if (item !in e.items) continue
            EMOTES[e]?.forEach { player.emoteManager.unlock(it) }
            TRACKS[e]?.filter { !found(it) }?.forEach { content.system.MusicUnlocks.unlock(player, it) }
        }
    }

    /** A locked emote clicked: unlock it if owed, so a costume bought a moment ago works without a relog. */
    @JvmStatic fun claim(player: Player, emote: Emotes) {
        if (!player.emoteManager.isUnlocked(emote) && emote in emotesOwed(player)) player.emoteManager.unlock(emote)
    }

    /** The last ten days of November: the 2008 Thanksgiving event ran then. */
    @JvmStatic @JvmOverloads fun thanksgiving(date: LocalDate = Seasons.today()) = date.monthValue == 11 && date.dayOfMonth >= 20

    /** Diango's "holiday items" branch: whatever is owed, and Give Thanks in its season. */
    @JvmStatic @JvmOverloads fun diango(player: Player, date: LocalDate = Seasons.today()) {
        emotesOwed(player).forEach { player.emoteManager.unlock(it) }
        tracksOwed(player).forEach { content.system.MusicUnlocks.unlock(player, it) }
        if (player.emoteManager.isUnlocked(Emotes.GIVE_THANKS)) return
        if (thanksgiving(date)) {
            player.emoteManager.unlock(Emotes.GIVE_THANKS)
            sendMessage(player, "Diango teaches you to give thanks. You have unlocked the Give Thanks emote.")
        } else {
            sendMessage(player, "Diango teaches the Give Thanks emote for Thanksgiving, the last ten days of November.")
        }
    }
}
