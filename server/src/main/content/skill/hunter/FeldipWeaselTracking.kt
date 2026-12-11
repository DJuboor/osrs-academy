package content.skill.hunter

import core.cache.def.impl.SceneryDefinition
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Feldip weasels: tracked from the two burrows in the Feldip hunter area, level 7, 48 XP (2009).
 * Trails, triggers and hiding spots were read from the 530 cache's map: the footprints are locs 19595-19639 (three a
 * trail, on varbits 3036-3051), floor decoration with no option, which the server's own map leaves out and the client
 * draws.
 */
@Initializable
class FeldipWeaselTracking : HunterTracking() {

    init {
        initialMap = hashMapOf(
            19594 to arrayListOf(
                // ends at the bush beside the plant at 2522,2881 (that plant's own tile was given, which is no hiding spot and
                // starts no trail, so this start never laid one); the east burrow's 3050 and 3051 share a bush the same way
                TrailDefinition(3036, TrailType.LINKING, false, Location.create(2525, 2889, 0), Location.create(2525, 2882, 0), Location.create(2524, 2891, 0)),
                TrailDefinition(3037, TrailType.LINKING, true, Location.create(2525, 2889, 0), Location.create(2525, 2882, 0), Location.create(2524, 2886, 0)),
                TrailDefinition(3038, TrailType.LINKING, true, Location.create(2525, 2889, 0), Location.create(2531, 2890, 0), Location.create(2527, 2890, 0))
            ),
            19593 to arrayListOf(
                TrailDefinition(3049, TrailType.LINKING, true, Location.create(2554, 2882, 0), Location.create(2542, 2881, 0), Location.create(2544, 2881, 0)),
                TrailDefinition(3050, TrailType.LINKING, false, Location.create(2554, 2882, 0), Location.create(2553, 2888, 0), Location.create(2552, 2885, 0)),
                TrailDefinition(3051, TrailType.LINKING, false, Location.create(2554, 2882, 0), Location.create(2553, 2888, 0), Location.create(2555, 2881, 0))
            )
        )
        // Between the hiding spots, and two places trails meet that are none: the plants at 2533,2882 and 2539,2890.
        // Each trail has its own plant (19403-19417) beside its footprints, and a long one has a second by its
        // far end, inspected when the trail is walked the other way.
        linkingTrails = arrayListOf(
            TrailDefinition(3039, TrailType.LINKING, true, Location.create(2531, 2890, 0), Location.create(2533, 2885, 0), Location.create(2530, 2887, 0)),
            TrailDefinition(3040, TrailType.LINKING, false, Location.create(2525, 2882, 0), Location.create(2533, 2882, 0), Location.create(2526, 2882, 0), Location.create(2531, 2881, 0)),
            TrailDefinition(3041, TrailType.LINKING, false, Location.create(2533, 2885, 0), Location.create(2533, 2882, 0), Location.create(2533, 2882, 0)),
            TrailDefinition(3043, TrailType.LINKING, true, Location.create(2531, 2890, 0), Location.create(2539, 2890, 0), Location.create(2533, 2889, 0), Location.create(2539, 2890, 0)),
            TrailDefinition(3044, TrailType.LINKING, true, Location.create(2533, 2885, 0), Location.create(2540, 2886, 0), Location.create(2534, 2886, 0), Location.create(2540, 2884, 0)),
            TrailDefinition(3045, TrailType.LINKING, true, Location.create(2542, 2881, 0), Location.create(2533, 2882, 0), Location.create(2537, 2880, 0)),
            TrailDefinition(3046, TrailType.LINKING, false, Location.create(2540, 2886, 0), Location.create(2542, 2881, 0), Location.create(2541, 2883, 0)),
            TrailDefinition(3047, TrailType.LINKING, false, Location.create(2540, 2886, 0), Location.create(2539, 2890, 0), Location.create(2540, 2887, 0)),
            TrailDefinition(3048, TrailType.LINKING, false, Location.create(2553, 2888, 0), Location.create(2539, 2890, 0), Location.create(2551, 2888, 0), Location.create(2543, 2890, 0))
        )
        experience = 48.0
        requiredLevel = 7
        trailLimit = 3
        attribute = "hunter:tracking:feldiptrail"
        indexAttribute = "hunter:tracking:feldipIndex"
        rewards = arrayOf(Item(Items.FELDIP_WEASEL_FUR_10119), Item(Items.BONES_526), Item(Items.RAW_BEAST_MEAT_9986))
        KEBBIT_ANIM = Animation(5258)
        hidingSpots = listOf(
            Location.create(2525, 2882, 0),
            Location.create(2531, 2890, 0),
            Location.create(2533, 2885, 0),
            Location.create(2540, 2886, 0),
            Location.create(2542, 2881, 0),
            Location.create(2553, 2888, 0)
        )
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        addExtraTrails()
        for (id in intArrayOf(19403, 19404, 19405, 19406, 19407, 19408, 19409, 19410, 19411, 19412, 19413, 19414, 19415, 19416, 19417, 19593, 19594)) {
            SceneryDefinition.forId(id).handlers["option:inspect"] = this
        }
        for (id in intArrayOf(19427)) {
            SceneryDefinition.forId(id).handlers["option:search"] = this
            SceneryDefinition.forId(id).handlers["option:attack"] = this
        }
        return this
    }
}
