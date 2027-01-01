package content.skill.thieving

import core.ServerConstants

/**
 * academy: how long a thief who is caught stands stunned. The old tables give the wikis' seconds (5 for most marks, 4 for
 * H.A.M. members, 6 for heroes and elves), which were counted as ticks: 3 seconds in place of 5. With
 * world.osrs_thieving_stuns a stun lasts as long as in OSRS: 8 ticks (4.8 seconds) for most, 7 for its 4 seconds, 10 for 6.
 */
object ThiefStun {
    @JvmStatic fun ticks(usual: Int, osrs: Int): Int = if (ServerConstants.OSRS_THIEVING_STUNS) osrs else usual
}
