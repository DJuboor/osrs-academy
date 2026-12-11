package content.skill.hunter

import core.game.world.map.Location

// academy: returnTrigger is the object inspected to find the trail walked the other way (a long trail has one by each end)
class TrailDefinition(val varbit: Int, val type: TrailType, var inverted: Boolean, val startLocation: Location, val endLocation: Location, val triggerObjectLocation: Location = endLocation, val returnTrigger: Location = triggerObjectLocation){
    override fun toString(): String {
        return "$startLocation $endLocation [varbit: $varbit] [${type.name}] [inverted: $inverted]"
    }
}
enum class TrailType{
    LINKING,
    INITIAL,
    TUNNEL
}
