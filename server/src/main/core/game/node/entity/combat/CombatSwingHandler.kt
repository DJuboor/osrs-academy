package core.game.node.entity.combat

import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.equipment.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.audio.Audio
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import content.skill.summoning.Familiar
import core.api.log
import core.api.playGlobalAudio
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.RegionManager.getClippingFlag
import core.game.world.map.path.Pathfinder.*
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import core.game.system.config.ItemConfigParser
import core.tools.Log
import org.rs09.consts.Sounds
import java.util.*

/**
 * Handles a combat swing.
 * @author Emperor
 * @author Ceikry - Kotlin refactoring, general cleanup
 * @author Player Name - converted `flags` to ArrayList
 */
abstract class CombatSwingHandler(var type: CombatStyle?) {
    var flags: ArrayList<SwingHandlerFlag> = ArrayList(SwingHandlerFlag.values().size)
    constructor(type: CombatStyle?, vararg flags: SwingHandlerFlag) : this(type) {
        this.flags = arrayListOf(*flags)
    }

    /**
     * The mapping of the special attack handlers.
     */
    private var specialHandlers: MutableMap<Int, CombatSwingHandler?>? = null

    /** academy: whether a swing plays its own sound in place of the weapon's ordinary one: a special attack's. */
    open val ownAudio: Boolean get() = false

    /**
     * Starts the combat swing.
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state instance.
     * @return The amount of ticks before impact of the attack.
     */
    abstract fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int

    /**
     * Handles the impact of the combat swing (victim getting hit).
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state instance.
     */
    abstract fun impact(entity: Entity?, victim: Entity?, state: BattleState?)

