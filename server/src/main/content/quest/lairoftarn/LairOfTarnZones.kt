package content.quest.lairoftarn

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.system.timer.PersistTimer
import core.game.system.timer.RSTimer
import core.game.system.timer.TimerFlag
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction

/**
 * Zones covering Tarn's Lair.
 */

// listens for run-ins with the traps
class LairOfTarnZone : MapArea {

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(
            ZoneBorders(3136, 4544, 3199, 4671)
        )
    }

    // cannons are not allowed. This area is multicombat.
    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(
            ZoneRestriction.CANNON
        )
    }

    // the traps are read from the map (LairOfTarnTraps); the receding walls run while anyone is here
    override fun areaEnter(entity: Entity) {
        if (entity is Player) LairOfTarnTraps.startWalls()
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity is Player) LairOfTarnTraps.step(entity, entity.location)
        super.entityStep(entity, location, lastLocation)
    }
}

// zone covering the Terror Dog portion of Tarn's Lair and the boss fight. it continuously drains prayer.
class LairOfTarnPrayerDrainZone : MapArea {

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(
            ZoneBorders(3136, 4608, 3199, 4671)
        )
    }

    // start the prayer drain timer
    override fun areaEnter(entity: Entity) {
        if (entity is Player && !getAttribute(entity, LairOfTarn.ATTR_TARN_CUTSCENE, false)) {
            // exact prayer drain rate is unknown, but in one of the video sources, with Protect Melee active prayer drains a bit faster than 1 point per second
            sendMessage(entity, "The inherent evil of the area rapidly drains your prayer points!")
            getOrStartTimer<LairOfTarnPrayerDrainTimer>(entity)
        }
    }

    // remove timer if player leaves
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player) {
            removeTimer(entity, "tarnprayerdrain")
        }
    }
}

// timer to drain prayer
class LairOfTarnPrayerDrainTimer : PersistTimer(6, "tarnprayerdrain", flags = arrayOf(TimerFlag.ClearOnDeath)) {

    // return false stops the timer, return true keeps it running
    override fun run(entity: Entity): Boolean {

        // drain prayer
        entity.getSkills().decrementPrayerPoints(1.0)

        return true
    }

    override fun onRegister(entity: Entity) {
        if (entity !is Player) return
    }

    override fun getTimer(vararg args: Any): RSTimer {
        val t = LairOfTarnPrayerDrainTimer()
        t.runInterval = args.getOrNull(0) as? Int ?: 6
        return t
    }
}