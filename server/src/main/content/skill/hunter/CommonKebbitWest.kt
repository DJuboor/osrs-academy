package content.skill.hunter

import core.cache.def.impl.SceneryDefinition
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Common kebbits: tracked from the three burrows in the west of the Piscatoris hunter area, level 3, 36 XP (2009).
 * Trails, triggers and hiding spots were read from the 530 cache's map and footprint objects (varbits 2995-3013).
 */
@Initializable
class CommonKebbitWest : HunterTracking() {

    init {
        initialMap = hashMapOf(
            19492 to arrayListOf(
                TrailDefinition(2995, TrailType.LINKING, true, Location.create(2331, 3562, 0), Location.create(2323, 3563, 0), Location.create(2330, 3562, 0)),
                TrailDefinition(2996, TrailType.LINKING, true, Location.create(2331, 3562, 0), Location.create(2332, 3568, 0), Location.create(2333, 3565, 0)),
                TrailDefinition(2997, TrailType.LINKING, true, Location.create(2331, 3562, 0), Location.create(2337, 3565, 0), Location.create(2335, 3561, 0))
            ),
            19494 to arrayListOf(
                TrailDefinition(3003, TrailType.LINKING, true, Location.create(2341, 3577, 0), Location.create(2343, 3568, 0), Location.create(2341, 3579, 0)),
                TrailDefinition(3012, TrailType.LINKING, true, Location.create(2341, 3577, 0), Location.create(2336, 3571, 0), Location.create(2340, 3574, 0)),
                TrailDefinition(3013, TrailType.LINKING, false, Location.create(2341, 3577, 0), Location.create(2332, 3578, 0), Location.create(2336, 3579, 0))
            ),
            19493 to arrayListOf(
                TrailDefinition(3004, TrailType.LINKING, true, Location.create(2322, 3576, 0), Location.create(2322, 3570, 0), Location.create(2320, 3573, 0)),
                TrailDefinition(3009, TrailType.LINKING, true, Location.create(2322, 3576, 0), Location.create(2327, 3573, 0), Location.create(2326, 3575, 0)),
                TrailDefinition(3010, TrailType.LINKING, true, Location.create(2322, 3576, 0), Location.create(2332, 3578, 0), Location.create(2323, 3577, 0))
            )
        )
        linkingTrails = arrayListOf(
            TrailDefinition(2998, TrailType.LINKING, true, Location.create(2343, 3568, 0), Location.create(2337, 3565, 0), Location.create(2338, 3563, 0)),
            TrailDefinition(2999, TrailType.LINKING, true, Location.create(2323, 3563, 0), Location.create(2322, 3570, 0), Location.create(2321, 3565, 0)),
            TrailDefinition(3000, TrailType.LINKING, false, Location.create(2323, 3563, 0), Location.create(2332, 3568, 0), Location.create(2325, 3565, 0)),
            TrailDefinition(3001, TrailType.LINKING, true, Location.create(2337, 3565, 0), Location.create(2336, 3571, 0), Location.create(2337, 3573, 0)),
            TrailDefinition(3002, TrailType.LINKING, true, Location.create(2343, 3568, 0), Location.create(2336, 3571, 0), Location.create(2338, 3570, 0)),
            TrailDefinition(3007, TrailType.LINKING, false, Location.create(2327, 3573, 0), Location.create(2322, 3570, 0), Location.create(2324, 3571, 0)),
            TrailDefinition(3008, TrailType.LINKING, true, Location.create(2327, 3573, 0), Location.create(2332, 3568, 0), Location.create(2331, 3572, 0)),
            TrailDefinition(3011, TrailType.LINKING, true, Location.create(2336, 3571, 0), Location.create(2336, 3571, 0), Location.create(2337, 3573, 0))
        )
        experience = 36.0
        requiredLevel = 3
        trailLimit = 3
        attribute = "hunter:tracking:commonwesttrail"
        indexAttribute = "hunter:tracking:commonwestIndex"
        rewards = arrayOf(Item(Items.COMMON_KEBBIT_FUR_10121), Item(Items.BONES_526), Item(Items.RAW_BEAST_MEAT_9986))
        KEBBIT_ANIM = Animation(5259)
        hidingSpots = listOf(
            Location.create(2322, 3570, 0),
            Location.create(2323, 3563, 0),
            Location.create(2327, 3573, 0),
            Location.create(2332, 3568, 0),
            Location.create(2332, 3578, 0),
            Location.create(2336, 3571, 0),
            Location.create(2337, 3565, 0),
            Location.create(2343, 3568, 0)
        )
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        addExtraTrails()
        for (id in intArrayOf(19339, 19340, 19341, 19342, 19343, 19344, 19345, 19346, 19347, 19348, 19349, 19350, 19351, 19352, 19353, 19354, 19355, 19492, 19493, 19494)) {
            SceneryDefinition.forId(id).handlers["option:inspect"] = this
        }
        for (id in intArrayOf(19429)) {
            SceneryDefinition.forId(id).handlers["option:search"] = this
            SceneryDefinition.forId(id).handlers["option:attack"] = this
        }
        return this
    }
}
