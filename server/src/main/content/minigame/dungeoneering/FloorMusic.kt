package content.minigame.dungeoneering

import core.api.getAttribute
import core.api.removeAttribute
import core.api.setAttribute
import core.api.submitWorldPulse
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.music.MusicPlayer
import core.game.system.task.Pulse

/**
 * Daemonheim's music, as 2010 played it (the cache tool's DgMusic634.kt puts 634's tracks in the cache and
 * the listed ones in the music tab; keep the song ids in step).
 *
 * 2010 (the Dungeoneering floors page): "battle" music plays in a room until everything in it is dead, then "lighter,
 * more ambient music" takes over. Each theme has ten battle tracks (Glacialis I-X and so on: the music tab's, unlocked
 * as heard) and sixteen calm ones (Glacial I-XVI and so on: unlisted, played only); a boss room plays its boss's track
 * until the boss dies. Abandoned 2's floors (30-35) play Abandoned's. Which track of its set plays is picked at random
 * (ours: the wiki gives each numeral the theme's whole floor range); one keeps playing from room to room while the mood
 * holds, and the next of the set follows when it ends. The end screen plays Dungeon Defeated (unlisted; ours: 634's
 * unnamed 44-second track filed just before the Dungeoneering rows) and unlocks Born to Do This ("unlocks during
 * Dungeoneering"); Daemonheim's surface plays it too (a pick: 2010 had no surface music, its tracks are 2012's;
 * music_regions.json, the peninsula's eight squares). A player who set the music tab's loop keeps their track (MusicPlayer.play).
 */
object FloorMusic {
    val BATTLE = mapOf(
        Theme.FROZEN to intArrayOf(832, 834, 827, 811, 824, 808, 831, 810, 833, 837),
        Theme.ABANDONED to intArrayOf(779, 781, 799, 802, 794, 780, 771, 790, 775, 801),
        Theme.FURNISHED to intArrayOf(748, 769, 741, 739, 742, 753, 761, 757, 747, 756),
        Theme.OCCULT to intArrayOf(873, 882, 880, 860, 886, 872, 885, 889, 870, 864),
        Theme.WARPED to intArrayOf(930, 914, 917, 911, 927, 939, 938, 920, 925, 936),
    )
    /** The calm tracks, I to XVI in 634's order, and their names (the unlisted tracks list's). */
    val CALM = mapOf(
        Theme.FROZEN to intArrayOf(836, 805, 806, 830, 829, 804, 809, 807, 823, 822, 835, 826, 813, 812, 828, 825),
        Theme.ABANDONED to intArrayOf(776, 797, 793, 789, 800, 796, 777, 772, 795, 791, 774, 798, 773, 778, 788, 792),
        Theme.FURNISHED to intArrayOf(766, 752, 758, 744, 760, 764, 749, 751, 745, 754, 750, 763, 740, 755, 762, 765),
        Theme.OCCULT to intArrayOf(888, 884, 887, 875, 878, 879, 866, 881, 871, 874, 862, 861, 869, 867, 868, 883),
        Theme.WARPED to intArrayOf(928, 934, 932, 921, 933, 915, 918, 931, 935, 912, 909, 923, 929, 926, 919, 910),
    )
    val CALM_NAMES = mapOf(Theme.FROZEN to "Glacial", Theme.ABANDONED to "Desolate", Theme.FURNISHED to "Adorned",
        Theme.OCCULT to "Occlude", Theme.WARPED to "Twisted")
    val BOSS = mapOf(
        Boss.GLUTTONOUS_BEHEMOTH to 817, Boss.ASTEA_FROSTWEB to 816, Boss.ICY_BONES to 815, Boss.LUMINESCENT_ICEFIEND to 818,
        Boss.PLANE_FREEZER_LAKHRAHNAZ to 819, Boss.TOKASH_THE_BLOODCHILLER to 820,
        Boss.DIVINE_SKINWEAVER to 782, Boss.HOBGOBLIN_GEOMANCER to 787, Boss.BULWARK_BEAST to 785, Boss.UNHOLY_CURSEBEARER to 784,
        Boss.SHADOW_FORGER_IHLAKHIZAN to 783, Boss.BALLAK_THE_PUMMELLER to 786,
        Boss.RAMMERNAUT to 746, Boss.STOMP to 743, Boss.HARLAKK_THE_RIFTSPLITTER to 767, Boss.LEXICUS_RUNEWRIGHT to 738,
        Boss.SAGITTARE to 768, Boss.NIGHT_GAZER_KHIGHORAHK to 759,
        Boss.SKELETAL_TRIO to 865, Boss.RUNEBOUND_BEHEMOTH to 877, Boss.GRAVECREEPER to 891, Boss.NECROLORD to 876,
        Boss.FLESH_SPOILER_HAASGHENAHK to 892, Boss.YKLAGOR_THE_THUNDEROUS to 863,
        Boss.BLINK to 940, Boss.WARPED_GULEGA to 922, Boss.DREADNAUT to 913, Boss.HOPE_DEVOURER to 916,
        Boss.WORLD_GORGER_SHUKARHAZH to 937, Boss.KALGER_THE_WARMONGER to 924,
    )
    const val DUNGEON_DEFEATED = 770
    const val BORN_TO_DO_THIS = 803

