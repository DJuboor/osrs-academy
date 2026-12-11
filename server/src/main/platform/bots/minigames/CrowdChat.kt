package platform.bots.minigames

import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository

/**
 * The world's budget for crowd bots' public chat, so a person's line is never buried: at most
 * [PER_MINUTE] bot lines a region (64x64 tiles, the Grand Exchange's whole crowd in one) a game minute, fewer as people
 * gather or talk there ([budget]: half at [HALF_AT], one at 20), and no advertising at [NO_ADVERTS_AT] or more. "People"
 * here is those at a client present in the region plus the public lines people said there this minute, so a busy chat
 * box leaves the bots less room. Private messages and trades are not counted or capped. Called on the game thread
 * (crowd bots think there; public chat is handled there).
 */
object CrowdChat {
    /** Six lines a minute with nobody about: a crowd that reads as alive, one line every ten seconds. */
    const val PER_MINUTE = 6
    /** People at which the budget halves. */
    const val HALF_AT = 5
    /** People at which the bots stop advertising there. */
    const val NO_ADVERTS_AT = 20
    /** A game minute ([platform.clock.GameClock]'s 600 ms ticks). */
    const val MINUTE_TICKS = 100

    private val said = HashMap<Int, ArrayDeque<Int>>()
    private val heard = HashMap<Int, ArrayDeque<Int>>()

    /** Bot lines a minute a region takes with [people] there: [PER_MINUTE] x 5/(5 + people), so 6, 3 at 5, 1 at 20, 0 past 25. */
    fun budget(people: Int): Int = PER_MINUTE * HALF_AT / (HALF_AT + people)

    /** A person said a public line: it counts against the bots' budget where they stand for a minute. */
    fun heard(p: Player, now: Int = GameWorld.ticks) {
        if (platform.live.Update.realPlayers(listOf(p)) == 0) return
        recent(heard, p.location.regionId, now).addLast(now)
    }

    /** People at [region] now: those present and the lines people said there this minute. */
    fun people(region: Int, now: Int = GameWorld.ticks): Int =
        platform.live.Update.realPlayers(Repository.players.filter { it != null && it.location?.regionId == region }) + recent(heard, region, now).size

    /** May a crowd bot at [at] say a public line now ([advert]: an advertiser's)? True takes one from the region's budget. */
    fun allow(at: Location, advert: Boolean, now: Int = GameWorld.ticks): Boolean {
        val region = at.regionId
        val people = people(region, now)
        if (advert && people >= NO_ADVERTS_AT) return false
        val lines = recent(said, region, now)
        if (lines.size >= budget(people)) return false
        lines.addLast(now)
        return true
    }

    /** Forgets everything (tests). */
    fun clear() { said.clear(); heard.clear() }

    private fun recent(of: HashMap<Int, ArrayDeque<Int>>, region: Int, now: Int): ArrayDeque<Int> =
        of.getOrPut(region) { ArrayDeque() }.also { while (it.isNotEmpty() && now - it.first() >= MINUTE_TICKS) it.removeFirst() }
}
