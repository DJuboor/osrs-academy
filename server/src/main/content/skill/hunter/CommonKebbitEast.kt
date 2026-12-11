package content.skill.hunter

import core.cache.def.impl.SceneryDefinition
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Razor-backed kebbits: the three burrows in the east of the Piscatoris hunter area, level 49, 348.5 XP (2009).
 * Trails, triggers and hiding spots were read from the 530 cache's map and footprint objects (varbits 2974-2993).
 */
@Initializable
class CommonKebbitEast : HunterTracking() {

    init {
        initialMap = hashMapOf(
            19439 to arrayListOf(
                TrailDefinition(2974, TrailType.LINKING, false, Location.create(2353, 3595, 0), Location.create(2360, 3602, 0), Location.create(2362, 3598, 0)),
                TrailDefinition(2975, TrailType.LINKING, false, Location.create(2353, 3595, 0), Location.create(2355, 3601, 0), Location.create(2355, 3598, 0)),
                TrailDefinition(2976, TrailType.LINKING, false, Location.create(2353, 3595, 0), Location.create(2349, 3604, 0), Location.create(2347, 3603, 0))
            ),
            19440 to arrayListOf(
                TrailDefinition(2980, TrailType.LINKING, true, Location.create(2360, 3611, 0), Location.create(2360, 3602, 0), Location.create(2362, 3610, 0)),
                TrailDefinition(2981, TrailType.LINKING, true, Location.create(2360, 3611, 0), Location.create(2357, 3607, 0), Location.create(2358, 3607, 0)),
                TrailDefinition(2992, TrailType.LINKING, true, Location.create(2360, 3611, 0), Location.create(2362, 3615, 0), Location.create(2362, 3614, 0))
            ),
            19438 to arrayListOf(
                TrailDefinition(2985, TrailType.LINKING, false, Location.create(2357, 3624, 0), Location.create(2362, 3615, 0), Location.create(2363, 3617, 0)),
                TrailDefinition(2986, TrailType.LINKING, true, Location.create(2357, 3624, 0), Location.create(2351, 3619, 0), Location.create(2349, 3620, 0)),
                TrailDefinition(2987, TrailType.LINKING, true, Location.create(2357, 3624, 0), Location.create(2358, 3620, 0), Location.create(2356, 3620, 0))
            )
        )
        linkingTrails = arrayListOf(
            TrailDefinition(2977, TrailType.LINKING, false, Location.create(2360, 3602, 0), Location.create(2355, 3601, 0), Location.create(2358, 3599, 0)),
            TrailDefinition(2978, TrailType.LINKING, false, Location.create(2355, 3601, 0), Location.create(2349, 3604, 0), Location.create(2352, 3603, 0)),
            TrailDefinition(2979, TrailType.LINKING, true, Location.create(2357, 3607, 0), Location.create(2360, 3602, 0), Location.create(2358, 3603, 0)),
            TrailDefinition(2982, TrailType.LINKING, true, Location.create(2354, 3609, 0), Location.create(2357, 3607, 0), Location.create(2355, 3608, 0)),
            TrailDefinition(2983, TrailType.LINKING, true, Location.create(2349, 3604, 0), Location.create(2354, 3609, 0), Location.create(2351, 3608, 0)),
            TrailDefinition(2988, TrailType.LINKING, false, Location.create(2344, 3612, 0), Location.create(2349, 3604, 0), Location.create(2347, 3607, 0)),
            TrailDefinition(2989, TrailType.LINKING, false, Location.create(2354, 3609, 0), Location.create(2344, 3612, 0), Location.create(2348, 3612, 0)),
            TrailDefinition(2990, TrailType.LINKING, true, Location.create(2345, 3614, 0), Location.create(2351, 3619, 0), Location.create(2349, 3617, 0)),
            TrailDefinition(2991, TrailType.LINKING, false, Location.create(2356, 3618, 0), Location.create(2351, 3619, 0), Location.create(2352, 3618, 0)),
            TrailDefinition(2993, TrailType.LINKING, true, Location.create(2362, 3615, 0), Location.create(2358, 3620, 0), Location.create(2360, 3618, 0))
        )
        experience = 348.5
        requiredLevel = 49
        trailLimit = 3
        attribute = "hunter:tracking:commontrail"
        indexAttribute = "hunter:tracking:commonIndex"
        rewards = arrayOf(Item(Items.LONG_KEBBIT_SPIKE_10107), Item(Items.BONES_526))
        KEBBIT_ANIM = Animation(5259)
        hidingSpots = listOf(
            Location.create(2349, 3604, 0),
            Location.create(2351, 3619, 0),
            Location.create(2354, 3609, 0),
            Location.create(2355, 3601, 0),
            Location.create(2357, 3607, 0),
            Location.create(2358, 3620, 0),
            Location.create(2360, 3602, 0),
            Location.create(2362, 3615, 0)
        )
    }


    override fun newInstance(arg: Any?): Plugin<Any> {
        addExtraTrails()
        for (id in intArrayOf(19356, 19357, 19358, 19359, 19360, 19361, 19362, 19363, 19364, 19365, 19372, 19373, 19374, 19375, 19376, 19377, 19378, 19379, 19380, 19438, 19439, 19440)) {
            SceneryDefinition.forId(id).handlers["option:inspect"] = this
        }
        for (id in intArrayOf(19428)) {
            SceneryDefinition.forId(id).handlers["option:search"] = this
            SceneryDefinition.forId(id).handlers["option:attack"] = this
        }
        return this
    }
}
