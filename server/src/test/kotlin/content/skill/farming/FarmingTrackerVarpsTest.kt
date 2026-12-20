package content.skill.farming

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * The client's Time Tracking plugin lists the patches by their place in FarmingPatch, which the CARE varps follow
 * (client RooscapeFarmingTest.SERVER_PATCH_VARBITS holds the same list): a patch added or moved must be added or moved
 * there too.
 */
class FarmingTrackerVarpsTest {
    private val clientList = intArrayOf(
        708, 709, 710, 711, 713, 712, 714, 715, 3402,
        781, 780, 782, 783, 2788,
        728, 729, 730, 731, 5067,
        701, 700, 2953, 703, 702,
        704, 707, 705, 706, 4317,
        717, 718, 719, 716,
        732, 733, 735, 734,
        722, 720, 724,
        748, 746, 744, 4291, 726,
    )

    @Test fun patchOrderIsTheClients() {
        Assertions.assertEquals(clientList.toList(), FarmingPatch.values().map { it.varbit })
    }

    @Test fun careVarpsAreFreeAndEnough() {
        Assertions.assertEquals(5, FarmingTrackerVarps.CARE_VARPS)
        // 3470-3474, past the scaling dials (3457-3459) and the farming growth dial (3460)
        Assertions.assertTrue(FarmingTrackerVarps.CARE > FarmingTrackerVarps.GROWTH)
        Assertions.assertTrue(FarmingTrackerVarps.CARE + FarmingTrackerVarps.CARE_VARPS <= 3480)
    }

    @Test fun compostTypesKeepTheirBits() {
        // the client reads 1 as compost and 2 as supercompost
        Assertions.assertEquals(1, CompostType.COMPOST.ordinal)
        Assertions.assertEquals(2, CompostType.SUPERCOMPOST.ordinal)
    }
}