    enum class Mood { BATTLE, CALM, BOSS }

    private const val ATTR = "dg:music"
    private const val TICKS = 2

    /** Runs for [d] while anyone is on the floor. */
    fun start(d: Dungeon) = submitWorldPulse(object : Pulse(TICKS) {
        override fun pulse(): Boolean {
            if (d.players.isEmpty()) return true
            d.players.toList().forEach { update(d, it) }
            return false
        }
    })

    /** The mood of [room] on [d]: its boss's while the boss lives, battle while monsters guard it, else calm. */
    fun mood(d: Dungeon, room: Int): Mood = when {
        room == d.layout.boss && !d.cleared && d.boss != null -> Mood.BOSS
        d.guardians(room) > 0 -> Mood.BATTLE
        else -> Mood.CALM
    }

    /** The track [mood] plays on [theme] with [boss], [rnd] picking from a set; never [not] when the set has another. */
    fun pick(theme: Theme, mood: Mood, boss: Boss?, rnd: kotlin.random.Random, not: Int = -1): Int = when (mood) {
        Mood.BOSS -> BOSS.getValue(boss!!)
        Mood.BATTLE -> BATTLE.getValue(theme).filter { it != not }.random(rnd)
        Mood.CALM -> CALM.getValue(theme).filter { it != not }.random(rnd)
    }

    fun name(theme: Theme, song: Int): String = CALM.getValue(theme).indexOf(song).let { i -> "${CALM_NAMES.getValue(theme)} ${roman(i + 1)}" }

    private fun roman(n: Int): String = listOf(10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I").fold(n to "") { (left, s), (v, r) ->
        var l = left; var out = s; while (l >= v) { out += r; l -= v }; l to out }.second

    /** [p]'s music for where they stand on [d]: a new track when the mood changes, or when theirs ended or gave way to the default. */
    fun update(d: Dungeon, p: Player) {
        val room = d.map.roomAt(p.location) ?: return
        val mood = mood(d, room)
        val mp = p.musicPlayer
        val (was, song) = getAttribute(p, ATTR, "").split(':').let { if (it.size == 2) Mood.valueOf(it[0]) to it[1].toInt() else null to -1 }
        val ended = !mp.isPlaying || mp.currentMusicId == MusicPlayer.DEFAULT_MUSIC_ID
        if (was == mood && !ended) return
        val next = pick(d.theme, mood, d.boss, kotlin.random.Random, not = song)
        setAttribute(p, ATTR, "$mood:$next")
        play(p, d.theme, mood, next)
    }

    private fun play(p: Player, theme: Theme, mood: Mood, song: Int) {
        if (mood == Mood.CALM) p.musicPlayer.play(MusicEntry(song, name(theme, song), -1))
        else if (MusicEntry.forId(song) != null) p.musicPlayer.unlock(song, true) // the music tab's row: unlocked and played
        else p.musicPlayer.play(MusicEntry(song, " ", -1))
    }

    /** The end screen: Dungeon Defeated, and Born to Do This unlocked. */
    fun ended(p: Player) {
        removeAttribute(p, ATTR)
        p.musicPlayer.unlock(BORN_TO_DO_THIS, false)
        p.musicPlayer.play(MusicEntry(DUNGEON_DEFEATED, "Dungeon Defeated", -1))
    }

    /** Off the floor: the region's music takes over again. */
    fun left(p: Player) = removeAttribute(p, ATTR)
}
