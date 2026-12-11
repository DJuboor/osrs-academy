package content.skill.hunter

import core.cache.def.impl.SceneryDefinition
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Desert devils: tracked from the two burrows in the Uzer hunter area, level 13, 66 XP (2009).
 * Trails, triggers and hiding spots were read from the 530 cache's map and footprint objects (varbits 3016-3032).
 */
@Initializable
class DesertDevilTracking : HunterTracking() {

    init {
        initialMap = hashMapOf(
            19553 to arrayListOf(
                TrailDefinition(3016, TrailType.LINKING, false, Location.create(3402, 3131, 0), Location.create(3393, 3122, 0), Location.create(3393, 3129, 0)),
                TrailDefinition(3017, TrailType.LINKING, false, Location.create(3402, 3131, 0), Location.create(3405, 3124, 0), Location.create(3403, 3126, 0)),
                TrailDefinition(3018, TrailType.LINKING, true, Location.create(3402, 3131, 0), Location.create(3414, 3121, 0), Location.create(3408, 3128, 0))
            ),
            19552 to arrayListOf(
                TrailDefinition(3023, TrailType.LINKING, true, Location.create(3396, 3106, 0), Location.create(3393, 3122, 0), Location.create(3392, 3112, 0)),
                TrailDefinition(3027, TrailType.LINKING, false, Location.create(3396, 3106, 0), Location.create(3400, 3114, 0), Location.create(3399, 3111, 0)),
                TrailDefinition(3032, TrailType.LINKING, false, Location.create(3396, 3106, 0), Location.create(3411, 3108, 0), Location.create(3402, 3101, 0))
            )
        )
        linkingTrails = arrayListOf(
            TrailDefinition(3019, TrailType.LINKING, false, Location.create(3393, 3122, 0), Location.create(3396, 3121, 0), Location.create(3396, 3121, 0)),
            TrailDefinition(3020, TrailType.LINKING, false, Location.create(3396, 3121, 0), Location.create(3405, 3124, 0), Location.create(3401, 3123, 0)),
            TrailDefinition(3021, TrailType.LINKING, true, Location.create(3407, 3121, 0), Location.create(3405, 3124, 0), Location.create(3405, 3122, 0)),
            TrailDefinition(3022, TrailType.LINKING, true, Location.create(3407, 3121, 0), Location.create(3414, 3121, 0), Location.create(3409, 3121, 0)),
            TrailDefinition(3024, TrailType.LINKING, false, Location.create(3400, 3114, 0), Location.create(3396, 3121, 0), Location.create(3402, 3116, 0)),
            TrailDefinition(3025, TrailType.LINKING, true, Location.create(3406, 3111, 0), Location.create(3407, 3121, 0), Location.create(3406, 3118, 0)),
            TrailDefinition(3026, TrailType.LINKING, false, Location.create(3411, 3108, 0), Location.create(3414, 3121, 0), Location.create(3411, 3114, 0)),
            TrailDefinition(3030, TrailType.LINKING, false, Location.create(3406, 3111, 0), Location.create(3400, 3114, 0), Location.create(3403, 3110, 0)),
            TrailDefinition(3031, TrailType.LINKING, false, Location.create(3406, 3111, 0), Location.create(3411, 3108, 0), Location.create(3411, 3108, 0))
        )
        experience = 66.0
        requiredLevel = 13
        trailLimit = 3
        attribute = "hunter:tracking:deserttrail"
        indexAttribute = "hunter:tracking:desertIndex"
        rewards = arrayOf(Item(Items.DESERT_DEVIL_FUR_10123), Item(Items.BONES_526), Item(Items.RAW_BEAST_MEAT_9986))
        KEBBIT_ANIM = Animation(5257)
        hidingSpots = listOf(
            Location.create(3393, 3122, 0),
            Location.create(3400, 3114, 0),
            Location.create(3405, 3124, 0),
            Location.create(3407, 3121, 0),
            Location.create(3411, 3108, 0),
            Location.create(3414, 3121, 0)
        )
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        addExtraTrails()
        for (id in intArrayOf(19388, 19389, 19390, 19391, 19392, 19393, 19394, 19395, 19396, 19397, 19398, 19399, 19400, 19401, 19402, 19552, 19553)) {
            SceneryDefinition.forId(id).handlers["option:inspect"] = this
        }
        for (id in intArrayOf(19430)) {
            SceneryDefinition.forId(id).handlers["option:search"] = this
            SceneryDefinition.forId(id).handlers["option:attack"] = this
        }
        return this
    }
}