    /**
     * Visualizes the impact itself (end animation, end GFX, ...)
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state instance.
     */
    abstract fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?)

    /**
     * Calculates the maximum accuracy of the entity.
     * @param entity The entity.
     * @return The maximum accuracy value.
     */
    abstract fun calculateAccuracy(entity: Entity?): Int

    /**
     * Calculates the maximum strength of the entity.
     * @param entity The entity.
     * @param victim The victim.
     * @param modifier The modifier.
     * @return The maximum strength value.
     */
    abstract fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int

    /**
     * Calculates the maximum defence of the entity.
     * @param victim The entity.
     * @param attacker The entity to defend against.
     * @return The maximum defence value.
     */
    abstract fun calculateDefence(victim: Entity?, attacker: Entity?): Int

    /**
     * Gets the void set multiplier.
     * @param e The entity.
     * @param skillId The skill id.
     * @return The multiplier.
     */
    abstract fun getSetMultiplier(e: Entity?, skillId: Int): Double

    /**
     * Visualizes the combat swing (start animation, GFX, projectile, ...)
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state instance.
     */
    open fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.animate(getAttackAnimation(entity, type))
    }

    /**
     * Method called when the impact method got called.
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state.
     */
    fun onImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        if (state == null) {
            return
        }
        if (state.targets != null && state.targets.isNotEmpty()) {
            if (!(state.targets.size == 1 && state.targets[0] == state)) {
                for (s in state.targets) {
                    if (s != null && s != state) {
                        onImpact(entity, s.victim, s)
                    }
                }
                return
            }
        }
        victim!!.onImpact(entity, state)
    }

    /**
     * Gets the currently worn armour set, if any.
     * @param e The entity.
     * @return The armour set worn.
     */
    open fun getArmourSet(e: Entity?): ArmourSet? {
        return null
    }

    /**
     * Checks if the hit will be accurate.
     * @param entity The entity.
     * @param victim The victim.
     * @return `True` if the hit is accurate.
     */
    fun isAccurateImpact(entity: Entity?, victim: Entity?): Boolean {
        return isAccurateImpact(entity, victim, type, 1.0, 1.0)
    }

    /**
     * Checks if the hit will be accurate.
     * @param entity The entity.
     * @param victim The victim.
     * @param style The combat style used.
     * @return `True` if the hit is accurate.
     */
    fun isAccurateImpact(entity: Entity?, victim: Entity?, style: CombatStyle?): Boolean {
        return isAccurateImpact(entity, victim, style, 1.0, 1.0)
    }

    /**
     * Checks if the hit will be accurate.
     * @param entity The entity.
     * @param victim The victim.
     * @param style The combat style (null to ignore prayers).
     * @param accuracyMod The accuracy modifier.
     * @param defenceMod The defence modifier.
     * @return `True` if the hit is accurate.
     */
    fun isAccurateImpact(entity: Entity?, victim: Entity?, style: CombatStyle?, accuracyMod: Double, defenceMod: Double): Boolean {
        if (victim == null || style == null) {
            return false
        }
        return platform.rl.Rolls.chance() < hitChance(entity, victim, accuracyMod, defenceMod) // academy: Math.random(), or a duel pair's own rolls
    }

    /** academy: the chance an attack lands, OSRS's: the attack roll against the defence roll (InfernoHitChanceTest holds it to OSRS's). */
    fun hitChance(entity: Entity?, victim: Entity, accuracyMod: Double = 1.0, defenceMod: Double = 1.0): Double {
        var mod = 1.0
        if (victim is Player && entity is Familiar && victim.prayer[PrayerType.PROTECT_FROM_SUMMONING]) {
            mod = 0.0
        }
        val attack = calculateAccuracy(entity) * accuracyMod * mod
        val defence = calculateDefence(victim, entity) * defenceMod
        return if (attack > defence) {
            1 - ((defence + 2) / (2 * (attack + 1)))
        } else {
            attack / (2 * (defence + 1))
        }
    }

    /**
     * Checks if the entity can execute a combat swing at the victim.
     * @param entity The entity.
     * @param victim The victim.
     * @return `True` if so.
     */
    open fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        return isAttackable(entity, victim)
    }

    /**
     * Checks if the victim can be attacked by the entity.
     * @param entity The attacking entity.
     * @param victim The entity being attacked.
     * @return `True` if so.
     */
    open fun isAttackable(entity: Entity, victim: Entity): InteractionType? {
        if (type == CombatStyle.MELEE) {
            val stepType = canStepTowards(entity, victim)
            if (stepType != InteractionType.STILL_INTERACT) return stepType
        }

        var comp = entity.getAttribute("autocast_component",null) as Component?
        if (entity.getAttribute("autocast_select", false)) comp = null // academy: the autocast list stays open while a spell is being chosen in a fight, not closed by a swing
        if((comp != null || type == CombatStyle.MAGIC) && (entity.properties.autocastSpell == null || entity.properties.autocastSpell.spellId == 0) && entity is Player){
            val weapEx = entity.getExtension<Any>(WeaponInterface::class.java) as WeaponInterface?
            if(comp != null){
                entity.interfaceManager.close(comp)
                entity.interfaceManager.openTab(weapEx)
                entity.properties.combatPulse.stop()
                entity.attack(victim)
                entity.removeAttribute("autocast_component")
            }
            weapEx?.updateInterface()
            entity.debug("Adjusting attack style")
        }
        if (entity.location == victim.location) return InteractionType.NO_INTERACT // academy: nobody attacks from its victim's own tile: it steps off first
        val el = entity.location
        val vl = victim.location
        val evl = vl.transform(victim.size(), victim.size(), 0)
        if (el.x >= vl.x && el.x < evl.x && el.y >= vl.y && el.y < evl.y || el.z != vl.z) {
            return InteractionType.NO_INTERACT
        }
        return InteractionType.STILL_INTERACT
    }

    /** The wall flags of a tile (Pathfinder's PREVENT_* masks less the whole-tile blocks). */
    private val WALLS = 0xff

    fun canStepTowards(entity: Entity, victim: Entity): InteractionType {
        val closestVictimTile = victim.getClosestOccupiedTile(entity.location)
        val closestEntityTile = entity.getClosestOccupiedTile(closestVictimTile)
        val dir = closestEntityTile.deriveDirection(closestVictimTile)
            ?: return InteractionType.STILL_INTERACT //if we cannot derive a direction, it's because both tiles are the same, so hand off control to the main logic which already handles this case
        var next = closestEntityTile

        //Skip the initial gap in distance if it exists, because standard pathfinding would already stop us before this point if something was between us and the NPC or vice versa.
        //A fixed-direction walk can only arrive within its starting distance in steps; on oblique approaches it
        //passes beside the target and never converges, so the walk is hard-capped at that many steps.
        val maxSkipSteps = next.getDistance(closestVictimTile).toInt() + 1
        for (i in 0 until maxSkipSteps) {
            if (next.getDistance(closestVictimTile) <= 3) break
            next = next.transform(dir)
        }
        if (next.getDistance(closestVictimTile) > 3) return InteractionType.STILL_INTERACT //never converged (oblique approach), so defer to the range checks instead

        var result: InteractionType = InteractionType.STILL_INTERACT
        val maxIterations = next.getDistance(closestVictimTile).toInt()
        for (i in 0 until maxIterations) { //step towards the target tile, checking if anything would obstruct us on the way, and immediately breaking + returning if it does.
            next = next.transform(dir)
            // academy: the last step is onto the victim's own tile, where only a wall between stops a reach, not what the
            // victim stands on (601's blocked floor under Stomp and the Shadow-Forger)
            result = checkStepInterval(dir, next, if (next == closestVictimTile) WALLS else -1)
            if (result == InteractionType.NO_INTERACT) break
        }


        return result
    }

    private fun checkStepInterval(
        dir: Direction,
        next: Location,
        only: Int = -1
    ): InteractionType {
        val components = next.getStepComponents(dir)
        val at = getClippingFlag(next) and only

        when (dir) {
            Direction.NORTH -> if (at and PREVENT_NORTH != 0) return InteractionType.NO_INTERACT
            Direction.EAST  -> if (at and PREVENT_EAST  != 0) return InteractionType.NO_INTERACT
            Direction.SOUTH -> if (at and PREVENT_SOUTH != 0) return InteractionType.NO_INTERACT
            Direction.WEST  -> if (at and PREVENT_WEST  != 0) return InteractionType.NO_INTERACT

            Direction.NORTH_EAST -> {
                if (getClippingFlag(components[0]) and PREVENT_EAST != 0
                    || getClippingFlag(components[1]) and PREVENT_NORTH != 0
                    || at and PREVENT_NORTHEAST != 0
                ) return InteractionType.NO_INTERACT
            }

            Direction.NORTH_WEST -> {
                if (getClippingFlag(components[0]) and PREVENT_WEST != 0
                    || getClippingFlag(components[1]) and PREVENT_NORTH != 0
                    || at and PREVENT_NORTHWEST != 0
                ) return InteractionType.NO_INTERACT
            }

            Direction.SOUTH_EAST -> {
                if (getClippingFlag(components[0]) and PREVENT_EAST != 0
                    || getClippingFlag(components[1]) and PREVENT_SOUTH != 0
                    || at and PREVENT_SOUTHEAST != 0
                ) return InteractionType.NO_INTERACT
            }

            Direction.SOUTH_WEST -> {
                if (getClippingFlag(components[0]) and PREVENT_WEST != 0
                    || getClippingFlag(components[1]) and PREVENT_SOUTH != 0
                    || at and PREVENT_SOUTHWEST != 0
                ) return InteractionType.NO_INTERACT
            }

        }

        return InteractionType.STILL_INTERACT
    }

    /**
     * Visualizes the audio.
     * @param entity the entity.
     * @param victim the victim.
     * @param state the state.
     */
    fun visualizeAudio(entity: Entity, victim: Entity, state: BattleState) {
        if (entity is Player) {
            if (ownAudio) return // academy: a special attack's own sound, without the weapon's ordinary one on top of it
            val styleIndex = entity.settings.attackStyleIndex
            if (state.weapon != null && state.weapon.item != null) {
                val weapon = state.weapon.item
                val audios = weapon.definition.getConfiguration<Array<Audio>>(ItemConfigParser.ATTACK_AUDIO, null)
                if (audios != null) {
                    var audio: Audio? = null
                    if (styleIndex < audios.size) {
                        audio = audios[styleIndex]
                    }
                    if (audio == null || audio.id == 0) {
                        audio = audios[0]
                    }
                    // academy: a dark bow down to its last arrow has a shot of its own sound
                    val one = audio.id == Sounds.DARKBOW_DOUBLEFIRE_3731 && state.weapon.type != Weapon.WeaponType.DOUBLE_SHOT
                    playGlobalAudio(entity.location, if (one) Sounds.DARKBOW_FIRE_3734 else audio.id)
                }
            } else if (type == CombatStyle.MELEE && entity.equipment[EquipmentContainer.SLOT_WEAPON] == null) { // academy: a special attack's swing names no weapon, and plays its own sound
                //plays a punching sound when no weapon is equipped
                playGlobalAudio(entity.location, Sounds.HUMAN_ATTACK_2564)
            }
        } else if (entity is NPC) {
            val npc = entity.asNpc()
            val audio = npc.getAttackAudio(state.style)
            if (audio != null) playGlobalAudio(entity.location, audio.id)
        }
    }

    /**
     * Gets the combat distance.
     * @param e The entity.
     * @param v The victim.
     * @param rawDistance The distance.
     * @return The actual distance used for combat.
     */
    open fun getCombatDistance(e: Entity, v: Entity, rawDistance: Int): Int {
        var distance = rawDistance
        if (e is NPC) {
            if (e.definition.combatDistance > 0) {
                distance = e.definition.combatDistance
            }
        }
        return (e.size() shr 1) + (v.size() shr 1) + distance
    }

    /**
     * academy: a swing's hit capped at what its victim has left, as it goes out; except a player's hit on a player whose
     * protection prayer cuts it, which adjustBattleState caps after the cut: capped first, a protected player at 1
     * hitpoint took 1 x 0.6 = 0 from every hit. Every other fight keeps the cap here.
     */
    fun capAtSwing(entity: Entity?, victim: Entity, state: BattleState) {
        if (entity is Player && victim is Player && victim.protectionBlocks(state.style ?: type)) return
        if (state.estimatedHit > victim.skills.lifepoints) state.estimatedHit = victim.skills.lifepoints
        if (state.estimatedHit + state.secondaryHit > victim.skills.lifepoints) state.secondaryHit -= ((state.estimatedHit + state.secondaryHit) - victim.skills.lifepoints)
    }

    /**
     * Formats the hit for the victim. (called as
     * victim.getSwingHandler(false).formatHit(victim, hit))
     * @param victim The entity receiving the hit.
     * @param rawHit The hit to format.
     * @return The formatted hit.
     */
    fun formatHit(victim: Entity, rawHit: Int): Int {
        var hit = rawHit
        if (hit < 1) {
            return hit
        }
        if (hit > victim.skills.lifepoints) {
            hit = victim.skills.lifepoints
        }
        return hit
    }

    /**
     * Adjusts the battle state object for this combat swing.
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state.
     */
    open fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {
        EXPERIENCE_MOD = 4.0
        var totalHit = 0
        if (entity is Player) {
            entity.familiarManager.adjustBattleState(state)
        }
        entity.sendImpact(state)
        victim.checkImpact(state)
        content.boss.zulrah.Venom.helmEffect(entity, victim, state) // academy: a charged serpentine helm envenoms monsters
        //Prevents lumbridge dummies from dying (true to how rs3 / 2009scape in 2009 does it)
        if (victim.id == 4474 && type == CombatStyle.MAGIC || victim.id == 7891 && type == CombatStyle.MELEE) {
            EXPERIENCE_MOD = 0.1
            victim.fullRestore()
            if (state.estimatedHit >= 15) {
                state.estimatedHit = 14
            }
            if (state.secondaryHit >= 15) {
                state.secondaryHit = 14
            }
        }
        if (victim.id == 757) {
            EXPERIENCE_MOD = 0.01
        }
        // Recursively adjustBattleState targets so that multi-target attacks have protection prayers applied.
        if (state.targets != null && state.targets.isNotEmpty()) {
            if (!(state.targets.size == 1 && state.targets[0] == state)) {
                for (s in state.targets) {
                    if (s != null && s != state) {
                        adjustBattleState(entity, victim, s)
                    }
                }
            }
        }
        content.minigame.dungeoneering.KinshipClasses.adjust(entity, victim, state) // academy: the ring of kinship's classes inside Daemonheim
        if (state.estimatedHit > 0) {
            state.estimatedHit = getFormattedHit(entity, victim, state, state.estimatedHit)
            totalHit += state.estimatedHit
        }
        if (state.secondaryHit > 0) {
            state.secondaryHit = getFormattedHit(entity, victim, state, state.secondaryHit)
            totalHit += state.secondaryHit
        }
        if (entity is Player) {
            entity.degrader.checkWeaponDegrades(entity)
            if (totalHit > 0 && entity.prayer[PrayerType.SMITE] && victim.skills.prayerPoints > 0) {
                victim.skills.decrementPrayerPoints(totalHit * 0.25)
            }
            content.skill.prayer.AncientCurses.onHit(entity, victim, totalHit) // academy: Soul Split, saps and leeches
            if (entity.getAttribute("1hko", false)) {
                state.estimatedHit = victim.skills.lifepoints
            }
        }
        if (victim is NPC) {
            if (victim.properties.protectStyle != null && state.style == victim.properties.protectStyle) {
                state.neutralizeHits()
            }
        }
    }

    /**
     * Adds the experience for the current combat swing.
     * @param entity The attacking entity.
     * @param victim The victim.
     * @param state The battle state.
     */
    open fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) {
        if (entity == null || (victim is Player && entity is Player && entity.asPlayer().ironmanManager.isIronman)) {
            return
        }
        var player: Player
        var attStyle: Int

        when(entity)
        {
            is Familiar -> {player = entity.owner; attStyle = entity.attackStyle}
            is Player -> {player = entity; attStyle = entity.properties.attackStyle.style}
            else -> return
        }
        if (victim is NPC) EXPERIENCE_MOD *= victim.behavior.getXpMultiplier(victim, player)
        if (state != null) {
            val hit = state.totalDamage
            if (entity is Player) {
                var experience = hit * 1.33
                if (victim is NPC) experience *= victim.behavior.getXpMultiplier(victim, player)
                player.skills.addExperience(Skills.HITPOINTS, experience, true)
            }

            var skill = -1
            when (attStyle) {
                WeaponInterface.STYLE_DEFENSIVE -> skill = Skills.DEFENCE
                WeaponInterface.STYLE_ACCURATE -> skill = Skills.ATTACK
                WeaponInterface.STYLE_AGGRESSIVE -> skill = Skills.STRENGTH
                WeaponInterface.STYLE_CONTROLLED -> {
                    var experience = hit * EXPERIENCE_MOD
                    experience /= 3.0
                    player.skills.addExperience(Skills.ATTACK, experience, true)
                    player.skills.addExperience(Skills.STRENGTH, experience, true)
                    player.skills.addExperience(Skills.DEFENCE, experience, true)
                    return
                }

                WeaponInterface.STYLE_RANGE_ACCURATE -> skill = Skills.RANGE
                WeaponInterface.STYLE_RAPID -> skill = Skills.RANGE
                WeaponInterface.STYLE_LONG_RANGE -> {
                    player.skills.addExperience(Skills.RANGE, hit * (EXPERIENCE_MOD / 2), true)
                    player.skills.addExperience(Skills.DEFENCE, hit * (EXPERIENCE_MOD / 2), true)
                    return
                }

                WeaponInterface.STYLE_CAST -> skill = Skills.MAGIC
                WeaponInterface.STYLE_DEFENSIVE_CAST -> {
                    var experience = hit.toDouble()
                    if (victim is NPC) experience *= victim.behavior.getXpMultiplier(victim, player)
                    player.skills.addExperience(Skills.MAGIC, experience * 1.33, true)
                    player.skills.addExperience(Skills.DEFENCE, experience, true)
                    return
                }
            }
            if (skill < 0) return
            player.skills.addExperience(skill, hit * EXPERIENCE_MOD, true)
        }
    }

    /**
     * Hook for operations that conceptually happen during swing but could mess with experience granting logic if they
     * happened earlier.
     */
    open fun postSwing(entity: Entity?, victim: Entity?, state: BattleState?) {}

    /**
     * Gets the formated hit.
     * @param attacker The attacking entity.
     * @param victim The victim.
     * @param state The battle state.
     * @param rawHit The hit to format.
     * @return The formated hit.
     */
    protected open fun getFormattedHit(attacker: Entity, victim: Entity, state: BattleState, rawHit: Int): Int {
        var hit = rawHit
        hit = attacker.getFormattedHit(state, hit).toInt()
        if (victim is Player) {
            val player = victim.asPlayer()
            hit = content.item.tier90.StaffOfLight.shield(player, state.style, hit) // academy: Power of Light halves melee hits
            hit = content.minigame.dungeoneering.RewardEffects.soak(player, state.style, hit) // academy: the Dungeoneering reward shields
            if (content.item.SpearWallSpecialHandler.turnsAside(player, state.style)) hit = 0 // academy: Vesta's spear
            val shield = player.equipment[EquipmentContainer.SLOT_SHIELD]
            if (shield != null && shield.id == 13742) {
                if (RandomFunction.random(100) < 70) { // academy: 70% of hits, as the 2009 shield
                    hit -= (hit.toDouble() * 0.25).toInt()
                    if (hit < 1) {
                        hit = 0
                    }
                }
            }
            if (shield != null && shield.id == 13740) {
                val reduce = hit.toDouble() * 0.30
                var drain = hit * 0.15
                if (player.skills.prayerPoints > drain && drain > 0) {
                    if (drain < 1) {
                        drain = 1.0
                    }
                    hit -= reduce.toInt()
                    if (hit < 1) {
                        hit = 0
                    }
                    player.skills.decrementPrayerPoints(drain)
                }
            }
        }
        if (attacker is Player) {
            val player = attacker.asPlayer()
            if (player.equipment[3] != null && player.equipment[3].id == content.item.tier90.Tier90.STAFF_OF_LIGHT && state.style == CombatStyle.MAGIC) {
                hit += (hit.toDouble() * 0.15).toInt()
            }
        }
        if (attacker is Familiar && victim is Player) {
            if (victim.prayer[PrayerType.PROTECT_FROM_SUMMONING]) {
                hit = 0
            }
        }
        return formatHit(victim, hit)
    }

    /**
     * Gets the default animation of the entity.
     * @param e The entity.
     * @param style The combat style.
     * @return The attack animation.
     */
    fun getAttackAnimation(e: Entity, style: CombatStyle?): Animation {
        var anim: Animation? = null
        if (type != null && e is NPC) {
            anim = e.properties.getCombatAnimation(style!!.ordinal % 3)
        }
        return anim ?: e.properties.attackAnimation
    }

    /**
     * Registers a special attack handler.
     * @param itemId The item id.
     * @param handler The combat swing handler.
     * @return `True` if succesful.
     */
    fun register(itemId: Int, handler: CombatSwingHandler): Boolean {
        if (specialHandlers == null) {
            specialHandlers = HashMap()
        }
        if (specialHandlers!!.containsKey(itemId)) {
            log(this::class.java, Log.ERR,  "Already contained special attack handler for item " + itemId + " - [old=" + specialHandlers!![itemId]!!::class.java.simpleName + ", new=" + handler.javaClass.simpleName + "].")
            return false
        }
        return specialHandlers!!.put(itemId, handler) == null
    }

    /**
     * Gets the special attack handler for the given item id.
     * @param itemId The item id.
     * @return The special attack handler, or `null` if this item has no
     * special attack handler.
     */
    fun getSpecial(itemId: Int): CombatSwingHandler? {
        if (specialHandlers == null) {
            specialHandlers = HashMap()
        }
        return specialHandlers!![itemId]
    }

    companion object {
        /**
         * The amount of experience to get per hit.
         */
		@JvmField
		var EXPERIENCE_MOD = 4.0

        /**
         * academy: an accurate hit's damage, 0 to [max] with [max] itself reachable, as melee's and ranged's own swings roll it.
         * A MagicSwingHandler.calculateHit is already one above its spell's max hit (its swing rolls random(max)), so a
         * roll on a magic handler's calculateHit stays RandomFunction.random(max).
         */
        @JvmStatic
        fun rollHit(max: Int): Int = RandomFunction.random(max + 1)

        /**
         * Checks if a projectile can be fired from the node location to the victim
         * location.
         * @param entity The node.
         * @param victim The victim.
         * @param checkClose If we are checking for a melee attack rather than a
         * projectile.
         * @return `True` if so.
         */
		@JvmStatic
		fun isProjectileClipped(entity: Node, victim: Node?, checkClose: Boolean): Boolean {
            // academy: a fight asks this every tick of two that mostly stand where they stood, and a boss of 5 tiles a side
            // walks 25 lines for it (a twenty-fifth of the tick thread at 10,000): the attacker keeps its last
            // answer, good while both stand where they did at their sizes and no clipping under them has changed
            // (RegionManager.clipEpoch: the lines read only the map, inside the two's bounding box).
            if (entity !is Entity) return projectileClipped(entity, victim, checkClose)
            if (!checkClose && victim is NPC && content.minigame.inferno.Inferno.jal(victim.id)) return content.minigame.inferno.Inferno.sees(entity, victim) // academy: OSRS's one ray, as the Inferno's monsters see
            val el = entity.location; val vl = victim!!.location; val es = entity.size(); val vs = victim.size()
            val from = (el.x.toLong() shl 34) or (el.y.toLong() shl 20) or (el.z.toLong() shl 16) or es.toLong()
            val to = (vl.x.toLong() shl 34) or (vl.y.toLong() shl 20) or (vl.z.toLong() shl 16) or vs.toLong()
            val x0 = minOf(el.x, vl.x) - 1; val y0 = minOf(el.y, vl.y) - 1
            val x1 = maxOf(el.x + es, vl.x + vs); val y1 = maxOf(el.y + es, vl.y + vs)
            val seen = entity.clipSeen ?: ClipSeen().also { entity.clipSeen = it }
            val i = if (checkClose) 1 else 0
            if (seen.from[i] == from && seen.to[i] == to && seen.epoch[i] == RegionManager.clipEpoch(x0, y0, x1, y1)) return seen.answer[i]
            val answer = projectileClipped(entity, victim, checkClose)
            seen.from[i] = from; seen.to[i] = to; seen.answer[i] = answer
            seen.epoch[i] = RegionManager.clipEpoch(x0, y0, x1, y1) // after the search: its reads may have loaded a region
            return answer
        }

        /** academy: an attacker's last [isProjectileClipped] answers, one for a projectile and one for a melee reach. */
        class ClipSeen { @JvmField val from = LongArray(2); @JvmField val to = LongArray(2); @JvmField val epoch = longArrayOf(-1, -1); @JvmField val answer = BooleanArray(2) }

        private fun projectileClipped(entity: Node, victim: Node?, checkClose: Boolean): Boolean {
            for(x1 in 0 until entity.size()) {
                for(y1 in 0 until entity.size()) {
                    val src = entity.location.transform(x1, y1, 0)
                    for(x2 in 0 until victim!!.size()) {
                        for(y2 in 0 until victim!!.size()) {
                            val dst = victim!!.location.transform(x2, y2, 0)
                            val path = PROJECTILE.find(src, 1, dst, 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag)
                            if(path.isSuccessful && (!checkClose || path.points.size <= 1)) {
                                return true
                            }
                        }
                    }
                }
            }
            return false
        }
    }

}

enum class SwingHandlerFlag {
    IGNORE_STAT_BOOSTS_DAMAGE,
    IGNORE_STAT_BOOSTS_ACCURACY,
    IGNORE_PRAYER_BOOSTS_DAMAGE,
    IGNORE_PRAYER_BOOSTS_ACCURACY,
    IGNORE_STAT_REDUCTION
}
