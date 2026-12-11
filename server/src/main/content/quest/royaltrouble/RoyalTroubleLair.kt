package content.quest.royaltrouble

import content.quest.royaltrouble.RoyalTrouble.Companion.M_KILLED
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_MISC
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Giant Sea Snake's lair, fought in the regent's own copy of the dungeon's eastern region (10400), as the quest is
 * instanced. A death in it is safe: the regent wakes at the lair's mouth. When the snake dies the heavy box of
 * Etceterian goods tumbles from its nest and the rope appears under the Etceterian hole (varbit 2141 at 120).
 */
object RoyalTroubleLair {
    private const val REGION = 10400
    private const val ATTR_RUN = "royal:lair"
    private const val LOGOUT = "royal-lair"
    val ARRIVE = Location(2617, 10274, 0)
    // her five-tile body rises at the pool's southern lip, bordering the floor: set in the pool's middle, no tile touched her
    // and every melee Attack answered "I can't reach that"
    val NEST = Location(2614, 10278, 0)

    class Run(val base: Location, val regionId: Int) {
        var snake: NPC? = null
        fun local(source: Location): Location = base.transform(source.x - 2560, source.y - 10240, 0)
    }

    private var zoneConfigured = false

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)

    fun enter(player: Player) {
        leave(player, false)
        val region = DynamicRegion.create(REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(LairZone); zoneConfigured = true }
        LairZone.registerRegion(region.id)
        val run = Run(region.baseLocation, region.id)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> removeAttribute(p, ATTR_RUN); p.location = RoyalTroubleListeners.LAIR_MOUTH }
        lock(player, 3)
        animate(player, 2594)
        runTask(player, 2) {
            teleport(player, run.local(ARRIVE))
            animate(player, -1)
            spawnSnake(player, run)
        }
    }

    private fun spawnSnake(player: Player, run: Run) {
        val snake = NPC.create(NPCs.GIANT_SEA_SNAKE_3943, run.local(NEST))
        snake.setRespawn(false)
        snake.setWalks(false)
        setAttribute(snake, GiantSeaSnakeBehavior.ATTR_OWNER, player)
        snake.init()
        run.snake = snake
        snake.animate(Animation(4042))
        runTask(snake, 2) { if (snake.isActive && player.isActive) snake.attack(player) }
    }

    /** Back out through the crevice; after the kill the Etceterian guard calls down the hole. */
    fun leave(player: Player, toMouth: Boolean) {
        val run = current(player)
        if (run != null) {
            removeAttribute(player, ATTR_RUN)
            clearLogoutListener(player, LOGOUT)
            run.snake?.let { if (it.isActive) it.clear() }
        }
        if (!toMouth) return
        lock(player, 3)
        animate(player, 2594)
        runTask(player, 2) {
            teleport(player, RoyalTroubleListeners.LAIR_MOUTH)
            animate(player, -1)
            if (RoyalTrouble.misc(player) >= M_KILLED && !RoyalTrouble.done(player) && getAttribute(player, "/save:royal:shouted", false) != true) {
                setAttribute(player, "/save:royal:shouted", true)
                DialogueLabeller.open(player, HoleGuardDialogue("shout"), NPC(NPCs.GUARD_3942))
            }
        }
    }

    fun snakeDied(owner: Player, snake: NPC) {
        produceGroundItem(owner, Items.HEAVY_BOX_7959, 1, snake.location)
        sendMessage(owner, "A box of Etceterian items tumbles from the sea snake's nest.")
        RoyalTrouble.advance(owner, VB_MISC, M_KILLED)
    }

    object LairZone : MapZone("royal trouble snake lair", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player) == null) return false
            RoyalTroubleLair.leave(player, false)
            player.properties.teleportLocation = RoyalTroubleListeners.LAIR_MOUTH
            sendMessage(player, "You wake at the mouth of the sea snake's lair.")
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) {
                if (current(player) === run && player.location.regionId != run.regionId) RoyalTroubleLair.leave(player, false)
            }
            return true
        }
    }
}

/**
 * The Giant Sea Snake: melee (4040) up close, a poison spit (4041, spotanims 676 and 677) from a distance, poison
 * starting at 9, 100 hitpoints (the OSRS page's stats; the npc config's 385 is its 2009scape
 * default). Only the regent whose lair it is can fight it.
 */
class GiantSeaSnakeBehavior : NPCBehavior(NPCs.GIANT_SEA_SNAKE_3943) {
    companion object {
        const val ATTR_OWNER = "royal:owner"
        private val MELEE = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(4040)))
        private val SPIT = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(4041), null, Graphics(677, 96),
            Projectile.create(null as Entity?, null, 676, 40, 36, 41, 46, 5, 11)))
    }

    private fun owner(self: NPC): Player? = getAttribute<Player?>(self, ATTR_OWNER, null)

    override fun onCreation(self: NPC) {
        self.skills.setStaticLevel(Skills.HITPOINTS, 100)
        self.skills.lifepoints = 100
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker === owner) return true
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "This isn't your fight.")
        return false
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val victim = self.properties.combatPulse.getVictim() ?: return original
        return if (victim.location.getDistance(self.location) > self.size()) SPIT else MELEE
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (state.estimatedHit > 0 && RandomFunction.random(4) == 0) applyPoison(victim, self, 41)
    }

    override fun tick(self: NPC): Boolean {
        val owner = owner(self)
        if (owner == null || !owner.isActive || RoyalTroubleLair.current(owner)?.snake !== self) {
            if (self.isActive) self.clear()
            return false
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        owner(self)?.let { RoyalTroubleLair.snakeDied(it, self) }
    }
}
