package content.system

import core.game.node.entity.player.Player

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Land of Snow is mapped to Christmas 2005. The OSRS page says 2017, which is its OSRS release, so the RS year is
 *   a guess. Jungle Bells, Jungle Island XMAS and Sea Shanty XMAS are mapped to Christmas 2006 from their release
 *   dates.
 * - Quest areas chosen for tracks with no map:
 *   - Troubled Spirit (Spirit of Summer) at region 13111, by the Wilderness wall NE of Varrock;
 *   - Something Fishy (Rocking Out) at 14638, Mos Le'Harmless;
 *   - Meeting History's three at 9780 (Jorral);
 *   - Dream Mentor's five at 8253 (Cyrisus);
 *   - Path of Glouphrie's three at 10033 (King Bolren);
 *   - Last Stand at 9273;
 *   - Mastermindless at 12850;
 *   - The Noble Rodent at 12597 (Gertrude);
 *   - Defender of Varrock's two at 12854.
 * - The 8 neighbour fills are guesses: 10559 Have an Ice Day, 11579 Stranded, 12188/12189 Forever, 12847 Bandit
 *   Camp, 12860 Wild Isle, 13103 Egypt, 14390 The Other Side.
 * - The wiki maps are OSRS-era maps, so a few areas may differ from 2009.
 * - Thanksgiving window: 20-30 November.
 * - Zombie Hand follows the RS wiki (Hallowe'en 2007), not the old "Gravedigger" text.
 * - Christmas 2008 includes item 14596, taken to be the ice amulet from the event's name.
 */

/**
 * Music tracks with no region of their own. `music_regions.json` and `music_tiles.json` play
 * and unlock a region's own track; these are the rest:
 *  - [AUTOMATIC]: the login-screen themes every account had from the start (the wiki: "unlocks automatically");
 *  - [AREA]: quest and area tracks that, in 2009, played over a region's own music during a quest, a fight or in one
 *    room. Entering the region unlocks them without changing what plays, so the region's own track still plays and
 *    a quest that plays one of them itself still can. Regions come from the OSRS/RS wiki track maps
 *    (archive/online/osrs/music, archive/online/rs/music); tracks with no map unlock where their quest starts.
 * Holiday tracks unlock through Diango's holiday system ([content.event.holiday.HolidayUnlocks]).
 */
object MusicUnlocks {
    /** Scape Main, Scape Original, Scape Hunter, Scape Summon, Ground Scape, Homescape, The Adventurer, Scape Santa, Scape Scared. */
    val AUTOMATIC = intArrayOf(16, 400, 207, 457, 466, 621, 401, 547, 321)

    /** Region id to the tracks entering it unlocks (never plays). */
    val AREA: Map<Int, IntArray> = mapOf(
        7248 to intArrayOf(298, 299, 300), // Illusive, Inadequacy, Untouchable: Dream Mentor's dream
        7501 to intArrayOf(44), // Right On Track: Forgettable Tale of a Drunken Dwarf
        7758 to intArrayOf(614), // Pinball Wizard: the Pinball random event
        8253 to intArrayOf(302, 301, 298, 299, 300), // On the Up, Down and Out, Illusive, Inadequacy, Untouchable: Dream Mentor (Cyrisus's cave)
        9264 to intArrayOf(414), // The Longramble Scramble: The Path of Glouphrie
        9273 to intArrayOf(546), // Last Stand: Swan Song (Piscatoris Fishing Colony)
        9377 to intArrayOf(301), // Down and Out: Dream Mentor
        9780 to intArrayOf(555, 557, 556), // Ardougne Ago, Historic Memories, Sarah's Lullaby: Meeting History (Jorral)
        10033 to intArrayOf(427, 416, 417), // Bolrie's Diary, Healin' Feelin', Terrorbird Tussle: The Path of Glouphrie (King Bolren)
        10803 to intArrayOf(500, 200), // A New Menace (Kennith's Concerns), The Mollusc Menace: Witchaven
        11056 to intArrayOf(483), // Jungle Community: north of Tai Bwo Wannai
        11830 to intArrayOf(313), // Goblin Village
        11835 to intArrayOf(581), // The Evil Within: While Guthix Sleeps
        11937 to intArrayOf(450), // Venomous: the Wilderness
        12078 to intArrayOf(551), // A Pirate's Life for Me: Rocking Out
        12113 to intArrayOf(600), // Method of Madness: Tolna's rift
        12344 to intArrayOf(450), // Venomous
        12349 to intArrayOf(450), // Venomous
        12597 to intArrayOf(485), // The Noble Rodent: Ratcatchers (Gertrude)
        12600 to intArrayOf(450), // Venomous
        12696 to intArrayOf(525), // Title Fight: Champions' Challenge
        12850 to intArrayOf(577), // Mastermindless: Recipe for Disaster (Lumbridge Castle)
        12854 to intArrayOf(567, 566), // Dream Theatre, Zombie Invasion: Defender of Varrock (Captain Rovin)
        12861 to intArrayOf(450), // Venomous
        12948 to intArrayOf(398), // The Power of Tears: Tears of Guthix
        12950 to intArrayOf(420), // The Lost Tribe: Dorgesh-Kaan mine
        12955 to intArrayOf(429), // Roots and Flutes
        13111 to intArrayOf(554), // Troubled Spirit: Spirit of Summer (Summer Bonde by the Wilderness wall)
        13199 to intArrayOf(384), // Hypnotized: Icthlarin's Little Helper
        13209 to intArrayOf(600), // Method of Madness
        13462 to intArrayOf(533, 541), // Roll the Bones, The Enchanter: Mage Training Arena
        14132 to intArrayOf(646), // Night of the Vampyre: Meiyerditch
        14385 to intArrayOf(646),
        14386 to intArrayOf(646),
        14387 to intArrayOf(646),
        14388 to intArrayOf(646),
        14389 to intArrayOf(646),
        14638 to intArrayOf(550), // Something Fishy: Rocking Out (Mos Le'Harmless)
        14644 to intArrayOf(646),
        15428 to intArrayOf(437), // Zanik's Theme: Land of the Goblins
        16196 to intArrayOf(584), // Temple Desecrated: While Guthix Sleeps
        16197 to intArrayOf(584),
        16452 to intArrayOf(584),
        16453 to intArrayOf(584),
    )

    /** At login: the automatic tracks, without a line in the chat, and the holiday tracks the account has earned. */
    @JvmStatic fun login(player: Player) {
        // on Tutorial Island the island's own track is all there is: the rest come as it ends (TutorialMagicTutorDialogue, platform.agent.Tutorial)
        if (!player.isArtificial && !core.api.getAttribute(player, "tutorial:complete", false)) return
        for (id in AUTOMATIC) if (!player.musicPlayer.hasUnlocked(id)) player.musicPlayer.unlock(id, false, false)
        content.event.holiday.HolidayUnlocks.tracksOwed(player).forEach { unlock(player, it) }
    }

    /** On every music check: the region's extra tracks. */
    @JvmStatic fun enter(player: Player, region: Int) {
        AREA[region]?.forEach { unlock(player, it) }
    }

    @JvmStatic fun unlock(player: Player, id: Int) {
        if (!player.musicPlayer.hasUnlocked(id)) player.musicPlayer.unlock(id, false)
    }
}
