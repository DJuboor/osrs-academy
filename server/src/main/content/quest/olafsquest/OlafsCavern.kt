package content.quest.olafsquest

import content.quest.olafsquest.OlafsQuest.Companion.KEYS
import content.quest.olafsquest.OlafsQuest.Companion.MAP
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_WALKWAY_1
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_WALKWAY_2
import content.quest.olafsquest.OlafsQuestListeners.Companion.ATTR_ULFRIC
import content.quest.olafsquest.OlafsQuestListeners.Companion.WRECK_AREA
import content.quest.olafsquest.OlafsQuestListeners.Companion.done
import content.quest.olafsquest.OlafsQuestListeners.Companion.fall
import content.quest.olafsquest.OlafsQuestListeners.Companion.keyOf
import content.quest.olafsquest.OlafsQuestListeners.Companion.showRepairs
import content.quest.olafsquest.OlafsQuestListeners.Companion.stage
import content.quest.olafsquest.OlafsQuestListeners.Companion.stepChance
import content.quest.olafsquest.OlafsQuestListeners.Companion.ulfricSlain
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction

/**
 * The Brine Rat Cavern's own rules beside the quest's listeners: the slippery walkway (a roll on every tile, Mod Ash's
 * formula) and the hops over the two barrels a player has lashed into its gaps, the barrels drawn for the player who
 * lashed them, the skeletons' keys to the gate, and Captain Ulfric, who answers only the player who opened the chest.
 */
object OlafsCavern {
    /** The walkway between the first coast and the wreck: twelve slippery tiles along y 10168 (the gaps at 2722 and 2724). */
    val WALKWAY = ZoneBorders(2719, 10168, 2730, 10168, 0)
    val GAPS = mapOf(2722 to VARBIT_WALKWAY_1, 2724 to VARBIT_WALKWAY_2)

    fun repaired(player: Player, gapX: Int) = getVarbit(player, GAPS[gapX]!!) == 1

    /**
     * A player who reaches the edge of a mended gap, heading for it, steps across on the barrel. Where both are mended the
     * walk carries on over the second; every tile of the walk still rolls (entityStep).
     */
    fun hop(player: Player, from: Location, last: Location) {
        if (getAttribute(player, "olaf:hopping", false)) return
        val dx = from.x - last.x
        if (dx == 0 || from.y != 10168) return
        var x = from.x
        while (GAPS.containsKey(x + dx) && repaired(player, x + dx)) x += 2 * dx
        if (x == from.x) return
        setAttribute(player, "olaf:hopping", true)
        player.walkingQueue.reset()
        for (step in 1..kotlin.math.abs(x - from.x)) player.walkingQueue.addPath(from.x + step * dx, from.y)
        queueScript(player, kotlin.math.abs(x - from.x) + 1, core.game.interaction.QueueStrength.SOFT) { _ ->
            removeAttribute(player, "olaf:hopping")
            return@queueScript stopExecuting(player)
        }
    }

    /** An unmended gap is open water. */
    fun intoGap(player: Player, at: Location): Boolean {
        if (at.y != 10168 || !GAPS.containsKey(at.x) || repaired(player, at.x)) return false
        fall(player, "You fall through the gap in the walkway and into the water!") // written: no message is recorded
        return true
    }
}

/** Each step on the walkway rolls; a slip lands the player in the sea and on the shore by Olaf. */
class OlafsWalkwayArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(OlafsCavern.WALKWAY)

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity !is Player) return
        if (OlafsCavern.intoGap(entity, location)) return
        if (RandomFunction.random(0.0, 100.0) >= stepChance(entity)) {
            removeAttribute(entity, "olaf:hopping")
            fall(entity, "The barrel twists under your feet, sending you into the water!")
            return
        }
        OlafsCavern.hop(entity, location, lastLocation)
    }
}

/** The coasts either side of the walkway: the barrels this player lashed in are drawn on arrival. */
class OlafsCoastArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(2691, 10143, 2749, 10170, 0))
    override fun areaEnter(entity: Entity) { if (entity is Player) showRepairs(entity) }
}

/** Every Skeleton fremennik in the cavern carries one of the five rusty keys to the gate, for a player who has none. */
class CavernSkeletonBehavior : NPCBehavior(3697, 3698, 3699, 3700, 3701, 3702, 3703, 3704, 3705) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer !is Player) return
        if (stage(killer) < MAP && !done(killer)) return
        if (keyOf(killer) != null) return
        produceGroundItem(killer, KEYS[RandomFunction.random(KEYS.size)], 1, self.location)
    }
}

/**
 * Captain Ulfric, level 100 with 60 hitpoints, melee only: he fights the player who opened the chest and no one else,
 * walks back into his grave when that player leaves the wreck's coast, and steps up beside a player who keeps him at a
 * distance (the grave safespot) after a few ticks. His death lets the chest give up Sven's treasure.
 */
class UlfricBehavior : NPCBehavior(3706) {
    private fun owner(self: NPC): Player? = getAttribute<Player?>(self, ATTR_ULFRIC, null)

    override fun onCreation(self: NPC) {
        // The cache gives his combat level (100) and the wiki his 60 hitpoints; 94 in each melee stat makes that level.
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) self.skills.setStaticLevel(skill, 94)
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) self.skills.setLevel(skill, 94)
        self.properties.attackSpeed = 4
    }

    override fun tick(self: NPC): Boolean {
        val player = owner(self) ?: return true
        if (!player.isActive || !WRECK_AREA.insideBorder(player)) {
            if (getAttribute<NPC?>(player, ATTR_ULFRIC, null) === self) removeAttribute(player, ATTR_ULFRIC)
            clearHintIcon(player)
            self.clear()
            return true
        }
        if (!self.inCombat()) self.attack(player)
        val far = self.location.getDistance(player.location) > 1.5
        val stuck = if (far && self.location == getAttribute(self, "olaf:last", self.location)) getAttribute(self, "olaf:stuck", 0) + 1 else 0
        setAttribute(self, "olaf:last", self.location)
        setAttribute(self, "olaf:stuck", stuck)
        if (stuck >= 5) {
            setAttribute(self, "olaf:stuck", 0)
            self.teleport(getPathableCardinal(self, player.location))
            self.attack(player)
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker === owner(self)) return true
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "He's busy with someone else.") // written
        return false
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target === owner(self)

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: return
        ulfricSlain(player)
    }
}
